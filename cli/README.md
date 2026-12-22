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

저장소를 받은 경우에는 `sh cli/install.sh` 또는 `powershell -ExecutionPolicy Bypass -File cli/install.ps1`을 실행해도 됩니다. 최신 정식 릴리스를 내려받아 SHA256SUMS를 검증한 뒤 기존 바이너리를 교체합니다. 설치 후 `omnia update`로 최신 정식 릴리스로 업데이트할 수 있으며, `omnia update --version <tag>`로 특정 릴리스나 Pre-release를 지정할 수 있습니다. 설치 스크립트를 다시 실행해 업데이트할 수도 있습니다. 직접 빌드한 development 버전은 설치 스크립트로 교체해야 합니다.

특정 릴리스나 Pre-release를 설치하려면 `OMNIA_VERSION`에 태그를 지정합니다. `OMNIA_INSTALL_DIR`로 설치 경로를 바꿀 수 있습니다. 기본 경로는 Unix의 `~/.local/bin`과 Windows의 `%LOCALAPPDATA%\Omnia\bin`입니다. PATH에 해당 경로가 없으면 직접 추가하세요. 제거하려면 설치 디렉터리의 `omnia` 또는 `omnia.exe`를 삭제합니다. 인증 정보와 동기화한 스킬, 지침, 훅, 플러그인은 별도로 남습니다.

직접 빌드하려면 이 디렉터리에서 `cargo build --release`를 실행합니다.

## 로그인과 동기화

`omnia login https://server.example`을 실행하고 요청에 따라 머신 토큰을 입력하거나 표준 입력으로 전달합니다. 로그인은 토큰을 검증한 뒤 `~/.omnia/credentials.json`에 저장하고 자동으로 동기화합니다. 동기화를 건너뛰려면 `omnia login --no-sync https://server.example`을 실행합니다. 동기화에 실패해도 인증 정보는 유지되며 `omnia sync`로 다시 시도할 수 있습니다.

로그인과 동기화는 서버의 최소 CLI 버전을 확인합니다. 버전이 너무 낮으면 `omnia update` 안내와 함께 중단하고, 서버보다 낮으면 경고 후 계속합니다. 개발 빌드와 버전 헤더가 없는 이전 서버에서는 확인을 건너뜁니다.

