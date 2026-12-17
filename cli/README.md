# Omnia CLI

## 설치와 업데이트

macOS ARM과 Linux x86_64·ARM64에서는 다음 명령으로 설치합니다.

```sh
curl -fsSL https://raw.githubusercontent.com/juny0955/omnia/main/cli/install.sh | sh
```

Windows x86_64에서는 PowerShell 5.1 이상으로 실행합니다.

```powershell
irm https://raw.githubusercontent.com/juny0955/omnia/main/cli/install.ps1 | iex
```

저장소를 받은 경우에는 `sh cli/install.sh` 또는 `powershell -ExecutionPolicy Bypass -File cli/install.ps1`을 실행해도 됩니다. 최신 정식 릴리스를 내려받아 SHA256SUMS를 검증한 뒤 기존 바이너리를 교체합니다. 업데이트할 때도 같은 명령을 실행합니다.

특정 릴리스나 Pre-release를 설치하려면 `OMNIA_VERSION`에 태그를 지정합니다. `OMNIA_INSTALL_DIR`로 설치 경로를 바꿀 수 있습니다. 기본 경로는 Unix의 `~/.local/bin`과 Windows의 `%LOCALAPPDATA%\Omnia\bin`입니다. PATH에 해당 경로가 없으면 직접 추가하세요. 제거하려면 설치 디렉터리의 `omnia` 또는 `omnia.exe`를 삭제합니다. 인증 정보와 동기화한 스킬, 지침은 별도로 남습니다.

직접 빌드하려면 이 디렉터리에서 `cargo build --release`를 실행합니다.

## 로그인과 동기화

`omnia login https://server.example`을 실행하고 요청에 따라 머신 토큰을 입력하거나 표준 입력으로 전달합니다. 로그인은 토큰을 검증한 뒤 `~/.omnia/credentials.json`에 저장하고 자동으로 동기화합니다. 동기화를 건너뛰려면 `omnia login --no-sync https://server.example`을 실행합니다. 동기화에 실패해도 인증 정보는 유지되며 `omnia sync`로 다시 시도할 수 있습니다.

`omnia sync`는 접근이 허용된 스킬과 지침을 설치합니다. 지침은 [지침 동기화](#지침-동기화)를 참고하세요. Codex, Claude Code, Hermes는 각 설정 디렉터리로 감지하며 `CODEX_HOME`, `CLAUDE_CONFIG_DIR`, `HERMES_HOME`으로 해당 감지 경로를 바꿀 수 있습니다. Codex 스킬은 항상 `~/.agents/skills`에, Claude Code와 Hermes 스킬은 각 설정 디렉터리 아래 `skills`에 설치합니다. 공통 스킬은 감지된 각 도구에 복사하며 도구별 스킬이 우선합니다.

감지된 도구를 비활성화하려면 `~/.omnia/config.json`을 만듭니다.

```json
{"disabled": ["CLAUDE_CODE", "HERMES"]}
```

CLI는 설치한 파일을 `~/.omnia/state.json`으로 추적합니다. 관리하지 않는 디렉터리의 파일이 서버와 정확히 일치하면 관리 대상으로 등록하고, 다른 비관리 디렉터리나 로컬에서 수정된 설치는 충돌로 보고합니다. `omnia sync --force`는 관리 대상의 로컬 변경을 덮어쓸 수 있지만 비관리 디렉터리는 교체하지 않습니다. 서버에서 제거된 자산은 변경되지 않은 관리 파일만 삭제합니다. Markdown이나 일반 텍스트가 아닌 파일 또는 셔뱅으로 시작하는 파일이 포함된 스킬은 해당 파일이 바뀌면 대화형 승인이 필요하며, 터미널이 없으면 대기 상태로 남습니다. MCP, HOOK, PLUGIN 자산은 건너뜁니다.

## 지침 동기화

허용된 INSTRUCTION은 Claude Code의 `CLAUDE.md`, Codex 설정 폴더의 `AGENTS.md`, Hermes의 `SOUL.md`에서 Omnia 표시 구간에 동기화합니다. 공통 지침을 이름순으로 먼저 넣고 도구 전용 지침을 이름순으로 이어 붙이며, 이름이 같으면 도구 전용 지침이 우선합니다. 각 자산에는 비어 있지 않고 Omnia 표시 문자열을 포함하지 않는 `INSTRUCTION.md` 하나가 필요합니다.

동기화는 승인 없이 구간 변경 전후를 출력하고 구간 밖 내용은 보존합니다. 로컬에서 수정했거나 관리 기록이 없는 구간은 충돌로 보고하며 `--force`로 교체할 수 있습니다. 표시가 손상되었거나 중복되면 강제로도 변경하지 않습니다. 허용이 해제되면 변경되지 않은 관리 구간을 제거합니다. Hermes는 기존 정체성 내용이 없는 파일에 지침을 추가하지 않습니다. Codex의 `AGENTS.override.md`에 내용이 있으면 경고하며 해당 파일은 수정하지 않습니다.

## 로컬 스킬 가져오기

`omnia import <스킬-폴더>... [--target common|claude-code|codex|hermes]`로 로컬 스킬을 업로드하고 이 머신에 접근을 허용합니다. 스킬 폴더를 담은 상위 디렉터리도 지정할 수 있습니다. 기본 대상은 `common`입니다. 가져오기에는 대화형 터미널과 관리자 비밀번호가 필요합니다. 확인 전에 파일 목록과 신규·동일·새 버전 여부를 보여줍니다. 새 버전은 해당 자산을 이미 허용받은 다른 머신에도 영향을 줍니다. 안전하지 않거나 지원하지 않는 파일이 있으면 해당 스킬 전체를 건너뜁니다.

가져온 뒤 sync는 내용이 동일한 기존 로컬 폴더를 다시 쓰지 않고 관리 대상으로 등록할 수 있습니다. 이후 접근이 해제되면 sync가 변경되지 않은 관리 파일을 삭제하므로 해당 폴더도 지워질 수 있습니다.

가져오기는 스킬 폴더와 상위 폴더의 심볼릭 링크를 따라가며 미리보기에 실제 경로를 보여줍니다. 스킬 폴더 자체가 심볼릭 링크이면 sync는 관리하지 않고 충돌로 보고합니다. 상위 폴더만 링크인 경우 sync가 스킬 폴더를 관리하며 접근 해제 시 삭제할 수 있습니다. 스킬 내부에 링크가 있으면 해당 스킬을 건너뜁니다.
