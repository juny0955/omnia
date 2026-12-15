#!/usr/bin/env bash
# backup.sh [접두사]
set -euo pipefail
cd "$(dirname "$0")"

prefix=${1:-daily}
remote=omnia-backup:

env_value() {
  local value
  value=$(sed -n "s/^$1=//p" .env)
  value=${value#[\"\']}
  printf '%s' "${value%[\"\']}"
}

url=$(env_value DB_URL)
user=$(env_value DB_USER)
PGPASSWORD=$(env_value DB_PASSWORD)
export PGPASSWORD

dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
name="$prefix-$(date +%Y%m%d-%H%M%S).dump"

# 중간에 끊긴 덤프가 올라가지 않도록 파일로 다 받은 뒤 올린다.
pg_dump -Fc --no-password -U "$user" -f "$dir/$name" "${url#jdbc:}"
rclone copyto "$dir/$name" "$remote$name"
echo "backed up $name"

rclone delete --min-age 30d --drive-use-trash=false "$remote" || echo "오래된 백업 삭제 실패" >&2
