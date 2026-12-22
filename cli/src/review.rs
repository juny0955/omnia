use reqwest::{StatusCode, blocking::Client};
use serde::Deserialize;
use std::{
    error::Error,
    io::{BufRead, Write},
};

#[derive(Deserialize)]
struct Token {
    token: String,
}
fn or_default<'de, D: serde::Deserializer<'de>, T: Default + Deserialize<'de>>(
    d: D,
) -> Result<T, D::Error> {
    Ok(Option::<T>::deserialize(d)?.unwrap_or_default())
}
#[derive(Deserialize)]
struct Evidence {
    #[serde(rename = "type", default, deserialize_with = "or_default")]
    kind: String,
    #[serde(default, deserialize_with = "or_default")]
    context: String,
    #[serde(default, deserialize_with = "or_default")]
    observation: String,
    #[serde(default)]
    feedback: Option<String>,
}
#[derive(Deserialize)]
struct Output {
    #[serde(default, deserialize_with = "or_default")]
    title: String,
    #[serde(default, deserialize_with = "or_default")]
    content: String,
    #[serde(default, deserialize_with = "or_default")]
    scope: String,
    #[serde(rename = "scopeKey", default)]
    scope_key: Option<String>,
}
#[derive(Deserialize)]
struct Source {
    version: i64,
}
#[derive(Deserialize)]
struct Proposal {
    id: String,
    #[serde(rename = "memoryId", default)]
    memory_id: Option<String>,
    #[serde(default)]
    sources: Vec<Source>,
    title: String,
    content: String,
    scope: String,
    #[serde(rename = "scopeKey")]
    scope_key: Option<String>,
    version: i64,
    #[serde(default, deserialize_with = "or_default")]
    reason: String,
    before: Option<String>,
    #[serde(default, deserialize_with = "or_default")]
    action: String,
    #[serde(default, deserialize_with = "or_default")]
    evidence: Vec<Evidence>,
    #[serde(default, deserialize_with = "or_default")]
    outputs: Vec<Output>,
}

enum Outcome {
    Done,
    Stale,
    Invalid,
}

fn action_label(action: &str) -> String {
    match action {
        "CREATE" => "새 규칙",
        "EDIT" => "수정",
        "SUSPEND" => "중지",
        "RESUME" => "재개",
        "ARCHIVE" => "보관",
        other => return safe(other),
    }
    .into()
}
/// before 첫 줄은 "[SCOPE:key] 제목 (vN, id)" 형식이라 변경 전 범위를 여기서 읽는다.
fn before_scope(before: &str) -> Option<(&str, Option<&str>)> {
    let head = before.strip_prefix('[')?.split_once(']')?.0;
    Some(match head.split_once(':') {
        Some((scope, key)) => (scope, Some(key)),
        None => (head, None),
    })
}

