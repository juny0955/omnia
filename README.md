# Omnia

**개인의 지식과 데이터를 통합하고, AI 에이전트를 통해 관리·활용하는 개인 AI 플랫폼입니다.**

Omnia는 여러 서비스와 환경에 흩어진 개인의 지식, 기록, 데이터를 하나의 시스템에서 관리하기 위해 개발되었습니다.

단순한 지식 저장소를 넘어, AI 에이전트가 정보를 수집하고 정리하며 필요한 데이터를 검색하고 활용할 수 있는 통합 환경을 지향합니다.

장기적으로 개인의 지식 관리, AI 에이전트 운영, 외부 서비스 연동, 작업 자동화를 하나의 플랫폼에서 제공하는 것이 목표입니다.

## 핵심 목표

- **데이터 중앙화** — 문서, 기록, 개인 데이터 등을 PostgreSQL 기반으로 통합 관리
- **지식 관리** — 수집한 정보를 AI가 분석·정리하여 구조화된 지식으로 축적
- **에이전트 통합** — Claude Code, Codex, Hermes 등 다양한 AI 에이전트가 공통 데이터와 기능을 활용
- **에이전트 운영** — 에이전트별 인증, 권한, 실행 프로필 및 LLM 설정 관리
- **설정 중앙관리** — 프롬프트, 스킬, 훅 등 AI 에이전트의 구성 자산을 중앙에서 관리
- **자동화** — 내부 AI 런타임을 통해 데이터 처리 및 반복 작업 자동화
- **확장성** — 새로운 데이터 소스, 외부 서비스, AI 기능을 단계적으로 통합

## 아키텍처

Omnia는 Spring Modulith 기반의 모듈러 모놀리스 구조로 개발됩니다.

PostgreSQL을 데이터의 중심 저장소로 사용하며, REST API와 MCP를 통해 대시보드 및 외부 AI 에이전트와 연동합니다.

주요 구성 요소는 다음과 같습니다.

| 구성 요소 | 역할 |
|---|---|
| Ingestion | 외부 에이전트와 서비스에서 전달한 데이터 수집 |
| Knowledge | 지식 문서, 태그, 검색 및 지식 데이터 관리 |
| Agent | 외부 에이전트 등록, 인증 및 접근 권한 관리 |
| Registry | 프롬프트, 스킬, 훅 등 에이전트 구성 자산 관리 |
| LLM | AI 프로바이더, 모델 및 API 키 관리 |
| Runtime | 내부 AI 에이전트 실행 및 작업 처리 |
| MCP | 외부 AI 에이전트에 플랫폼 기능 제공 |
| Admin API | 플랫폼 설정 및 관리 기능 제공 |

### 지식 처리 흐름

1. 외부 에이전트가 MCP를 통해 Inbox에 정보를 제출합니다.
2. 내부 Runtime이 처리할 데이터를 가져옵니다.
3. 큐레이터 에이전트가 내용을 분석하고 정리합니다.
4. 정리된 결과를 Knowledge에 지식 문서로 저장합니다.
5. 외부 에이전트가 MCP를 통해 축적된 지식을 검색하고 활용합니다.

이러한 구조를 기반으로 향후 개인 데이터 수집, 외부 서비스 연동 및 다양한 자동화 워크플로를 확장합니다.

## 기술 스택

Java 27 · Spring Boot · Spring Modulith · Spring AI(MCP) · PostgreSQL 18 · jOOQ · Flyway

## 로컬 실행

Java 27과 Docker가 필요합니다.

```bash
docker compose up -d

# 관리자 비밀번호의 bcrypt 해시 생성
htpasswd -nBC 10 "" | tr -d ':\n'; echo

export OMNIA_ADMIN_PASSWORD_HASH='<해시>'

./gradlew bootRun
```

서버는 `http://localhost:8080`에서 실행되며, 시작 시 Flyway가 데이터베이스 마이그레이션을 적용합니다.

### 환경 변수

