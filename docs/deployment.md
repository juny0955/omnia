# 배포와 운영

## 배포

GitHub Release를 게시하면 `release.yml`이 ARM64 Docker 이미지를 GHCR에 게시하고, Tailscale을 통해 VPS에 배포합니다.

```bash
gh release create v0.1.0 --generate-notes
```

- Draft와 Pre-release는 배포하지 않습니다.
- 이전 버전으로 되돌릴 때는 Release 워크플로를 태그를 지정해 수동 실행합니다.
- DB 마이그레이션은 자동으로 롤백되지 않습니다.
- 서버는 사설망에서만 접근하며 공개 인터넷에 노출하지 않습니다.
- 컨테이너를 교체하기 전에 DB를 백업하며, 백업에 실패하면 배포를 중단합니다.

VPS에는 Docker, Tailscale, PostgreSQL 18, `deploy` 계정, `/opt/omnia/.env`가 필요합니다.

`.env`에는 [환경 변수](development.md#환경-변수)와 `SERVER_ADDRESS`(Tailscale IP)를 설정합니다.

대시보드는 같은 앱에서 `http://<SERVER_ADDRESS>:8080/`으로 열립니다. 로컬에서 jar에 담으려면 `frontend/`에서 `npm ci && npm run build`를 먼저 실행합니다.

## DB 백업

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

crypt 비밀번호와 salt, `OMNIA_LLM_MASTER_KEY`는 서버 밖에도 보관해야 합니다. 없으면 백업을 열거나 LLM API 키를 복호화할 수 없습니다.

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

CLI binaries are uploaded to the same GitHub Release and carry its tag as their version. Publishing a pre-release builds and uploads CLI assets without deploying the server, so it can be used to test the CLI release process. Install a pre-release by setting `OMNIA_VERSION` to its tag; see `cli/README.md`.
