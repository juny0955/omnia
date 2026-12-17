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
#[derive(Clone, Default, Serialize, Deserialize)]
pub struct State {
    pub installs: BTreeMap<String, BTreeMap<String, String>>,
    #[serde(default)]
    pub instructions: BTreeMap<String, String>,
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
    let mut selected: BTreeMap<String, (bool, usize, Planned)> = BTreeMap::new();
    for (index, asset) in assets.iter().enumerate() {
        validate(asset)?;
        for tool in tools {
            if asset.target != "COMMON" && asset.target != tool.target {
                continue;
            }
            let dir = resolve_root(&tool.root)?.join(&asset.name);
            let key = dir.to_string_lossy().to_lowercase();
            let specific = asset.target != "COMMON";
            if let Some((old_specific, old_index, old)) = selected.get(&key) {
                if *old_index == index {
                    continue;
                }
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
                    index,
                    Planned {
                        dir,
                        asset: asset.clone(),
                    },
                ),
            );
        }
    }
    Ok(selected.into_values().map(|(_, _, p)| p).collect())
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
fn resolve_root(path: &Path) -> Result<PathBuf> {
    let mut ancestor = path;
    let mut suffix = Vec::new();
    loop {
        match fs::canonicalize(ancestor) {
            Ok(mut resolved) => {
                for name in suffix.iter().rev() {
                    resolved.push(name);
                }
                return Ok(resolved);
            }
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                if fs::symlink_metadata(ancestor).is_ok() {
                    return Err(e.into());
                }
                suffix.push(
                    ancestor
                        .file_name()
                        .ok_or("invalid skills root")?
                        .to_os_string(),
                );
                ancestor = ancestor.parent().ok_or("invalid skills root")?;
            }
            Err(e) => return Err(e.into()),
        }
    }
}
fn safe_existing(path: &Path) -> Result<()> {
    match fs::symlink_metadata(path) {
        Ok(meta) if meta.file_type().is_symlink() => Err("symbolic link in skill folder".into()),
        Ok(_) => Ok(()),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(e) => Err(e.into()),
    }
}
pub fn ignored(path: &str) -> bool {
    path.split('/').any(|part| {
        part.eq_ignore_ascii_case(".DS_Store")
            || part.eq_ignore_ascii_case("Thumbs.db")
            || part.eq_ignore_ascii_case("desktop.ini")
            || part == "__pycache__"
    })
}
fn scan(
    dir: &Path,
    tracked: Option<&BTreeMap<String, String>>,
) -> Result<BTreeMap<String, String>> {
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
    out.retain(|path, _| !ignored(path) || tracked.is_some_and(|m| m.contains_key(path)));
    Ok(out)
}
fn preserve_ignored(
    source: &Path,
    stage: &Path,
    tracked: Option<&BTreeMap<String, String>>,
) -> Result<()> {
    fn visit(
        base: &Path,
        dir: &Path,
        stage: &Path,
        tracked: Option<&BTreeMap<String, String>>,
    ) -> Result<()> {
        for entry in fs::read_dir(dir)? {
            let entry = entry?;
            let path = entry.path();
            let meta = fs::symlink_metadata(&path)?;
            if meta.file_type().is_symlink() {
                return Err("symbolic link inside installation".into());
            }
            if meta.is_dir() {
                visit(base, &path, stage, tracked)?;
            } else if meta.is_file() {
                let relative = path.strip_prefix(base)?;
                let rel = relative
                    .to_str()
                    .ok_or("non UTF-8 path")?
                    .replace('\\', "/");
                if ignored(&rel) && !tracked.is_some_and(|m| m.contains_key(&rel)) {
                    let destination = stage.join(relative);
                    if !destination.exists() {
                        fs::create_dir_all(destination.parent().ok_or("invalid path")?)?;
                        fs::copy(&path, destination)?;
                    }
                }
            }
        }
        Ok(())
    }
    if source.exists() {
        visit(source, source, stage, tracked)?;
    }
    Ok(())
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
        let installed: BTreeMap<String, String> = item
            .asset
            .files
            .iter()
            .map(|file| (file.path.clone(), hash(file.content.as_bytes())))
            .collect();
        let old = state.installs.get(&key).cloned();
        let mut tracked = old.clone().unwrap_or_default();
        tracked.extend(installed.clone());
        let actual = match scan(&item.dir, Some(&tracked)) {
            Ok(v) => v,
            Err(e) => {
                reporter.message(&format!("Conflict: {key}: {e}"));
                continue;
            }
        };
        if item.dir.exists() && actual == installed && old.as_ref() != Some(&installed) {
            let mut next = state.clone();
            next.installs.insert(key.clone(), installed);
            save_state(state_path, &next)?;
            *state = next;
            reporter.message(&format!("Registered: {key}"));
            continue;
        }
        if item.dir.exists() && !force && old.as_ref().is_some_and(|o| *o != actual) {
            reporter.message(&format!("Conflict: local changes in {key}"));
            continue;
        }
        if item.dir.exists() && old.is_none() {
            if actual == installed {
                let mut next = state.clone();
                next.installs.insert(key.clone(), installed);
                save_state(state_path, &next)?;
                *state = next;
                reporter.message(&format!("Registered: {key}"));
            } else {
                reporter.message(&format!("Conflict: {key} is not managed"));
            }
            continue;
        }
        if item.dir.exists() && old.as_ref() == Some(&installed) && actual == installed {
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
        let parent = item.dir.parent().ok_or("invalid installation directory")?;
        fs::create_dir_all(parent)?;
        let stage = tempfile::Builder::new()
            .prefix(".omnia-stage-")
            .tempdir_in(parent)?;
        for file in &item.asset.files {
            let path = stage.path().join(&file.path);
            if let Some(parent) = path.parent() {
                fs::create_dir_all(parent)?;
            }
            fs::write(&path, file.content.as_bytes())?;
            #[cfg(unix)]
            if file.content.starts_with("#!") {
                use std::os::unix::fs::PermissionsExt;
                let mode = if actual.get(&file.path) == Some(&hash(file.content.as_bytes())) {
                    fs::metadata(item.dir.join(&file.path))?
                        .permissions()
                        .mode()
                        & 0o777
                } else {
                    0o755
                };
                fs::set_permissions(&path, fs::Permissions::from_mode(mode))?;
            }
        }
        preserve_ignored(&item.dir, stage.path(), old.as_ref())?;
        let backup = tempfile::Builder::new()
            .prefix(".omnia-backup-")
            .tempdir_in(parent)?;
        let backup_path = backup.path().join("previous");
        let had_existing = item.dir.exists();
        if had_existing {
            fs::rename(&item.dir, &backup_path)?;
        }
        if let Err(error) = fs::rename(stage.path(), &item.dir) {
            if had_existing && let Err(restore_error) = fs::rename(&backup_path, &item.dir) {
                let saved = backup.keep();
                return Err(format!(
                    "{error}; restore failed: {restore_error}; backup: {}",
                    saved.display()
                )
                .into());
            }
            return Err(error.into());
        }
        let mut next_state = state.clone();
        next_state.installs.insert(key.clone(), installed);
        if let Err(error) = save_state(state_path, &next_state) {
            let restore = fs::remove_dir_all(&item.dir).and_then(|()| {
                if had_existing {
                    fs::rename(&backup_path, &item.dir)
                } else {
                    Ok(())
                }
            });
            if let Err(restore_error) = restore {
                let saved = backup.keep();
                return Err(format!(
                    "{error}; restore failed: {restore_error}; backup: {}",
                    saved.display()
                )
                .into());
            }
            return Err(error);
        }
        *state = next_state;
        reporter.message(&format!("Installed: {key}"));
    }
    let previous: Vec<_> = state.installs.keys().cloned().collect();
    for key in previous {
        if desired.contains(&key) {
            continue;
        }
        let dir = PathBuf::from(&key);
        if !roots.iter().any(|tool| {
            resolve_root(&tool.root).is_ok_and(|root| dir.parent() == Some(root.as_path()))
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
        let actual = match scan(&dir, Some(&old)) {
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
        let tmp = tempfile::tempdir().unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: tmp.path().join("skills"),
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
    fn matching_remote_updates_stale_state_without_writing_files() {
        let tmp = tempfile::tempdir().unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: tmp.path().join("skills"),
        }];
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let run = |content, state: &mut State| {
            apply(
                plan(&[asset(content, "SKILL.md")], &tools).unwrap(),
                &tools,
                &state_path,
                state,
                false,
                &mut Deny,
            )
            .unwrap()
        };
        run("old", &mut state);
        let path = tools[0].root.join("skill/SKILL.md");
        fs::write(&path, "new").unwrap();
        let before = fs::metadata(&path).unwrap().modified().unwrap();
        run("new", &mut state);
        assert_eq!(fs::metadata(&path).unwrap().modified().unwrap(), before);
        assert_eq!(load_state(&state_path).unwrap().installs, state.installs);
        run("next", &mut state);
        assert_eq!(fs::read_to_string(path).unwrap(), "next");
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
    #[test]
    fn adopts_identical_unmanaged_skill_without_writing_files() {
        let tmp = tempfile::tempdir().unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: tmp.path().join("skills"),
        }];
        let dir = tools[0].root.join("skill");
        fs::create_dir_all(&dir).unwrap();
        let file = dir.join("SKILL.md");
        fs::write(&file, "same").unwrap();
        fs::write(dir.join(".DS_Store"), "ignored").unwrap();
        let modified = fs::metadata(&file).unwrap().modified().unwrap();
        let mut state = State::default();
        let state_path = tmp.path().join("state.json");
        apply(
            plan(&[asset("different", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut Deny,
        )
        .unwrap();
        assert!(state.installs.is_empty());
        apply(
            plan(&[asset("same", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut Deny,
        )
        .unwrap();
        assert_eq!(fs::metadata(&file).unwrap().modified().unwrap(), modified);
        assert_eq!(load_state(&state_path).unwrap().installs.len(), 1);
        apply(vec![], &tools, &state_path, &mut state, false, &mut Deny).unwrap();
        assert!(!file.exists());
        assert!(dir.join(".DS_Store").exists());
    }
    #[cfg(unix)]
    #[test]
    fn accepts_symlinked_install_root() {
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
        assert!(outside.join("skill/SKILL.md").exists());
    }
    #[derive(Default)]
    struct Messages(Vec<String>);
    impl Reporter for Messages {
        fn message(&mut self, text: &str) {
            self.0.push(text.into());
        }
        fn approve(&mut self, _: &str, _: &[(String, String)]) -> bool {
            true
        }
    }
    #[cfg(unix)]
    #[test]
    fn executable_scripts_require_approval_and_unchanged_modes_are_preserved() {
        use std::os::unix::fs::PermissionsExt;
        let tmp = tempfile::tempdir().unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: tmp.path().join("skills"),
        }];
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let script = asset("#!/bin/sh\necho hi", "run.sh");
        let run = |asset: Asset, state: &mut State, reporter: &mut dyn Reporter| {
            // apply is generic over a sized reporter, so wrap the trait object.
            struct Wrap<'a>(&'a mut dyn Reporter);
            impl Reporter for Wrap<'_> {
                fn message(&mut self, text: &str) {
                    self.0.message(text);
                }
                fn approve(&mut self, name: &str, changes: &[(String, String)]) -> bool {
                    self.0.approve(name, changes)
                }
            }
            apply(
                plan(&[asset], &tools).unwrap(),
                &tools,
                &state_path,
                state,
                false,
                &mut Wrap(reporter),
            )
            .unwrap();
        };
        run(script.clone(), &mut state, &mut Deny);
        let path = tools[0].root.join("skill/run.sh");
        assert!(!path.exists());
        run(script.clone(), &mut state, &mut Messages::default());
        assert_eq!(
            fs::metadata(&path).unwrap().permissions().mode() & 0o777,
            0o755
        );
        fs::set_permissions(&path, fs::Permissions::from_mode(0o644)).unwrap();
        let mut updated = script.clone();
        updated.files.push(AssetFile {
            path: "notes.md".into(),
            content: "notes".into(),
        });
        run(updated, &mut state, &mut Deny);
        assert_eq!(
            fs::metadata(&path).unwrap().permissions().mode() & 0o777,
            0o644
        );
    }
    #[test]
    fn unchanged_is_not_rewritten_and_deleted_skill_is_restored() {
        let tmp = tempfile::tempdir().unwrap();
        let root = fs::canonicalize(tmp.path()).unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: root.join("skills"),
        }];
        let state_path = root.join("state.json");
        let mut state = State::default();
        let skill = asset("same", "SKILL.md");
        let mut report = Messages::default();
        let run = |state: &mut State, report: &mut Messages| {
            apply(
                plan(std::slice::from_ref(&skill), &tools).unwrap(),
                &tools,
                &state_path,
                state,
                false,
                report,
            )
            .unwrap()
        };
        run(&mut state, &mut report);
        let file = tools[0].root.join("skill/SKILL.md");
        let metadata = fs::metadata(&file).unwrap();
        let timestamp = metadata.modified().unwrap();
        #[cfg(unix)]
        let inode = {
            use std::os::unix::fs::MetadataExt;
            metadata.ino()
        };
        report.0.clear();
        run(&mut state, &mut report);
        assert!(report.0.is_empty());
        assert_eq!(fs::metadata(&file).unwrap().modified().unwrap(), timestamp);
        #[cfg(unix)]
        {
            use std::os::unix::fs::MetadataExt;
            assert_eq!(fs::metadata(&file).unwrap().ino(), inode);
        }
        fs::remove_dir_all(tools[0].root.join("skill")).unwrap();
        run(&mut state, &mut report);
        assert_eq!(fs::read_to_string(file).unwrap(), "same");
    }
    #[test]
    fn staging_and_state_failure_restore_previous_installation() {
        let tmp = tempfile::tempdir().unwrap();
        let root = fs::canonicalize(tmp.path()).unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: root.join("skills"),
        }];
        let state_path = root.join("state.json");
        let mut state = State::default();
        let mut report = Messages::default();
        apply(
            plan(&[asset("old", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        let before = fs::read(&state_path).unwrap();
        let file = tools[0].root.join("skill/SKILL.md");
        let mut invalid = asset("new", "dir");
        invalid.files.push(AssetFile {
            path: "dir/file".into(),
            content: "x".into(),
        });
        let staged = Planned {
            dir: tools[0].root.join("skill"),
            asset: invalid,
        };
        assert!(
            apply(
                vec![staged],
                &tools,
                &state_path,
                &mut state,
                false,
                &mut report
            )
            .is_err()
        );
        assert_eq!(fs::read_to_string(&file).unwrap(), "old");
        assert_eq!(fs::read(&state_path).unwrap(), before);
        let bad_state = root.join("state-is-directory");
        fs::create_dir(&bad_state).unwrap();
        assert!(
            apply(
                plan(&[asset("new", "SKILL.md")], &tools).unwrap(),
                &tools,
                &bad_state,
                &mut state,
                false,
                &mut report
            )
            .is_err()
        );
        assert_eq!(fs::read_to_string(&file).unwrap(), "old");
        assert_eq!(fs::read(&state_path).unwrap(), before);
        assert_eq!(serde_json::to_vec(&state).unwrap(), before);
    }
    #[test]
    fn ignores_and_preserves_local_system_files() {
        let tmp = tempfile::tempdir().unwrap();
        let root = fs::canonicalize(tmp.path()).unwrap();
        let tools = vec![Tool {
            target: "CODEX",
            root: root.join("skills"),
        }];
        let state_path = root.join("state.json");
        let mut state = State::default();
        let mut report = Messages::default();
        apply(
            plan(&[asset("old", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        let dir = tools[0].root.join("skill");
        for p in [
            ".DS_Store",
            "Thumbs.db",
            "desktop.ini",
            "nested/__pycache__/a.pyc",
        ] {
            let path = dir.join(p);
            fs::create_dir_all(path.parent().unwrap()).unwrap();
            fs::write(path, "local").unwrap();
        }
        apply(
            plan(&[asset("new", "SKILL.md")], &tools).unwrap(),
            &tools,
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(dir.join("SKILL.md")).unwrap(), "new");
        for p in [
            ".DS_Store",
            "Thumbs.db",
            "desktop.ini",
            "nested/__pycache__/a.pyc",
        ] {
            assert_eq!(fs::read_to_string(dir.join(p)).unwrap(), "local");
        }
    }
    #[cfg(unix)]
    #[test]
    fn aliases_are_deduplicated_and_skill_symlinks_rejected() {
        use std::os::unix::fs::symlink;
        let tmp = tempfile::tempdir().unwrap();
        let root = fs::canonicalize(tmp.path()).unwrap();
        let real = root.join("actual");
        fs::create_dir(&real).unwrap();
        symlink(&real, root.join("alias")).unwrap();
        let tools = vec![
            Tool {
                target: "CODEX",
                root: real.clone(),
            },
            Tool {
                target: "HERMES",
                root: root.join("alias"),
            },
        ];
        let plans = plan(&[asset("ok", "SKILL.md")], &tools).unwrap();
        assert_eq!(plans.len(), 1);
        let mut state = State::default();
        let mut reporter = Messages::default();
        let target = root.join("target");
        fs::create_dir(&target).unwrap();
        symlink(&target, real.join("skill")).unwrap();
        apply(
            plans,
            &tools,
            &root.join("state.json"),
            &mut state,
            false,
            &mut reporter,
        )
        .unwrap();
        assert!(!target.join("SKILL.md").exists());
        assert!(reporter.0.iter().any(|m| m.contains("Conflict")));
        fs::remove_file(real.join("skill")).unwrap();
        fs::create_dir(real.join("skill")).unwrap();
        symlink(&target, real.join("skill/link")).unwrap();
        state.installs.insert(
            real.join("skill").to_string_lossy().into_owned(),
            BTreeMap::new(),
        );
        apply(
            plan(&[asset("ok", "SKILL.md")], &tools).unwrap(),
            &tools,
            &root.join("state.json"),
            &mut state,
            true,
            &mut reporter,
        )
        .unwrap();
        assert!(!target.join("SKILL.md").exists());
    }
}
