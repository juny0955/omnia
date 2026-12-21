use omnia::skill::Tool;
use omnia::sync::{self, Asset, Reporter, Settings, Summary};
use serde::{Deserialize, Serialize};
use std::{
    env,
    error::Error,
    fs,
    io::{self, IsTerminal, Read},
    path::{Path, PathBuf},
};

#[derive(Serialize, Deserialize)]
struct Credentials {
    server: String,
    token: String,
}
fn home() -> Result<PathBuf, Box<dyn Error>> {
    let path = env::var_os(if cfg!(windows) { "USERPROFILE" } else { "HOME" })
        .ok_or("home directory unavailable")?;
    Ok(fs::canonicalize(path)?)
}
fn client() -> Result<reqwest::blocking::Client, Box<dyn Error>> {
    Ok(reqwest::blocking::Client::builder()
        .user_agent(format!(
            "omnia-cli/{}",
            option_env!("OMNIA_VERSION").unwrap_or("development")
        ))
        .redirect(reqwest::redirect::Policy::none())
        .timeout(std::time::Duration::from_secs(30))
        .build()?)
}
fn login(root: &Path, server: String) -> Result<(), Box<dyn Error>> {
    let mut token = String::new();
    if io::stdin().is_terminal() {
        token = rpassword::prompt_password("Machine token: ")?;
    } else {
        io::stdin().read_to_string(&mut token)?;
    }
    let token = token.trim().to_string();
    if !token.starts_with("omnm_") || token.contains(char::is_whitespace) {
        return Err("invalid machine token".into());
    }
    let url = reqwest::Url::parse(&server)?;
    if !matches!(url.scheme(), "http" | "https")
        || url.host_str().is_none()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err("invalid server URL".into());
    }
    let server = server.trim_end_matches('/').to_string();
    let response = client()?
        .get(format!("{server}/api/machine/me"))
        .bearer_auth(&token)
        .send()?
        .error_for_status()?;
    omnia::version::check(
        &response,
        option_env!("OMNIA_VERSION").unwrap_or("development"),
    )?;
    let dir = root.join(".omnia");
    fs::create_dir_all(&dir)?;
    let mut tmp = tempfile::NamedTempFile::new_in(&dir)?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        tmp.as_file()
            .set_permissions(fs::Permissions::from_mode(0o600))?;
    }
    serde_json::to_writer(&mut tmp, &Credentials { server, token })?;
    tmp.persist(dir.join("credentials.json"))?;
    println!("Login successful");
    Ok(())
}
fn admin_password() -> io::Result<String> {
    if io::stdin().is_terminal() {
        #[cfg(unix)]
        {
            use std::os::fd::AsRawFd;
            if unsafe { libc::tcflush(io::stdin().as_raw_fd(), libc::TCIFLUSH) } == -1 {
                return Err(io::Error::last_os_error());
            }
        }
        #[cfg(windows)]
        {
            use windows_sys::Win32::System::Console::{
                FlushConsoleInputBuffer, GetStdHandle, STD_INPUT_HANDLE,
            };
            if unsafe { FlushConsoleInputBuffer(GetStdHandle(STD_INPUT_HANDLE)) } == 0 {
                return Err(io::Error::last_os_error());
            }
        }
    }
    rpassword::prompt_password("Admin password: ")
}
fn run() -> Result<(), Box<dyn Error>> {
    omnia::update::cleanup_old();
    let mut args = env::args().skip(1);
    match args.next().as_deref() {
        None | Some("-h" | "--help" | "help") if args.len() == 0 => {
            println!(
                "Usage:\n  omnia login [--no-sync] <server-url>\n  omnia sync [--force]\n  omnia import <skill-folder>... [--target common|claude-code|codex]\n  omnia review\n  omnia update [--version <tag>]\n  omnia --version"
            );
            Ok(())
        }
        Some("--version") => {
            println!(
                "omnia {}",
                option_env!("OMNIA_VERSION").unwrap_or("development")
            );
            Ok(())
        }
        Some("update") => {
            let usage = "usage: omnia update [--version <tag>]";
            let version = match args.next().as_deref() {
                None => None,
                Some("--version") => Some(args.next().ok_or(usage)?),
                _ => return Err(usage.into()),
            };
            if args.next().is_some() || version.as_deref() == Some("") {
                return Err(usage.into());
            }
            omnia::update::run(version.as_deref())
        }
        Some("login") => {
            let usage = "usage: omnia login [--no-sync] <server-url>";
            let mut server = None;
            let mut no_sync = false;
            for arg in args {
                if arg == "--no-sync" && !no_sync {
                    no_sync = true;
                } else if !arg.starts_with('-') && server.is_none() {
                    server = Some(arg);
                } else {
                    return Err(usage.into());
                }
            }
            let server = server.ok_or(usage)?;
            let root = home()?;
            login(&root, server)?;
            if !no_sync {
                sync_command(&root, false).map_err(|e| {
                    format!("Login succeeded, but sync failed: {e}. Retry with omnia sync")
                })?;
            }
            Ok(())
        }
        Some("import") => {
            let mut paths = Vec::new();
            let mut target = "COMMON";
            while let Some(arg) = args.next() {
                if arg == "--target" {
                    target = match args.next().as_deref() {
                        Some("common") => "COMMON",
                        Some("claude-code") => "CLAUDE_CODE",
                        Some("codex") => "CODEX",
                        _ => return Err("invalid import target".into()),
                    };
                } else if arg.starts_with('-') {
                    return Err("invalid import option".into());
                } else {
                    paths.push(PathBuf::from(arg));
                }
            }
            if paths.is_empty() {
                return Err(
                    "usage: omnia import <skill-folder>... [--target common|claude-code|codex]"
                        .into(),
                );
            }
            import_command(
                &home()?,
                &paths,
                target,
                io::stdin().is_terminal() && io::stdout().is_terminal(),
                admin_password,
                || {
                    eprintln!("Import and allow these skills on this machine? [y/N] ");
                    let mut answer = String::new();
                    io::stdin().read_line(&mut answer).is_ok()
                        && answer.trim().eq_ignore_ascii_case("y")
                },
            )
        }
        Some("review") => {
            if args.next().is_some() {
                return Err("usage: omnia review".into());
            }
            if !(io::stdin().is_terminal() && io::stdout().is_terminal()) {
                return Err("review requires an interactive terminal".into());
            }
            let credentials: Credentials =
                serde_json::from_slice(&fs::read(home()?.join(".omnia/credentials.json"))?)?;
            omnia::review::run(
                &credentials.server,
                &client()?,
                admin_password,
                &mut io::stdin().lock(),
                &mut io::stdout(),
            )
        }
        Some("sync") => {
            let mut force = false;
            for arg in args {
                if arg == "--force" {
                    force = true;
                } else {
                    return Err("usage: omnia sync [--force]".into());
                }
            }
            sync_command(&home()?, force)
        }
        _ => Err("usage: omnia login [--no-sync] <server-url> | sync [--force] | update [--version <tag>]".into()),
    }
}
fn main() {
    if let Err(e) = run() {
        eprintln!("Error: {e}");
        std::process::exit(1);
    }
}

