use flate2::read::GzDecoder;
use serde::Deserialize;
use sha2::{Digest, Sha256};
use std::{
    error::Error,
    fs,
    io::{self, Cursor, Read, Write},
    path::Path,
    time::Duration,
};

const RELEASES: &str = "https://api.github.com/repos/juny0955/omnia/releases";
const INSTALL: &str =
    "See https://github.com/juny0955/omnia/tree/main/cli#설치와-업데이트 for installation scripts";
type Result<T> = std::result::Result<T, Box<dyn Error>>;

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    assets: Vec<Asset>,
}
#[derive(Deserialize)]
struct Asset {
    name: String,
    browser_download_url: String,
}

trait Download {
    fn get(&self, url: &str) -> Result<Vec<u8>>;
}
impl Download for reqwest::blocking::Client {
    fn get(&self, url: &str) -> Result<Vec<u8>> {
        Ok(self.get(url).send()?.error_for_status()?.bytes()?.to_vec())
    }
}

fn asset_name(os: &str, arch: &str) -> Result<&'static str> {
    match (os, arch) {
        ("linux", "x86_64") => Ok("omnia-linux-x86_64.tar.gz"),
        ("linux", "aarch64") => Ok("omnia-linux-aarch64.tar.gz"),
        ("macos", "aarch64") => Ok("omnia-macos-aarch64.tar.gz"),
        ("windows", "x86_64") => Ok("omnia-windows-x86_64.zip"),
        _ => Err("unsupported platform".into()),
    }
}

pub fn run(version: Option<&str>) -> Result<()> {
    let current = option_env!("OMNIA_VERSION").unwrap_or("development");
    if current == "development" {
        return Err(format!("Cannot update a development build. {INSTALL}").into());
    }
    let client = reqwest::blocking::Client::builder()
        .user_agent(format!("omnia-cli/{current}"))
        .timeout(Duration::from_secs(120))
        .build()?;
    let exe = std::env::current_exe()?;
    println!(
        "{}",
        update(
            &client,
            RELEASES,
            current,
            version,
            &exe,
            std::env::consts::OS,
            std::env::consts::ARCH
        )?
    );
    Ok(())
}

fn update(
    client: &impl Download,
    base: &str,
    current: &str,
    version: Option<&str>,
    exe: &Path,
    os: &str,
    arch: &str,
) -> Result<String> {
    if current == "development" {
        return Err(format!("Cannot update a development build. {INSTALL}").into());
    }
    let url = if let Some(tag) = version {
        let mut url = reqwest::Url::parse(&format!("{base}/tags/"))?;
        url.path_segments_mut()
            .map_err(|_| "invalid release URL")?
            .pop_if_empty()
            .push(tag);
        url.to_string()
    } else {
        format!("{base}/latest")
    };
    let release: Release = serde_json::from_slice(&client.get(&url)?)?;
    if release.tag_name == current {
        return Ok(format!("Already up to date ({current})"));
    }
    let name = asset_name(os, arch)?;
    let get_asset = |name: &str| -> Result<Vec<u8>> {
        let asset = release
            .assets
            .iter()
            .find(|a| a.name == name)
            .ok_or_else(|| format!("release asset {name} not found"))?;
        client.get(&asset.browser_download_url)
    };
    let sums = get_asset("SHA256SUMS")?;
    let archive = get_asset(name)?;
    let sums = std::str::from_utf8(&sums)?;
    let expected = sums
        .lines()
        .find_map(|line| {
            let (hash, filename) = line.split_once(char::is_whitespace)?;
            (filename.trim().trim_start_matches('*') == name).then_some(hash)
        })
        .ok_or("asset checksum not found")?;
    let actual = format!("{:x}", Sha256::digest(&archive));
    if !actual.eq_ignore_ascii_case(expected) {
        return Err("SHA256 checksum mismatch".into());
    }
    let binary = extract(&archive, os == "windows")?;
    replace(exe, &binary).map_err(|e| format!("Could not replace executable: {e}. {INSTALL}"))?;
    Ok(format!("Updated {current} -> {}", release.tag_name))
}

fn extract(archive: &[u8], windows: bool) -> Result<Vec<u8>> {
    let mut binary = Vec::new();
    if windows {
        let mut zip = zip::ZipArchive::new(Cursor::new(archive))?;
        zip.by_name("omnia.exe")?.read_to_end(&mut binary)?;
    } else {
        let mut tar = tar::Archive::new(GzDecoder::new(archive));
        let mut found = false;
        for entry in tar.entries()? {
            let mut entry = entry?;
            if entry.path()?.as_ref() == Path::new("omnia") && entry.header().entry_type().is_file()
            {
                entry.read_to_end(&mut binary)?;
                found = true;
                break;
            }
        }
        if !found {
            return Err("executable not found in archive".into());
        }
    }
    Ok(binary)
}

fn replace(exe: &Path, binary: &[u8]) -> io::Result<()> {
    let dir = exe
        .parent()
        .ok_or_else(|| io::Error::other("executable directory unavailable"))?;
    let mut temp = tempfile::NamedTempFile::new_in(dir)?;
    temp.write_all(binary)?;
    #[cfg(unix)]
    temp.as_file()
        .set_permissions(fs::metadata(exe)?.permissions())?;
    #[cfg(windows)]
    {
        let old = exe.with_extension("exe.old");
        if old.exists() {
            fs::remove_file(&old)?;
        }
        fs::rename(exe, &old)?;
        if let Err(error) = temp.persist(exe) {
            let _ = fs::rename(&old, exe);
            return Err(error.error);
        }
    }
    #[cfg(not(windows))]
    temp.persist(exe).map_err(|e| e.error)?;
    Ok(())
}

