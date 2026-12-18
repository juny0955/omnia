use crate::sync::{self, Asset, HookState, Reporter, Result, State, hash, save_state, validate};
use serde_json::{Map, Value};
use std::{
    collections::{BTreeMap, BTreeSet},
    fs,
    path::{Path, PathBuf},
};

pub struct Handler(pub Option<PathBuf>);

impl sync::Handler for Handler {
    fn kind(&self) -> &'static str {
        "HOOK"
    }
    fn prepare(&self, assets: &[Asset]) -> Result<Box<dyn sync::Prepared + '_>> {
        Ok(Box::new(Plan {
            config: self.0.as_deref(),
            assets: assets
                .iter()
                .filter(|a| a.kind == "HOOK")
                .cloned()
                .collect(),
        }))
    }
}
struct Plan<'a> {
    config: Option<&'a Path>,
    assets: Vec<Asset>,
}
impl sync::Prepared for Plan<'_> {
    fn apply(
        self: Box<Self>,
        state_path: &Path,
        state: &mut State,
        force: bool,
        reporter: &mut dyn Reporter,
    ) -> Result<()> {
        for asset in &self.assets {
            if asset.target != "CLAUDE_CODE" {
                reporter.message(&format!("Unsupported hook target: {}", asset.target));
            }
        }
        let Some(config) = self.config else {
            return Ok(());
        };
        apply(config, &self.assets, state_path, state, force, reporter)
    }
}

fn hook_dir(config: &Path, name: &str) -> PathBuf {
    config.join("hooks").join("omnia").join(name)
}

fn render_dir(dir: &Path) -> Result<String> {
    let path = dir.to_str().ok_or("non UTF-8 installation path")?;
    #[cfg(windows)]
    let path = path.replace('\\', "/");
    #[cfg(not(windows))]
    let path = path.to_owned();
    if path.contains(['"', '$', '`']) {
        return Err("unsafe installation path".into());
    }
    Ok(path)
}

fn parse(asset: &Asset, dir: &Path) -> Result<HookState> {
    validate(asset)?;
    if asset.files.iter().any(|f| f.path.contains('/')) {
        return Err("hook files must be flat".into());
    }
    let spec = asset
        .files
        .iter()
        .find(|f| f.path == "hooks.json")
        .ok_or("missing hooks.json")?;
    let mut data: Value = serde_json::from_str(&spec.content)?;
    let events = data.as_object_mut().ok_or("hooks.json must be an object")?;
    let path = render_dir(dir)?;
    let mut groups = Vec::new();
    for (event, value) in events {
        if event.is_empty() {
            return Err("empty event".into());
        }
        let list = value
            .as_array_mut()
            .filter(|v| !v.is_empty())
            .ok_or("event must have groups")?;
        for group in list {
            let obj = group.as_object_mut().ok_or("group must be an object")?;
            if obj.get("matcher").is_some_and(|v| !v.is_string()) {
                return Err("matcher must be a string".into());
            }
            let hooks = obj
                .get_mut("hooks")
                .and_then(Value::as_array_mut)
                .filter(|v| !v.is_empty())
                .ok_or("group must have hooks")?;
            for hook in hooks {
                let h = hook.as_object_mut().ok_or("hook must be an object")?;
                for field in ["statusMessage", "if"] {
                    if h.get(field).is_some_and(|v| !v.is_string()) {
                        return Err(format!("{field} must be a string").into());
                    }
                }
                if h.get("timeout")
                    .is_some_and(|v| !v.as_f64().is_some_and(|n| n > 0.0))
                {
                    return Err("invalid timeout".into());
                }
                let kind = h
                    .get("type")
                    .and_then(Value::as_str)
                    .ok_or("missing hook type")?;
                match kind {
                    "command" => {
                        if h.get("async").is_some_and(|v| !v.is_boolean())
                            || h.get("args").is_some_and(|v| {
                                !v.as_array().is_some_and(|a| a.iter().all(Value::is_string))
                            })
                            || h.get("shell")
                                .is_some_and(|v| !matches!(v.as_str(), Some("bash" | "powershell")))
                        {
                            return Err("invalid command field".into());
                        }
                        let command = h
                            .get("command")
                            .and_then(Value::as_str)
                            .ok_or("missing command")?;
                        let exec = h.contains_key("args");
                        let first = if exec {
                            command
                        } else {
                            command.split_whitespace().next().unwrap_or("")
                        };
                        if let Some(script) = first.strip_prefix("{{dir}}/") {
                            if !asset
                                .files
                                .iter()
                                .any(|f| f.path == script && f.path != "hooks.json")
                            {
                                return Err(format!("interpreter not found: {first}").into());
                            }
                        } else if which::which(first).is_err() {
                            return Err(format!("interpreter not found: {first}").into());
                        }
                        let replacement = if exec {
                            path.clone()
                        } else {
                            format!("\"{path}\"")
                        };
                        let command = command.replace("{{dir}}", &replacement);
                        h.insert("command".into(), Value::String(command));
                        if let Some(args) = h.get_mut("args").and_then(Value::as_array_mut) {
                            for arg in args {
                                *arg =
                                    Value::String(arg.as_str().unwrap().replace("{{dir}}", &path));
                            }
                        }
                    }
                    "prompt" | "agent" => {
                        if h.get("model").is_some_and(|v| !v.is_string()) {
                            return Err("invalid model".into());
                        }
                        if !h.get("prompt").is_some_and(Value::is_string) {
                            return Err("missing prompt".into());
                        }
                    }
                    _ => return Err("unsupported hook type".into()),
                }
            }
            groups.push((event.clone(), group.clone()));
        }
    }
    Ok(HookState {
        groups,
        files: asset
            .files
            .iter()
            .filter(|f| f.path != "hooks.json")
            .map(|f| (f.path.clone(), hash(f.content.as_bytes())))
            .collect(),
    })
}