struct TerminalReporter;
fn safe_text(s: &str) -> String {
    s.chars()
        .map(|c| {
            if c.is_control() && c != '\n' && c != '\t' {
                '\u{fffd}'
            } else {
                c
            }
        })
        .collect()
}
impl Reporter for TerminalReporter {
    fn message(&mut self, message: &str) {
        println!("{}", safe_text(message));
    }
    fn approve(&mut self, name: &str, changes: &[(String, String)]) -> bool {
        if !io::stdin().is_terminal() {
            return false;
        }
        println!("Approval required for {}:", safe_text(name));
        for (path, content) in changes {
            println!("--- {} ---\n{}", safe_text(path), safe_text(content));
        }
        eprintln!("Install these changes? [y/N] ");
        let mut answer = String::new();
        io::stdin().read_line(&mut answer).is_ok() && answer.trim().eq_ignore_ascii_case("y")
    }
}
fn sync_command(root: &Path, force: bool) -> Result<(), Box<dyn Error>> {
    let dir = root.join(".omnia");
    let credentials: Credentials =
        serde_json::from_slice(&fs::read(dir.join("credentials.json"))?)?;
    let settings: Settings = match fs::read(dir.join("config.json")) {
        Ok(data) => serde_json::from_slice(&data)?,
        Err(e) if e.kind() == io::ErrorKind::NotFound => Settings::default(),
        Err(e) => return Err(e.into()),
    };
    let mut tools = Vec::new();
    let mut instruction_tools = Vec::new();
    for (target, env_name, default, skills) in [
        ("CODEX", "CODEX_HOME", ".codex", ".agents/skills"),
        ("CLAUDE_CODE", "CLAUDE_CONFIG_DIR", ".claude", ""),
    ] {
        let config = env::var_os(env_name)
            .map(PathBuf::from)
            .unwrap_or_else(|| root.join(default));
        if config.is_dir()
            && !settings
                .disabled
                .iter()
                .any(|s| s.eq_ignore_ascii_case(target))
        {
            let skill_root = if skills.is_empty() {
                config.join("skills")
            } else {
                root.join(skills)
            };
            tools.push(Tool {
                target,
                root: skill_root,
            });
            instruction_tools.push(omnia::instruction::InstructionTool {
                target,
                path: config.join(match target {
                    "CODEX" => "AGENTS.md",
                    "CLAUDE_CODE" => "CLAUDE.md",
                    _ => unreachable!(),
                }),
            });
        }
    }
    let hook_config = |target| {
        instruction_tools
            .iter()
            .find(|t| t.target == target)
            .and_then(|t| t.path.parent())
            .map(Path::to_path_buf)
    };
    let hook_handler = omnia::hook::Handler {
        claude: hook_config("CLAUDE_CODE"),
        codex: hook_config("CODEX"),
    };
    let plugin_handler = omnia::plugin::Handler::new(
        instruction_tools
            .iter()
            .map(|t| (t.target, t.path.parent().unwrap().to_path_buf()))
            .collect(),
    );
    let skill_handler = omnia::skill::Handler(tools);
    let instruction_handler = omnia::sync_instruction::Handler(instruction_tools);
    let mut handlers: Vec<&dyn sync::Handler> = Vec::new();
    handlers.push(&skill_handler);
    let client = client()?;
    handlers.push(&instruction_handler);
    handlers.push(&hook_handler);
    handlers.push(&plugin_handler);
    let get = |path: &str| {
        client
            .get(format!("{}{}", credentials.server, path))
            .bearer_auth(&credentials.token)
            .send()?
            .error_for_status()
    };
    let response = get("/api/machine/me")?;
    omnia::version::check(
        &response,
        option_env!("OMNIA_VERSION").unwrap_or("development"),
    )?;
    let list: Vec<Summary> = get("/api/machine/assets")?.json()?;
    let mut supported = Vec::new();
    for summary in list {
        if !handlers
            .iter()
            .any(|handler| handler.kind() == summary.kind)
        {
            println!("Unsupported asset type: {}", safe_text(&summary.kind));
            continue;
        }
        if summary.id.len() != 36
            || !summary.id.chars().enumerate().all(|(i, c)| {
                if [8, 13, 18, 23].contains(&i) {
                    c == '-'
                } else {
                    c.is_ascii_hexdigit()
                }
            })
        {
            return Err("invalid asset ID".into());
        }
        supported.push(summary);
    }

    let mut assets = Vec::with_capacity(supported.len());
    for batch in supported.chunks(4) {
        std::thread::scope(|scope| -> sync::Result<()> {
            let downloads: Vec<_> = batch
                .iter()
                .map(|summary| {
                    scope.spawn(|| {
                        get(&format!("/api/machine/assets/{}", summary.id))?.json::<Asset>()
                    })
                })
                .collect();
            // Preserve server order even when requests finish out of order.
            for (summary, download) in batch.iter().zip(downloads) {
                let asset = download.join().map_err(|_| "asset download panicked")??;
                if asset.kind != summary.kind
                    || asset.name != summary.name
                    || asset.target != summary.target
                    || asset.version != summary.version
                {
                    return Err("asset changed while fetching; retry sync".into());
                }
                if !matches!(asset.kind.as_str(), "HOOK" | "PLUGIN")
                    && !matches!(asset.target.as_str(), "COMMON" | "CODEX" | "CLAUDE_CODE")
                {
                    return Err("invalid asset target".into());
                }
                assets.push(asset);
            }
            Ok(())
        })?;
    }
    let summary = sync::run(
        &handlers,
        &assets,
        &dir.join("state.json"),
        force,
        &mut TerminalReporter,
    )?;
    if summary.installed + summary.updated + summary.removed + summary.conflicts + summary.failed
        == 0
    {
        println!("Sync complete: no changes");
    } else {
        println!(
            "Sync complete: {} installed, {} updated, {} removed, {} conflicts, {} failed",
            summary.installed, summary.updated, summary.removed, summary.conflicts, summary.failed
        );
    }
    if summary.failed() {
        return Err("sync completed with conflicts or failures".into());
    }
    Ok(())
}

