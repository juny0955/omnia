use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{
    collections::{BTreeMap, BTreeSet},
    error::Error,
    fs,
    path::{Path, PathBuf},
};

pub type Result<T> = std::result::Result<T, Box<dyn Error>>;
#[derive(Clone, Deserialize)]
pub struct Summary {
    pub id: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub name: String,
    pub target: String,
    pub version: u32,
}
#[derive(Clone, Deserialize)]
pub struct Asset {
    #[serde(rename = "type")]
    pub kind: String,
    pub name: String,
    pub target: String,
    pub version: u32,
    pub files: Vec<AssetFile>,
}
#[derive(Clone, Deserialize)]
pub struct AssetFile {
    pub path: String,
    pub content: String,
}
#[derive(Default, Serialize, Deserialize)]
pub struct State {
    pub installs: BTreeMap<String, BTreeMap<String, String>>,
}
#[derive(Default, Deserialize)]
pub struct Settings {
    #[serde(default)]
    pub disabled: Vec<String>,
}
#[derive(Clone)]
pub struct Tool {
    pub target: &'static str,
    pub root: PathBuf,
}
pub struct Planned {
    pub dir: PathBuf,
    pub asset: Asset,
}

pub fn valid_component(s: &str) -> bool {
    if s.is_empty()
        || s == "."
        || s == ".."
        || s.ends_with(['.', ' '])
        || s.chars()
            .any(|c| c.is_control() || "<>:\"/\\|?*".contains(c))
    {
        return false;
    }
    let stem = s.split('.').next().unwrap_or("").to_ascii_uppercase();
    !matches!(
        stem.as_str(),
        "CON"
            | "PRN"
            | "AUX"
            | "NUL"
            | "COM1"
            | "COM2"
            | "COM3"
            | "COM4"
            | "COM5"
            | "COM6"
            | "COM7"
            | "COM8"
            | "COM9"
            | "LPT1"
            | "LPT2"
            | "LPT3"
            | "LPT4"
            | "LPT5"
            | "LPT6"
            | "LPT7"
            | "LPT8"
            | "LPT9"
    )
}
pub fn valid_path(s: &str) -> bool {
    !s.is_empty() && s.split('/').all(valid_component)
}
pub fn hash(s: &[u8]) -> String {
    format!("{:x}", Sha256::digest(s))
}
pub fn validate(asset: &Asset) -> Result<()> {
    if !valid_component(&asset.name) {
        return Err("invalid asset name".into());
    }
    let mut seen = BTreeSet::new();
    for file in &asset.files {
        if !valid_path(&file.path) || !seen.insert(file.path.to_lowercase()) {
            return Err("invalid or duplicate file path".into());
        }
    }
    for path in &seen {
        let mut prefix = String::new();
        let parts: Vec<_> = path.split('/').collect();
        for part in &parts[..parts.len() - 1] {
            if !prefix.is_empty() {
                prefix.push('/');
            }
            prefix.push_str(part);
            if seen.contains(&prefix) {
                return Err("file path overlaps directory".into());
            }
        }
    }
    Ok(())
}
pub fn plan(assets: &[Asset], tools: &[Tool]) -> Result<Vec<Planned>> {
    let mut selected: BTreeMap<String, (bool, Planned)> = BTreeMap::new();
    for asset in assets {
        validate(asset)?;
        for tool in tools {
            if asset.target != "COMMON" && asset.target != tool.target {
                continue;
            }
            let dir = tool.root.join(&asset.name);
            let key = dir.to_string_lossy().to_lowercase();
            let specific = asset.target != "COMMON";
            if let Some((old_specific, old)) = selected.get(&key) {
                if old.dir != dir {
                    return Err("case-insensitive installation path collision".into());
                }
                if *old_specific == specific {
                    return Err("duplicate installation target".into());
                }
                if *old_specific {
                    continue;
                }
            }
            selected.insert(
                key,
                (
                    specific,
                    Planned {
                        dir,
                        asset: asset.clone(),
                    },
                ),
            );
        }
    }
    Ok(selected.into_values().map(|(_, p)| p).collect())
}
pub fn load_state(path: &Path) -> Result<State> {
    match fs::read(path) {
        Ok(bytes) => Ok(serde_json::from_slice(&bytes)?),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(State::default()),
        Err(e) => Err(e.into()),
    }
}
pub fn save_state(path: &Path, state: &State) -> Result<()> {
    let parent = path.parent().ok_or("invalid state path")?;
    fs::create_dir_all(parent)?;
    let mut tmp = tempfile::NamedTempFile::new_in(parent)?;
    serde_json::to_writer(&mut tmp, state)?;
    tmp.as_file().sync_all()?;
    tmp.persist(path)?;
    Ok(())
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejects_unsafe_paths() {
        for p in ["../x", "a/../b", "C:/x", "CON.txt", "x\\y", "a//b", "foo."] {
            assert!(!valid_path(p), "{p}");
        }
        assert!(valid_path("dir/SKILL.md"));
    }
    #[test]
    fn priority() {
        let asset = |target: &str| Asset {
            kind: "SKILL".into(),
            name: "a".into(),
            target: target.into(),
            version: 1,
            files: vec![],
        };
        let tools = vec![Tool {
            target: "CODEX",
            root: "/tmp/skills".into(),
        }];
        let plan = plan(&[asset("COMMON"), asset("CODEX")], &tools).unwrap();
        assert_eq!(plan[0].asset.target, "CODEX");
    }
    #[test]
    fn state_roundtrip() {
        let t = tempfile::tempdir().unwrap();
        let p = t.path().join("state.json");
        let mut s = State::default();
        s.installs.insert("a".into(), BTreeMap::new());
        save_state(&p, &s).unwrap();
        assert!(load_state(&p).unwrap().installs.contains_key("a"));
    }
}