/// 개행·제어·방향 전환 문자를 눈에 보이는 표기로 바꿔 한 줄 안에 가둔다.
fn safe(s: &str) -> String {
    s.chars()
        .map(|c| match c {
            '\n' => "\\n".into(),
            '\r' => "\\r".into(),
            '\t' => "\\t".into(),
            c if c.is_control()
                || matches!(c, '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2060}'..='\u{2069}' | '\u{feff}') =>
            {
                '\u{fffd}'.into()
            }
            c => c.to_string(),
        })
        .collect()
}
fn scope_label(scope: &str, key: Option<&str>) -> String {
    format!(
        "{}{}",
        safe(scope),
        key.map(|k| format!(" / {}", safe(k))).unwrap_or_default()
    )
}
fn status_error(status: StatusCode) -> Box<dyn Error> {
    match status.as_u16() {
        401 | 403 => "관리자 인증에 실패했습니다".into(),
        code => format!("서버 요청 실패: HTTP {code}").into(),
    }
}
fn ask(input: &mut impl BufRead, out: &mut impl Write, prompt: &str) -> Option<String> {
    write!(out, "{prompt}").ok()?;
    out.flush().ok()?;
    let mut line = String::new();
    match input.read_line(&mut line) {
        Ok(n) if n > 0 => Some(line.trim().to_lowercase()),
        _ => None,
    }
}
fn show(out: &mut impl Write, p: &Proposal) -> std::io::Result<()> {
    writeln!(out, "\n{} (v{})", safe(&p.title), p.version)?;
    writeln!(
        out,
        "적용 범위: {}",
        scope_label(&p.scope, p.scope_key.as_deref())
    )?;
    writeln!(
        out,
        "요청: {}\n사유: {}",
        action_label(&p.action),
        safe(&p.reason)
    )?;
    if let Some(id) = &p.memory_id {
        let base = p.sources.first().map(|s| format!(" (기준 v{})", s.version));
        writeln!(out, "대상 규칙: {}{}", safe(id), base.unwrap_or_default())?;
    }
    let was = p.before.as_deref().and_then(before_scope);
    if p.action == "EDIT"
        && let Some((scope, key)) = was
        && (scope, key) != (p.scope.as_str(), p.scope_key.as_deref())
    {
        writeln!(
            out,
            "범위 변경: {} -> {}",
            scope_label(scope, key),
            scope_label(&p.scope, p.scope_key.as_deref())
        )?;
    }
    if p.action != "CREATE" {
        writeln!(out, "--- 기존 내용 ---")?;
        for line in p.before.as_deref().unwrap_or("").lines() {
            writeln!(out, "- {}", safe(line))?;
        }
    }
    if matches!(p.action.as_str(), "SUSPEND" | "RESUME" | "ARCHIVE") {
        writeln!(out, "내용은 바뀌지 않고 규칙 상태만 바뀝니다")?;
    } else if p.outputs.is_empty() {
        writeln!(out, "--- 변경 후 ---")?;
        for line in p.content.lines() {
            writeln!(out, "+ {}", safe(line))?;
        }
    }
    for (i, o) in p.outputs.iter().enumerate() {
        writeln!(
            out,
            "--- 결과 {}/{}: {} | 적용 범위: {} ---",
            i + 1,
            p.outputs.len(),
            safe(&o.title),
            scope_label(&o.scope, o.scope_key.as_deref())
        )?;
        for line in o.content.lines() {
            writeln!(out, "+ {}", safe(line))?;
        }
    }
    writeln!(out, "--- 근거 {}건 ---", p.evidence.len())?;
    for e in &p.evidence {
        writeln!(
            out,
            "[{}] 맥락: {} | 관찰: {} | 피드백: {}",
            safe(&e.kind),
            safe(&e.context),
            safe(&e.observation),
            e.feedback
                .as_deref()
                .map(safe)
                .unwrap_or_else(|| "(없음)".into())
        )?;
    }
    Ok(())
}

fn get<T: for<'de> Deserialize<'de>>(
    client: &Client,
    token: &str,
    url: &str,
) -> Result<Option<T>, Box<dyn Error>> {
    let response = client.get(url).bearer_auth(token).send()?;
    match response.status() {
        s if s.is_success() => Ok(Some(response.json()?)),
        StatusCode::NOT_FOUND => Ok(None),
        s => Err(status_error(s)),
    }
}
fn decide(
    client: &Client,
    token: &str,
    base: &str,
    p: &Proposal,
    action: &str,
) -> Result<Outcome, Box<dyn Error>> {
    let status = client
        .post(format!("{base}/{}", p.id))
        .bearer_auth(token)
        .json(&serde_json::json!({"version": p.version, "action": action}))
        .send()?
        .status();
    match status {
        s if s.is_success() => Ok(Outcome::Done),
        StatusCode::CONFLICT | StatusCode::NOT_FOUND => Ok(Outcome::Stale),
        StatusCode::BAD_REQUEST => Ok(Outcome::Invalid),
        s => Err(status_error(s)),
    }
}

