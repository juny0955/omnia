# 배포와 운영

## 배포

GitHub Release를 게시하면 `release.yml`이 ARM64 Docker 이미지를 GHCR에 게시하고, Tailscale을 통해 VPS에 배포합니다.

```bash
gh release create v0.1.0 --generate-notes
```

- Draft와 Pre-release는 서버에 배포하지 않습니다.
- 이전 버전으로 되돌릴 때는 Release 워크플로를 태그를 지정해 수동 실행합니다.
- DB 마이그레이션은 자동으로 롤백되지 않습니다.
- 서버는 사설망에서만 접근하며 공개 인터넷에 노출하지 않습니다.
- 컨테이너를 교체하기 전에 DB를 백업하며, 백업에 실패하면 배포를 중단합니다.

CLI 바이너리는 서버와 같은 태그의 GitHub Release에 올라갑니다. Pre-release를 게시하면 서버를 배포하지 않고 CLI 빌드와 업로드를 시험할 수 있습니다. `OMNIA_VERSION`에 해당 태그를 지정해 설치하는 방법은 [CLI 문서](../cli/README.md)를 참고하세요.

VPS에는 Docker, Tailscale, PostgreSQL 18, `deploy` 계정, `/opt/omnia/.env`가 필요합니다.

`.env`에는 [환경 변수](development.md#환경-변수)와 `SERVER_ADDRESS`(Tailscale IP)를 설정합니다.

대시보드는 같은 앱에서 `http://<SERVER_ADDRESS>:8080/`으로 열립니다. 로컬에서 jar에 담으려면 `frontend/`에서 `npm ci && npm run build`를 먼저 실행합니다.

대시보드 Settings에서 Jev API 키와 판단 도구 호출 한도, LLM 호출 설정을 관리하고 Curation에서 판단 사용 여부와 임계값·한도를 관리합니다. 환경 변수나 설정 파일로도 값을 지정할 수 있으며 대시보드 설정이 우선합니다. 판단 모델 사용과 큐레이션 판단 사용은 기본적으로 꺼져 있으며 대시보드에서만 켤 수 있습니다. 기존 서버를 업그레이드하면 두 스위치가 꺼져 큐레이터 LLM 라우팅으로 바뀝니다. Jev를 계속 쓰려면 Settings의 「판단 모델 사용」과 Curation의 「판단 사용」을 켜세요. Jev 키를 대시보드에 저장하려면 `OMNIA_LLM_MASTER_KEY`가 필요하며 `OMNIA_JEV_API_KEY` 환경 변수로도 키를 지정할 수 있습니다.

앱 시간대 기본값은 UTC입니다. 변경하려면 서버의 `.env`에 `TZ=Asia/Seoul`처럼 설정합니다. 개발용 PostgreSQL은 `TZ`와 `PGTZ`가 각각 UTC를 기본값으로 사용하며 필요하면 각각 지정합니다.

Runtime(프로필·스케줄·실행)과 Executions 화면, 관련 관리자 API는 제거되었습니다. 업그레이드하면 마이그레이션 `V20261223_01__drop_runtime`이 `runtime` 스키마를 `DROP SCHEMA ... CASCADE`로 삭제하며, 기존 프로필·스케줄·실행 이력은 복구할 수 없습니다. 보존이 필요하면 배포 전에 `runtime` 스키마를 따로 덤프하세요(배포 직전 자동 백업에도 포함됩니다). 다른 스키마는 영향을 받지 않습니다. 롤백하려면 직전 백업을 복원해야 합니다.

큐레이션은 최초 설치 시 꺼져 있고 초기 설정에는 `Asia/Seoul`이 저장됩니다. 처음 크론을 입력할 때 실행할 시간대를 확인하세요. 설정 변경 API에서 시간대를 생략하면 기존 값이 유지됩니다.

## DB 백업

백업 타이머는 매일 19:00 UTC(한국 시간 다음 날 04:00)에 실행됩니다.

`deploy/backup.sh`가 `pg_dump` 결과를 rclone `crypt`로 암호화해 구글 드라이브에 올리고, 30일이 지난 백업은 지웁니다.

| 시점 | 파일 이름 |
|---|---|
| 매일 04:00 (Asia/Seoul) | `daily-<시각>.dump` |
| 배포 직전 | `predeploy-<태그>-<시각>.dump` |

### VPS 설정

1. PostgreSQL 18 클라이언트(`pg_dump`)와 [rclone](https://rclone.org/install/)을 설치합니다.
2. Google Cloud에서 Drive API를 켜고 데스크톱 앱 OAuth 클라이언트를 만듭니다. 동의 화면은 "프로덕션"으로 게시합니다("테스트"면 토큰이 7일 뒤 만료됩니다).
3. `deploy` 계정에서 `rclone config`로 리모트 두 개를 만듭니다.
   - `gdrive`: 타입 `drive`, scope `drive.file`
   - `omnia-backup`: 타입 `crypt`, remote `gdrive:omnia-backup`
4. `deploy/backup.sh`를 `/opt/omnia/`에 두고(배포 때도 복사됩니다), 관리자 계정으로 timer를 등록합니다.

```bash
sudo cp deploy/omnia-backup.{service,timer} /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now omnia-backup.timer
```

스크립트는 `/opt/omnia/.env`의 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 직접 읽습니다. 줄 끝에 공백이 있으면 인증에 실패합니다.

crypt 비밀번호와 salt, `OMNIA_LLM_MASTER_KEY`는 서버 밖에도 보관해야 합니다. 없으면 백업을 열거나 저장한 LLM·Jev API 키를 복호화할 수 없습니다.

### 복원

빈 데이터베이스에 복원해 확인한 뒤 `DB_URL`을 바꿉니다.

```bash
# 관리자 계정
sudo -u postgres createdb -O <DB계정> omnia_restore

# deploy 계정
rclone ls omnia-backup:
rclone copy omnia-backup:<파일> /tmp/
pg_restore --no-owner -h 127.0.0.1 -U <DB계정> -d omnia_restore /tmp/<파일>
rm /tmp/<파일>
```
