#!/usr/bin/env bash
# deploy.sh <이미지> <태그>
set -euo pipefail
cd "$(dirname "$0")"

image=$1
tag=$2
compose=(docker compose --env-file deploy.env -f compose.prod.yaml)

printf 'IMAGE=%s\nTAG=%s\n' "$image" "$tag" > deploy.env
"${compose[@]}" pull

# 앱이 뜰 때 Flyway가 마이그레이션하므로 그 전에 받아 둔다. 실패하면 배포를 멈춘다.
./backup.sh "predeploy-$tag"

"${compose[@]}" up -d

address=$(sed -n "s/^SERVER_ADDRESS=//p" .env | tr -d "\"'")
for _ in $(seq 60); do
  status=$(curl -s -o /dev/null -w '%{http_code}' -X POST "http://$address:8080/mcp" || true)
  if [ "$status" = 401 ]; then
    echo "deployed $tag"
    exit 0
  fi
  sleep 3
done

"${compose[@]}" logs --tail 100
exit 1
