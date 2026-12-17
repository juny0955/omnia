# 개발

## 환경 변수

| 이름 | 설명 | 기본값 |
|---|---|---|
| `OMNIA_ADMIN_PASSWORD_HASH` | 관리자 비밀번호의 bcrypt 해시 | 필수 |
| `OMNIA_LLM_MASTER_KEY` | LLM API 키 암호화 키 (`openssl rand -base64 32`) | LLM 프로바이더 사용 시 필수 |
| `OMNIA_JEV_API_KEY` | 판단(Jev) API 키 | 판단 기능 사용 시 필수 |
| `DB_URL` | JDBC URL | `jdbc:postgresql://127.0.0.1:5433/omnia` |
| `DB_USER` / `DB_PASSWORD` | DB 계정 | `omnia` / `omnia` |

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
