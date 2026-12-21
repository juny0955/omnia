use std::{
    io::{Read, Write},
    net::TcpListener,
    process::{Command, Stdio},
    thread,
};

#[test]
fn login_sync_and_unauthorized_preserves_files() {
    let tmp = tempfile::tempdir().unwrap();
    let root = std::fs::canonicalize(tmp.path()).unwrap();
    let config = root.join("codex");
    std::fs::create_dir(&config).unwrap();
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let addr = listener.local_addr().unwrap();
    let server = thread::spawn(move || {
        let mut pending = None;
        for i in 0..6 {
            let (mut stream, _) = listener.accept().unwrap();
            let mut request = [0; 8192];
            let n = stream.read(&mut request).unwrap();
            let request = String::from_utf8_lossy(&request[..n]);
            assert!(
                request
                    .to_ascii_lowercase()
                    .contains("authorization: bearer omnm_test")
            );
            let (status, body) = match i {
                0 | 1 => ("200 OK", "{}"),
                2 => (
                    "200 OK",
                    r#"[{"id":"12345678-1234-1234-1234-123456789abc","type":"SKILL","name":"demo","target":"CODEX","version":1},
                        {"id":"12345678-1234-1234-1234-123456789abd","type":"SKILL","name":"other","target":"CODEX","version":1}]"#,
                ),
                3 | 4 if request.contains("123456789abc ") => (
                    "200 OK",
                    r#"{"type":"SKILL","name":"demo","target":"CODEX","version":1,"files":[{"path":"SKILL.md","content":"hello"}]}"#,
                ),
                3 | 4 => (
                    "200 OK",
                    r#"{"type":"SKILL","name":"other","target":"CODEX","version":1,"files":[{"path":"SKILL.md","content":"world"}]}"#,
                ),
                _ => ("401 Unauthorized", "{}"),
            };
            let response = format!(
                "HTTP/1.1 {status}\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            // Neither download can finish until both requests arrive.
            if i == 3 {
                pending = Some((stream, response));
                continue;
            }
            stream.write_all(response.as_bytes()).unwrap();
            if let Some((mut first, reply)) = pending.take() {
                first.write_all(reply.as_bytes()).unwrap();
            }
        }
    });
    let command = || {
        let mut c = Command::new(env!("CARGO_BIN_EXE_omnia"));
        c.env("HOME", &root)
            .env("USERPROFILE", &root)
            .env("CODEX_HOME", &config)
            .env("CLAUDE_CONFIG_DIR", root.join("no-claude"));
        c
    };
    let mut login = command()
        .args(["login", &format!("http://{addr}")])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .unwrap();
    login
        .stdin
        .take()
        .unwrap()
        .write_all(b"omnm_test\n")
        .unwrap();
    let out = login.wait_with_output().unwrap();
    assert!(out.status.success());
    assert!(!String::from_utf8_lossy(&out.stdout).contains("omnm_test"));
    let file = root.join(".agents/skills/demo/SKILL.md");
    assert_eq!(std::fs::read_to_string(&file).unwrap(), "hello");
    assert_eq!(
        std::fs::read_to_string(root.join(".agents/skills/other/SKILL.md")).unwrap(),
        "world"
    );
    assert!(!command().arg("sync").output().unwrap().status.success());
    assert!(file.exists());
    server.join().unwrap();
}

