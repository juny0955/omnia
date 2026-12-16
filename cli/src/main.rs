use omnia::sync::{self, Asset, Reporter, Settings, Summary, Tool};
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
    client()?
        .get(format!("{server}/api/machine/me"))
        .bearer_auth(&token)
        .send()?
        .error_for_status()?;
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
fn run() -> Result<(), Box<dyn Error>> {
    let mut args = env::args().skip(1);
    match args.next().as_deref() {
        Some("login") => {
            let server = args.next().ok_or("usage: omnia login <server-url>")?;
            if args.next().is_some() {
                return Err("usage: omnia login <server-url>".into());
            }
            login(&home()?, server)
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
        _ => Err("usage: omnia login <server-url> | sync [--force]".into()),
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
    for (target, env_name, default, skills) in [
        ("CODEX", "CODEX_HOME", ".codex", ".agents/skills"),
        ("CLAUDE_CODE", "CLAUDE_CONFIG_DIR", ".claude", ""),
        ("HERMES", "HERMES_HOME", ".hermes", ""),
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
        }
    }
    let client = client()?;
    let get = |path: &str| -> Result<reqwest::blocking::Response, Box<dyn Error>> {
        Ok(client
            .get(format!("{}{}", credentials.server, path))
            .bearer_auth(&credentials.token)
            .send()?
            .error_for_status()?)
    };
    let list: Vec<Summary> = get("/api/machine/assets")?.json()?;
    let mut assets = Vec::new();
    for summary in list {
        if summary.kind != "SKILL" {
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
        let asset: Asset = get(&format!("/api/machine/assets/{}", summary.id))?.json()?;
        if asset.kind != summary.kind
            || asset.name != summary.name
            || asset.target != summary.target
            || asset.version != summary.version
        {
            return Err("asset changed while fetching; retry sync".into());
        }
        if !matches!(
            asset.target.as_str(),
            "COMMON" | "CODEX" | "CLAUDE_CODE" | "HERMES"
        ) {
            return Err("invalid asset target".into());
        }
        assets.push(asset);
    }
    let planned = sync::plan(&assets, &tools)?;
    let state_path = dir.join("state.json");
    let mut state = sync::load_state(&state_path)?;
    sync::apply(
        planned,
        &tools,
        &state_path,
        &mut state,
        force,
        &mut TerminalReporter,
    )?;
    Ok(())
}
