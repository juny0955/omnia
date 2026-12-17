use std::ops::Range;

const BEGIN: &str = "<!-- omnia:begin -->";
const END: &str = "<!-- omnia:end -->";

#[derive(Debug, PartialEq, Eq)]
pub enum Markers {
    Absent,
    Section {
        whole: Range<usize>,
        content: Range<usize>,
    },
    Invalid,
}

/// Locate only markers that occupy a complete line, retaining byte offsets.
pub fn markers(input: &str) -> Markers {
    let mut found = Vec::new();
    let mut offset = 0;
    for line in input.split_inclusive('\n') {
        let line_end = offset + line.len();
        match line.trim() {
            BEGIN => found.push((true, offset, line_end)),
            END => found.push((false, offset, line_end)),
            _ => {}
        }
        offset = line_end;
    }
    match found.as_slice() {
        [] => Markers::Absent,
        [(true, begin, content_start), (false, end, whole_end)] => Markers::Section {
            whole: *begin..*whole_end,
            content: *content_start..*end,
        },
        _ => Markers::Invalid,
    }
}

/// Replace or remove a section without altering bytes outside its marker lines.
pub fn edit(input: &str, desired: Option<&str>) -> Result<String, &'static str> {
    let section = markers(input);
    if section == Markers::Invalid {
        return Err("invalid Omnia markers");
    }
    let newline = if input.contains("\r\n") { "\r\n" } else { "\n" };
    let rendered = desired.map(|content| {
        let normalized = content.replace("\r\n", "\n");
        format!(
            "{BEGIN}{newline}{}{newline}{END}{newline}",
            normalized.trim_end_matches('\n').replace('\n', newline)
        )
    });
    match section {
        Markers::Absent => {
            let Some(rendered) = rendered else {
                return Ok(input.to_owned());
            };
            let mut output = input.to_owned();
            if !output.is_empty() {
                if !output.ends_with('\n') {
                    output.push_str(newline);
                }
                if !output.ends_with(&format!("{newline}{newline}")) {
                    output.push_str(newline);
                }
            }
            output.push_str(&rendered);
            Ok(output)
        }
        Markers::Section { whole, .. } => {
            let mut output = String::with_capacity(input.len());
            output.push_str(&input[..whole.start]);
            if let Some(rendered) = rendered {
                output.push_str(&rendered);
            }
            output.push_str(&input[whole.end..]);
            Ok(output)
        }
        Markers::Invalid => unreachable!(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn preserves_surrounding_bytes_and_line_endings() {
        let input = "before\r\n <!-- omnia:begin --> \r\nold\r\n<!-- omnia:end -->\r\nafter\r\n";
        assert_eq!(
            edit(input, Some("new\ntext")).unwrap(),
            "before\r\n<!-- omnia:begin -->\r\nnew\r\ntext\r\n<!-- omnia:end -->\r\nafter\r\n"
        );
        assert_eq!(edit(input, None).unwrap(), "before\r\nafter\r\n");
    }

    #[test]
    fn rejects_incomplete_reversed_and_duplicate_markers() {
        for input in [
            BEGIN.to_owned(),
            format!("{END}\n{BEGIN}\n"),
            format!("{BEGIN}\n{END}\n{BEGIN}\n{END}\n"),
        ] {
            assert_eq!(edit(&input, Some("x")), Err("invalid Omnia markers"));
        }
        assert_eq!(markers("text <!-- omnia:begin -->\n"), Markers::Absent);
    }

    #[test]
    fn appends_section_after_blank_line() {
        assert_eq!(
            edit("text", Some("hello")).unwrap(),
            format!("text\n\n{BEGIN}\nhello\n{END}\n")
        );
    }
}

use crate::sync::{self, Asset, Reporter, State};
use std::{
    collections::BTreeMap,
    fs,
    io::Write,
    path::{Path, PathBuf},
};

pub struct InstructionTool {
    pub target: &'static str,
    pub path: PathBuf,
}

fn desired(assets: &[Asset], target: &str) -> Result<Option<String>, String> {
    let mut common = BTreeMap::new();
    let mut specific = BTreeMap::new();
    for asset in assets
        .iter()
        .filter(|a| a.target == "COMMON" || a.target == target)
    {
        if asset.files.len() != 1 || asset.files[0].path != "INSTRUCTION.md" {
            return Err(format!("{}: expected one INSTRUCTION.md", asset.name));
        }
        let body = &asset.files[0].content;
        if body.trim().is_empty() || body.contains(BEGIN) || body.contains(END) {
            return Err(format!("{}: empty content or reserved marker", asset.name));
        }
        let dest = if asset.target == "COMMON" {
            &mut common
        } else {
            &mut specific
        };
        if dest
            .insert(
                &asset.name,
                body.replace("\r\n", "\n").trim_end_matches('\n').to_owned(),
            )
            .is_some()
        {
            return Err(format!("{}: duplicate instruction", asset.name));
        }
    }
    common.retain(|name, _| !specific.contains_key(name));
    let parts: Vec<_> = common.into_values().chain(specific.into_values()).collect();
    Ok(if parts.is_empty() {
        None
    } else {
        Some(format!("{}\n", parts.join("\n\n")))
    })
}

fn resolved(path: &Path) -> sync::Result<PathBuf> {
    match fs::canonicalize(path) {
        Ok(p) => Ok(p),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
            if fs::symlink_metadata(path).is_ok() {
                return Err("broken symbolic link".into());
            }
            Ok(fs::canonicalize(path.parent().ok_or("invalid path")?)?
                .join(path.file_name().ok_or("invalid path")?))
        }
        Err(e) => Err(e.into()),
    }
}

