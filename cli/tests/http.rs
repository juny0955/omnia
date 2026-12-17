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
        for i in 0..4 {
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
                0 => ("200 OK", "{}"),
                1 => (
                    "200 OK",
                    r#"[{"id":"12345678-1234-1234-1234-123456789abc","type":"SKILL","name":"demo","target":"CODEX","version":1}]"#,
                ),
                2 => (
                    "200 OK",
                    r#"{"type":"SKILL","name":"demo","target":"CODEX","version":1,"files":[{"path":"SKILL.md","content":"hello"}]}"#,
                ),
                _ => ("401 Unauthorized", "{}"),
            };
            write!(stream,"HTTP/1.1 {status}\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{body}",body.len()).unwrap();
        }
    });
    let command = || {
        let mut c = Command::new(env!("CARGO_BIN_EXE_omnia"));
        c.env("HOME", &root)
            .env("USERPROFILE", &root)
            .env("CODEX_HOME", &config)
            .env("CLAUDE_CONFIG_DIR", root.join("no-claude"))
            .env("HERMES_HOME", root.join("no-hermes"));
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
    assert!(command().arg("sync").output().unwrap().status.success());
    let file = root.join(".agents/skills/demo/SKILL.md");
    assert_eq!(std::fs::read_to_string(&file).unwrap(), "hello");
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
        for _ in 0..11 {
            let (mut stream, _) = listener.accept().unwrap();
            let mut request = [0; 8192];
            let n = stream.read(&mut request).unwrap();
            let request = String::from_utf8_lossy(&request[..n]);
            let current = server_body.lock().unwrap().clone();
            let response = if request.starts_with("GET /api/machine/assets/") {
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
            .env("HERMES_HOME", root.join("no-hermes"))
            .arg("sync");
        if force {
            cmd.arg("--force");
        }
        let out = cmd.output().unwrap();
        assert!(
            out.status.success(),
            "{}",
            String::from_utf8_lossy(&out.stderr)
        );
        String::from_utf8_lossy(&out.stdout).into_owned()
    };
    let path = config.join("AGENTS.md");
    std::fs::write(&path, "personal\n").unwrap();
    run(false);
    assert!(std::fs::read_to_string(&path).unwrap().contains("first"));
    let timestamp = std::fs::metadata(&path).unwrap().modified().unwrap();
    run(false);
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