/// 관리자 토큰은 메모리에만 두고 저장하거나 출력하지 않는다. 입력이 끝나면 상태를 바꾸지 않고 종료한다.
pub fn run(
    server: &str,
    client: &Client,
    password: impl FnOnce() -> std::io::Result<String>,
    input: &mut impl BufRead,
    out: &mut impl Write,
) -> Result<(), Box<dyn Error>> {
    let password = password()?;
    let response = client
        .post(format!("{server}/api/admin/login"))
        .json(&serde_json::json!({"password": password}))
        .send()?;
    if !response.status().is_success() {
        return Err(status_error(response.status()));
    }
    let token = response.json::<Token>()?.token;
    let base = format!("{server}/api/admin/memory/proposals");
    loop {
        let list: Vec<Proposal> =
            get(client, &token, &base)?.ok_or("서버가 메모리 검토를 지원하지 않습니다")?;
        if list.is_empty() {
            writeln!(out, "검토할 제안이 없습니다")?;
            return Ok(());
        }
        writeln!(out, "\n검토 대기 {}건", list.len())?;
        for (i, p) in list.iter().enumerate() {
            writeln!(
                out,
                "{}. [{}] {} ({})",
                i + 1,
                safe(&p.scope),
                safe(&p.title),
                action_label(&p.action)
            )?;
        }
        let Some(choice) = ask(input, out, "번호 선택 (q: 종료): ") else {
            writeln!(out, "\n입력이 끝나 종료합니다. 변경된 항목은 없습니다")?;
            return Ok(());
        };
        if choice == "q" {
            return Ok(());
        }
        let Some(summary) = choice
            .parse::<usize>()
            .ok()
            .and_then(|n| n.checked_sub(1))
            .and_then(|n| list.get(n))
        else {
            writeln!(out, "올바른 번호가 아닙니다")?;
            continue;
        };
        // 목록 이후 바뀌었을 수 있어 결정 직전에 최신 버전을 다시 읽는다.
        let Some(p) = get::<Proposal>(client, &token, &format!("{base}/{}", summary.id))? else {
            writeln!(out, "이미 처리된 제안입니다")?;
            continue;
        };
        show(out, &p)?;
        let action = match ask(input, out, "[a] 승인  [r] 거절  [s] 건너뛰기: ").as_deref()
        {
            Some("a") => "APPROVE",
            Some("r") => "REJECT",
            Some("s") | Some("") => {
                writeln!(out, "건너뛰었습니다")?;
                continue;
            }
            Some(_) => {
                writeln!(out, "알 수 없는 입력이라 건너뜁니다")?;
                continue;
            }
            None => {
                writeln!(out, "\n입력이 끝나 종료합니다. 변경된 항목은 없습니다")?;
                return Ok(());
            }
        };
        match decide(client, &token, &base, &p, action)? {
            Outcome::Done => writeln!(
                out,
                "{}했습니다: {}",
                if action == "APPROVE" {
                    "승인"
                } else {
                    "거절"
                },
                safe(&p.title)
            )?,
            Outcome::Stale => writeln!(
                out,
                "제안이나 대상 규칙이 다른 곳에서 먼저 변경되어 적용하지 않았습니다. 목록을 새로 불러옵니다"
            )?,
            Outcome::Invalid => writeln!(
                out,
                "서버가 이 제안을 적용할 수 없다고 응답했습니다(대상 규칙 상태 등). 목록을 새로 불러옵니다"
            )?,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{
        io::{Cursor, Read},
        net::TcpListener,
        thread,
    };

    const ID: &str = "12345678-1234-1234-1234-123456789abc";
    fn proposal(extra: &str) -> String {
        format!(
            r#"{{"id":"{ID}","title":"규칙","content":"a\nb","scope":"GLOBAL","scopeKey":null,"status":"PENDING","memoryId":"abcdef12-1234-1234-1234-123456789abc","version":3,"reason":"사유","before":"[PROJECT:p-1] 규칙 (v2, abcdef12)\na\nc","action":"EDIT"{extra}}}"#
        )
    }
    /// (요청 시작, 응답 상태, 본문) 순서대로 응답하고 받은 요청 전문을 돌려준다.
    fn serve(
        script: Vec<(&'static str, u16, String)>,
    ) -> (String, thread::JoinHandle<Vec<String>>) {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let addr = format!("http://{}", listener.local_addr().unwrap());
        let handle = thread::spawn(move || {
            let mut seen = Vec::new();
            for (prefix, status, body) in script {
                let (mut stream, _) = listener.accept().unwrap();
                let mut bytes = Vec::new();
                let mut buf = [0; 4096];
                loop {
                    let n = stream.read(&mut buf).unwrap();
                    bytes.extend_from_slice(&buf[..n]);
                    if let Some(pos) = bytes.windows(4).position(|w| w == b"\r\n\r\n") {
                        let head = String::from_utf8_lossy(&bytes[..pos]).to_ascii_lowercase();
                        let length = head
                            .lines()
                            .find_map(|l| l.strip_prefix("content-length: ")?.parse::<usize>().ok())
                            .unwrap_or(0);
                        if bytes.len() >= pos + 4 + length {
                            break;
                        }
                    }
                }
                let request = String::from_utf8(bytes).unwrap();
                assert!(request.starts_with(prefix), "{request}");
                write!(
                    stream,
                    "HTTP/1.1 {status} X\r\nContent-Length: {}\r\nContent-Type: application/json\r\nConnection: close\r\n\r\n{body}",
                    body.len()
                )
                .unwrap();
                seen.push(request);
            }
            seen
        });
        (addr, handle)
    }
    fn login() -> (&'static str, u16, String) {
        (
            "POST /api/admin/login",
            200,
            r#"{"token":"admin-secret"}"#.into(),
        )
    }
    fn run_with(server: &str, input: &str) -> (Result<(), String>, String) {
        let mut out = Vec::new();
        let result = run(
            server,
            &Client::new(),
            || Ok("pw".into()),
            &mut Cursor::new(input.to_string()),
            &mut out,
        )
        .map_err(|e| e.to_string());
        (result, String::from_utf8(out).unwrap())
    }

    #[test]
    fn 대기_제안이_없으면_안내하고_끝낸다() {
        let (addr, h) = serve(vec![
            login(),
            ("GET /api/admin/memory/proposals ", 200, "[]".into()),
        ]);
        let (r, out) = run_with(&addr, "");
        r.unwrap();
        assert!(out.contains("검토할 제안이 없습니다"));
        h.join().unwrap();
    }

    #[test]
    fn 승인은_상세의_버전으로_보내고_토큰을_출력하지_않는다() {
        let (addr, h) = serve(vec![
            login(),
            (
                "GET /api/admin/memory/proposals ",
                200,
                format!("[{}]", proposal("")),
            ),
            (
                "GET /api/admin/memory/proposals/12345678",
                200,
                proposal(
                    r#","evidence":[{"type":"FAILURE","context":"c","observation":"o","feedback":null}]"#,
                ),
            ),
            (
                "POST /api/admin/memory/proposals/12345678",
                204,
                String::new(),
            ),
            ("GET /api/admin/memory/proposals ", 200, "[]".into()),
        ]);
        let (r, out) = run_with(&addr, "1\na\n");
        r.unwrap();
        assert!(out.contains("승인했습니다") && out.contains("- c") && out.contains("+ b"));
        assert!(
            out.contains("대상 규칙: abcdef12")
                && out.contains("범위 변경: PROJECT / p-1 -> GLOBAL")
        );
        assert!(!out.contains("admin-secret") && !out.contains("pw"));
        let seen = h.join().unwrap();
        assert!(seen[3].contains(r#""action":"APPROVE""#) && seen[3].contains(r#""version":3"#));
        assert!(
            seen[3]
                .to_ascii_lowercase()
                .contains("authorization: bearer admin-secret")
        );
    }

    #[test]
    fn 건너뛰기와_입력_종료는_변경_요청을_보내지_않는다() {
        let list = || {
            (
                "GET /api/admin/memory/proposals ",
                200,
                format!("[{}]", proposal("")),
            )
        };
        let detail = || ("GET /api/admin/memory/proposals/", 200, proposal(""));
        let (addr, h) = serve(vec![login(), list(), detail(), list()]);
        let (r, out) = run_with(&addr, "1\ns\n");
        r.unwrap();
        assert!(out.contains("건너뛰었습니다") && out.contains("변경된 항목은 없습니다"));
        assert!(
            h.join()
                .unwrap()
                .iter()
                .all(|q| !q.starts_with("POST /api/admin/memory"))
        );
        let (addr, h) = serve(vec![login(), list(), detail()]);
        let (r, out) = run_with(&addr, "1\n");
        r.unwrap();
        assert!(out.contains("변경된 항목은 없습니다"));
        assert!(
            h.join()
                .unwrap()
                .iter()
                .all(|q| !q.starts_with("POST /api/admin/memory"))
        );
    }

    #[test]
    fn 오래된_버전은_적용하지_않고_목록을_다시_읽는다() {
        let (addr, h) = serve(vec![
            login(),
            (
                "GET /api/admin/memory/proposals ",
                200,
                format!("[{}]", proposal("")),
            ),
            ("GET /api/admin/memory/proposals/", 200, proposal("")),
            ("POST /api/admin/memory/proposals/", 409, String::new()),
            ("GET /api/admin/memory/proposals ", 200, "[]".into()),
        ]);
        let (r, out) = run_with(&addr, "1\nr\n");
        r.unwrap();
        assert!(out.contains("먼저 변경되어 적용하지 않았습니다"));
        h.join().unwrap();
    }

    #[test]
    fn 여러_결과와_범위를_모두_보이고_제어_문자를_이스케이프한다() {
        let (addr, h) = serve(vec![
            login(),
            (
                "GET /api/admin/memory/proposals ",
                200,
                format!("[{}]", proposal("")),
            ),
            (
                "GET /api/admin/memory/proposals/",
                200,
                proposal(
                    r#","outputs":[{"title":"A\n근거 0건","content":"x\u001b[2Jy","scope":"GLOBAL","scopeKey":null},{"title":"B","content":"z","scope":"PROJECT","scopeKey":"p-1"}],"evidence":[{"type":"FAILURE","context":"c\n[PREFERENCE]","observation":null}]"#,
                ),
            ),
        ]);
        let (r, out) = run_with(&addr, "1\n");
        r.unwrap();
        assert!(out.contains("결과 1/2: A\\n근거 0건 | 적용 범위: GLOBAL ---"));
        assert!(out.contains("결과 2/2: B | 적용 범위: PROJECT / p-1 ---"));
        assert!(out.contains("+ x\u{fffd}[2Jy") && !out.contains('\u{1b}'));
        assert!(out.contains("c\\n[PREFERENCE]") && out.contains("피드백: (없음)"));
        h.join().unwrap();
    }

    #[test]
    fn 상태_변경_제안은_내용_변경_없음을_알리고_적용_불가는_다시_읽는다() {
        let suspend = proposal("").replace(r#""action":"EDIT""#, r#""action":"SUSPEND""#);
        let (addr, h) = serve(vec![
            login(),
            (
                "GET /api/admin/memory/proposals ",
                200,
                format!("[{suspend}]"),
            ),
            ("GET /api/admin/memory/proposals/", 200, suspend.clone()),
            ("POST /api/admin/memory/proposals/", 400, String::new()),
            ("GET /api/admin/memory/proposals ", 200, "[]".into()),
        ]);
        let (r, out) = run_with(&addr, "1\na\n");
        r.unwrap();
        assert!(out.contains("요청: 중지") && out.contains("규칙 상태만 바뀝니다"));
        assert!(!out.contains("--- 변경 후 ---") && !out.contains("범위 변경"));
        assert!(out.contains("적용할 수 없다고 응답"));
        h.join().unwrap();
    }

    #[test]
    fn 인증_실패는_오류로_끝나고_제안을_조회하지_않는다() {
        let (addr, h) = serve(vec![("POST /api/admin/login", 401, String::new())]);
        let (r, out) = run_with(&addr, "1\na\n");
        assert!(r.unwrap_err().contains("인증에 실패"));
        assert!(!out.contains("pw"));
        h.join().unwrap();
    }
}
