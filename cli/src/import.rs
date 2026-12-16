use crate::sync::{ignored, valid_component, valid_path};
use serde::Serialize;
use std::{
    collections::BTreeSet,
    fs,
    path::{Path, PathBuf},
};

#[derive(Clone, Debug, Serialize)]
pub struct File {
    pub path: String,
    pub content: String,
}
#[derive(Debug)]
pub struct Skill {
    pub name: String,
    pub description: Option<String>,
    pub files: Vec<File>,
    pub resolved_path: Option<PathBuf>,
    pub folder_is_symlink: bool,
}

fn secret(name: &str) -> bool {
    let name = name.to_ascii_lowercase();
    name == ".env"
        || name.starts_with(".env.")
        || name.ends_with(".pem")
        || name.ends_with(".key")
        || name == "id_rsa"
        || name.starts_with("credentials")
        || name == "id_ed25519"
        || name == "id_dsa"
        || name == "id_ecdsa"
}
fn description(content: &str) -> Option<String> {
    let mut lines = content.lines();
    if lines.next()?.trim() != "---" {
        return None;
    }
    while let Some(line) = lines.next() {
        if line.trim() == "---" {
            break;
        }
        if let Some(value) = line.strip_prefix("description:") {
            let value = value.trim();
            let value = if value.starts_with('>') || value.starts_with('|') {
                let separator = if value.starts_with('>') { " " } else { "\n" };
                lines
                    .take_while(|line| {
                        line.starts_with(' ') || line.starts_with('\t') || line.is_empty()
                    })
                    .map(str::trim)
                    .collect::<Vec<_>>()
                    .join(separator)
            } else if value.starts_with('"') {
                serde_json::from_str::<String>(value)
                    .unwrap_or_else(|_| value.trim_matches('"').to_string())
            } else if value.starts_with('\'') && value.ends_with('\'') && value.len() >= 2 {
                value[1..value.len() - 1].replace("''", "'")
            } else {
                value.split(" #").next().unwrap_or("").trim().to_string()
            };
            let value = value.trim();
            if value.is_empty() {
                return None;
            }
            let mut n = 0;
            return Some(
                value
                    .chars()
                    .take_while(|c| {
                        n += c.len_utf16();
                        n <= 500
                    })
                    .collect(),
            );
        }
    }
    None
}
pub fn discover(paths: &[PathBuf]) -> Vec<Result<PathBuf, String>> {
    let mut out = Vec::new();
    for path in paths {
        let meta = match fs::metadata(path) {
            Ok(m) => m,
            Err(e) => {
                out.push(Err(format!("{}: {e}", path.display())));
                continue;
            }
        };
        if !meta.is_dir() {
            out.push(Err(format!("{}: not a regular directory", path.display())));
            continue;
        }
        if path.join("SKILL.md").exists() || fs::symlink_metadata(path.join("SKILL.md")).is_ok() {
            out.push(Ok(path.clone()));
            continue;
        }
        match fs::read_dir(path) {
            Ok(entries) => {
                for entry in entries {
                    match entry {
                        Ok(entry) => {
                            let p = entry.path();
                            if fs::symlink_metadata(&p).is_ok_and(|m| m.file_type().is_symlink())
                                && fs::metadata(&p).is_err()
                            {
                                out.push(Err(format!("{}: broken symbolic link", p.display())));
                            } else if fs::symlink_metadata(p.join("SKILL.md")).is_ok() {
                                out.push(Ok(p));
                            }
                        }
                        Err(e) => out.push(Err(format!("{}: {e}", path.display()))),
                    }
                }
            }
            Err(e) => out.push(Err(format!("{}: {e}", path.display()))),
        }
    }
    out
}
pub fn inspect(path: &Path) -> Result<Skill, String> {
    let name = path
        .file_name()
        .and_then(|n| n.to_str())
        .ok_or("invalid folder name")?;
    if name.len() > 100
        || name.is_empty()
        || !valid_component(name)
        || name.split('-').any(|part| {
            part.is_empty()
                || !part
                    .bytes()
                    .all(|b| b.is_ascii_lowercase() || b.is_ascii_digit())
        })
    {
        return Err(format!(
            "{name}: name must contain lowercase letters, digits and single hyphens, maximum 100 characters"
        ));
    }
    let mut files = Vec::new();
    let mut seen = BTreeSet::new();
    fn walk(
        base: &Path,
        dir: &Path,
        files: &mut Vec<File>,
        seen: &mut BTreeSet<String>,
    ) -> Result<(), String> {
        for entry in fs::read_dir(dir).map_err(|e| format!("{}: {e}", dir.display()))? {
            let entry = entry.map_err(|e| e.to_string())?;
            let path = entry.path();
            let relative = path
                .strip_prefix(base)
                .map_err(|e| e.to_string())?
                .iter()
                .map(|part| {
                    part.to_str()
                        .ok_or_else(|| format!("{}: non UTF-8 path", path.display()))
                })
                .collect::<Result<Vec<_>, _>>()?
                .join("/");
            if ignored(&relative) {
                continue;
            }
            if !valid_path(&relative) || relative.contains('\\') {
                return Err(format!("{relative}: invalid path"));
            }
            if relative.split('/').any(secret) {
                return Err(format!("{relative}: possible secret"));
            }
            let meta = fs::symlink_metadata(&path).map_err(|e| format!("{relative}: {e}"))?;
            if meta.file_type().is_symlink() {
                return Err(format!("{relative}: symbolic link"));
            }
            if meta.is_dir() {
                walk(base, &path, files, seen)?;
            } else if meta.is_file() {
                if !seen.insert(relative.to_lowercase()) {
                    return Err(format!("{relative}: duplicate path"));
                }
                if files.len() >= 50 {
                    return Err(format!("{relative}: more than 50 files"));
                }
                let bytes = fs::read(&path).map_err(|e| format!("{relative}: {e}"))?;
                let content =
                    String::from_utf8(bytes).map_err(|_| format!("{relative}: not UTF-8 text"))?;
                if content
                    .chars()
                    .any(|c| c.is_control() && !matches!(c, '\n' | '\r' | '\t'))
                {
                    return Err(format!("{relative}: not UTF-8 text"));
                }
                if content.chars().count() > 100_000 {
                    return Err(format!("{relative}: exceeds 100,000 characters"));
                }
                files.push(File {
                    path: relative.to_string(),
                    content,
                });
            } else {
                return Err(format!("{relative}: unsupported file type"));
            }
        }
        Ok(())
    }
    let meta = fs::metadata(path).map_err(|e| format!("{}: {e}", path.display()))?;
    if !meta.is_dir() {
        return Err(format!("{}: not a regular directory", path.display()));
    }
    walk(path, path, &mut files, &mut seen)?;
    files.sort_by(|a, b| a.path.cmp(&b.path));
    let skill = files
        .iter()
        .find(|f| f.path == "SKILL.md")
        .ok_or("SKILL.md missing")?;
    Ok(Skill {
        name: name.to_string(),
        description: description(&skill.content),
        files,
        folder_is_symlink: fs::symlink_metadata(path)
            .map_err(|e| format!("{}: {e}", path.display()))?
            .file_type()
            .is_symlink(),
        resolved_path: if path
            .ancestors()
            .any(|p| fs::symlink_metadata(p).is_ok_and(|m| m.file_type().is_symlink()))
        {
            Some(fs::canonicalize(path).map_err(|e| e.to_string())?)
        } else {
            None
        },
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn discovers_and_validates_whole_skill() {
        let tmp = tempfile::tempdir().unwrap();
        let dir = tmp.path().join("my-skill");
        fs::create_dir(&dir).unwrap();
        fs::write(dir.join("SKILL.md"), "---\ndescription: hello\n---\nbody").unwrap();
        fs::create_dir(dir.join("sub")).unwrap();
        fs::write(dir.join("sub/file.txt"), "hi").unwrap();
        fs::write(dir.join(".DS_Store"), [0]).unwrap();
        assert_eq!(discover(&[tmp.path().into()]).len(), 1);
        let s = inspect(&dir).unwrap();
        assert_eq!(s.files.len(), 2);
        assert_eq!(s.description.as_deref(), Some("hello"));
        fs::write(dir.join("sub/.env.local"), "x").unwrap();
        assert!(inspect(&dir).unwrap_err().contains(".env.local"));
    }
    #[cfg(unix)]
    #[test]
    fn follows_folder_links_but_rejects_links_inside_skills() {
        use std::os::unix::fs::symlink;
        let tmp = tempfile::tempdir().unwrap();
        let real = tmp.path().join("real");
        fs::create_dir(&real).unwrap();
        fs::write(real.join("SKILL.md"), "hello").unwrap();
        let link = tmp.path().join("linked");
        symlink(&real, &link).unwrap();
        let skill = inspect(discover(std::slice::from_ref(&link))[0].as_ref().unwrap()).unwrap();
        assert_eq!(skill.name, "linked");
        assert_eq!(
            skill.resolved_path.unwrap(),
            fs::canonicalize(&real).unwrap()
        );
        symlink(real.join("SKILL.md"), real.join("nested")).unwrap();
        assert!(inspect(&link).unwrap_err().contains("symbolic link"));
        let broken = tmp.path().join("broken");
        symlink(tmp.path().join("missing"), &broken).unwrap();
        assert!(discover(&[broken])[0].is_err());
    }
    #[test]
    fn reads_folded_description() {
        assert_eq!(
            description("---\ndescription: >-\n  first line\n  second line\nname: test\n---"),
            Some("first line second line".into())
        );
    }
    #[test]
    fn rejects_binary_and_invalid_names() {
        let tmp = tempfile::tempdir().unwrap();
        let dir = tmp.path().join("good");
        fs::create_dir(&dir).unwrap();
        fs::write(dir.join("SKILL.md"), [255]).unwrap();
        assert!(inspect(&dir).unwrap_err().contains("UTF-8"));
        let bad = tmp.path().join("Bad");
        fs::create_dir(&bad).unwrap();
        assert!(inspect(&bad).unwrap_err().contains("name"));
    }
}
