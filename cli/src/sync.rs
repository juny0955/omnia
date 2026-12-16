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
pub trait Reporter {
    fn message(&mut self, message: &str);
    fn approve(&mut self, name: &str, changes: &[(String, String)]) -> bool;
}
fn safe_existing(path: &Path) -> Result<()> {
    let mut cur = PathBuf::new();
    for part in path.components() {
        cur.push(part);
        match fs::symlink_metadata(&cur) {
            Ok(meta) if meta.file_type().is_symlink() => {
                return Err("symbolic link in installation path".into());
            }
            Ok(_) => (),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => (),
            Err(e) => return Err(e.into()),
        }
    }
    Ok(())
}
fn scan(dir: &Path) -> Result<BTreeMap<String, String>> {
    fn walk(base: &Path, dir: &Path, out: &mut BTreeMap<String, String>) -> Result<()> {
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let p = entry.path();
            let meta = fs::symlink_metadata(&p)?;
            if meta.file_type().is_symlink() {
                return Err("symbolic link inside installation".into());
            }
            if meta.is_dir() {
                walk(base, &p, out)?;
            } else if meta.is_file() {
                let rel = p
                    .strip_prefix(base)?
                    .to_str()
                    .ok_or("non UTF-8 path")?
                    .replace('\\', "/");
                if !valid_path(&rel) || out.insert(rel, hash(&fs::read(&p)?)).is_some() {
                    return Err("invalid installed path".into());
                }
            } else {
                return Err("unsupported file type".into());
            }
        }
        Ok(())
    }
    let mut out = BTreeMap::new();
    if dir.exists() {
        walk(dir, dir, &mut out)?;
    }
    Ok(out)
}
fn risky(file: &AssetFile) -> bool {
    let lower = file.path.to_lowercase();
    !(lower.ends_with(".md") || lower.ends_with(".markdown") || lower.ends_with(".txt"))
        || file.content.starts_with("#!")
}
pub fn apply(
    plan: Vec<Planned>,
    roots: &[Tool],
    state_path: &Path,
    state: &mut State,
    force: bool,
    reporter: &mut impl Reporter,
) -> Result<()> {
    let desired: BTreeSet<String> = plan
        .iter()
        .map(|p| p.dir.to_string_lossy().into_owned())
        .collect();
    for item in plan {
        let key = item
            .dir
            .to_str()
            .ok_or("non UTF-8 installation path")?
            .to_owned();
        if let Err(e) = safe_existing(&item.dir) {
            reporter.message(&format!("Conflict: {key}: {e}"));
            continue;
        }
        let old = state.installs.get(&key).cloned();
        if item.dir.exists() && old.is_none() {
            reporter.message(&format!("Conflict: {key} is not managed"));
            continue;
        }
        let actual = match scan(&item.dir) {
            Ok(v) => v,
            Err(e) => {
                reporter.message(&format!("Conflict: {key}: {e}"));
                continue;
            }
        };
        if !force && old.as_ref().is_some_and(|o| *o != actual) {
            reporter.message(&format!("Conflict: local changes in {key}"));
            continue;
        }
        let mut changes = Vec::new();
        let incoming: BTreeSet<_> = item.asset.files.iter().map(|f| f.path.as_str()).collect();
        for file in &item.asset.files {
            let new_hash = hash(file.content.as_bytes());
            if actual.get(&file.path) != Some(&new_hash) {
                let before = fs::read(item.dir.join(&file.path))
                    .ok()
                    .map(|v| String::from_utf8_lossy(&v).into_owned());
                let was_risky = before.as_ref().is_some_and(|content| {
                    risky(&AssetFile {
                        path: file.path.clone(),
                        content: content.clone(),
                    })
                });
                if risky(file) || was_risky {
                    changes.push((
                        file.path.clone(),
                        format!(
                            "Before:\n{}\nAfter:\n{}",
                            before.as_deref().unwrap_or("(absent)"),
                            file.content
                        ),
                    ));
                }
            }
        }
        for path in actual
            .keys()
            .filter(|path| !incoming.contains(path.as_str()))
        {
            let bytes = fs::read(item.dir.join(path))?;
            let content = String::from_utf8_lossy(&bytes).into_owned();
            if risky(&AssetFile {
                path: path.clone(),
                content: content.clone(),
            }) {
                changes.push((
                    path.clone(),
                    format!("Before:\n{content}\nAfter: (removed)"),
                ));
            }
        }
        if !changes.is_empty() && !reporter.approve(&item.asset.name, &changes) {
            reporter.message(&format!("Pending approval: {key}"));
            continue;
        }
        if item.dir.exists() {
            fs::remove_dir_all(&item.dir)?;
        }
        fs::create_dir_all(&item.dir)?;
        let mut installed = BTreeMap::new();
        for file in &item.asset.files {
            let path = item.dir.join(&file.path);
            if let Some(parent) = path.parent() {
                fs::create_dir_all(parent)?;
            }
            fs::write(path, file.content.as_bytes())?;
            installed.insert(file.path.clone(), hash(file.content.as_bytes()));
        }
        state.installs.insert(key.clone(), installed);
        save_state(state_path, state)?;
        reporter.message(&format!("Installed: {key}"));
    }
    let previous: Vec<_> = state.installs.keys().cloned().collect();
    for key in previous {
        if desired.contains(&key) {
            continue;
        }
        let dir = PathBuf::from(&key);
        if !roots.iter().any(|tool| {
            dir.parent() == Some(tool.root.as_path())
                && dir
                    .file_name()
                    .and_then(|n| n.to_str())
                    .is_some_and(valid_component)
        }) {
            continue;
        }
        if safe_existing(&dir).is_err() {
            reporter.message(&format!("Conflict: {key}"));
            continue;
        }
        let old = state.installs.get(&key).cloned().unwrap_or_default();
        let actual = match scan(&dir) {
            Ok(v) => v,
            Err(_) => {
                reporter.message(&format!("Conflict: {key}"));
                continue;
            }
        };
        let mut remaining = old.clone();
        for (path, expected) in old {
            if actual.get(&path) == Some(&expected) {
                fs::remove_file(dir.join(&path))?;
                remaining.remove(&path);
            } else if !actual.contains_key(&path) {
                remaining.remove(&path);
            }
        }
        if remaining.is_empty() {
            state.installs.remove(&key);
        } else {
            state.installs.insert(key.clone(), remaining);
            reporter.message(&format!("Conflict: local changes in {key}"));
        }
        fn clean_empty(p: &Path) {
            if let Ok(entries) = fs::read_dir(p) {
                for entry in entries.flatten() {
                    if entry.file_type().is_ok_and(|t| t.is_dir()) {
                        clean_empty(&entry.path());
                    }
                }
                let _ = fs::remove_dir(p);
            }
        }
        clean_empty(&dir);
        save_state(state_path, state)?;
    }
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
    struct Deny;
    impl Reporter for Deny {
        fn message(&mut self, _: &str) {}
        fn approve(&mut self, _: &str, _: &[(String, String)]) -> bool {
            false
        }
    }
    fn asset(content: &str, path: &str) -> Asset {
        Asset {
            kind: "SKILL".into(),
            name: "skill".into(),
            target: "COMMON".into(),
            version: 1,
            files: vec![AssetFile {
                path: path.into(),
                content: content.into(),
            }],
        }
    }
    #[test]
    fn protects_local_changes_and_removes_only_unchanged_files() {
        let tmp = tempfile::tempdir().unwrap();
        let tool = Tool {
            target: "CODEX",
            root: fs::canonicalize(tmp.path()).unwrap().join("skills"),
        };
        let tools = vec![tool.clone()];
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let run = |assets: Vec<Asset>, state: &mut State, force| {
            apply(
                plan(&assets, &tools).unwrap(),
                &tools,
                &state_path,
                state,
                force,
                &mut Deny,
            )
            .unwrap()
        };
        run(vec![asset("original", "SKILL.md")], &mut state, false);
        let path = tool.root.join("skill/SKILL.md");
        fs::write(&path, "edited").unwrap();
        run(vec![asset("new", "SKILL.md")], &mut state, false);
        assert_eq!(fs::read_to_string(&path).unwrap(), "edited");
        run(vec![], &mut state, false);
        assert_eq!(fs::read_to_string(&path).unwrap(), "edited");
        run(vec![asset("new", "SKILL.md")], &mut state, true);
        assert_eq!(fs::read_to_string(&path).unwrap(), "new");
        run(vec![], &mut state, false);
        assert!(!path.exists());
    }
    #[test]
    fn requires_approval_and_preserves_unmanaged_directory() {
        let tmp = tempfile::tempdir().unwrap();
        let tool = Tool {
            target: "CODEX",
            root: fs::canonicalize(tmp.path()).unwrap().join("skills"),
        };
        let tools = vec![tool.clone()];
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        apply(
            plan(&[asset("#!/bin/sh", "run.sh")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut Deny,
        )
        .unwrap();
        assert!(!tool.root.join("skill").exists());
        fs::create_dir_all(tool.root.join("skill")).unwrap();
        fs::write(tool.root.join("skill/user.txt"), "keep").unwrap();
        apply(
            plan(&[asset("text", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            true,
            &mut Deny,
        )
        .unwrap();
        assert!(tool.root.join("skill/user.txt").exists());
    }
    #[cfg(unix)]
    #[test]
    fn refuses_symlinked_install_root() {
        use std::os::unix::fs::symlink;
        let tmp = tempfile::tempdir().unwrap();
        let outside = tmp.path().join("outside");
        fs::create_dir(&outside).unwrap();
        symlink(&outside, tmp.path().join("skills")).unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: fs::canonicalize(tmp.path()).unwrap().join("skills"),
        }];
        let mut state = State::default();
        apply(
            plan(&[asset("text", "SKILL.md")], &tools).unwrap(),
            &tools,
            &tmp.path().join("state.json"),
            &mut state,
            false,
            &mut Deny,
        )
        .unwrap();
        assert!(!outside.join("skill").exists());
    }
}
