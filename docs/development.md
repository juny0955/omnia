# 개발

## 환경 변수

| 이름 | 설명 | 기본값 |
|---|---|---|
| `OMNIA_ADMIN_PASSWORD_HASH` | 관리자 비밀번호의 bcrypt 해시 | 필수 |
| `OMNIA_LLM_MASTER_KEY` | LLM·Jev API 키 암호화 키 (`openssl rand -base64 32`) | 대시보드에 API 키 저장 시 필수 |
| `OMNIA_JEV_API_KEY` | 판단(Jev) API 키 (대시보드 설정이 우선) | 판단 기능 사용 시 필요 |
| `OMNIA_DECISION_JEV_MODEL` / `OMNIA_DECISION_JEV_TIMEOUT` | Jev 모델 / 시간 제한 (대시보드 설정이 우선) | `jev-1.14.0` / `5s` |
| `OMNIA_MCP_DECISION_CALLSPERMINUTE` | 에이전트별 판단 도구 분당 호출 한도 (대시보드 설정이 우선) | `30` |
| `OMNIA_CURATION_DECISION_REJECTBELOW` / `OMNIA_CURATION_DECISION_DOMAINTHRESHOLD` / `OMNIA_CURATION_DECISION_PROJECTTHRESHOLD` | 큐레이션 반려·도메인·프로젝트 임계값 (대시보드 설정이 우선) | `0.3` / `0.7` / `0.7` |
| `OMNIA_CURATION_MAXCONSECUTIVEFAILURES` / `OMNIA_CURATION_MAXCHANGES` | 큐레이션 연속 실패 / 항목당 변경 한도 (대시보드 설정이 우선) | `3` / `20` |
| `OMNIA_LLM_TIMEOUT` / `OMNIA_LLM_MAXRETRIES` | LLM 시간 제한 / 재시도 (대시보드 설정이 우선) | `120s` / `1` |
| `DB_URL` | JDBC URL | `jdbc:postgresql://127.0.0.1:5433/omnia` |
| `DB_USER` / `DB_PASSWORD` | DB 계정 | `omnia` / `omnia` |

판단 모델 사용과 큐레이션 판단 사용은 기본적으로 꺼져 있으며 대시보드에서만 켤 수 있습니다. 판단 모델을 사용하지 않는 큐레이션은 큐레이터 LLM이 판단합니다.

운영 설정은 대시보드 → 환경 변수·설정 파일 → 기본값 순으로 적용합니다. Settings 또는 Curation에서 「설정 재정의 해제」를 누르면 서버 설정이나 기본값으로 돌아갑니다.

## 빌드와 테스트

```bash
cd backend
./gradlew build
```

테스트는 Testcontainers로 PostgreSQL을 실행하므로 Docker가 켜져 있어야 합니다.

jOOQ 생성 코드는 `backend/src/main/generated`에 커밋합니다. 스키마 변경 후에만 다음 명령을 실행합니다.

```bash
cd backend
./gradlew jooqCodegen
```

이 명령은 `DB_URL`에 지정된 데이터베이스에 마이그레이션을 적용합니다. 개발 DB를 바꾸지 않으려면 임시 DB를 지정합니다.

```bash
docker run -d --rm --name omnia-codegen -p 127.0.0.1:55433:5432 \
  -e POSTGRES_DB=omnia -e POSTGRES_USER=omnia -e POSTGRES_PASSWORD=omnia postgres:18
until docker exec omnia-codegen pg_isready -h 127.0.0.1 -U omnia; do sleep 1; done

DB_URL=jdbc:postgresql://127.0.0.1:55433/omnia DB_USER=omnia DB_PASSWORD=omnia \
  ./gradlew --no-daemon jooqCodegen

docker stop omnia-codegen
```

## 대시보드 개발

```bash
cd frontend
npm ci
npm run dev
```

`http://localhost:5173`에서 열리며 `/api` 요청은 8080 포트의 앱으로 전달됩니다. 백엔드를 다른 포트로 띄우면 두 터미널에 같은 `OMNIA_DEV_SERVER_PORT`를 설정합니다. 새 화면 경로를 추가하면 `SecurityConfig`의 `DASHBOARD_PATHS`에도 추가합니다.

### 머신 동기화 읽기 API

