<div align="center">

<img src="docs/images/logo.svg" alt="" width="96" height="96">

# Omnia

**AI 에이전트가 함께 쓰는 자체 호스팅 개인 지식 플랫폼**

[![CI](https://github.com/juny0955/omnia/actions/workflows/ci.yml/badge.svg)](https://github.com/juny0955/omnia/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/juny0955/omnia)](https://github.com/juny0955/omnia/releases)
[![License](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

</div>

## 프로젝트 소개

Omnia는 흩어져 있는 개인의 지식과 기록을 한곳에 모으고, AI 에이전트가 이를 정리하고 활용하게 하는 플랫폼입니다.

Claude Code 같은 외부 에이전트가 MCP로 정보를 제출하면, 내부 큐레이터 에이전트가 분석해 지식 문서로 만듭니다. 쌓인 지식은 어느 에이전트에서든 다시 검색해 쓸 수 있고, 데이터는 내 서버에 남습니다.

<!-- 대시보드 스크린샷: docs/images/dashboard.png 를 넣은 뒤 주석을 해제합니다.
![대시보드](docs/images/dashboard.png)
-->

## 핵심 기능

- **지식 수집** — MCP로 제출한 정보를 Inbox에 모읍니다.
- **자동 큐레이션** — 내부 에이전트가 Inbox를 지식 문서와 태그로 정리합니다.
- **지식 검색** — 에이전트가 MCP로 문서를 검색하고 읽습니다.
- **빠른 판단** — 판단 전용 모델로 분류와 필터링을 처리합니다. 큐레이터는 보존 가치가 낮은 항목을 LLM 호출 전에 걸러 내고, 에이전트도 MCP 도구로 쓸 수 있습니다.
- **에이전트 관리** — 에이전트별 토큰과 권한을 부여합니다.
- **중앙 설정** — LLM 프로바이더와 모델, 실행 스케줄을 관리합니다.
- **웹 대시보드** — 지식과 설정, 실행 이력을 한 화면에서 봅니다.

## 시스템 아키텍처

Spring Modulith 기반의 모듈러 모놀리스이며, 대시보드까지 하나의 애플리케이션으로 배포합니다.

<img src="docs/images/architecture.png" alt="Omnia 시스템 아키텍처" width="100%">

1. 에이전트가 MCP로 정보를 제출하면 Inbox에 쌓입니다.
2. 큐레이터가 판단 모듈로 보존 가치를 먼저 확인해 확실히 낮은 항목은 반려합니다.
3. 나머지는 LLM이 문서와 태그로 정리해 Knowledge에 저장하고, 에이전트는 MCP로 검색해 씁니다.

## 기술 스택

| 영역 | 기술 |
|---|---|
| Backend | Java 27, Spring Boot, Spring Modulith, Spring AI, jOOQ, Flyway |
| Frontend | React, TypeScript, Vite |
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

`http://localhost:8080`에서 대시보드를 엽니다. `OMNIA_LLM_MASTER_KEY`는 저장한 LLM API 키를 복호화하는 데 필요하니 같은 값을 계속 사용하세요.

환경 변수와 테스트는 [개발 문서](docs/development.md), 서버 배포와 DB 백업은 [배포 문서](docs/deployment.md)를 참고하세요.

## MCP 연동

대시보드의 Agents 화면에서 에이전트를 등록하고 토큰을 발급한 뒤 연결합니다.

```bash
claude mcp add --transport http --scope user omnia http://<호스트>:8080/mcp \
  --header "Authorization: Bearer <에이전트 토큰>"
```

| 도구 | 설명 | 필요 권한 |
|---|---|---|
| `inbox_submit`, `inbox_status` | 지식과 프로젝트 문서에 반영할 정보 제출 및 처리 상태 확인 | `ingestion:submit` |
| `knowledge_search`, `knowledge_get`, `knowledge_tags` | 지식 검색과 조회 | `knowledge:read` |
| `judge_boolean`, `judge_choice`, `judge_score` | 텍스트를 판단 전용 모델로 빠르게 판단(예/아니오 확률, 선택지 분류, 단계 점수) | `decision:evaluate` |
| `project_list`, `project_get`, `project_context` | 프로젝트 목록, 상세, 작업 시작에 필요한 맥락 조회 | `project:read` |
| `project_document_list`, `project_document_get` | 프로젝트 문서 목록과 본문 조회 | `project:read` |
| `project_task_list`, `project_task_get` | 작업 목록과 상세, 하위 작업, 기록 조회 | `project:read` |
| `project_task_create`, `project_task_update`, `project_task_note_add` | 작업 생성·수정 및 기록 추가 | `project:task:write` |

판단 도구는 입력을 외부 서비스(TypeSafe Jev)로 전송하며, `OMNIA_JEV_API_KEY`를 설정해야 동작합니다. 호출량은 에이전트당 분당 30회로 제한되고 입력 길이에도 상한이 있습니다. 결과는 확률이나 점수일 뿐이므로 임계값과 후속 행동은 호출하는 쪽이 정합니다.

## 로드맵

- 로컬·원격 AI 에이전트 연동 확대
- 금융, 일정, 활동 기록 등 개인 데이터 영역 확장
- 이벤트와 스케줄 기반 자동화
- 벡터 검색을 활용한 의미 검색
- 외부 서비스와 데이터 소스 연동

## 라이선스

[MIT License](LICENSE)

### Registry 자산 관리

관리자 대시보드의 Registry에서 SKILL, INSTRUCTION, MCP, HOOK, PLUGIN 자산을 등록하고 파일 묶음의 버전을 게시·조회할 수 있다. 대상은 COMMON, CLAUDE_CODE, CODEX, HERMES이며 HOOK과 PLUGIN은 도구별 대상으로만 등록한다. 파일 경로는 상대 경로이며 버전당 최대 50개, 파일당 최대 100,000자다. Machines 화면에서 머신별 자산 접근을 허용하거나 회수한다. 에이전트는 선택적으로 머신에 소속된다. 로컬 텍스트 파일을 업로드하거나 화면에서 직접 파일을 편집할 수 있다.

관리자 인증 후 `/api/admin/assets`에서 목록 조회와 등록을, `/api/admin/assets/{id}/versions`에서 버전 목록과 게시를, `/api/admin/assets/{id}/versions/{version}`에서 내용을 조회한다. `/api/admin/assets/{id}/access`는 접근 목록을 반환하며 `/api/admin/assets/{id}/access/{machineId}`에 PUT 또는 DELETE로 접근을 허용하거나 회수한다. 머신 토큰으로 GET /api/machine/me, /api/machine/assets, /api/machine/assets/{id}에서 신원과 허용된 최신 자산을 읽는다.

Omnia also provides a [CLI](cli/README.md) for machine login, skill synchronization, and importing local skills.