#[test]
fn instruction_sync_lifecycle() {
    use std::sync::{Arc, Mutex};
    let tmp = tempfile::tempdir().unwrap();
    let root = std::fs::canonicalize(tmp.path()).unwrap();
    let config = root.join("codex");
    std::fs::create_dir(&config).unwrap();
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let addr = listener.local_addr().unwrap();
    let body = Arc::new(Mutex::new(Some("first".to_string())));
    let server_body = body.clone();
    let server = thread::spawn(move || {
        for _ in 0..17 {
            let (mut stream, _) = listener.accept().unwrap();
            let mut request = [0; 8192];
            let n = stream.read(&mut request).unwrap();
            let request = String::from_utf8_lossy(&request[..n]);
            let current = server_body.lock().unwrap().clone();
            let response = if request.starts_with("GET /api/machine/me") {
                "{}".to_owned()
            } else if request.starts_with("GET /api/machine/assets/") {
                serde_json::json!({"type":"INSTRUCTION", "name":"demo", "target":"CODEX", "version":1, "files":[{"path":"INSTRUCTION.md", "content":current.unwrap()}]}).to_string()
            } else if current.is_some() {
                r#"[{"id":"12345678-1234-1234-1234-123456789abc","type":"INSTRUCTION","name":"demo","target":"CODEX","version":1}]"#.to_owned()
            } else {
                "[]".to_owned()
            };
            write!(stream, "HTTP/1.1 200 OK\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{response}", response.len()).unwrap();
        }
    });
    std::fs::create_dir(root.join(".omnia")).unwrap();
    std::fs::write(
        root.join(".omnia/credentials.json"),
        format!(r#"{{"server":"http://{addr}","token":"omnm_test"}}"#),
    )
    .unwrap();
    let run = |force: bool| {
        let mut cmd = Command::new(env!("CARGO_BIN_EXE_omnia"));
        cmd.env("HOME", &root)
            .env("USERPROFILE", &root)
            .env("CODEX_HOME", &config)
            .env("CLAUDE_CONFIG_DIR", root.join("no-claude"))
            .arg("sync");
        if force {
            cmd.arg("--force");
        }
        let out = cmd.output().unwrap();
        let stdout = String::from_utf8_lossy(&out.stdout).into_owned();
        assert_eq!(out.status.success(), !stdout.contains("Conflict:"));
        if stdout.contains("Conflict:") {
            assert_eq!(out.status.code(), Some(1));
        }
        assert!(stdout.contains("Sync complete:"));
        stdout
    };
    let path = config.join("AGENTS.md");
    std::fs::write(&path, "personal\n").unwrap();
    run(false);
    assert!(std::fs::read_to_string(&path).unwrap().contains("first"));
    let timestamp = std::fs::metadata(&path).unwrap().modified().unwrap();
    assert!(run(false).contains("Sync complete: no changes"));
    assert_eq!(
        timestamp,
        std::fs::metadata(&path).unwrap().modified().unwrap()
    );
    *body.lock().unwrap() = Some("second".into());
    run(false);
    assert!(std::fs::read_to_string(&path).unwrap().contains("second"));
    std::fs::write(
        &path,
        std::fs::read_to_string(&path)
            .unwrap()
            .replace("second", "local"),
    )
    .unwrap();
    assert!(run(false).contains("Conflict"));
    assert!(std::fs::read_to_string(&path).unwrap().contains("local"));
    run(true);
    assert!(std::fs::read_to_string(&path).unwrap().contains("second"));
    *body.lock().unwrap() = None;
    run(false);
    assert!(!std::fs::read_to_string(&path).unwrap().contains("omnia:"));
    server.join().unwrap();
}

#[test]
fn login_options_and_retry() {
    for mode in ["normal", "before", "after", "retry", "auth"] {
        let tmp = tempfile::tempdir().unwrap();
        let root = std::fs::canonicalize(tmp.path()).unwrap();
        std::fs::create_dir(root.join(".codex")).unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        listener.set_nonblocking(true).unwrap();
        let addr = listener.local_addr().unwrap();
        let (tx, rx) = std::sync::mpsc::channel();
        let server = thread::spawn(move || {
            let mut paths = Vec::new();
            loop {
                match listener.accept() {
                    Ok((mut stream, _)) => {
                        stream.set_nonblocking(false).unwrap();
                        let mut buf = [0; 8192];
                        let n = stream.read(&mut buf).unwrap();
                        let request = String::from_utf8_lossy(&buf[..n]);
                        let path = request.split_whitespace().nth(1).unwrap().to_owned();
                        let status = if (mode == "auth" && path.ends_with("/me"))
                            || (mode == "retry"
                                && path == "/api/machine/assets"
                                && !paths.iter().any(|p| p == &path))
                        {
                            "401 Unauthorized"
                        } else {
                            "200 OK"
                        };
                        let body = if path.ends_with("/me") {
                            "{}"
                        } else if path == "/api/machine/assets" {
                            r#"[{"id":"12345678-1234-1234-1234-123456789abc","type":"SKILL","name":"demo","target":"CODEX","version":1},{"id":"22345678-1234-1234-1234-123456789abc","type":"INSTRUCTION","name":"guide","target":"CODEX","version":1}]"#
                        } else if path.contains("22345678") {
                            r#"{"type":"INSTRUCTION","name":"guide","target":"CODEX","version":1,"files":[{"path":"INSTRUCTION.md","content":"guidance"}]}"#
                        } else {
                            r#"{"type":"SKILL","name":"demo","target":"CODEX","version":1,"files":[{"path":"SKILL.md","content":"hello"}]}"#
                        };
                        paths.push(path);
                        write!(stream, "HTTP/1.1 {status}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len()).unwrap();
                    }
                    Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                        if rx.try_recv().is_ok() {
                            break;
                        }
                        thread::sleep(std::time::Duration::from_millis(5));
                    }
                    Err(e) => panic!("{e}"),
                }
            }
            paths
        });
        let command = || {
            let mut c = Command::new(env!("CARGO_BIN_EXE_omnia"));
            c.env("HOME", &root)
                .env("USERPROFILE", &root)
                .env_remove("CODEX_HOME")
                .env_remove("CLAUDE_CONFIG_DIR");
            c
        };
        let url = format!("http://{addr}");
        let mut cmd = command();
        cmd.arg("login");
        if mode == "before" {
            cmd.arg("--no-sync");
        }
        cmd.arg(&url);
        if mode == "after" {
            cmd.arg("--no-sync");
        }
        let mut child = cmd
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        child
            .stdin
            .take()
            .unwrap()
            .write_all(b"omnm_test\n")
            .unwrap();
        let out = child.wait_with_output().unwrap();
        assert!(!String::from_utf8_lossy(&out.stdout).contains("omnm_test"));
        assert!(!String::from_utf8_lossy(&out.stderr).contains("omnm_test"));
        assert_eq!(out.status.success(), !matches!(mode, "retry" | "auth"));
        assert_eq!(
            root.join(".omnia/credentials.json").exists(),
            mode != "auth"
        );
        if mode == "retry" {
            let err = String::from_utf8_lossy(&out.stderr);
            assert!(
                err.contains("sync failed") && err.contains("omnia sync") && err.contains("401")
            );
            assert_eq!(out.status.code(), Some(1));
            assert!(command().arg("sync").output().unwrap().status.success());
        }
        let installed = matches!(mode, "normal" | "retry");
        assert_eq!(
            root.join(".agents/skills/demo/SKILL.md").exists(),
            installed
        );
        assert_eq!(root.join(".codex/AGENTS.md").exists(), installed);
        tx.send(()).unwrap();
        let paths = server.join().unwrap();
        if matches!(mode, "before" | "after" | "auth") {
            assert_eq!(paths, ["/api/machine/me"]);
        }
        for args in [
            vec!["login"],
            vec!["login", "--bad", &url],
            vec!["login", "--no-sync", &url, "--no-sync"],
            vec!["login", &url, "extra"],
        ] {
            let out = command().args(args).output().unwrap();
            assert!(!out.status.success());
            assert!(String::from_utf8_lossy(&out.stderr).contains("usage:"));
        }
    }
}

#[test]
fn help_and_invalid_command_exit_status() {
    for args in [&[][..], &["-h"][..], &["--help"][..], &["help"][..]] {
        let out = Command::new(env!("CARGO_BIN_EXE_omnia"))
            .args(args)
            .output()
            .unwrap();
        assert!(out.status.success());
        let stdout = String::from_utf8(out.stdout).unwrap();
        for command in [
            "login",
            "sync",
            "import",
            "update [--version <tag>]",
            "--version",
        ] {
            assert!(stdout.contains(command));
        }
        assert!(out.stderr.is_empty());
    }
    assert!(
        !Command::new(env!("CARGO_BIN_EXE_omnia"))
            .arg("invalid")
            .output()
            .unwrap()
            .status
            .success()
    );
}

#[test]
fn version_headers_on_login_and_sync() {
    let current = option_env!("OMNIA_VERSION").unwrap_or("development");
    for (command, server_version, minimum, expected) in [
        ("login", Some("v1.0.0"), Some("v0.9.1"), "blocked"),
        ("sync", Some("v1.0.0"), Some("v0.9.1"), "blocked"),
        ("login", Some("v1.0.0"), Some("v0.9.0"), "warning"),
        ("sync", Some("v1.0.0"), Some("v0.9.0"), "warning"),
        ("login", None, None, "skip"),
        ("login", Some("dev"), Some("v9.0.0"), "skip"),
        ("login", Some("bad"), Some("v9.0.0"), "skip"),
    ] {
        if current != "v0.9.0" && current != "development" {
            continue;
        }
        let tmp = tempfile::tempdir().unwrap();
        let root = std::fs::canonicalize(tmp.path()).unwrap();
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = listener.local_addr().unwrap();
        let should_block = expected == "blocked" && current != "development";
        let requests = if command == "sync" && !should_block {
            2
        } else {
            1
        };
        let server = thread::spawn(move || {
            for index in 0..requests {
                let (mut stream, _) = listener.accept().unwrap();
                let mut request = [0; 8192];
                let n = stream.read(&mut request).unwrap();
                let request = String::from_utf8_lossy(&request[..n]).to_ascii_lowercase();
                assert!(request.contains(&format!("user-agent: omnia-cli/{current}")));
                let body = if index == 0 { "{}" } else { "[]" };
                let headers = match (server_version, minimum) {
                    (Some(server), Some(minimum)) => format!(
                        "X-Omnia-Server-Version: {server}\r\nX-Omnia-Min-Cli-Version: {minimum}\r\n"
                    ),
                    _ => String::new(),
                };
                write!(stream, "HTTP/1.1 200 OK\r\n{headers}Content-Length: {}\r\nConnection: close\r\n\r\n{body}", body.len()).unwrap();
            }
        });
        std::fs::create_dir(root.join(".omnia")).unwrap();
        std::fs::write(
            root.join(".omnia/credentials.json"),
            format!(r#"{{"server":"http://{addr}","token":"omnm_test"}}"#),
        )
        .unwrap();
        let mut cmd = Command::new(env!("CARGO_BIN_EXE_omnia"));
        cmd.env("HOME", &root)
            .env("USERPROFILE", &root)
            .env("CODEX_HOME", root.join("none"))
            .env("CLAUDE_CONFIG_DIR", root.join("none"));
        if command == "login" {
            cmd.args(["login", "--no-sync", &format!("http://{addr}")])
                .stdin(Stdio::piped());
        } else {
            cmd.arg("sync");
        }
        let mut child = cmd
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .spawn()
            .unwrap();
        if command == "login" {
            child
                .stdin
                .take()
                .unwrap()
                .write_all(b"omnm_test\n")
                .unwrap();
        }
        let out = child.wait_with_output().unwrap();
        let err = String::from_utf8_lossy(&out.stderr);
        assert_eq!(
            out.status.code(),
            Some(if should_block { 1 } else { 0 }),
            "{err}"
        );
        assert_eq!(err.contains("too old for the server"), should_block);
        assert_eq!(
            err.contains("A newer CLI (v1.0.0) is available. Run `omnia update`."),
            expected == "warning" && current != "development"
        );
        server.join().unwrap();
    }
}
