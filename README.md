<div align="center">

<img src="docs/images/logo.svg" alt="" width="96" height="96">

# Omnia

**AI 에이전트가 지식과 프로젝트를 함께 쓰는 자체 호스팅 플랫폼**

[![CI](https://github.com/juny0955/omnia/actions/workflows/ci.yml/badge.svg)](https://github.com/juny0955/omnia/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/juny0955/omnia)](https://github.com/juny0955/omnia/releases)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

</div>

## 프로젝트 소개

Omnia는 흩어져 있는 개인의 지식과 프로젝트 기록을 한곳에 모으고, AI 에이전트가 이를 정리하고 활용하게 하는 플랫폼입니다.

Claude Code 같은 외부 에이전트가 MCP로 정보를 제출하면, 내부 큐레이터 에이전트가 분석해 지식 문서나 프로젝트 문서로 정리합니다. 쌓인 내용은 어느 에이전트에서든 다시 찾아 쓸 수 있고, 데이터는 내 서버에 남습니다. 에이전트가 작업하며 받은 교정과 선호는 경험으로 모이고, 승인한 규칙은 메모리로 다른 에이전트에도 적용됩니다. 여러 머신에서 쓰는 스킬, 지침, 훅, 플러그인도 한곳에서 관리하고 CLI로 동기화합니다.

![프로젝트 작업 보드](docs/images/dashboard.png)

## 핵심 기능

- **개인 메모리** — 경험에서 발견한 규칙을 검토하고 승인하면 해당 범위의 에이전트가 조회합니다. [메모리 설정](docs/development.md#개인-메모리)
- **정보 수집** — MCP로 제출한 정보를 Inbox에 모읍니다.
- **자동 큐레이션** — 내부 에이전트가 Inbox를 지식 문서와 프로젝트 문서로 정리합니다.
- **지식 검색** — 에이전트가 MCP로 문서를 검색하고 읽습니다.
- **프로젝트 관리** — 프로젝트의 문서, 작업, 진행 기록을 여러 에이전트가 공유합니다.
- **빠른 판단** — 판단 전용 모델로 분류와 필터링을 처리합니다. 판단 모델과 큐레이션 판단 사용을 켜면 내부 큐레이터가 보존 가치가 낮은 항목을 LLM 호출 전에 걸러 냅니다. 판단 모델을 켜면 에이전트도 MCP 도구로 쓸 수 있습니다.
- **머신과 에이전트 관리** — 머신별로 에이전트를 묶어 보고, 토큰과 권한을 부여합니다.
- **스킬, 지침, 훅, 플러그인 관리** — 머신별로 사용할 자산을 허용합니다. 기본 자산은 새 머신에 자동으로 허용됩니다. 대상을 "공통"으로 두면 감지된 도구마다 설치하며, 훅과 플러그인의 공통 제약은 [CLI 안내](cli/README.md)를 참고하세요.
- **중앙 설정** — LLM 프로바이더와 모델, 실행 스케줄을 관리합니다.
- **CLI** — 로그인하면 허용된 스킬과 지침, 훅과 플러그인을 Claude Code와 Codex에 설치합니다. 로컬 스킬을 서버로 가져올 수도 있습니다. [사용 안내](cli/README.md)
- **웹 대시보드** — 지식, 프로젝트, 머신, 설정과 실행 이력을 관리합니다. Runtime과 Executions는 실험 기능입니다.

## 시스템 아키텍처

Spring Modulith 기반의 모듈러 모놀리스이며, 대시보드까지 하나의 애플리케이션으로 배포합니다.

<img src="docs/images/architecture.svg" alt="Omnia 시스템 아키텍처" width="100%">

1. 에이전트가 MCP로 정보를 제출하면 Inbox에 쌓입니다.
2. 내부 큐레이터가 판단 모델 또는 큐레이터 LLM으로 보존 가치와 정리 대상을 판단합니다.
3. 나머지는 LLM이 지식 문서나 프로젝트 문서로 정리하고, 에이전트는 MCP로 찾아 씁니다.
4. 에이전트가 제출한 경험은 내부 큐레이터가 분석해 메모리 후보와 개선 제안으로 만들고, 관리자가 승인한 규칙만 에이전트가 조회합니다.
5. 머신에서는 CLI가 허용된 스킬, 지침, 훅, 플러그인을 내려받아 각 도구에 설치합니다.

## 기술 스택

| 영역 | 기술 |
|---|---|
| Backend | Java 27, Spring Boot, Spring Modulith, Spring AI, jOOQ, Flyway |
| Frontend | React, TypeScript, Vite |
| CLI | Rust |
| Database | PostgreSQL 18 |
| Infra | Docker, GitHub Actions, Tailscale |

## 빠른 시작

Java 27, Node.js 24, Docker가 필요합니다.

```bash
git clone https://github.com/juny0955/omnia.git && cd omnia

(cd frontend && npm ci && npm run build)
docker compose up -d

# 관리자 비밀번호의 bcrypt 해시를 만들어 설정합니다.
htpasswd -nBC 10 "" | tr -d ':\n'; echo
export OMNIA_ADMIN_PASSWORD_HASH='<해시>'
export OMNIA_LLM_MASTER_KEY="$(openssl rand -base64 32)"

cd backend
./gradlew bootRun
```

`http://localhost:8080`에서 대시보드를 엽니다. `OMNIA_LLM_MASTER_KEY`는 대시보드에 LLM 또는 Jev API 키를 저장하고 복호화하는 데 필요하니 같은 값을 계속 사용하세요. Settings에서 판단 모델과 LLM 호출 설정을, Curation에서 큐레이션 판단 사용 여부와 임계값·한도를 바꿀 수 있습니다. 판단 모델 사용과 큐레이션 판단 사용은 대시보드에서만 켭니다. 로컬 LLM 프로바이더는 API 키를 비워도 됩니다.

환경 변수와 테스트는 [개발 문서](docs/development.md), 서버 배포와 DB 백업은 [배포 문서](docs/deployment.md)를 참고하세요.

## 새 머신 연결

토큰은 두 가지입니다. **머신 토큰**은 CLI가 자산을 동기화할 때, **에이전트 토큰**은 에이전트가 MCP에 접속할 때 씁니다.

1. 대시보드의 Machines 화면에서 머신을 추가하고 머신 토큰을 발급합니다. 기본 자산인 `omnia` 지침은 자동으로 허용되며, 다른 자산은 "자산 접근"에서 허용합니다. 스킬, 지침, 훅, 플러그인은 Registry 화면에서 등록합니다.
2. 머신에 CLI를 설치하고 로그인합니다. 허용된 자산이 바로 설치됩니다. 훅과 플러그인은 설치 전에 터미널에서 승인을 받습니다.

   ```bash
   curl -fsSL https://raw.githubusercontent.com/juny0955/omnia/main/cli/install.sh | sh
   omnia login http://<호스트>:8080
   ```

3. Machines 화면의 해당 머신에서 에이전트를 추가하고 에이전트 토큰을 발급한 뒤, 아래 [MCP 연동](#mcp-연동)을 따라 연결합니다. MCP 설정은 CLI가 동기화하지 않습니다.

![Machines 화면](docs/images/machines.png)

이후 서버에서 바꾼 자산은 `omnia sync`를 실행하면 반영됩니다. Windows 설치 방법과 자세한 동작은 [CLI 문서](cli/README.md)를 참고하세요.

## MCP 연동

에이전트 토큰으로 연결합니다. 예를 들어 Claude Code에서는 다음 명령을 실행합니다.

```bash
claude mcp add --transport http --scope user omnia http://<호스트>:8080/mcp \
  --header "Authorization: Bearer <에이전트 토큰>"
```

| 도구 | 설명 | 필요 권한 |
|---|---|---|
| `inbox_submit`, `inbox_status` | 지식과 프로젝트 문서에 반영할 정보 제출 및 처리 상태 확인 | `ingestion:submit` |
| `knowledge_search`, `knowledge_get`, `knowledge_tags` | 지식 검색과 조회 | `knowledge:read` |
| `judge_boolean`, `judge_choice`, `judge_score` | 텍스트를 판단 전용 모델로 빠르게 판단(예/아니오 확률, 선택지 분류, 단계 점수) | `decision:evaluate` |
| `memory_observe` | 경험 요약 제출 | `memory:observe` |
| `memory_search` | 활성 규칙 검색 | `memory:read` |
| `memory_feedback` | 적용한 메모리의 결과(도움·무관·오류·낡음·교정·미적용) 보고 | `memory:read`, `memory:observe` |
| `memory_proposal_list`, `memory_proposal_get` | 적용 범위에 맞는 검토 대기 제안과 근거 조회 | `project:read`, `memory:read`, `memory:review` |
| `memory_proposal_revise`, `memory_proposal_review` | 신규 후보의 수정안 작성과 검토 의견 기록. 최종 처리는 대시보드나 `omnia review`에서 관리자 인증 후 진행 | `project:read`, `memory:read`, `memory:review` |
| `project_list`, `project_get`, `project_context` | 프로젝트 목록, 상세, 작업 시작에 필요한 맥락 조회 | `project:read` |
| `project_document_list`, `project_document_get` | 프로젝트 문서 목록과 본문 조회 | `project:read` |
| `project_task_list`, `project_task_get` | 작업 목록과 상세, 하위 작업, 기록 조회 | `project:read` |
| `project_task_create`, `project_task_update`, `project_task_note_add` | 작업 생성·수정 및 기록 추가 | `project:task:write` |

판단 모델은 기본적으로 꺼져 있습니다. 판단 도구를 쓰려면 Settings에서 Jev API 키를 설정하고 「판단 모델 사용」을 켭니다 (`OMNIA_JEV_API_KEY` 환경 변수로 키를 지정할 수도 있습니다). 켜진 판단 도구는 입력을 외부 서비스(TypeSafe Jev)로 전송하며, 꺼져 있으면 호출을 거부합니다. 판단을 사용하지 않는 큐레이션은 큐레이터 LLM이 판단합니다. 호출량은 에이전트당 기본 분당 30회로 제한되며 Settings에서 변경할 수 있고 입력 길이에도 상한이 있습니다. 결과는 확률이나 점수일 뿐이므로 임계값과 후속 행동은 호출하는 쪽이 정합니다.

## 개인 메모리

에이전트가 일하며 받은 교정과 선호를 규칙으로 만들어, 다음 작업부터 다른 에이전트도 같은 규칙을 따르게 합니다.

1. 에이전트가 `memory_observe`로 교정, 선호, 성공·실패 경험을 요약해 제출합니다.
2. 내부 큐레이터가 경험을 분석해 메모리 후보를 만듭니다. Memory의 경험 탭에서 직접 후보를 만들 수도 있습니다.
3. 관리자가 대시보드의 Memory 화면이나 `omnia review`에서 후보를 승인하면 활성 규칙이 됩니다. 자동으로 활성화되지 않습니다.
4. 에이전트는 `memory_search`나 `project_context`로 범위에 맞는 활성 규칙을 조회하고, 적용한 결과를 `memory_feedback`으로 보고합니다.
5. 내부 큐레이터는 피드백과 새 경험을 바탕으로 수정, 범위 변경, 통합, 분리, 중지, 보관을 제안하고, 관리자가 승인한 것만 반영합니다.

규칙의 적용 범위는 전역, 프로젝트, 머신 중 하나입니다. 에이전트에 `memory:observe`와 `memory:read` 권한을 켜야 쓸 수 있고 기본값은 꺼짐입니다. 경험 요약과 관련 규칙은 큐레이션에 설정한 LLM으로 전달되므로 비밀값, 개인 정보, 대화 전문은 제출하지 마세요. 자세한 설정과 검토 방법은 [개발 문서](docs/development.md#개인-메모리)를 참고하세요.

## MCP 사용 통계

대시보드의 Monitoring에서 MCP 도구 호출 수, 실패율, 권한 거부 수, 검색 무결과율과 도구별 응답 시간 p50/p95를 확인합니다. 도구별·에이전트별 호출, 실패, 거부와 일별 호출도 볼 수 있습니다. 조회 기간은 24시간, 7일, 30일, 90일 중에서 선택합니다.

도구 이름, 에이전트, 결과(성공·실패·거부), 오류 종류, 응답 시간, 요청·응답 크기, 결과 수, 서버 버전, 호출 시각을 수집합니다. 결과 수는 목록을 반환하는 일부 도구에서 기록하며 검색 무결과율은 `knowledge_search` 호출 중 결과가 없는 비율입니다. 도구 인자와 응답 내용, 프롬프트, 인증 정보는 수집하지 않습니다.

사용 통계는 이 서버 DB의 `telemetry` 스키마에만 저장하고 외부로 보내지 않으며, 수집을 끄는 설정은 없습니다. 90일이 지난 기록은 매일 03:00 UTC에 자동 삭제합니다. 서버 버전은 릴리스 이미지에 설정된 `OMNIA_VERSION`을 사용하며 소스 실행 시 기본값은 `dev`입니다.

## 로드맵

- 로컬·원격 AI 에이전트 연동 확대
- 금융, 일정, 활동 기록 등 개인 데이터 영역 확장
- 이벤트와 스케줄 기반 자동화
- 벡터 검색을 활용한 의미 검색
- 외부 서비스와 데이터 소스 연동

## 라이선스

[MIT License](LICENSE)