#[derive(Deserialize)]
struct Id {
    id: String,
}
#[derive(Deserialize)]
struct AdminToken {
    token: String,
}
#[derive(Deserialize)]
struct Version {
    files: Vec<RemoteFile>,
}
#[derive(Deserialize)]
struct RemoteFile {
    path: String,
    content: String,
}

enum ImportAction {
    New,
    Same(String),
    Version(String),
}
fn valid_id(id: &str) -> bool {
    id.len() == 36
        && id.chars().enumerate().all(|(i, c)| {
            if [8, 13, 18, 23].contains(&i) {
                c == '-'
            } else {
                c.is_ascii_hexdigit()
            }
        })
}
fn import_command(
    root: &Path,
    paths: &[PathBuf],
    target: &str,
    interactive: bool,
    password_prompt: impl FnOnce() -> io::Result<String>,
    confirm: impl FnOnce() -> bool,
) -> Result<(), Box<dyn Error>> {
    use omnia::import::{discover, inspect};
    use std::collections::{BTreeMap, BTreeSet};
    let mut failed = false;
    let mut skills = Vec::new();
    let mut names = BTreeSet::new();
    let mut seen_folders = std::collections::BTreeSet::new();
    for candidate in discover(paths) {
        if let Ok(path) = &candidate
            && let (Some(name), Ok(real)) = (path.file_name(), fs::canonicalize(path))
            && !seen_folders.insert((name.to_os_string(), real))
        {
            continue;
        }
        match candidate
            .and_then(|path| inspect(&path).map_err(|e| format!("{}: {e}", path.display())))
        {
            Ok(skill) if names.insert(skill.name.clone()) => skills.push(skill),
            Ok(skill) => {
                eprintln!("Skipped {}: duplicate skill name", safe_text(&skill.name));
                failed = true;
            }
            Err(e) => {
                eprintln!("Skipped: {}", safe_text(&e));
                failed = true;
            }
        }
    }
    if skills.is_empty() {
        return Err(if failed {
            "no valid skills"
        } else {
            "no skills found"
        }
        .into());
    }
    if !interactive {
        return Err("import requires an interactive terminal".into());
    }
    let credentials: Credentials =
        serde_json::from_slice(&fs::read(root.join(".omnia/credentials.json"))?)?;
    let client = client()?;
    let machine: Id = client
        .get(format!("{}/api/machine/me", credentials.server))
        .bearer_auth(&credentials.token)
        .send()?
        .error_for_status()?
        .json()?;
    if !valid_id(&machine.id) {
        return Err("invalid machine ID".into());
    }
    let password = password_prompt()?;
    let admin: AdminToken = client
        .post(format!("{}/api/admin/login", credentials.server))
        .json(&serde_json::json!({"password":password}))
        .send()?
        .error_for_status()?
        .json()?;
    let list: Vec<Summary> = client
        .get(format!("{}/api/admin/assets", credentials.server))
        .bearer_auth(&admin.token)
        .send()?
        .error_for_status()?
        .json()?;
    let mut planned = Vec::new();
    for skill in skills {
        let matches: Vec<_> = list
            .iter()
            .filter(|item| item.kind == "SKILL" && item.name == skill.name && item.target == target)
            .collect();
        if matches.len() > 1 {
            eprintln!("Failed {}: duplicate server assets", safe_text(&skill.name));
            failed = true;
            continue;
        }
        let action = if let Some(existing) = matches.first() {
            if !valid_id(&existing.id) {
                eprintln!("Failed {}: invalid asset ID", safe_text(&skill.name));
                failed = true;
                continue;
            }
            let result = client
                .get(format!(
                    "{}/api/admin/assets/{}/versions/{}",
                    credentials.server, existing.id, existing.version
                ))
                .bearer_auth(&admin.token)
                .send()
                .and_then(|r| r.error_for_status())
                .and_then(|r| r.json::<Version>());
            match result {
                Ok(version) => {
                    let remote: BTreeMap<_, _> = version
                        .files
                        .iter()
                        .map(|f| (&f.path, &f.content))
                        .collect();
                    let local: BTreeMap<_, _> =
                        skill.files.iter().map(|f| (&f.path, &f.content)).collect();
                    if remote.len() == version.files.len() && remote == local {
                        ImportAction::Same(existing.id.clone())
                    } else {
                        ImportAction::Version(existing.id.clone())
                    }
                }
                Err(e) => {
                    eprintln!(
                        "Failed {}: could not retrieve version: {}",
                        safe_text(&skill.name),
                        import_http_error(&e)
                    );
                    failed = true;
                    continue;
                }
            }
        } else {
            ImportAction::New
        };
        let label = match action {
            ImportAction::New => "new",
            ImportAction::Same(_) => "identical",
            ImportAction::Version(_) => "new version",
        };
        println!("{} [{}] ({})", safe_text(&skill.name), target, label);
        if let Some(preview) = import_link_preview(&skill) {
            println!("{preview}");
        }
        for file in &skill.files {
            println!("  {}", safe_text(&file.path));
        }
        if matches!(action, ImportAction::Version(_)) {
            println!("  New versions also affect other machines already allowed this asset.");
        }
        planned.push((skill, action));
    }
    if planned.is_empty() {
        return Err("no skills ready to import".into());
    }
    println!("A matching local folder may be managed by sync and deleted when access is revoked.");
    if !confirm() {
        return Err("import cancelled".into());
    }
    for (skill, action) in planned {
        let is_publication = !matches!(&action, ImportAction::Same(_));
        let mut published = false;
        let outcome: Result<(), String> = (|| {
            let id = match action {
                ImportAction::New => {
                    let response: Id = client.post(format!("{}/api/admin/assets", credentials.server)).bearer_auth(&admin.token).json(&serde_json::json!({"type":"SKILL","name":skill.name,"target":target,"description":skill.description,"files":skill.files})).send().and_then(|r| r.error_for_status()).and_then(|r| r.json()).map_err(|e| format!("upload failed: {}", import_http_error(&e)))?;
                    if !valid_id(&response.id) {
                        return Err("upload returned an invalid asset ID".into());
                    }
                    response.id
                }
                ImportAction::Version(id) => {
                    client
                        .post(format!(
                            "{}/api/admin/assets/{id}/versions",
                            credentials.server
                        ))
                        .bearer_auth(&admin.token)
                        .json(&serde_json::json!({"files":skill.files}))
                        .send()
                        .and_then(|r| r.error_for_status())
                        .map_err(|e| format!("upload failed: {}", import_http_error(&e)))?;
                    id
                }
                ImportAction::Same(id) => id,
            };
            published = is_publication;
            client
                .put(format!(
                    "{}/api/admin/assets/{id}/access/{}",
                    credentials.server, machine.id
                ))
                .bearer_auth(&admin.token)
                .send()
                .and_then(|r| r.error_for_status())
                .map_err(|e| format!("access grant failed: {}", import_http_error(&e)))?;
            Ok(())
        })();
        match outcome {
            Ok(()) => println!("Imported: {}", safe_text(&skill.name)),
            Err(e) => {
                let detail = if published {
                    " (registered or published; access not granted)"
                } else {
                    ""
                };
                eprintln!("Failed: {}: {e}{detail}", safe_text(&skill.name));
                failed = true;
            }
        }
    }
    if failed {
        Err("some skills failed".into())
    } else {
        Ok(())
    }
}

