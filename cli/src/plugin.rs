use crate::sync::{self, Asset, PluginState, Reporter, Result, State, save_state};
use serde::Deserialize;
use serde_json::Value;
use std::{
    collections::{BTreeMap, BTreeSet},
    io,
    path::{Path, PathBuf},
    process::Command,
};

pub struct Handler {
    tools: Vec<(&'static str, PathBuf)>,
    runner: Box<dyn Runner>,
}
impl Handler {
    pub fn new(tools: Vec<(&'static str, PathBuf)>) -> Self {
        Self {
            tools,
            runner: Box::new(SystemRunner),
        }
    }
}
trait Runner {
    fn run(&self, tool: &str, args: &[String]) -> io::Result<Output>;
}
struct Output {
    ok: bool,
    stdout: String,
    stderr: String,
}
struct SystemRunner;
impl Runner for SystemRunner {
    fn run(&self, tool: &str, args: &[String]) -> io::Result<Output> {
        let executable =
            which::which(tool).map_err(|e| io::Error::new(io::ErrorKind::NotFound, e))?;
        let output = Command::new(executable).args(args).output()?;
        Ok(Output {
            ok: output.status.success(),
            stdout: String::from_utf8_lossy(&output.stdout).into_owned(),
            stderr: String::from_utf8_lossy(&output.stderr).into_owned(),
        })
    }
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Spec {
    marketplace: Market,
    plugin: String,
}
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
struct Market {
    name: String,
    source: String,
}
fn valid_name(s: &str) -> bool {
    !s.is_empty()
        && !s
            .chars()
            .any(|c| c == '@' || c.is_whitespace() || c.is_control())
}
fn valid_source(s: &str) -> bool {
    if s.chars().any(|c| c.is_whitespace() || c.is_control()) {
        return false;
    }
    let mut parts = s.split('#');
    let base = parts.next().unwrap_or("");
    if parts.next().is_some_and(str::is_empty) || parts.next().is_some() {
        return false;
    }
    if base.starts_with("https://") || base.starts_with("ssh://") {
        return reqwest::Url::parse(base).is_ok_and(|u| u.host_str().is_some());
    }
    if let Some((host, path)) = base.split_once(':') {
        return host.strip_prefix("git@").is_some_and(|h| !h.is_empty()) && !path.is_empty();
    }
    let p: Vec<_> = base.split('/').collect();
    p.len() == 2 && p.iter().all(|s| !s.is_empty() && *s != "." && *s != "..")
}
fn parse(asset: &Asset) -> Result<Spec> {
    sync::validate(asset)?;
    if asset.files.len() != 1 || asset.files[0].path != "plugin.json" {
        return Err("expected one plugin.json file".into());
    }
    let spec: Spec = serde_json::from_str(&asset.files[0].content)?;
    if !valid_name(&spec.plugin)
        || !valid_name(&spec.marketplace.name)
        || !valid_source(&spec.marketplace.source)
    {
        return Err("invalid plugin name, marketplace name or source".into());
    }
    Ok(spec)
}
impl sync::Handler for Handler {
    fn kind(&self) -> &'static str {
        "PLUGIN"
    }
    fn prepare(&self, assets: &[Asset]) -> Result<Box<dyn sync::Prepared + '_>> {
        Ok(Box::new(Plan {
            handler: self,
            assets: assets
                .iter()
                .filter(|a| a.kind == "PLUGIN")
                .cloned()
                .collect(),
        }))
    }
}
struct Plan<'a> {
    handler: &'a Handler,
    assets: Vec<Asset>,
}
impl sync::Prepared for Plan<'_> {
    fn apply(
        self: Box<Self>,
        path: &Path,
        state: &mut State,
        _: bool,
        reporter: &mut dyn Reporter,
    ) -> Result<()> {
        for a in &self.assets {
            if !matches!(a.target.as_str(), "COMMON" | "CLAUDE_CODE" | "CODEX") {
                reporter.message(&format!("Unsupported plugin target: {}", a.target));
            }
        }
        for (target, config) in &self.handler.tools {
            apply_tool(
                target,
                config,
                &self.assets,
                path,
                state,
                self.handler.runner.as_ref(),
                reporter,
            )?;
        }
        Ok(())
    }
}
fn command(runner: &dyn Runner, tool: &str, args: &[&str]) -> std::result::Result<String, String> {
    let args = args.iter().map(|s| (*s).to_owned()).collect::<Vec<_>>();
    match runner.run(tool, &args) {
        Ok(o) if o.ok => Ok(o.stdout),
        Ok(o) => Err(if o.stderr.trim().is_empty() {
            o.stdout.trim().to_owned()
        } else {
            o.stderr.trim().to_owned()
        }),
        Err(e) => Err(e.to_string()),
    }
}
fn json_output(s: &str) -> Result<Value> {
    serde_json::from_str(s)
        .or_else(|_| {
            s.lines()
                .rev()
                .find_map(|l| serde_json::from_str(l).ok())
                .ok_or_else(|| {
                    serde_json::Error::io(io::Error::new(
                        io::ErrorKind::InvalidData,
                        "invalid JSON output",
                    ))
                })
        })
        .map_err(Into::into)
}
fn list(
    runner: &dyn Runner,
    tool: &str,
    marketplace: bool,
) -> std::result::Result<BTreeSet<String>, String> {
    let args: &[&str] = if marketplace {
        &["plugin", "marketplace", "list", "--json"]
    } else {
        &["plugin", "list", "--json"]
    };
    let output = command(runner, tool, args)?;
    let json = json_output(&output).map_err(|e| e.to_string())?;
    let items = if let Some(a) = json.as_array() {
        a
    } else {
        json.get(if marketplace {
            "marketplaces"
        } else {
            "installed"
        })
        .and_then(Value::as_array)
        .ok_or("unexpected list output")?
    };
    items
        .iter()
        .map(|v| {
            v.as_str()
                .or_else(|| v.get("pluginId").and_then(Value::as_str))
                .or_else(|| {
                    v.get(if marketplace { "name" } else { "id" })
                        .and_then(Value::as_str)
                })
                .map(str::to_owned)
                .ok_or_else(|| "unexpected list item".to_owned())
        })
        .collect()
}
fn error(reporter: &mut dyn Reporter, what: &str, err: &str) {
    reporter.message(&format!(
        "Error: {what}: {}",
        err.lines().take(3).collect::<Vec<_>>().join(" ")
    ));
}
fn remove_plugin(runner: &dyn Runner, tool: &str, id: &str) -> std::result::Result<String, String> {
    if tool == "claude" {
        command(
            runner,
            tool,
            &["plugin", "uninstall", id, "-s", "user", "-y", "--json"],
        )
    } else {
        command(runner, tool, &["plugin", "remove", id, "--json"])
    }
}
fn remove_market(
    runner: &dyn Runner,
    tool: &str,
    name: &str,
) -> std::result::Result<String, String> {
    command(runner, tool, &["plugin", "marketplace", "remove", name])
}
fn cleanup(
    runner: &dyn Runner,
    tool: &str,
    key: &str,
    market: &str,
    state: &mut State,
    path: &Path,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    if !state
        .plugin_marketplaces
        .get(key)
        .is_some_and(|m| m.contains(market))
        || state
            .plugins
            .get(key)
            .is_some_and(|p| p.values().any(|p| p.marketplace == market))
    {
        return Ok(());
    }
    let installed = match list(runner, tool, false) {
        Ok(v) => v,
        Err(e) => {
            error(reporter, market, &e);
            return Ok(());
        }
    };
    if installed
        .iter()
        .any(|id| id.rsplit_once('@').is_some_and(|(_, m)| m == market))
    {
        return Ok(());
    }
    let markets = match list(runner, tool, true) {
        Ok(v) => v,
        Err(e) => {
            error(reporter, market, &e);
            return Ok(());
        }
    };
    if markets.contains(market)
        && let Err(e) = remove_market(runner, tool, market)
    {
        error(reporter, market, &e);
        return Ok(());
    }
    if let Some(m) = state.plugin_marketplaces.get_mut(key) {
        m.remove(market);
    }
    save_state(path, state)?;
    Ok(())
}
fn notice_user_plugin(
    key: &str,
    name: &str,
    id: &str,
    path: &Path,
    state: &mut State,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    let notices = state.plugin_user_notices.entry(key.to_owned()).or_default();
    if notices.get(name).is_none_or(|value| value != id) {
        reporter.message(&format!("{id}: already installed by user; not managed"));
        notices.insert(name.to_owned(), id.to_owned());
        save_state(path, state)?;
    }
    Ok(())
}

