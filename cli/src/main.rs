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
    env::var_os(if cfg!(windows) { "USERPROFILE" } else { "HOME" })
        .map(PathBuf::from)
        .ok_or_else(|| "home directory unavailable".into())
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
        _ => Err("usage: omnia login <server-url>".into()),
    }
}
fn main() {
    if let Err(e) = run() {
        eprintln!("Error: {e}");
        std::process::exit(1);
    }
}