`omnia sync`는 접근이 허용된 스킬과 지침을 설치합니다. 지침은 [지침 동기화](#지침-동기화)를 참고하세요. Codex와 Claude Code는 각 설정 디렉터리로 감지하며 `CODEX_HOME`, `CLAUDE_CONFIG_DIR`로 해당 감지 경로를 바꿀 수 있습니다. Codex 스킬은 항상 `~/.agents/skills`에, Claude Code 스킬은 각 설정 디렉터리 아래 `skills`에 설치합니다. 공통 스킬은 감지된 각 도구에 복사하며 도구별 스킬이 우선합니다.

감지된 도구를 비활성화하려면 `~/.omnia/config.json`을 만듭니다.

```json
{"disabled": ["CLAUDE_CODE"]}
```

동기화가 끝나면 스킬, 지침, 훅, 플러그인의 설치·변경·삭제와 충돌·실패를 합쳐 한 줄로 출력합니다. 변경이 없으면 `Sync complete: no changes`를 출력합니다. 충돌이나 실패가 하나라도 있으면 다른 자산의 처리를 계속한 뒤 종료 코드 1을 반환합니다.

CLI는 설치한 파일을 `~/.omnia/state.json`으로 추적합니다. 관리하지 않는 디렉터리의 파일이 서버와 정확히 일치하면 관리 대상으로 등록하고, 다른 비관리 디렉터리나 로컬에서 수정된 설치는 충돌로 보고합니다. `omnia sync --force`는 관리 대상의 로컬 변경을 덮어쓸 수 있지만 비관리 디렉터리는 교체하지 않습니다. 서버에서 제거된 자산은 변경되지 않은 관리 파일만 삭제합니다. Markdown이나 일반 텍스트가 아닌 파일 또는 셔뱅으로 시작하는 파일이 포함된 스킬은 해당 파일이 바뀌면 대화형 승인이 필요하며, 터미널이 없으면 대기 상태로 남습니다. MCP 자산은 건너뜁니다. 훅과 플러그인은 [훅 동기화](#훅-동기화)와 [플러그인 동기화](#플러그인-동기화)를 참고하세요.

## 지침 동기화

허용된 INSTRUCTION은 Claude Code의 `CLAUDE.md`, Codex 설정 폴더의 `AGENTS.md`에서 Omnia 표시 구간에 동기화합니다. 공통 지침을 이름순으로 먼저 넣고 도구 전용 지침을 이름순으로 이어 붙이며, 이름이 같으면 도구 전용 지침이 우선합니다. 각 자산에는 비어 있지 않고 Omnia 표시 문자열을 포함하지 않는 `INSTRUCTION.md` 하나가 필요합니다.

동기화는 승인 없이 구간 변경 전후를 출력하고 구간 밖 내용은 보존합니다. 로컬에서 수정했거나 관리 기록이 없는 구간은 충돌로 보고하며 `--force`로 교체할 수 있습니다. 표시가 손상되었거나 중복되면 강제로도 변경하지 않습니다. 허용이 해제되면 변경되지 않은 관리 구간을 제거합니다. Codex의 `AGENTS.override.md`에 내용이 있으면 경고하며 해당 파일은 수정하지 않습니다.

## 훅 동기화

HOOK 자산은 대상을 Claude Code, Codex, 공통 중에서 고릅니다. 공통 훅은 감지된 도구마다 설치하며, 같은 이름의 도구 전용 훅이 있으면 그 도구에서는 전용 훅이 우선합니다. 자산은 `hooks.json` 하나와 스크립트 파일로 구성하며, 하위 폴더는 쓸 수 없습니다. `hooks.json`은 설정 파일의 `hooks` 값과 같은 형식으로 이벤트별 그룹을 적습니다.

```json
{"PreToolUse": [{"matcher": "Bash", "hooks": [{"type": "command", "command": "python3 {{dir}}/guard.py", "timeout": 5}]}]}
```

스크립트는 `<설정 폴더>/hooks/omnia/<자산 이름>/`에 실행 권한으로 설치합니다. `{{dir}}`는 이 경로로 바뀌며, `command`에서는 따옴표로 감싸 넣습니다. 그룹은 Claude Code의 `settings.json`, Codex의 `hooks.json`에서 해당 이벤트 목록 끝에 추가합니다. 다른 설정 키와 사용자가 만든 훅은 그대로 둡니다.

Claude Code는 `command`, `prompt`, `agent` 유형을 쓸 수 있고, Codex는 `command`만 쓸 수 있습니다. `command`의 첫 단어는 PATH에 있는 인터프리터이거나 자산에 포함된 `{{dir}}/` 파일이어야 합니다. 찾지 못하면 경고를 출력하고 해당 자산을 건너뜁니다.

공통 훅은 두 도구에서 모두 동작하는 부분만 쓸 수 있습니다. 이벤트는 `SessionStart`, `SessionEnd`, `UserPromptSubmit`, `PreToolUse`, `PostToolUse`, `PermissionRequest`, `SubagentStart`, `SubagentStop`, `PreCompact`, `PostCompact`, `Stop`, `Interrupt` 12개이고, 그룹은 `matcher`와 `hooks`, 훅은 `type`이 `command`이며 `command`, `timeout`(양의 정수), `statusMessage`, `async`만 허용합니다. 그 밖의 필드는 거부합니다. 스크립트가 받는 `tool_input` 형식은 도구마다 다릅니다. Codex의 `apply_patch`는 패치 형식이고 Claude Code의 `Edit`는 `file_path`와 `old_string`이므로 스크립트가 양쪽 입력을 모두 처리해야 합니다. Codex의 `matcher`는 `Bash`를 `exec_command`로, `Edit`와 `Write`를 `apply_patch`로도 인식합니다.

설치하거나 바뀔 때는 그룹과 스크립트 내용을 보여 주고 승인을 받습니다. 터미널이 없으면 대기 상태로 남습니다. Claude Code는 실행 중인 세션에도 바로 반영됩니다. Codex는 `/hooks`에서 승인해야 실행됩니다.

설치한 스크립트나 그룹을 손으로 고치면 충돌로 보고하고 건너뜁니다. `--force`를 주면 새 버전을 설치하되, 고친 그룹은 지우지 않고 경고만 출력합니다. 필요 없으면 직접 지우세요. 허용이 해제되거나 자산이 삭제되면 변경되지 않은 그룹과 스크립트를 지웁니다. 남겨 둔 그룹이 지워진 스크립트를 가리킬 수 있으니 경고가 나오면 확인하세요.

## 플러그인 동기화

PLUGIN 자산은 대상을 Claude Code, Codex, 공통 중에서 고릅니다. 공통 플러그인은 감지된 도구마다 설치하며, 같은 이름의 도구 전용 플러그인이 있으면 그 도구에서는 전용이 우선합니다. 자산은 `plugin.json` 하나로 구성합니다.

```json
{"marketplace": {"name": "claude-code-plugins", "source": "anthropics/claude-code"}, "plugin": "commit-commands"}
```

출처는 `owner/repo`, `https://` 또는 `ssh://` Git 주소, `git@host:path`를 쓸 수 있고, `#브랜치`나 `#태그`로 버전을 고정할 수 있습니다. 공통 플러그인은 출처 저장소에 두 도구용 마켓플레이스가 모두 있어야 하며, 한쪽이 없으면 그 도구만 실패로 보고하고 다른 도구는 계속 설치합니다. 마켓플레이스 이름은 출처 저장소에 선언된 이름과 같아야 합니다. 다르면 추가한 마켓플레이스를 되돌리고 오류로 보고합니다. Codex에서 `openai-curated`처럼 예약된 이름은 추가할 수 없습니다.

설치는 `claude plugin`과 `codex plugin` 명령으로 하므로 해당 도구가 PATH에 있어야 합니다. 없으면 건너뜁니다. 마켓플레이스가 없으면 먼저 추가하고 플러그인을 설치합니다. 승인은 `omnia sync`에서 한 번만 받고, 도구에는 확인 없이 설치합니다. 플러그인에는 훅, MCP 서버, 명령이 들어 있을 수 있으니 믿을 수 있는 출처만 등록하세요.

이미 사용자가 설치한 플러그인은 "already installed by user; not managed"로 표시하고 관리하지 않습니다. 자산이 삭제되어도 지우지 않습니다. 허용이 해제되거나 자산이 삭제되면 Omnia가 설치한 플러그인만 지웁니다. Omnia가 추가한 마켓플레이스는 그 마켓플레이스의 플러그인이 하나도 남지 않을 때만 지웁니다.

Claude Code는 `/reload-plugins`를 실행하거나 새 세션을 열면 적용됩니다. Codex는 새 세션에서 적용되고, 플러그인에 포함된 훅은 `/hooks`에서 승인해야 실행됩니다.

## 로컬 스킬 가져오기

`omnia import <스킬-폴더>... [--target common|claude-code|codex]`로 로컬 스킬을 업로드하고 이 머신에 접근을 허용합니다. 스킬 폴더를 담은 상위 디렉터리도 지정할 수 있습니다. 기본 대상은 `common`입니다. 가져오기에는 대화형 터미널과 관리자 비밀번호가 필요합니다. 확인 전에 파일 목록과 신규·동일·새 버전 여부를 보여줍니다. 새 버전은 해당 자산을 이미 허용받은 다른 머신에도 영향을 줍니다. 안전하지 않거나 지원하지 않는 파일이 있으면 해당 스킬 전체를 건너뜁니다.

가져온 뒤 sync는 내용이 동일한 기존 로컬 폴더를 다시 쓰지 않고 관리 대상으로 등록할 수 있습니다. 이후 접근이 해제되면 sync가 변경되지 않은 관리 파일을 삭제하므로 해당 폴더도 지워질 수 있습니다.

가져오기는 스킬 폴더와 상위 폴더의 심볼릭 링크를 따라가며 미리보기에 실제 경로를 보여줍니다. 스킬 폴더 자체가 심볼릭 링크이면 sync는 관리하지 않고 충돌로 보고합니다. 상위 폴더만 링크인 경우 sync가 스킬 폴더를 관리하며 접근 해제 시 삭제할 수 있습니다. 스킬 내부에 링크가 있으면 해당 스킬을 건너뜁니다.

## 메모리 제안 검토

`omnia review`는 검토 대기 중인 메모리 제안을 목록으로 보여주고, 선택한 제안의 작업 종류(새 규칙·수정·중지·재개·보관)·대상 규칙·적용 범위(범위 변경 포함)·사유·변경 차이·근거를 확인한 뒤 승인(`a`)·거절(`r`)·건너뛰기(`s`)를 고르게 합니다. `omnia login`으로 저장한 서버 주소를 쓰며, 대화형 터미널과 관리자 비밀번호가 필요합니다. 비밀번호와 관리자 토큰은 저장하거나 출력하지 않고 실행이 끝나면 사라집니다.

- 승인·거절은 결정 직전에 다시 읽은 최신 버전으로 보냅니다. 그 사이 다른 곳에서 먼저 처리되었으면 적용하지 않고 목록을 새로 불러옵니다.
- 건너뛰기, 입력 종료(EOF), `q`, 인증 실패에서는 아무것도 변경하지 않습니다.
- 결과는 서버에 바로 반영되어 MCP와 대시보드(`/memory`)에서도 같게 보입니다.
- 메모리 활성화만 처리하며 Registry 자산 발행은 별도입니다.