fn apply_tool(
    target: &str,
    config: &Path,
    assets: &[Asset],
    path: &Path,
    state: &mut State,
    runner: &dyn Runner,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    let tool = if target == "CLAUDE_CODE" {
        "claude"
    } else {
        "codex"
    };
    let key = format!("{target}:{}", config.display());
    let mut by_name: BTreeMap<&str, &Asset> = BTreeMap::new();
    for a in assets {
        if a.target == "COMMON" {
            by_name.entry(a.name.as_str()).or_insert(a);
        } else if a.target == target {
            by_name.insert(a.name.as_str(), a);
        }
    }
    let selected: Vec<_> = by_name.into_values().collect();
    if selected.is_empty()
        && !state.plugins.contains_key(&key)
        && !state.plugin_marketplaces.contains_key(&key)
    {
        return Ok(());
    }
    let mut markets = match list(runner, tool, true) {
        Ok(v) => v,
        Err(e) => {
            reporter.message(&format!(
                "Error: {tool} plugin commands are not available; skipped ({e})"
            ));
            return Ok(());
        }
    };
    let mut installed = match list(runner, tool, false) {
        Ok(v) => v,
        Err(e) => {
            reporter.message(&format!(
                "Error: {tool} plugin commands are not available; skipped ({e})"
            ));
            return Ok(());
        }
    };
    let desired: BTreeSet<_> = selected.iter().map(|a| a.name.clone()).collect();
    if let Some(notices) = state.plugin_user_notices.get_mut(&key) {
        let old_len = notices.len();
        notices.retain(|name, _| desired.contains(name));
        if notices.len() != old_len {
            save_state(path, state)?;
        }
    }
    let mut changed = false;
    for asset in selected {
        let spec = match parse(asset) {
            Ok(v) => v,
            Err(e) => {
                error(reporter, &asset.name, &e.to_string());
                continue;
            }
        };
        let id = format!("{}@{}", spec.plugin, spec.marketplace.name);
        let new = PluginState {
            id: id.clone(),
            marketplace: spec.marketplace.name.clone(),
            source: spec.marketplace.source.clone(),
        };
        let old = state
            .plugins
            .get(&key)
            .and_then(|v| v.get(&asset.name))
            .cloned();
        if old.as_ref() == Some(&new) && installed.contains(&id) {
            continue;
        }
        if old.is_none() && installed.contains(&id) {
            notice_user_plugin(&key, &asset.name, &id, path, state, reporter)?;
            continue;
        }
        let changes = vec![("Tool".into(), target.into()), ("Plugin".into(), id.clone()), ("Marketplace source".into(), new.source.clone()), ("Notice".into(), "Plugins may contain hooks, MCP servers, and commands, and will be installed without further confirmation".into())];
        if !reporter.approve(&asset.name, &changes) {
            reporter.message(&format!("Pending approval: {}", asset.name));
            continue;
        }
        if let Some(old) = &old
            && old != &new
        {
            let source_changed = old.marketplace == new.marketplace && old.source != new.source;
            let owned = state
                .plugin_marketplaces
                .get(&key)
                .is_some_and(|m| m.contains(&old.marketplace));
            let used_by_others = installed.iter().any(|id| {
                id != &old.id
                    && id
                        .rsplit_once('@')
                        .is_some_and(|(_, m)| m == old.marketplace)
            }) || state.plugins.get(&key).is_some_and(|entries| {
                entries.iter().any(|(name, plugin)| {
                    name != &asset.name && plugin.marketplace == old.marketplace
                })
            });
            if source_changed && markets.contains(&old.marketplace) && (!owned || used_by_others) {
                reporter.message(&format!(
                    "Conflict: marketplace {} is in use",
                    old.marketplace
                ));
                continue;
            }
            if installed.contains(&old.id) {
                if let Err(e) = remove_plugin(runner, tool, &old.id) {
                    error(reporter, &old.id, &e);
                    continue;
                }
                installed.remove(&old.id);
                changed = true;
                reporter.outcome(sync::Outcome::Removed);
                reporter.message(&format!("Removed: {}", old.id));
            }
            state.plugins.get_mut(&key).unwrap().remove(&asset.name);
            save_state(path, state)?;
            cleanup(runner, tool, &key, &old.marketplace, state, path, reporter)?;
            markets = match list(runner, tool, true) {
                Ok(v) => v,
                Err(e) => {
                    error(reporter, &old.marketplace, &e);
                    continue;
                }
            };
            if old.marketplace == new.marketplace
                && old.source != new.source
                && markets.contains(&new.marketplace)
            {
                reporter.message(&format!(
                    "Conflict: marketplace {} still exists with its previous source",
                    new.marketplace
                ));
                continue;
            }
        }
        if installed.contains(&id) && old.as_ref() != Some(&new) {
            notice_user_plugin(&key, &asset.name, &id, path, state, reporter)?;
            continue;
        }
        if !markets.contains(&new.marketplace) {
            let result = if tool == "claude" {
                command(
                    runner,
                    tool,
                    &[
                        "plugin",
                        "marketplace",
                        "add",
                        &new.source,
                        "--scope",
                        "user",
                        "--json",
                    ],
                )
            } else {
                let (source, reference) = new
                    .source
                    .split_once('#')
                    .map_or((new.source.as_str(), None), |(s, r)| (s, Some(r)));
                let mut args = vec!["plugin", "marketplace", "add", source];
                if let Some(r) = reference {
                    args.extend(["--ref", r]);
                }
                command(runner, tool, &args)
            };
            if let Err(e) = result {
                error(reporter, &id, &e);
                continue;
            }
            let after = match list(runner, tool, true) {
                Ok(v) => v,
                Err(e) => {
                    error(reporter, &id, &e);
                    continue;
                }
            };
            let added: Vec<_> = after.difference(&markets).cloned().collect();
            if !after.contains(&new.marketplace) || added.len() != 1 || added[0] != new.marketplace
            {
                error(reporter, &id, "marketplace name does not match");
                for name in added {
                    if let Err(e) = remove_market(runner, tool, &name) {
                        error(reporter, &name, &e);
                    }
                }
                markets = list(runner, tool, true).unwrap_or(after);
                continue;
            }
            markets = after;
            state
                .plugin_marketplaces
                .entry(key.clone())
                .or_default()
                .insert(new.marketplace.clone());
            save_state(path, state)?;
        }
        let result = if tool == "claude" {
            command(
                runner,
                tool,
                &["plugin", "install", &id, "-s", "user", "-y", "--json"],
            )
        } else {
            command(runner, tool, &["plugin", "add", &id, "--json"])
        };
        if let Err(e) = result {
            error(reporter, &id, &e);
            continue;
        }
        installed.insert(id.clone());
        state
            .plugins
            .entry(key.clone())
            .or_default()
            .insert(asset.name.clone(), new);
        save_state(path, state)?;
        changed = true;
        reporter.outcome(if old.is_some() {
            sync::Outcome::Updated
        } else {
            sync::Outcome::Installed
        });
        reporter.message(&format!(
            "{}: {id}",
            if old.is_some() {
                "Updated"
            } else {
                "Installed"
            }
        ));
    }
    let previous: BTreeMap<_, _> = state.plugins.get(&key).cloned().unwrap_or_default();
    for (name, old) in previous {
        if desired.contains(&name) {
            continue;
        }
        if installed.contains(&old.id) {
            if let Err(e) = remove_plugin(runner, tool, &old.id) {
                error(reporter, &old.id, &e);
                continue;
            }
            installed.remove(&old.id);
            changed = true;
            reporter.outcome(sync::Outcome::Removed);
            reporter.message(&format!("Removed: {}", old.id));
        }
        state.plugins.get_mut(&key).unwrap().remove(&name);
        save_state(path, state)?;
    }
    let owned = state
        .plugin_marketplaces
        .get(&key)
        .cloned()
        .unwrap_or_default();
    for market in owned {
        cleanup(runner, tool, &key, &market, state, path, reporter)?;
    }
    if changed {
        reporter.message(if tool == "claude" {
            "Run /reload-plugins or start a new session"
        } else {
            "Start a new session; bundled hooks need approval in /hooks"
        });
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::sync::AssetFile;
    use serde_json::json;
    use std::{cell::RefCell, rc::Rc};
    impl Runner for Rc<Fake> {
        fn run(&self, tool: &str, args: &[String]) -> io::Result<Output> {
            self.as_ref().run(tool, args)
        }
    }
    #[derive(Default)]
    struct Fake {
        markets: RefCell<BTreeMap<String, BTreeSet<String>>>,
        installed: RefCell<BTreeMap<String, BTreeSet<String>>>,
        calls: RefCell<Vec<String>>,
        fail: RefCell<String>,
    }
    impl Runner for Fake {
        fn run(&self, tool: &str, args: &[String]) -> io::Result<Output> {
            let call = format!("{tool} {}", args.join(" "));
            self.calls.borrow_mut().push(call.clone());
            if self.fail.borrow().as_str() == "missing" {
                return Err(io::ErrorKind::NotFound.into());
            }
            if !self.fail.borrow().is_empty() && call.contains(self.fail.borrow().as_str()) {
                return Ok(Output {
                    ok: false,
                    stdout: String::new(),
                    stderr: "failure".into(),
                });
            }
            let mut markets = self.markets.borrow_mut();
            let mut installed = self.installed.borrow_mut();
            let m = markets.entry(tool.into()).or_default();
            let p = installed.entry(tool.into()).or_default();
            let a: Vec<_> = args.iter().map(String::as_str).collect();
            let output = match a.as_slice() {
                ["plugin", "marketplace", "list", ..] => {
                    json!({"marketplaces":m.iter().map(|n|json!({"name":n})).collect::<Vec<_>>()})
                }
                ["plugin", "list", ..] => {
                    json!({"installed":p.iter().map(|id|json!({"pluginId":id})).collect::<Vec<_>>()})
                }
                ["plugin", "marketplace", "add", ..] => {
                    m.insert("market".into());
                    json!({})
                }
                ["plugin", "marketplace", "remove", name, ..] => {
                    m.remove(*name);
                    json!({})
                }
                ["plugin", "install" | "add", id, ..] => {
                    p.insert((*id).into());
                    json!({})
                }
                ["plugin", "uninstall" | "remove", id, ..] => {
                    p.remove(*id);
                    json!({})
                }
                _ => panic!("unexpected command {call}"),
            };
            Ok(Output {
                ok: true,
                stdout: output.to_string(),
                stderr: String::new(),
            })
        }
    }
    #[derive(Default)]
    struct Report {
        deny: bool,
        messages: Vec<String>,
    }
    impl Reporter for Report {
        fn message(&mut self, s: &str) {
            self.messages.push(s.into());
        }
        fn approve(&mut self, _: &str, _: &[(String, String)]) -> bool {
            !self.deny
        }
    }
    fn asset(target: &str, plugin: &str) -> Asset {
        Asset { kind:"PLUGIN".into(), target:target.into(), name:"asset".into(), version:1, files:vec![AssetFile { path:"plugin.json".into(), content:json!({"marketplace":{"name":"market","source":"owner/repo#main"},"plugin":plugin}).to_string() }] }
    }
    fn run(
        fake: &Fake,
        target: &str,
        assets: &[Asset],
        tmp: &Path,
        state: &mut State,
        report: &mut Report,
    ) {
        apply_tool(
            target,
            tmp,
            assets,
            &tmp.join("state.json"),
            state,
            fake,
            report,
        )
        .unwrap();
    }
    #[test]
    fn install_update_delete_and_preserve_user_plugins() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Fake::default();
        let mut state = State::default();
        let mut report = Report::default();
        run(
            &fake,
            "CLAUDE_CODE",
            &[asset("CLAUDE_CODE", "first")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.installed.borrow()["claude"].contains("first@market"));
        fake.installed
            .borrow_mut()
            .get_mut("claude")
            .unwrap()
            .insert("user@market".into());
        run(
            &fake,
            "CLAUDE_CODE",
            &[asset("CLAUDE_CODE", "second")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(!fake.installed.borrow()["claude"].contains("first@market"));
        assert!(fake.installed.borrow()["claude"].contains("second@market"));
        run(
            &fake,
            "CLAUDE_CODE",
            &[],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert_eq!(
            fake.installed.borrow()["claude"],
            BTreeSet::from(["user@market".into()])
        );
        assert!(fake.markets.borrow()["claude"].contains("market"));
        fake.installed
            .borrow_mut()
            .get_mut("claude")
            .unwrap()
            .clear();
        run(
            &fake,
            "CLAUDE_CODE",
            &[],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.markets.borrow()["claude"].is_empty());
    }
    #[test]
    fn user_owned_denial_missing_failure_and_invalid() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Fake::default();
        let mut state = State::default();
        let mut report = Report::default();
        fake.markets
            .borrow_mut()
            .insert("codex".into(), BTreeSet::from(["market".into()]));
        fake.installed
            .borrow_mut()
            .insert("codex".into(), BTreeSet::from(["first@market".into()]));
        run(
            &fake,
            "CODEX",
            &[asset("CODEX", "first")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(state.plugins.is_empty());
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("already installed by user"))
        );
        report.messages.clear();
        state = crate::sync::load_state(&tmp.path().join("state.json")).unwrap();
        run(
            &fake,
            "CODEX",
            &[asset("CODEX", "first")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(
            !report
                .messages
                .iter()
                .any(|m| m.contains("already installed by user"))
        );
        report.deny = true;
        run(
            &fake,
            "CODEX",
            &[asset("CODEX", "second")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(!fake.installed.borrow()["codex"].contains("second@market"));
        report.deny = false;
        *fake.fail.borrow_mut() = "plugin add".into();
        run(
            &fake,
            "CODEX",
            &[asset("CODEX", "second")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(state.plugins.is_empty());
        assert!(report.messages.iter().any(|m| m.contains("failure")));
        *fake.fail.borrow_mut() = "missing".into();
        run(
            &fake,
            "CODEX",
            &[asset("CODEX", "second")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(
            report
                .messages
                .iter()
                .any(|m| m.contains("commands are not available"))
        );
        let mut invalid = asset("CODEX", "bad name");
        assert!(parse(&invalid).is_err());
        invalid.files.clear();
        assert!(parse(&invalid).is_err());
        let old: State = serde_json::from_str(r#"{"installs":{}}"#).unwrap();
        assert!(old.plugins.is_empty());
        assert!(old.plugin_user_notices.is_empty());
    }
    #[test]
    fn source_and_asset_format() {
        for source in [
            "owner/repo",
            "owner/repo#main",
            "https://example.com/repo.git#main",
            "ssh://git@example.com/repo",
            "git@example.com:owner/repo#main",
            "https://example.com/marketplace.json",
        ] {
            assert!(valid_source(source), "{source}");
        }
        for source in [
            "./repo",
            "../repo",
            "/repo",
            "http://example.com/repo",
            "owner/repo#",
            "owner/repo#bad ref",
            "user@example.com:repo",
        ] {
            assert!(!valid_source(source), "{source}");
        }
        let mut a = asset("CODEX", "test");
        a.files[0].content = json!({"marketplace":{"name":"market","source":"owner/repo"},"plugin":"test","extra":true}).to_string();
        assert!(parse(&a).is_err());
        a = asset("CODEX", "test");
        a.files.push(AssetFile {
            path: "extra".into(),
            content: String::new(),
        });
        assert!(parse(&a).is_err());
    }
    #[test]
    fn both_tools_and_unsupported_target() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Fake::default();
        let mut state = State::default();
        let mut report = Report::default();
        run(
            &fake,
            "CLAUDE_CODE",
            &[asset("CLAUDE_CODE", "a"), asset("CODEX", "b")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        run(
            &fake,
            "CODEX",
            &[asset("CLAUDE_CODE", "a"), asset("CODEX", "b")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.installed.borrow()["claude"].contains("a@market"));
        assert!(fake.installed.borrow()["codex"].contains("b@market"));
        assert!(
            fake.calls
                .borrow()
                .iter()
                .any(|c| c.contains("owner/repo --ref main"))
        );
    }
    fn apply_tools(
        fake: &Rc<Fake>,
        targets: &[&'static str],
        assets: &[Asset],
        tmp: &Path,
        state: &mut State,
        report: &mut Report,
    ) {
        let handler = Handler {
            tools: targets.iter().map(|t| (*t, tmp.join(t))).collect(),
            runner: Box::new(fake.clone()),
        };
        let plan = sync::Handler::prepare(&handler, assets).unwrap();
        plan.apply(&tmp.join("state.json"), state, false, report)
            .unwrap();
    }
    fn named(target: &str, plugin: &str) -> Asset {
        Asset {
            name: "shared".into(),
            ..asset(target, plugin)
        }
    }
    #[test]
    fn common_plugin_installs_on_both_tools() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Rc::new(Fake::default());
        let mut state = State::default();
        let mut report = Report::default();
        apply_tools(
            &fake,
            &["CLAUDE_CODE", "CODEX"],
            &[asset("COMMON", "c")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.installed.borrow()["claude"].contains("c@market"));
        assert!(fake.installed.borrow()["codex"].contains("c@market"));
        assert_eq!(state.plugins.len(), 2);
        assert!(!report.messages.iter().any(|m| m.contains("Unsupported")));
    }
    #[test]
    fn common_plugin_skips_undetected_tool() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Rc::new(Fake::default());
        let mut state = State::default();
        let mut report = Report::default();
        apply_tools(
            &fake,
            &["CODEX"],
            &[asset("COMMON", "c")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.installed.borrow()["codex"].contains("c@market"));
        assert!(!fake.installed.borrow().contains_key("claude"));
        assert_eq!(state.plugins.len(), 1);
    }
    #[test]
    fn common_plugin_failure_is_isolated_per_tool() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Rc::new(Fake::default());
        *fake.fail.borrow_mut() = "codex plugin marketplace add".into();
        let mut state = State::default();
        let mut report = Report::default();
        apply_tools(
            &fake,
            &["CLAUDE_CODE", "CODEX"],
            &[asset("COMMON", "c")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert!(fake.installed.borrow()["claude"].contains("c@market"));
        assert!(!fake.installed.borrow()["codex"].contains("c@market"));
        assert!(report.messages.iter().any(|m| m.starts_with("Error:")));
        assert_eq!(state.plugins.len(), 1);
    }
    #[test]
    fn specific_plugin_wins_and_switches_back() {
        let tmp = tempfile::tempdir().unwrap();
        let fake = Rc::new(Fake::default());
        let mut state = State::default();
        let mut report = Report::default();
        let both = ["CLAUDE_CODE", "CODEX"];
        let common = named("COMMON", "c");
        apply_tools(
            &fake,
            &both,
            std::slice::from_ref(&common),
            tmp.path(),
            &mut state,
            &mut report,
        );
        apply_tools(
            &fake,
            &both,
            &[common.clone(), named("CODEX", "s")],
            tmp.path(),
            &mut state,
            &mut report,
        );
        assert_eq!(
            fake.installed.borrow()["codex"],
            BTreeSet::from(["s@market".into()])
        );
        assert_eq!(
            fake.installed.borrow()["claude"],
            BTreeSet::from(["c@market".into()])
        );
        apply_tools(&fake, &both, &[common], tmp.path(), &mut state, &mut report);
        assert_eq!(
            fake.installed.borrow()["codex"],
            BTreeSet::from(["c@market".into()])
        );
    }
}
