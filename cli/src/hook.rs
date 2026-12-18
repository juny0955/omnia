use crate::sync::{self, Asset, HookState, Reporter, Result, State, hash, save_state, validate};
use serde_json::{Map, Value};
use std::{
    collections::{BTreeMap, BTreeSet},
    fs,
    path::{Path, PathBuf},
};

pub struct Handler {
    pub claude: Option<PathBuf>,
    pub codex: Option<PathBuf>,
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum Target {
    Claude,
    Codex,
}
impl Target {
    fn name(self) -> &'static str {
        match self {
            Self::Claude => "CLAUDE_CODE",
            Self::Codex => "CODEX",
        }
    }
    fn settings(self) -> &'static str {
        match self {
            Self::Claude => "settings.json",
            Self::Codex => "hooks.json",
        }
    }
    fn notice(self) -> &'static str {
        match self {
            Self::Claude => "Changes also apply to running Claude Code sessions",
            Self::Codex => "Approve hooks in Codex using /hooks before they can run",
        }
    }
}

impl sync::Handler for Handler {
    fn kind(&self) -> &'static str {
        "HOOK"
    }
    fn prepare(&self, assets: &[Asset]) -> Result<Box<dyn sync::Prepared + '_>> {
        Ok(Box::new(Plan {
            claude: self.claude.as_deref(),
            codex: self.codex.as_deref(),
            assets: assets
                .iter()
                .filter(|a| a.kind == "HOOK")
                .cloned()
                .collect(),
        }))
    }
}
struct Plan<'a> {
    claude: Option<&'a Path>,
    codex: Option<&'a Path>,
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
            if !matches!(asset.target.as_str(), "CLAUDE_CODE" | "CODEX" | "COMMON") {
                reporter.message(&format!("Unsupported hook target: {}", asset.target));
            }
        }
        for (target, config) in [(Target::Claude, self.claude), (Target::Codex, self.codex)] {
            if let Some(config) = config {
                apply(
                    config,
                    target,
                    &self.assets,
                    state_path,
                    state,
                    force,
                    reporter,
                )?;
            }
        }
        Ok(())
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
        if asset.target == "CODEX"
            && !matches!(
                event.as_str(),
                "PreToolUse"
                    | "PermissionRequest"
                    | "PostToolUse"
                    | "PreCompact"
                    | "PostCompact"
                    | "SessionStart"
                    | "SessionEnd"
                    | "UserPromptSubmit"
                    | "SubagentStart"
                    | "SubagentStop"
                    | "Stop"
                    | "Interrupt"
                    | "PreModelRequest"
                    | "PostModelRequest"
            )
        {
            return Err("unsupported Codex event".into());
        }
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
                    if field == "if" && asset.target == "CODEX" {
                        continue;
                    }
                    if h.get(field).is_some_and(|v| !v.is_string()) {
                        return Err(format!("{field} must be a string").into());
                    }
                }
                if h.get("timeout").is_some_and(|v| {
                    if asset.target == "CODEX" {
                        v.as_u64().is_none()
                    } else {
                        !v.as_f64().is_some_and(|n| n > 0.0)
                    }
                }) {
                    return Err("invalid timeout".into());
                }
                let kind = h
                    .get("type")
                    .and_then(Value::as_str)
                    .ok_or("missing hook type")?;
                if asset.target == "CODEX"
                    && (kind != "command"
                        || h.contains_key("args")
                        || h.get("commandWindows").is_some_and(|v| !v.is_string())
                        || h.get("onFailure")
                            .is_some_and(|v| !matches!(v.as_str(), Some("continue" | "block"))))
                {
                    return Err("invalid Codex hook".into());
                }
                match kind {
                    "command" => {
                        if h.get("async").is_some_and(|v| !v.is_boolean())
                            || h.get("args").is_some_and(|v| {
                                !v.as_array().is_some_and(|a| a.iter().all(Value::is_string))
                            })
                            || (asset.target != "CODEX"
                                && h.get("shell").is_some_and(|v| {
                                    !matches!(v.as_str(), Some("bash" | "powershell"))
                                }))
                        {
                            return Err("invalid command field".into());
                        }
                        let command = h
                            .get("command")
                            .and_then(Value::as_str)
                            .ok_or("missing command")?;
                        let exec = h.contains_key("args");
                        let interpreter_command = if cfg!(windows) && asset.target == "CODEX" {
                            h.get("commandWindows")
                                .and_then(Value::as_str)
                                .unwrap_or(command)
                        } else {
                            command
                        };
                        let first = if exec {
                            interpreter_command
                        } else if asset.target == "CODEX"
                            && interpreter_command.starts_with(['"', '\''])
                        {
                            let quote = interpreter_command.chars().next().unwrap();
                            interpreter_command[1..].split(quote).next().unwrap_or("")
                        } else {
                            interpreter_command.split_whitespace().next().unwrap_or("")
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
                        if asset.target == "CODEX"
                            && let Some(windows) = h.get_mut("commandWindows")
                        {
                            *windows = Value::String(
                                windows.as_str().unwrap().replace("{{dir}}", &replacement),
                            );
                        }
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

const COMMON_EVENTS: [&str; 12] = [
    "SessionStart",
    "SessionEnd",
    "UserPromptSubmit",
    "PreToolUse",
    "PostToolUse",
    "PermissionRequest",
    "SubagentStart",
    "SubagentStop",
    "PreCompact",
    "PostCompact",
    "Stop",
    "Interrupt",
];

fn select(assets: &[Asset], target: Target) -> Vec<&Asset> {
    assets
        .iter()
        .filter(|a| {
            a.target == target.name()
                || (a.target == "COMMON"
                    && !assets
                        .iter()
                        .any(|s| s.target == target.name() && s.name == a.name))
        })
        .collect()
}

fn validate_common(asset: &Asset) -> Result<()> {
    let spec = asset
        .files
        .iter()
        .find(|f| f.path == "hooks.json")
        .ok_or("missing hooks.json")?;
    let data: Value = serde_json::from_str(&spec.content)?;
    let events = data.as_object().ok_or("hooks.json must be an object")?;
    for (event, groups) in events {
        let invalid = |path: &str| format!("invalid hook: {event}{path}");
        if !COMMON_EVENTS.contains(&event.as_str()) {
            return Err(invalid("").into());
        }
        for (i, group) in groups.as_array().into_iter().flatten().enumerate() {
            let Some(group) = group.as_object() else {
                continue;
            };
            if let Some(key) = group
                .keys()
                .find(|k| !matches!(k.as_str(), "matcher" | "hooks"))
            {
                return Err(invalid(&format!("[{i}].{key}")).into());
            }
            for (j, hook) in group
                .get("hooks")
                .and_then(Value::as_array)
                .into_iter()
                .flatten()
                .enumerate()
            {
                let Some(hook) = hook.as_object() else {
                    continue;
                };
                let at = format!("[{i}].hooks[{j}]");
                if let Some(key) = hook.keys().find(|k| {
                    !matches!(
                        k.as_str(),
                        "type" | "command" | "timeout" | "statusMessage" | "async"
                    )
                }) {
                    return Err(invalid(&format!("{at}.{key}")).into());
                }
                if hook.get("type").and_then(Value::as_str) != Some("command") {
                    return Err(invalid(&format!("{at}.type")).into());
                }
                if !hook.get("command").is_some_and(Value::is_string) {
                    return Err(invalid(&format!("{at}.command")).into());
                }
                if hook
                    .get("timeout")
                    .is_some_and(|v| !v.as_u64().is_some_and(|n| n > 0))
                {
                    return Err(invalid(&format!("{at}.timeout")).into());
                }
            }
        }
    }
    Ok(())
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
fn warn_missing(
    settings: &Value,
    settings_path: &Path,
    groups: &[(String, Value)],
    reporter: &mut dyn Reporter,
) {
    for (event, group) in groups {
        if !contains(settings, event, group) {
            let matcher = group
                .get("matcher")
                .and_then(Value::as_str)
                .unwrap_or("(none)");
            reporter.message(&format!("Warning: recorded group changed or missing; left untouched: event {event}, matcher {matcher}. Remove it from {} manually if needed.", settings_path.display()));
        }
    }
}
fn references_path(value: &Value, path: &str) -> bool {
    match value {
        Value::String(s) => s.contains(path) || s.replace(['"', '\''], "").contains(path),
        Value::Array(items) => items.iter().any(|item| references_path(item, path)),
        Value::Object(items) => items.values().any(|item| references_path(item, path)),
        _ => false,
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
    target: Target,
    assets: &[Asset],
    state_path: &Path,
    state: &mut State,
    force: bool,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    let settings_path = config.join(target.settings());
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
    let selected = select(assets, target);
    let desired: BTreeSet<_> = selected.iter().map(|a| a.name.clone()).collect();
    for asset in selected {
        let dir = hook_dir(config, &asset.name);
        let parsed = if asset.target == "COMMON" {
            validate_common(asset).and_then(|()| {
                parse(
                    &Asset {
                        target: target.name().into(),
                        ..asset.clone()
                    },
                    &dir,
                )
            })
        } else {
            parse(asset, &dir)
        };
        let incoming = match parsed {
            Ok(v) => v,
            Err(e) => {
                let label = if e.to_string().starts_with("interpreter not found:") {
                    "Warning"
                } else {
                    "Error"
                };
                if label == "Warning" {
                    reporter.outcome(sync::Outcome::Failed);
                }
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
        changes.push(("Notice".into(), target.notice().into()));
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
                warn_missing(&settings, &settings_path, &old.groups, reporter);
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
        reporter.outcome(if old.is_some() {
            sync::Outcome::Updated
        } else {
            sync::Outcome::Installed
        });
        reporter.message(&format!(
            "{}: {}",
            if old.is_some() {
                "Updated"
            } else {
                "Installed"
            },
            asset.name
        ));
        if target == Target::Codex {
            reporter.message(target.notice());
        }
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
            warn_missing(&settings, &settings_path, &old.groups, reporter);
        }
        remove_groups(&mut settings, &old.groups);
        write_settings(&settings_path, &settings)?;
        for file in old.files.keys() {
            let path = dir.join(file);
            #[cfg(windows)]
            let reference_path = path.to_string_lossy().replace('\\', "/");
            #[cfg(not(windows))]
            let reference_path = path.to_string_lossy();
            if path.exists()
                && settings
                    .get("hooks")
                    .is_some_and(|hooks| references_path(hooks, &reference_path))
            {
                reporter.message(&format!(
                    "Warning: a preserved hook references the script being removed: {}",
                    path.display()
                ));
            }
            if path.exists() {
                fs::remove_file(path)?;
            }
        }
        let _ = fs::remove_dir(&dir);
        let _ = fs::remove_dir(config.join("hooks").join("omnia"));
        if let Some(entries) = state.hooks.get_mut(&key) {
            entries.remove(&name);
            if entries.is_empty() {
                state.hooks.remove(&key);
            }
        }
        save_state(state_path, state)?;
        reporter.outcome(sync::Outcome::Removed);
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
        approvals: Vec<Vec<(String, String)>>,
    }
    impl Reporter for Report {
        fn message(&mut self, message: &str) {
            self.messages.push(message.into());
        }
        fn approve(&mut self, _: &str, changes: &[(String, String)]) -> bool {
            self.approvals.push(changes.to_vec());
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
            Target::Claude,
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
            Target::Claude,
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
            Target::Claude,
            std::slice::from_ref(&b),
            &state_path,
            &mut state,
            true,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "new");
        apply(
            &config,
            Target::Claude,
            &[],
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert!(!script.exists());
        assert!(!config.join("hooks/omnia").exists());
        assert!(report.messages.iter().any(|m| m == "Updated: guard"));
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
            Target::Claude,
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
            Target::Claude,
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
        apply(
            config,
            Target::Claude,
            &[a],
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
            Target::Claude,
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
            Target::Claude,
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
            Target::Claude,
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
        apply(
            config,
            Target::Claude,
            &[],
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
        assert!(state.hooks.is_empty());
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("preserved hook references the script being removed"))
        );
    }
    #[test]
    fn codex_install_update_conflict_force_delete_and_notices() {
        let tmp = tempfile::tempdir().unwrap();
        let config = tmp.path().join("codex home");
        fs::create_dir(&config).unwrap();
        let settings = config.join("hooks.json");
        let original = json!({"description":"사용자 설정", "hooks":{"PreToolUse":[{"matcher":"user", "hooks":[{"type":"command","command":"cargo"}]}]}});
        fs::write(&settings, serde_json::to_vec(&original).unwrap()).unwrap();
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let mut report = Report::default();
        let mut a = asset("cargo {{dir}}/guard.py");
        a.target = "CODEX".into();
        apply(
            &config,
            Target::Codex,
            &[a.clone()],
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        let installed = read_settings(&settings).unwrap();
        assert_eq!(installed["description"], original["description"]);
        assert_eq!(
            installed["hooks"]["PreToolUse"][0],
            original["hooks"]["PreToolUse"][0]
        );
        assert_eq!(
            installed["hooks"]["PreToolUse"].as_array().unwrap().len(),
            2
        );
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("Approve hooks in Codex using /hooks before they can run"))
        );
        assert!(
            report.approvals[0]
                .iter()
                .any(|(_, m)| m.contains("Approve hooks in Codex using /hooks before they can run"))
        );
        let script = config.join("hooks/omnia/guard/guard.py");
        a.files[1].content = "new".into();
        apply(
            &config,
            Target::Codex,
            &[a.clone()],
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "new");
        fs::write(&script, "local").unwrap();
        a.files[1].content = "newer".into();
        apply(
            &config,
            Target::Codex,
            &[a.clone()],
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "local");
        apply(
            &config,
            Target::Codex,
            &[a],
            &state_path,
            &mut state,
            true,
            &mut report,
        )
        .unwrap();
        assert_eq!(fs::read_to_string(&script).unwrap(), "newer");
        apply(
            &config,
            Target::Codex,
            &[],
            &state_path,
            &mut state,
            false,
            &mut report,
        )
        .unwrap();
        assert_eq!(read_settings(&settings).unwrap(), original);
        assert!(!script.exists());
    }

    #[test]
    fn codex_validation_and_windows_substitution() {
        let mut a = asset("cargo {{dir}}/guard.py");
        a.target = "CODEX".into();
        let dir = Path::new("/space path/hook");
        for hook in [
            json!({"type":"prompt","prompt":"x"}),
            json!({"type":"command","command":"cargo","args":[]}),
            json!({"type":"command","command":"cargo","timeout":1.5}),
            json!({"type":"command","command":"cargo","timeout":-1}),
        ] {
            a.files[0].content = json!({"PreToolUse":[{"hooks":[hook]}]}).to_string();
            assert!(parse(&a, dir).is_err());
        }
        a.files[0].content =
            json!({"Unknown":[{"hooks":[{"type":"command","command":"cargo"}]}]}).to_string();
        assert!(parse(&a, dir).is_err());
        a.files[0].content = json!({"PreToolUse":[{"hooks":[{"type":"command","command":"cargo {{dir}}/guard.py", "commandWindows":"cargo {{dir}}/guard.py", "timeout":0}]}]}).to_string();
        let parsed = parse(&a, dir).unwrap();
        let expected = format!("cargo \"{}\"/guard.py", render_dir(dir).unwrap());
        assert_eq!(parsed.groups[0].1["hooks"][0]["command"], expected);
        assert_eq!(parsed.groups[0].1["hooks"][0]["commandWindows"], expected);
    }

    #[test]
    fn targets_write_only_their_own_files() {
        use crate::sync::Handler as _;
        let tmp = tempfile::tempdir().unwrap();
        let claude = tmp.path().join("claude");
        let codex = tmp.path().join("codex");
        fs::create_dir(&claude).unwrap();
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: Some(claude.clone()),
            codex: Some(codex.clone()),
        };
        let a = asset("cargo {{dir}}/guard.py");
        let mut b = a.clone();
        b.target = "CODEX".into();
        b.name = "codex-guard".into();
        handler
            .prepare(&[a, b])
            .unwrap()
            .apply(
                &tmp.path().join("state.json"),
                &mut State::default(),
                false,
                &mut Report::default(),
            )
            .unwrap();
        assert!(claude.join("hooks/omnia/guard/guard.py").exists());
        assert!(!claude.join("hooks/omnia/codex-guard").exists());
        assert!(codex.join("hooks/omnia/codex-guard/guard.py").exists());
        assert!(!codex.join("hooks/omnia/guard").exists());
        assert!(claude.join("settings.json").exists());
        assert!(codex.join("hooks.json").exists());
    }

    fn common(name: &str, script: &str) -> Asset {
        let mut a = asset("cargo {{dir}}/guard.py");
        a.name = name.into();
        a.target = "COMMON".into();
        a.files[1].content = script.into();
        a
    }
    fn run(handler: &Handler, assets: &[Asset], state_path: &Path, state: &mut State) -> Report {
        use crate::sync::Handler as _;
        let mut report = Report::default();
        handler
            .prepare(assets)
            .unwrap()
            .apply(state_path, state, false, &mut report)
            .unwrap();
        report
    }
    fn group_count(settings: &Path) -> usize {
        read_settings(settings).unwrap()["hooks"]["PreToolUse"]
            .as_array()
            .unwrap()
            .len()
    }

    #[test]
    fn common_hook_installs_to_both_tools() {
        let tmp = tempfile::tempdir().unwrap();
        let claude = tmp.path().join("claude home");
        let codex = tmp.path().join("codex home");
        fs::create_dir(&claude).unwrap();
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: Some(claude.clone()),
            codex: Some(codex.clone()),
        };
        let mut state = State::default();
        let report = run(
            &handler,
            &[common("guard", "one")],
            &tmp.path().join("state.json"),
            &mut state,
        );
        for (config, settings) in [(&claude, "settings.json"), (&codex, "hooks.json")] {
            let value = read_settings(&config.join(settings)).unwrap();
            let command = value["hooks"]["PreToolUse"][0]["hooks"][0]["command"]
                .as_str()
                .unwrap();
            assert!(command.contains(&format!(
                "\"{}\"",
                render_dir(&config.join("hooks/omnia/guard")).unwrap()
            )));
            assert!(config.join("hooks/omnia/guard/guard.py").exists());
            assert_eq!(state.hooks.len(), 2);
            assert!(
                state
                    .hooks
                    .contains_key(config.join(settings).to_str().unwrap())
            );
        }
        assert!(report.messages.iter().any(|m| m.contains("/hooks")));
        assert!(!report.messages.iter().any(|m| m.contains("Unsupported")));
    }

    #[test]
    fn common_hook_installs_to_the_only_detected_tool() {
        let tmp = tempfile::tempdir().unwrap();
        let codex = tmp.path().join("codex");
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: None,
            codex: Some(codex.clone()),
        };
        run(
            &handler,
            &[common("guard", "one")],
            &tmp.path().join("state.json"),
            &mut State::default(),
        );
        assert!(codex.join("hooks.json").exists());
        assert!(codex.join("hooks/omnia/guard/guard.py").exists());
        assert!(!tmp.path().join("claude").exists());
    }

    #[test]
    fn tool_specific_hook_wins_over_common_with_same_name() {
        let tmp = tempfile::tempdir().unwrap();
        let claude = tmp.path().join("claude");
        let codex = tmp.path().join("codex");
        fs::create_dir(&claude).unwrap();
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: Some(claude.clone()),
            codex: Some(codex.clone()),
        };
        let mut specific = common("guard", "codex only");
        specific.target = "CODEX".into();
        run(
            &handler,
            &[common("guard", "shared"), specific],
            &tmp.path().join("state.json"),
            &mut State::default(),
        );
        let read = |config: &Path| fs::read_to_string(config.join("hooks/omnia/guard/guard.py"));
        assert_eq!(read(&claude).unwrap(), "shared");
        assert_eq!(read(&codex).unwrap(), "codex only");
        assert_eq!(group_count(&codex.join("hooks.json")), 1);
    }

    #[test]
    fn adding_or_removing_specific_hook_switches_the_installed_one() {
        let tmp = tempfile::tempdir().unwrap();
        let codex = tmp.path().join("codex");
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: None,
            codex: Some(codex.clone()),
        };
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let shared = common("guard", "shared");
        let mut specific = common("guard", "codex only");
        specific.target = "CODEX".into();
        specific.files.push(AssetFile {
            path: "extra.py".into(),
            content: "extra".into(),
        });
        let script = codex.join("hooks/omnia/guard/guard.py");
        let extra = codex.join("hooks/omnia/guard/extra.py");
        let settings = codex.join("hooks.json");

        run(
            &handler,
            std::slice::from_ref(&shared),
            &state_path,
            &mut state,
        );
        assert_eq!(fs::read_to_string(&script).unwrap(), "shared");
        assert!(!extra.exists());

        run(
            &handler,
            &[shared.clone(), specific.clone()],
            &state_path,
            &mut state,
        );
        assert_eq!(fs::read_to_string(&script).unwrap(), "codex only");
        assert!(extra.exists());
        assert_eq!(group_count(&settings), 1);

        run(&handler, &[shared], &state_path, &mut state);
        assert_eq!(fs::read_to_string(&script).unwrap(), "shared");
        assert!(!extra.exists());
        assert_eq!(group_count(&settings), 1);
        assert_eq!(state.hooks.values().next().unwrap().len(), 1);

        run(&handler, &[], &state_path, &mut state);
        assert!(!codex.join("hooks/omnia").exists());
        assert!(state.hooks.is_empty());
    }

    #[test]
    fn common_hook_outside_intersection_is_skipped() {
        let tmp = tempfile::tempdir().unwrap();
        let claude = tmp.path().join("claude");
        let codex = tmp.path().join("codex");
        fs::create_dir(&claude).unwrap();
        fs::create_dir(&codex).unwrap();
        let handler = Handler {
            claude: Some(claude.clone()),
            codex: Some(codex.clone()),
        };
        let invalid = [
            json!({"PreModelRequest":[{"hooks":[{"type":"command","command":"cargo"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"prompt","prompt":"x"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","args":[]}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","shell":"bash"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","if":"x"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","commandWindows":"x"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","onFailure":"block"}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","timeout":0}]}]}),
            json!({"Stop":[{"hooks":[{"type":"command","command":"cargo","timeout":1.5}]}]}),
            json!({"Stop":[{"extra":1,"hooks":[{"type":"command","command":"cargo"}]}]}),
        ];
        let mut assets = vec![common("good", "ok")];
        for (i, spec) in invalid.into_iter().enumerate() {
            let mut a = common(&format!("bad{i}"), "x");
            a.files[0].content = spec.to_string();
            assets.push(a);
        }
        let report = run(
            &handler,
            &assets,
            &tmp.path().join("state.json"),
            &mut State::default(),
        );
        for config in [&claude, &codex] {
            assert!(config.join("hooks/omnia/good").exists());
            assert!(!config.join("hooks/omnia/bad0").exists());
        }
        assert_eq!(
            report
                .messages
                .iter()
                .filter(|m| m.starts_with("Error: bad") && m.contains("invalid hook"))
                .count(),
            20
        );
        assert!(
            read_settings(&claude.join("settings.json")).unwrap()["hooks"]
                .as_object()
                .unwrap()
                .keys()
                .eq(["PreToolUse"])
        );
    }

    #[test]
    fn unsupported_target_message_excludes_common() {
        let tmp = tempfile::tempdir().unwrap();
        let claude = tmp.path().join("claude");
        fs::create_dir(&claude).unwrap();
        let handler = Handler {
            claude: Some(claude),
            codex: None,
        };
        let mut other = common("other", "x");
        other.target = "GEMINI".into();
        let report = run(
            &handler,
            &[common("guard", "x"), other],
            &tmp.path().join("state.json"),
            &mut State::default(),
        );
        let unsupported: Vec<_> = report
            .messages
            .iter()
            .filter(|m| m.starts_with("Unsupported hook target"))
            .collect();
        assert_eq!(unsupported, ["Unsupported hook target: GEMINI"]);
    }

    #[cfg(windows)]
    #[test]
    fn codex_windows_command_selects_interpreter_and_normalizes_paths() {
        let mut a = asset("missing-unix-interpreter");
        a.target = "CODEX".into();
        a.files[0].content = json!({"PreToolUse":[{"hooks":[{"type":"command","command":"missing-unix-interpreter {{dir}}/guard.py", "commandWindows":"cargo {{dir}}/guard.py"}]}]}).to_string();
        let native = Path::new(r"C:\Program Files\Codex\hooks\omnia\guard");
        let mixed = Path::new(r"C:\Program Files\Codex\hooks/omnia/guard");
        let groups = parse(&a, native).unwrap().groups;
        assert_eq!(groups, parse(&a, mixed).unwrap().groups);
        assert_eq!(
            groups[0].1["hooks"][0]["commandWindows"],
            "cargo \"C:/Program Files/Codex/hooks/omnia/guard\"/guard.py"
        );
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