pub fn cleanup_old() {
    #[cfg(windows)]
    if let Ok(exe) = std::env::current_exe() {
        let _ = fs::remove_file(exe.with_extension("exe.old"));
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{cell::RefCell, collections::HashMap};
    struct Fake {
        responses: HashMap<String, Vec<u8>>,
        requests: RefCell<Vec<String>>,
    }
    impl Download for Fake {
        fn get(&self, url: &str) -> Result<Vec<u8>> {
            self.requests.borrow_mut().push(url.to_owned());
            self.responses
                .get(url)
                .cloned()
                .ok_or_else(|| format!("unexpected URL: {url}").into())
        }
    }
    fn fake(tag: &str, archive: Vec<u8>, checksum: &str) -> Fake {
        let name = asset_name(std::env::consts::OS, std::env::consts::ARCH).unwrap();
        let release = format!(
            r#"{{"tag_name":"{tag}","assets":[{{"name":"{name}","browser_download_url":"archive"}},{{"name":"SHA256SUMS","browser_download_url":"sums"}}]}}"#
        );
        Fake {
            responses: [
                ("base/latest".into(), release.as_bytes().to_vec()),
                (
                    format!("http://example.com/tags/{tag}"),
                    release.into_bytes(),
                ),
                ("archive".into(), archive),
                ("sums".into(), format!("{checksum}  {name}\n").into_bytes()),
            ]
            .into(),
            requests: RefCell::new(Vec::new()),
        }
    }
    fn archive() -> Vec<u8> {
        if cfg!(windows) {
            let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
            zip.start_file("omnia.exe", zip::write::SimpleFileOptions::default())
                .unwrap();
            zip.write_all(b"new binary").unwrap();
            zip.finish().unwrap().into_inner()
        } else {
            let encoder = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::default());
            let mut tar = tar::Builder::new(encoder);
            let mut header = tar::Header::new_gnu();
            header.set_size(10);
            header.set_mode(0o755);
            header.set_cksum();
            tar.append_data(&mut header, "omnia", &b"new binary"[..])
                .unwrap();
            tar.into_inner().unwrap().finish().unwrap()
        }
    }
    fn invoke(fake: &Fake, current: &str, version: Option<&str>, path: &Path) -> Result<String> {
        update(
            fake,
            if version.is_some() {
                "http://example.com"
            } else {
                "base"
            },
            current,
            version,
            path,
            std::env::consts::OS,
            std::env::consts::ARCH,
        )
    }
    #[test]
    fn latest_and_tag_replace_executable() {
        for tag in [None, Some("v2.0.0")] {
            let archive = archive();
            let checksum = format!("{:x}", Sha256::digest(&archive));
            let fake = fake("v2.0.0", archive, &checksum);
            let dir = tempfile::tempdir().unwrap();
            let path = dir
                .path()
                .join(if cfg!(windows) { "omnia.exe" } else { "omnia" });
            fs::write(&path, b"old binary").unwrap();
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                fs::set_permissions(&path, fs::Permissions::from_mode(0o751)).unwrap();
            }
            assert_eq!(
                invoke(&fake, "v1.0.0", tag, &path).unwrap(),
                "Updated v1.0.0 -> v2.0.0"
            );
            assert_eq!(fs::read(&path).unwrap(), b"new binary");
            #[cfg(windows)]
            assert_eq!(
                fs::read(path.with_extension("exe.old")).unwrap(),
                b"old binary"
            );
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                assert_eq!(
                    fs::metadata(&path).unwrap().permissions().mode() & 0o777,
                    0o751
                );
            }
        }
    }
    #[test]
    fn same_version_does_not_download_assets() {
        let fake = fake("v1.0.0", vec![], "");
        assert_eq!(
            invoke(&fake, "v1.0.0", None, Path::new("unused")).unwrap(),
            "Already up to date (v1.0.0)"
        );
        assert_eq!(&*fake.requests.borrow(), &["base/latest"]);
    }
    #[test]
    fn checksum_mismatch_preserves_executable() {
        let fake = fake("v2.0.0", archive(), "wrong");
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("omnia");
        fs::write(&path, b"old").unwrap();
        assert!(
            invoke(&fake, "v1.0.0", None, &path)
                .unwrap_err()
                .to_string()
                .contains("checksum mismatch")
        );
        assert_eq!(fs::read(path).unwrap(), b"old");
    }
    #[test]
    fn development_is_rejected_without_network() {
        let fake = fake("v1.0.0", vec![], "");
        assert!(
            invoke(&fake, "development", None, Path::new("unused"))
                .unwrap_err()
                .to_string()
                .contains("installation scripts")
        );
        assert!(fake.requests.borrow().is_empty());
    }
    #[test]
    fn platform_assets() {
        assert_eq!(
            asset_name("linux", "x86_64").unwrap(),
            "omnia-linux-x86_64.tar.gz"
        );
        assert_eq!(
            asset_name("linux", "aarch64").unwrap(),
            "omnia-linux-aarch64.tar.gz"
        );
        assert_eq!(
            asset_name("macos", "aarch64").unwrap(),
            "omnia-macos-aarch64.tar.gz"
        );
        assert_eq!(
            asset_name("windows", "x86_64").unwrap(),
            "omnia-windows-x86_64.zip"
        );
        assert!(asset_name("macos", "x86_64").is_err());
    }
}