fn read(path: &Path) -> sync::Result<Option<String>> {
    match fs::read(path) {
        Ok(data) => Ok(Some(String::from_utf8(data)?)),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(None),
        Err(e) => Err(e.into()),
    }
}

struct Job<'a> {
    path: &'a Path,
    tool: &'a InstructionTool,
    preserve_symlink: bool,
}

fn run_one(
    job: Job<'_>,
    desired: Option<&str>,
    state_path: &Path,
    state: &mut State,
    force: bool,
    reporter: &mut impl Reporter,
) -> sync::Result<()> {
    let path = job.path;
    let original_path = &job.tool.path;
    let key = path.to_str().ok_or("non UTF-8 path")?.to_owned();
    let before = read(path)?;
    let input = before.as_deref().unwrap_or("");
    let (current, outside) = match markers(input) {
        Markers::Invalid => return Err("invalid Omnia markers".into()),
        Markers::Absent => (None, input.to_owned()),
        Markers::Section { whole, content } => (
            Some(input[content].replace("\r\n", "\n")),
            format!("{}{}", &input[..whole.start], &input[whole.end..]),
        ),
    };
    let tracked = state.instructions.get(&key);
    if desired.is_none() && current.is_none() {
        if tracked.is_some() {
            let mut next = state.clone();
            next.instructions.remove(&key);
            sync::save_state(state_path, &next)?;
            *state = next;
        }
        return Ok(());
    }
    if desired.is_some() && current.as_deref() == desired {
        let hash = sync::hash(desired.unwrap_or_default().as_bytes());
        if tracked != Some(&hash) {
            let mut next = state.clone();
            next.instructions.insert(key, hash);
            sync::save_state(state_path, &next)?;
            *state = next;
        }
        return Ok(());
    }
    if job.tool.target == "HERMES"
        && desired.is_some()
        && (before.is_none() || outside.trim().is_empty())
    {
        return Err("Hermes requires existing non-Omnia identity".into());
    }
    if desired.is_none() && tracked.is_none() {
        return Err("unmanaged section".into());
    }
    let changed = match (&current, tracked) {
        (Some(content), Some(hash)) => sync::hash(content.as_bytes()) != *hash,
        (None, None) => false,
        (None, Some(_)) if before.is_none() => false,
        _ => true,
    };
    if changed && !force {
        return Err("local changes or unmanaged section".into());
    }
    let output = edit(input, desired)?;
    reporter.message(&format!(
        "{}\nBefore:\n{}\nAfter:\n{}",
        original_path.display(),
        current.as_deref().unwrap_or("(absent)"),
        desired.unwrap_or("(removed)")
    ));
    if read(path)? != before {
        return Err("file changed during sync".into());
    }
    if desired.is_none() && output.trim().is_empty() && !job.preserve_symlink {
        if before.is_some() {
            fs::remove_file(path)?;
        }
    } else {
        let parent = path.parent().ok_or("invalid path")?;
        let mut temp = tempfile::NamedTempFile::new_in(parent)?;
        if before.is_some() {
            temp.as_file()
                .set_permissions(fs::metadata(path)?.permissions())?;
        }
        temp.write_all(output.as_bytes())?;
        temp.as_file().sync_all()?;
        if read(path)? != before {
            return Err("file changed during sync".into());
        }
        temp.persist(path)?;
    }
    let mut next = state.clone();
    if let Some(content) = desired {
        next.instructions
            .insert(key, sync::hash(content.as_bytes()));
    } else {
        next.instructions.remove(&key);
    }
    sync::save_state(state_path, &next)?;
    *state = next;
    Ok(())
}

