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
                output.push_str(newline);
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
