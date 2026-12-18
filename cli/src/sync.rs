use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::{
    collections::{BTreeMap, BTreeSet},
    error::Error,
    fs,
    path::Path,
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
    #[serde(default)]
    pub hooks: BTreeMap<String, BTreeMap<String, HookState>>,
    #[serde(default)]
    pub plugins: BTreeMap<String, BTreeMap<String, PluginState>>,
    #[serde(default)]
    pub plugin_marketplaces: BTreeMap<String, BTreeSet<String>>,
}
#[derive(Clone, Serialize, Deserialize, PartialEq)]
pub struct PluginState {
    pub id: String,
    pub marketplace: String,
    pub source: String,
}
#[derive(Clone, Default, Serialize, Deserialize, PartialEq)]
pub struct HookState {
    pub groups: Vec<(String, serde_json::Value)>,
    pub files: BTreeMap<String, String>,
}
#[derive(Default, Deserialize)]
pub struct Settings {
    #[serde(default)]
    pub disabled: Vec<String>,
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
pub fn ignored(path: &str) -> bool {
    path.split('/').any(|part| {
        part.eq_ignore_ascii_case(".DS_Store")
            || part.eq_ignore_ascii_case("Thumbs.db")
            || part.eq_ignore_ascii_case("desktop.ini")
            || part == "__pycache__"
    })
}

pub trait Handler {
    fn kind(&self) -> &'static str;
    fn prepare(&self, assets: &[Asset]) -> Result<Box<dyn Prepared + '_>>;
}

pub trait Prepared {
    fn apply(
        self: Box<Self>,
        state_path: &Path,
        state: &mut State,
        force: bool,
        reporter: &mut dyn Reporter,
    ) -> Result<()>;
}

pub(crate) struct ReporterRef<'a>(pub &'a mut dyn Reporter);
impl Reporter for ReporterRef<'_> {
    fn message(&mut self, message: &str) {
        self.0.message(message);
    }
    fn approve(&mut self, name: &str, changes: &[(String, String)]) -> bool {
        self.0.approve(name, changes)
    }
}

pub fn run(
    handlers: &[&dyn Handler],
    assets: &[Asset],
    state_path: &Path,
    force: bool,
    reporter: &mut dyn Reporter,
) -> Result<()> {
    let plans: Vec<_> = handlers
        .iter()
        .map(|handler| handler.prepare(assets))
        .collect::<Result<_>>()?;
    let mut state = load_state(state_path)?;
    for plan in plans {
        plan.apply(state_path, &mut state, force, reporter)?;
    }
    Ok(())
}
