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