pub fn apply(
    assets: &[Asset],
    tools: &[InstructionTool],
    state_path: &Path,
    state: &mut State,
    force: bool,
    reporter: &mut impl Reporter,
) {
    type Entry<'a> = (&'a InstructionTool, Result<Option<String>, String>);
    let mut groups: BTreeMap<PathBuf, Vec<Entry<'_>>> = BTreeMap::new();
    for tool in tools {
        if tool.target == "CODEX" {
            let override_path = tool.path.with_file_name("AGENTS.override.md");
            if fs::read_to_string(&override_path).is_ok_and(|s| !s.trim().is_empty()) {
                reporter.message(&format!(
                    "Warning: {} overrides {}",
                    override_path.display(),
                    tool.path.display()
                ));
            }
        }
        match resolved(&tool.path) {
            Ok(path) => groups
                .entry(path)
                .or_default()
                .push((tool, desired(assets, tool.target))),
            Err(e) => reporter.message(&format!("Conflict: {}: {e}", tool.path.display())),
        }
    }
    for (path, entries) in groups {
        if let Some((tool, Err(error))) = entries.iter().find(|(_, d)| d.is_err()) {
            reporter.message(&format!("Conflict: {}: {error}", tool.path.display()));
            continue;
        }
        let first = entries[0].1.as_ref().unwrap();
        if entries.iter().any(|(_, d)| d.as_ref().unwrap() != first) {
            reporter.message(&format!(
                "Conflict: {}: tools want different instructions",
                path.display()
            ));
            continue;
        }
        // Every alias must satisfy its own tool-specific constraints.
        let hermes = entries.iter().find(|(tool, _)| tool.target == "HERMES");
        let (tool, _) = hermes.unwrap_or(&entries[0]);
        let preserve_symlink = entries.iter().any(|(item, _)| {
            fs::symlink_metadata(&item.path).is_ok_and(|m| m.file_type().is_symlink())
        });
        if let Err(e) = run_one(
            Job {
                path: &path,
                tool,
                preserve_symlink,
            },
            first.as_deref(),
            state_path,
            state,
            force,
            reporter,
        ) {
            reporter.message(&format!("Conflict: {}: {e}", tool.path.display()));
        }
    }
}