fn import_link_preview(skill: &omnia::import::Skill) -> Option<String> {
    let path = skill.resolved_path.as_ref()?;
    let mut preview = format!("  Real path: {}", safe_text(&path.display().to_string()));
    if skill.folder_is_symlink {
        preview.push_str("\n  Sync does not manage this symbolic link; it will report a conflict at this location.");
    }
    Some(preview)
}

fn import_http_error(error: &reqwest::Error) -> String {
    if let Some(status) = error.status() {
        format!("HTTP {status}")
    } else if error.is_connect() {
        "connection error".into()
    } else if error.is_timeout() {
        "request timed out".into()
    } else if error.is_decode() {
        "invalid server response".into()
    } else {
        "request error".into()
    }
}

#[cfg(test)]
mod import_tests {
    use super::*;
    use std::{
        io::{Read, Write},
        net::TcpListener,
        thread,
    };
    #[test]
    fn imports_new_identical_and_updated_skills_with_machine_only_access() {
        let tmp = tempfile::tempdir().unwrap();
        let root = tmp.path();
        let paths: Vec<_> = ["new", "same", "changed"]
            .iter()
            .map(|name| {
                let dir = root.join(name);
                fs::create_dir(&dir).unwrap();
                fs::write(dir.join("SKILL.md"), "content").unwrap();
                dir
            })
            .collect();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        fs::create_dir(root.join(".omnia")).unwrap();
        fs::write(
            root.join(".omnia/credentials.json"),
            format!(r#"{{"server":"http://{addr}","token":"omnm_test"}}"#),
        )
        .unwrap();
        let server = thread::spawn(move || {
            let id = "12345678-1234-1234-1234-123456789abc";
            let mut requests = Vec::new();
            for _ in 0..10 {
                let (mut stream, _) = listener.accept().unwrap();
                let mut bytes = Vec::new();
                let mut buf = [0; 4096];
                loop {
                    let n = stream.read(&mut buf).unwrap();
                    if n == 0 {
                        break;
                    }
                    bytes.extend_from_slice(&buf[..n]);
                    if let Some(pos) = bytes.windows(4).position(|w| w == b"\r\n\r\n") {
                        let head = String::from_utf8_lossy(&bytes[..pos]);
                        let length = head
                            .lines()
                            .find_map(|l| {
                                l.to_ascii_lowercase()
                                    .strip_prefix("content-length: ")
                                    .and_then(|v| v.parse::<usize>().ok())
                            })
                            .unwrap_or(0);
                        if bytes.len() >= pos + 4 + length {
                            break;
                        }
                    }
                }
                let request = String::from_utf8(bytes).unwrap();
                let line = request.lines().next().unwrap().to_string();
                let body = if line.starts_with("GET /api/machine/me") {
                    format!(r#"{{"id":"{id}"}}"#)
                } else if line.starts_with("POST /api/admin/login") {
                    assert!(request.contains("password"));
                    r#"{"token":"admin-secret"}"#.into()
                } else if line.starts_with("GET /api/admin/assets HTTP") {
                    format!(
                        r#"[{{"id":"{id}","type":"SKILL","name":"same","target":"COMMON","version":1}},{{"id":"{id}","type":"SKILL","name":"changed","target":"COMMON","version":2}}]"#
                    )
                } else if line.contains("/versions/1") {
                    r#"{"files":[{"path":"SKILL.md","content":"content"}]}"#.into()
                } else if line.contains("/versions/2") {
                    r#"{"files":[{"path":"SKILL.md","content":"old"}]}"#.into()
                } else if line == "POST /api/admin/assets HTTP/1.1" {
                    format!(r#"{{"id":"{id}"}}"#)
                } else {
                    "{}".into()
                };
                if line.contains("/api/admin/assets") {
                    assert!(
                        request
                            .to_ascii_lowercase()
                            .contains("authorization: bearer admin-secret")
                    );
                }
                requests.push(line);
                write!(stream, "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{}", body.len(), body).unwrap();
            }
            requests
        });
        import_command(
            root,
            &paths,
            "COMMON",
            true,
            || Ok("password".into()),
            || true,
        )
        .unwrap();
        let requests = server.join().unwrap();
        assert_eq!(requests.iter().filter(|r| r.starts_with("PUT ")).count(), 3);
        assert_eq!(
            requests
                .iter()
                .filter(|r| r.starts_with("POST ") && r.contains("/versions "))
                .count(),
            1
        );
    }
    #[cfg(unix)]
    #[test]
    fn link_preview_distinguishes_skill_and_parent_links() {
        use std::os::unix::fs::symlink;
        let tmp = tempfile::tempdir().unwrap();
        let parent = tmp.path().join("real-parent");
        let skill = parent.join("skill");
        fs::create_dir_all(&skill).unwrap();
        fs::write(skill.join("SKILL.md"), "content").unwrap();
        let parent_link = tmp.path().join("parent-link");
        symlink(&parent, &parent_link).unwrap();
        let skill_link = tmp.path().join("skill-link");
        symlink(&skill, &skill_link).unwrap();
        let parent_preview =
            import_link_preview(&omnia::import::inspect(&parent_link.join("skill")).unwrap())
                .unwrap();
        let skill_preview =
            import_link_preview(&omnia::import::inspect(&skill_link).unwrap()).unwrap();
        let real_path = fs::canonicalize(&skill).unwrap();
        assert!(parent_preview.contains(&real_path.display().to_string()));
        assert!(skill_preview.contains(&real_path.display().to_string()));
        assert!(!parent_preview.contains("Sync does not manage"));
        assert!(skill_preview.contains("Sync does not manage"));
    }
    #[test]
    fn import_http_errors_report_status_without_url_or_secrets() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let server = thread::spawn(move || {
            let (mut stream, _) = listener.accept().unwrap();
            let mut buf = [0; 2048];
            let _ = stream.read(&mut buf);
            stream
                .write_all(
                    b"HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                )
                .unwrap();
        });
        let err = reqwest::blocking::get(format!("http://{addr}/secret-token"))
            .unwrap()
            .error_for_status()
            .unwrap_err();
        let message = import_http_error(&err);
        assert!(message.contains("403"));
        assert!(!message.contains("secret-token"));
        server.join().unwrap();
    }
    #[test]
    fn noninteractive_does_not_contact_server_or_prompt() {
        let tmp = tempfile::tempdir().unwrap();
        let dir = tmp.path().join("skill");
        fs::create_dir(&dir).unwrap();
        fs::write(dir.join("SKILL.md"), "x").unwrap();
        assert!(
            import_command(
                tmp.path(),
                &[dir],
                "COMMON",
                false,
                || panic!("password prompt"),
                || panic!("confirmation")
            )
            .is_err()
        );
    }
}