| 이름 | 설명 | 기본값 |
|---|---|---|
| `OMNIA_ADMIN_PASSWORD_HASH` | 관리자 비밀번호의 bcrypt 해시 | 필수 |
| `OMNIA_LLM_MASTER_KEY` | LLM API 키 암호화 키 (`openssl rand -base64 32`) | LLM 프로바이더 사용 시 필수 |
| `DB_URL` | JDBC URL | `jdbc:postgresql://127.0.0.1:5433/omnia` |
| `DB_USER` / `DB_PASSWORD` | DB 계정 | `omnia` / `omnia` |

## 빌드와 테스트

```bash
./gradlew build
```

테스트는 Testcontainers로 PostgreSQL을 실행하므로 Docker가 켜져 있어야 합니다.

jOOQ 생성 코드는 `src/main/generated`에 커밋합니다. 스키마 변경 후에만 다음 명령을 실행합니다.

```bash
./gradlew jooqCodegen
```

이 명령은 `DB_URL`에 지정된 데이터베이스에 마이그레이션을 적용합니다.

## MCP 연결

Omnia는 MCP를 통해 외부 AI 에이전트에 지식 검색 및 데이터 제출 기능을 제공합니다.

에이전트마다 별도의 토큰과 권한을 부여합니다.

1. `POST /api/admin/login` — `{"password": "..."}`로 관리자 토큰 발급
2. `POST /api/admin/agents` — `{"name": "claude-code", "permissions": ["knowledge:read", "ingestion:submit"]}`
3. `POST /api/admin/agents/{agentId}/tokens` — 에이전트 토큰 발급

2, 3번 요청에는 `Authorization: Bearer <관리자 토큰>` 헤더를 사용합니다.

### Claude Code 연결 예시

```bash
claude mcp add --transport http --scope user omnia http://<호스트>:8080/mcp \
  --header "Authorization: Bearer <에이전트 토큰>"
```

### 제공 MCP 도구

| 도구 | 설명 | 필요 권한 |
|---|---|---|
| `inbox_submit`, `inbox_status` | 데이터 제출 및 처리 상태 확인 | `ingestion:submit` |
| `knowledge_search`, `knowledge_get`, `knowledge_tags` | 지식 검색 및 조회 | `knowledge:read` |
| `prompt_list`, `prompt_get` | 접근이 허용된 프롬프트 조회 | — |

## 배포

GitHub Release를 게시하면 `release.yml`이 ARM64 Docker 이미지를 GHCR에 게시하고, Tailscale을 통해 VPS에 배포합니다.

```bash
gh release create v0.1.0 --generate-notes
```

- Draft와 Pre-release는 배포하지 않습니다.
- 이전 버전으로 되돌릴 때는 Release 워크플로를 태그를 지정해 수동 실행합니다.
- DB 마이그레이션은 자동으로 롤백되지 않습니다.
- 서버는 사설망에서만 접근하며 공개 인터넷에 노출하지 않습니다.
- **현재 배포 과정에 DB 백업은 포함되어 있지 않습니다.**

VPS에는 Docker, Tailscale, PostgreSQL 18, `deploy` 계정, `/opt/omnia/.env`가 필요합니다.

`.env`에는 위 환경 변수와 `SERVER_ADDRESS`(Tailscale IP)를 설정합니다.

대시보드는 같은 앱에서 `http://<SERVER_ADDRESS>:8080/`으로 열립니다. 로컬에서 jar에 담으려면 `frontend/`에서 `npm ci && npm run build`를 먼저 실행합니다.

## 개발 방향

Omnia는 개인 사용을 목적으로 개발되고 있으며, 기능을 단계적으로 확장합니다.

향후 개발 방향은 다음과 같습니다.

- **Web Dashboard** — 지식, 데이터, 에이전트, 시스템 설정을 통합 관리하는 웹 인터페이스
- **Agent Integration** — 로컬 및 원격 AI 에이전트와의 연동 확대
- **Personal Data** — 금융, 일정, 활동 기록 등 개인 데이터 관리 영역 확장
- **Automation** — 이벤트 및 스케줄 기반 작업 자동화
- **Semantic Search** — 벡터 검색을 활용한 지식 검색 기능 확장
- **External Integration** — 외부 서비스와 데이터 소스 연동

최종적으로 Omnia는 개인 데이터의 소유권과 통제권을 유지하면서, 다양한 AI 에이전트가 동일한 정보와 기능을 활용할 수 있는 **자체 호스팅 개인 AI 인프라**를 목표로 합니다.