머신 Bearer 토큰으로 `GET /api/machine/me`에서 `{id, name}`을 조회한다.
`GET /api/machine/assets`는 접근 가능한 자산의 `{id, type, name, target, version}` 배열을 반환하고,
`GET /api/machine/assets/{id}`는 최신 버전의 `{type, name, target, version, files}`를 반환한다.
접근할 수 없거나 존재하지 않는 자산은 404를 반환한다.

## 개인 메모리

Machines에서 에이전트별로 경험 제출(`memory:observe`)과 활성 기억 조회(`memory:read`) 권한을 선택합니다. 기본값은 둘 다 꺼짐입니다. `memory_observe`에는 교정이나 선호를 요약해서 보내세요. 비밀값, 개인 정보, 대화 전문을 보내지 마세요. 서버의 패턴 검사는 일부 인증 정보만 식별합니다.

Memory의 경험 탭에서 근거를 선택해 후보를 만들고 메모리 탭에서 적용 범위와 내용을 확인한 뒤 승인합니다. 수정하면 재승인이 필요합니다. 중지하거나 보관한 기억은 조회에서 제외됩니다.

`memory_search`와 `project_context`는 권한과 범위가 맞는 활성 기억을 최대 20개 반환합니다. 프로젝트 기억에는 프로젝트 UUID와 `project:read`가 필요합니다. 머신은 에이전트에 연결된 머신 UUID로 확인합니다. 도구 전용 기억은 서버 설정 `omnia.memory.tools.<에이전트 UUID>`에 도구 이름을 지정한 전용 에이전트에서만 적용됩니다. 여러 도구가 한 토큰을 공유하면 구분할 수 없습니다.

큐레이션을 켜고 내장 모델로 실행하면 새 경험을 프로젝트별로 분리해 한 번에 한 범위씩 분석합니다. 경험 요약과 관련 규칙이 설정된 LLM에 전달됩니다. 지속적인 선호를 명시한 사례, 서로 다른 작업에서 반복된 교정 2건 또는 성공 3건을 후보 기준으로 사용합니다. 자동으로 활성화되지 않습니다.

에이전트는 `memory_feedback`으로 실제 적용한 메모리 ID와 버전, 결과, 작업 ID 또는 재전송 식별자를 보냅니다. 프로젝트 작업에는 프로젝트 ID와 `project:read` 권한도 필요합니다. 같은 작업의 재전송은 한 번만 기록하고 이전 버전의 결과는 해당 버전에 귀속합니다.

### 제안 검토

Memory → 제안에서 원본과 변경안, 근거, 적용 범위와 이력을 확인합니다. 제안 링크를 열어도 상태는 바뀌지 않습니다. 한 개의 결과를 만드는 제안은 수정한 뒤 새 버전으로 다시 검토할 수 있습니다. 원본이나 제안 버전이 달라졌다면 화면을 새로고침하고 먼저 변경점을 확인하세요.

내장 큐레이터의 예약 실행에 맞춰 활성 규칙과 관련된 미해결 사례 및 현재 버전의 부정적 피드백을 검토합니다. 피드백은 초기 기준으로 동일 결과가 2건 이상인 경우를 사용합니다. 이때 관련 규칙, 경험 요약, 피드백 사유가 설정한 LLM에 전달될 수 있습니다. 수정, 적용 범위 변경, 통합, 분리, 중지, 보관은 관리자 승인 후 반영합니다. 거절하면 기존 규칙을 유지합니다. 승인된 메모리는 MCP 조회에 반영되며 지침이나 스킬 파일을 자동으로 바꾸지 않습니다.

### 대화에서 제안 검토하기

에이전트에 `project:read`, `memory:read`, `memory:review`를 허용하면 `project_context`의 `memoryProposals`에서 검토 대기 건수와 새 건수를 볼 수 있습니다. 새 건수는 에이전트와 프로젝트별로 서버 메모리에 저장해 서버 재시작 후에는 다시 안내될 수 있습니다.

`memory_proposal_list`와 `memory_proposal_get`으로 내용을 확인하고, 신규 후보는 `memory_proposal_revise`로 같은 범위 안에서 제목과 본문을 수정합니다. `memory_proposal_review`는 의견만 기록합니다. 에이전트에게 관리자 비밀번호를 전달하지 마세요. 서버 주소와 응답의 `reviewUrl`을 합친 링크를 직접 열거나 [CLI](../cli/README.md#메모리-제안-검토)에서 최종 결정하세요.