fn read_settings(path: &Path) -> Result<Value> {
    let value = match fs::read(path) {
        Ok(bytes) => serde_json::from_slice(&bytes)?,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Value::Object(Map::new()),
        Err(e) => return Err(e.into()),
    };
    let object = value.as_object().ok_or("settings.json must be an object")?;
    if let Some(hooks) = object.get("hooks") {
        let hooks = hooks
            .as_object()
            .ok_or("settings hooks must be an object")?;
        if hooks.values().any(|v| !v.is_array()) {
            return Err("settings event must be an array".into());
        }
    }
    Ok(value)
}
fn contains(settings: &Value, event: &str, group: &Value) -> bool {
    settings
        .get("hooks")
        .and_then(|v| v.get(event))
        .and_then(Value::as_array)
        .is_some_and(|a| a.contains(group))
}
fn warn_missing(settings: &Value, groups: &[(String, Value)], reporter: &mut dyn Reporter) {
    for (event, group) in groups {
        if !contains(settings, event, group) {
            let matcher = group
                .get("matcher")
                .and_then(Value::as_str)
                .unwrap_or("(none)");
            reporter.message(&format!("Warning: recorded group changed or missing; left untouched: event {event}, matcher {matcher}. Remove it from settings.json manually if needed."));
        }
    }
}
fn remove_groups(settings: &mut Value, groups: &[(String, Value)]) {
    let root = settings.as_object_mut().unwrap();
    if let Some(hooks) = root.get_mut("hooks").and_then(Value::as_object_mut) {
        for (event, group) in groups {
            if let Some(list) = hooks.get_mut(event).and_then(Value::as_array_mut) {
                if let Some(index) = list.iter().position(|v| v == group) {
                    list.remove(index);
                }
                if list.is_empty() {
                    hooks.shift_remove(event);
                }
            }
        }
        if hooks.is_empty() {
            root.shift_remove("hooks");
        }
    }
}
fn add_groups(settings: &mut Value, groups: &[(String, Value)]) {
    for (event, group) in groups {
        if contains(settings, event, group) {
            continue;
        }
        let hooks = settings
            .as_object_mut()
            .unwrap()
            .entry("hooks")
            .or_insert_with(|| Value::Object(Map::new()))
            .as_object_mut()
            .unwrap();
        hooks
            .entry(event.clone())
            .or_insert_with(|| Value::Array(vec![]))
            .as_array_mut()
            .unwrap()
            .push(group.clone());
    }
}
fn write_settings(path: &Path, settings: &Value) -> Result<()> {
    let mut tmp = tempfile::NamedTempFile::new_in(path.parent().ok_or("invalid settings path")?)?;
    serde_json::to_writer_pretty(&mut tmp, settings)?;
    tmp.as_file().sync_all()?;
    tmp.persist(path)?;
    Ok(())
}
fn files_match(dir: &Path, files: &BTreeMap<String, String>) -> bool {
    files
        .iter()
        .all(|(name, expected)| fs::read(dir.join(name)).is_ok_and(|v| hash(&v) == *expected))
}
fn apply(
    config: &Path,
    assets: &[Asset],
    state_path: &Path,
    state: &mut State,
    force: bool,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    let settings_path = config.join("settings.json");
    let key = settings_path
        .to_str()
        .ok_or("non UTF-8 settings path")?
        .to_owned();
    let mut settings = match read_settings(&settings_path) {
        Ok(v) => v,
        Err(e) => {
            reporter.message(&format!("Error: {}: {e}", settings_path.display()));
            return Ok(());
        }
    };
    let desired: BTreeSet<_> = assets
        .iter()
        .filter(|a| a.target == "CLAUDE_CODE")
        .map(|a| a.name.clone())
        .collect();
    for asset in assets.iter().filter(|a| a.target == "CLAUDE_CODE") {
        let dir = hook_dir(config, &asset.name);
        let incoming = match parse(asset, &dir) {
            Ok(v) => v,
            Err(e) => {
                let label = if e.to_string().starts_with("interpreter not found:") {
                    "Warning"
                } else {
                    "Error"
                };
                reporter.message(&format!("{label}: {}: {e}", asset.name));
                continue;
            }
        };
        let old = state
            .hooks
            .get(&key)
            .and_then(|m| m.get(&asset.name))
            .cloned();
        if let Some(old) = &old
            && !force
            && (!files_match(&dir, &old.files)
                || old.groups.iter().any(|(e, g)| !contains(&settings, e, g)))
        {
            reporter.message(&format!("Conflict: local changes in {}", asset.name));
            continue;
        }
        let unmanaged_conflict = incoming.files.iter().any(|(name, expected)| {
            let path = dir.join(name);
            path.exists()
                && old.as_ref().is_none_or(|o| !o.files.contains_key(name))
                && fs::read(path).is_ok_and(|v| hash(&v) != *expected)
        });
        if unmanaged_conflict {
            reporter.message(&format!("Conflict: unmanaged file in {}", asset.name));
            continue;
        }
        let same = old.as_ref() == Some(&incoming)
            && files_match(&dir, &incoming.files)
            && incoming
                .groups
                .iter()
                .all(|(e, g)| contains(&settings, e, g));
        if same {
            continue;
        }
        let mut changes: Vec<_> = incoming
            .groups
            .iter()
            .map(|(event, group)| (event.clone(), serde_json::to_string_pretty(group).unwrap()))
            .collect();
        changes.extend(
            asset
                .files
                .iter()
                .filter(|f| f.path != "hooks.json")
                .map(|f| (f.path.clone(), f.content.clone())),
        );
        changes.push((
            "Notice".into(),
            "적용하면 실행 중인 Claude Code 세션에도 바로 반영됩니다".into(),
        ));
        if !reporter.approve(&asset.name, &changes) {
            reporter.message(&format!("Pending approval: {}", asset.name));
            continue;
        }
        fs::create_dir_all(&dir)?;
        for file in asset.files.iter().filter(|f| f.path != "hooks.json") {
            fs::write(dir.join(&file.path), &file.content)?;
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                fs::set_permissions(dir.join(&file.path), fs::Permissions::from_mode(0o755))?;
            }
        }
        if let Some(old) = &old {
            for name in old
                .files
                .keys()
                .filter(|n| !incoming.files.contains_key(*n))
            {
                if dir.join(name).exists() {
                    fs::remove_file(dir.join(name))?;
                }
            }
            if force {
                warn_missing(&settings, &old.groups, reporter);
            }
            remove_groups(&mut settings, &old.groups);
        }
        add_groups(&mut settings, &incoming.groups);
        write_settings(&settings_path, &settings)?;
        state
            .hooks
            .entry(key.clone())
            .or_default()
            .insert(asset.name.clone(), incoming);
        save_state(state_path, state)?;
        reporter.message(&format!("Installed: {}", asset.name));
    }
    let previous = state.hooks.get(&key).cloned().unwrap_or_default();
    for (name, old) in previous {
        if desired.contains(&name) {
            continue;
        }
        let dir = hook_dir(config, &name);
        if !force
            && (!files_match(&dir, &old.files)
                || old.groups.iter().any(|(e, g)| !contains(&settings, e, g)))
        {
            reporter.message(&format!("Conflict: local changes in {name}"));
            continue;
        }
        if force {
            warn_missing(&settings, &old.groups, reporter);
        }
        remove_groups(&mut settings, &old.groups);
        write_settings(&settings_path, &settings)?;
        for file in old.files.keys() {
            let path = dir.join(file);
            if path.exists() {
                fs::remove_file(path)?;
            }
        }
        let _ = fs::remove_dir(&dir);
        if let Some(entries) = state.hooks.get_mut(&key) {
            entries.remove(&name);
            if entries.is_empty() {
                state.hooks.remove(&key);
            }
        }
        save_state(state_path, state)?;
        reporter.message(&format!("Removed: {name}"));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sync::{AssetFile, load_state};
    use serde_json::json;
    #[derive(Default)]
    struct Report {
        messages: Vec<String>,
        deny: bool,
    }
    impl Reporter for Report {
        fn message(&mut self, message: &str) {
            self.messages.push(message.into());
        }
        fn approve(&mut self, _: &str, _: &[(String, String)]) -> bool {
            !self.deny
        }
    }
    fn asset(command: &str) -> Asset {
        Asset { kind: "HOOK".into(), name: "guard".into(), target: "CLAUDE_CODE".into(), version: 1, files: vec![AssetFile { path: "hooks.json".into(), content: json!({"PreToolUse":[{"matcher":"Bash","hooks":[{"type":"command","command":command}]}]}).to_string() }, AssetFile { path: "guard.py".into(), content: "print('hello')".into() }] }
    }
    #[test]
    fn install_update_conflict_force_and_delete() {
        let tmp = tempfile::tempdir().unwrap();
        let config = tmp.path().join("claude config");
        fs::create_dir(&config).unwrap();
        let state_path = tmp.path().join("state.json");
        let settings_path = config.join("settings.json");
        let original = json!({"other":true,"hooks":{"Stop":[{"hooks":[{"type":"command","command":"user"}]}]}});
        fs::write(&settings_path, serde_json::to_vec(&original).unwrap()).unwrap();
        let mut state = State::default();
        let mut report = Report::default();
        let a = asset("cargo {{dir}}/guard.py");
        apply(
            &config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        let value = read_settings(&settings_path).unwrap();
        assert_eq!(value["other"], true);
        assert_eq!(value["hooks"]["Stop"], original["hooks"]["Stop"]);
        assert!(
            value["hooks"]["PreToolUse"][0]["hooks"][0]["command"]
                .as_str()
                .unwrap()
                .contains(&format!(
                    "\"{}\"",
                    render_dir(&config.join("hooks/omnia/guard")).unwrap()
                ))
        );
        let script = config.join("hooks/omnia/guard/guard.py");
        assert!(script.exists());
        fs::write(&script, "local").unwrap();
        let mut b = a.clone();
        b.files[1].content = "new".into();
        apply(
            &config,
            std::slice::from_ref(&b),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "local");
        apply(
            &config,
            std::slice::from_ref(&b),
            &state_path,
            &mut state,
            true,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "new");
        apply(&config, &[], &state_path, &mut state, false, &mut report).unwrap();
        assert!(!script.exists());
        assert_eq!(read_settings(&settings_path).unwrap(), original);
        assert!(load_state(&state_path).unwrap().hooks.is_empty());
    }
    #[test]
    fn validation_substitution_and_interpreter() {
        let dir = Path::new("/space path/hook");
        let mut a = asset("cargo {{dir}}/guard.py");
        let shell = parse(&a, dir).unwrap();
        assert!(
            shell.groups[0]
                .1
                .to_string()
                .contains("\\\"/space path/hook\\\"")
        );
        a.files[0].content = json!({"Event":[{"hooks":[{"type":"command","command":"cargo","args":["{{dir}}/guard.py"]}]}]}).to_string();
        assert_eq!(
            parse(&a, dir).unwrap().groups[0].1["hooks"][0]["args"][0],
            "/space path/hook/guard.py"
        );
        a.files[0].content = json!({"Event":[{"hooks":[{"type":"http","url":"x"}]}]}).to_string();
        assert!(parse(&a, dir).is_err());
        a.files[0].content = json!({"Event":[{"hooks":[{"type":"command","command":"omnia-missing-interpreter-123"}]}]}).to_string();
        assert!(parse(&a, dir).is_err());
    }
    #[test]
    fn denial_invalid_settings_and_existing_group() {
        let tmp = tempfile::tempdir().unwrap();
        let config = tmp.path();
        let state_path = config.join("state.json");
        let settings_path = config.join("settings.json");
        let a = asset("cargo {{dir}}/guard.py");
        let mut state = State::default();
        let mut report = Report {
            deny: true,
            ..Default::default()
        };
        apply(
            config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert!(!settings_path.exists());
        fs::write(&settings_path, "broken").unwrap();
        report.deny = false;
        apply(
            config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&settings_path).unwrap(), "broken");
        let group = parse(&a, &config.join("hooks/omnia/guard")).unwrap().groups[0]
            .1
            .clone();
        fs::write(
            &settings_path,
            json!({"hooks":{"PreToolUse":[group]}}).to_string(),
        )
        .unwrap();
        apply(config, &[a], &state_path, &mut state, false, &mut report).unwrap();
        assert_eq!(
            read_settings(&settings_path).unwrap()["hooks"]["PreToolUse"]
                .as_array()
                .unwrap()
                .len(),
            1
        );
        let old: State = serde_json::from_str(r#"{"installs":{},"instructions":{}}"#).unwrap();
        assert!(old.hooks.is_empty());
    }
    #[test]
    fn force_preserves_edited_groups_and_warns_on_update_and_delete() {
        let tmp = tempfile::tempdir().unwrap();
        let config = tmp.path();
        let state_path = config.join("state.json");
        let settings_path = config.join("settings.json");
        let mut state = State::default();
        let mut report = Report::default();
        let a = asset("cargo {{dir}}/guard.py");
        apply(
            config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        let mut settings = read_settings(&settings_path).unwrap();
        settings["hooks"]["PreToolUse"][0]["matcher"] = json!("edited");
        write_settings(&settings_path, &settings).unwrap();
        apply(
            config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(
            read_settings(&settings_path).unwrap()["hooks"]["PreToolUse"]
                .as_array()
                .unwrap()
                .len(),
            1
        );
        apply(
            config,
            std::slice::from_ref(&a),
            &state_path,
            &mut state,
            true,
            &mut report,
        )
        .unwrap();
        assert_eq!(
            read_settings(&settings_path).unwrap()["hooks"]["PreToolUse"]
                .as_array()
                .unwrap()
                .len(),
            2
        );
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("event PreToolUse, matcher Bash"))
        );
        let mut settings = read_settings(&settings_path).unwrap();
        settings["hooks"]["PreToolUse"][1]["matcher"] = json!("edited again");
        write_settings(&settings_path, &settings).unwrap();
        apply(config, &[], &state_path, &mut state, true, &mut report).unwrap();
        assert_eq!(
            read_settings(&settings_path).unwrap()["hooks"]["PreToolUse"]
                .as_array()
                .unwrap()
                .len(),
            2
        );
        assert!(state.hooks.is_empty());
    }
    #[test]
    fn unsupported_target_is_skipped() {
        use crate::sync::Handler as _;
        let tmp = tempfile::tempdir().unwrap();
        let handler = Handler(Some(tmp.path().to_path_buf()));
        let mut a = asset("cargo {{dir}}/guard.py");
        a.target = "CODEX".into();
        let mut report = Report::default();
        handler
            .prepare(&[a])
            .unwrap()
            .apply(
                &tmp.path().join("state.json"),
                &mut State::default(),
                false,
                &mut report,
            )
            .unwrap();
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("Unsupported hook target: CODEX"))
        );
        assert!(!tmp.path().join("settings.json").exists());
    }
    #[cfg(windows)]
    #[test]
    fn windows_mixed_separators_produce_identical_groups() {
        let a = asset("cargo {{dir}}/guard.py");
        let native = Path::new(r"C:\Program Files\Claude\hooks\omnia\guard");
        let mixed = Path::new(r"C:\Program Files\Claude\hooks/omnia/guard");
        let groups = parse(&a, native).unwrap().groups;
        assert_eq!(groups, parse(&a, mixed).unwrap().groups);
        assert_eq!(
            groups[0].1["hooks"][0]["command"],
            "cargo \"C:/Program Files/Claude/hooks/omnia/guard\"/guard.py"
        );
        let mut exec = a;
        exec.files[0].content = json!({"Event":[{"hooks":[{"type":"command","command":"cargo","args":["{{dir}}/guard.py"]}]}]}).to_string();
        assert_eq!(
            parse(&exec, native).unwrap().groups,
            parse(&exec, mixed).unwrap().groups
        );
        assert_eq!(
            parse(&exec, native).unwrap().groups[0].1["hooks"][0]["args"][0],
            "C:/Program Files/Claude/hooks/omnia/guard/guard.py"
        );
    }
}