#[cfg(test)]
mod apply_tests {
    use super::*;
    use crate::sync::AssetFile;
    #[derive(Default)]
    struct Report(Vec<String>);
    impl Reporter for Report {
        fn message(&mut self, s: &str) {
            self.0.push(s.into());
        }
        fn approve(&mut self, _: &str, _: &[(String, String)]) -> bool {
            panic!("instructions must not request approval")
        }
    }
    fn asset(name: &str, target: &str, content: &str) -> Asset {
        Asset {
            kind: "INSTRUCTION".into(),
            name: name.into(),
            target: target.into(),
            version: 1,
            files: vec![AssetFile {
                path: "INSTRUCTION.md".into(),
                content: content.into(),
            }],
        }
    }
    #[test]
    fn composition_and_invalid_assets() {
        let items = vec![
            asset("b", "COMMON", "common b"),
            asset("a", "COMMON", "common a"),
            asset("b", "CODEX", "specific b"),
            asset("a", "CODEX", "specific a"),
        ];
        assert_eq!(
            desired(&items, "CODEX").unwrap().as_deref(),
            Some("specific a\n\nspecific b\n")
        );
        assert_eq!(
            desired(&items, "HERMES").unwrap().as_deref(),
            Some("common a\n\ncommon b\n")
        );
        for bad in [" ", "<!-- omnia:begin -->", "<!-- omnia:end -->"] {
            assert!(desired(&[asset("x", "COMMON", bad)], "CODEX").is_err());
        }
        let mut bad = asset("x", "COMMON", "ok");
        bad.files.push(bad.files[0].clone());
        assert!(desired(&[bad], "CODEX").is_err());
    }
    #[test]
    fn conflict_force_removal_and_repeat() {
        let tmp = tempfile::tempdir().unwrap();
        let path = tmp.path().join("AGENTS.md");
        let state_path = tmp.path().join("state.json");
        fs::write(&path, "outside\r\n").unwrap();
        let tools = [InstructionTool {
            target: "CODEX",
            path: path.clone(),
        }];
        let mut state = State::default();
        let mut report = Report::default();
        let a = [asset("a", "COMMON", "one")];
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert_eq!(
            fs::read_to_string(&path).unwrap(),
            "outside\r\n\r\n<!-- omnia:begin -->\r\none\r\n<!-- omnia:end -->\r\n"
        );
        let before = fs::metadata(&path).unwrap().modified().unwrap();
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert_eq!(fs::metadata(&path).unwrap().modified().unwrap(), before);
        fs::write(
            &path,
            fs::read_to_string(&path).unwrap().replace("one", "edited"),
        )
        .unwrap();
        apply(&[], &tools, &state_path, &mut state, false, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("edited"));
        apply(&a, &tools, &state_path, &mut state, true, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("one"));
        apply(&[], &tools, &state_path, &mut state, false, &mut report);
        let outside = fs::read_to_string(&path).unwrap();
        for _ in 0..3 {
            apply(&a, &tools, &state_path, &mut state, false, &mut report);
            apply(&[], &tools, &state_path, &mut state, false, &mut report);
            assert_eq!(fs::read_to_string(&path).unwrap(), outside);
        }
        fs::write(&path, "<!-- omnia:begin -->\nbroken\n").unwrap();
        apply(&a, &tools, &state_path, &mut state, true, &mut report);
        assert_eq!(
            fs::read_to_string(&path).unwrap(),
            "<!-- omnia:begin -->\nbroken\n"
        );
        assert!(report.0.iter().any(|s| s.contains("Conflict")));
    }
    #[test]
    fn hermes_and_override_and_old_state() {
        let tmp = tempfile::tempdir().unwrap();
        let path = tmp.path().join("SOUL.md");
        let state_path = tmp.path().join("state.json");
        fs::write(&state_path, r#"{"installs":{}}"#).unwrap();
        let mut state = sync::load_state(&state_path).unwrap();
        let mut report = Report::default();
        let tools = [InstructionTool {
            target: "HERMES",
            path: path.clone(),
        }];
        let a = [asset("a", "COMMON", "one")];
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert!(!path.exists());
        fs::write(&path, "identity\n").unwrap();
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("one"));
        let codex = [InstructionTool {
            target: "CODEX",
            path: tmp.path().join("AGENTS.md"),
        }];
        fs::write(tmp.path().join("AGENTS.override.md"), "custom").unwrap();
        apply(&a, &codex, &state_path, &mut state, false, &mut report);
        assert!(report.0.iter().any(|s| s.contains("Warning")));
        assert_eq!(
            fs::read_to_string(tmp.path().join("AGENTS.override.md")).unwrap(),
            "custom"
        );
    }
    #[cfg(unix)]
    #[test]
    fn symlinks_permissions_and_alias_conflicts() {
        use std::os::unix::fs::{PermissionsExt, symlink};
        let tmp = tempfile::tempdir().unwrap();
        let real = tmp.path().join("real");
        let link = tmp.path().join("AGENTS.md");
        let state_path = tmp.path().join("state.json");
        fs::write(&real, "").unwrap();
        fs::set_permissions(&real, fs::Permissions::from_mode(0o640)).unwrap();
        symlink(&real, &link).unwrap();
        let tools = [InstructionTool {
            target: "CODEX",
            path: link.clone(),
        }];
        let a = [asset("a", "COMMON", "one")];
        let mut state = State::default();
        let mut report = Report::default();
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert!(
            fs::symlink_metadata(&link)
                .unwrap()
                .file_type()
                .is_symlink()
        );
        assert_eq!(
            fs::metadata(&real).unwrap().permissions().mode() & 0o777,
            0o640
        );
        apply(&[], &tools, &state_path, &mut state, false, &mut report);
        assert!(real.exists());
        assert_eq!(fs::read_to_string(&real).unwrap(), "");
        let tools = [
            InstructionTool {
                target: "CODEX",
                path: link.clone(),
            },
            InstructionTool {
                target: "CLAUDE_CODE",
                path: real.clone(),
            },
        ];
        apply(
            &[asset("a", "CODEX", "different")],
            &tools,
            &state_path,
            &mut state,
            true,
            &mut report,
        );
        assert_eq!(fs::read_to_string(&real).unwrap(), "");
        fs::remove_file(&real).unwrap();
        apply(&a, &tools[..1], &state_path, &mut state, true, &mut report);
        assert!(!real.exists());
    }
    #[test]
    fn invalid_input_isolated_and_state_recovery() {
        let tmp = tempfile::tempdir().unwrap();
        let codex = tmp.path().join("AGENTS.md");
        let claude = tmp.path().join("CLAUDE.md");
        let tools = [
            InstructionTool {
                target: "CODEX",
                path: codex.clone(),
            },
            InstructionTool {
                target: "CLAUDE_CODE",
                path: claude.clone(),
            },
        ];
        let state_path = tmp.path().join("state.json");
        let mut state = State::default();
        let mut report = Report::default();
        let assets = [asset("valid", "COMMON", "ok"), asset("bad", "CODEX", " ")];
        apply(&assets, &tools, &state_path, &mut state, false, &mut report);
        assert!(!codex.exists());
        assert!(claude.exists());
        fs::write(&codex, [0xff]).unwrap();
        apply(
            &[asset("valid", "COMMON", "ok")],
            &tools,
            &state_path,
            &mut state,
            true,
            &mut report,
        );
        assert_eq!(fs::read(&codex).unwrap(), [0xff]);
        fs::remove_file(&codex).unwrap();
        let bad_state = tmp.path().join("directory");
        fs::create_dir(&bad_state).unwrap();
        apply(
            &[asset("valid", "COMMON", "ok")],
            &tools[..1],
            &bad_state,
            &mut state,
            false,
            &mut report,
        );
        assert!(codex.exists());
        assert_eq!(state.instructions.len(), 1);
        apply(
            &[asset("valid", "COMMON", "ok")],
            &tools[..1],
            &state_path,
            &mut state,
            false,
            &mut report,
        );
        assert_eq!(state.instructions.len(), 2);
        assert_eq!(sync::load_state(&state_path).unwrap().instructions.len(), 2);
    }
    #[test]
    fn unmanaged_and_missing_sections_require_force() {
        let tmp = tempfile::tempdir().unwrap();
        let path = tmp.path().join("AGENTS.md");
        let state_path = tmp.path().join("state.json");
        let tools = [InstructionTool {
            target: "CODEX",
            path: path.clone(),
        }];
        let mut state = State::default();
        let mut report = Report::default();
        let a = [asset("a", "COMMON", "new")];
        fs::write(&path, "<!-- omnia:begin -->\nuser\n<!-- omnia:end -->\n").unwrap();
        apply(&[], &tools, &state_path, &mut state, true, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("user"));
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("user"));
        apply(&a, &tools, &state_path, &mut state, true, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("new"));
        fs::write(&path, "personal").unwrap();
        apply(&a, &tools, &state_path, &mut state, false, &mut report);
        assert_eq!(fs::read_to_string(&path).unwrap(), "personal");
        apply(&a, &tools, &state_path, &mut state, true, &mut report);
        assert!(fs::read_to_string(&path).unwrap().contains("new"));
    }
}
