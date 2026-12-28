#!/usr/bin/env bash
# Run from any directory. Overrides are useful for isolated restore drills.
set -euo pipefail
umask 077
repo_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
env_file="${DEPLOY_ENV_FILE:-$repo_root/deploy/.env}"
backup_dir="${DEPLOY_BACKUP_DIR:-$repo_root/.backups}"
if [[ ! -f "$env_file" ]]; then
  printf 'Missing deployment env file: %s\n' "$env_file" >&2
  exit 1
fi
mkdir -p -- "$backup_dir"
backup_file="$backup_dir/campus-forum-$(date -u +%Y%m%dT%H%M%SZ)-$$.sql.gz"
partial_file="$backup_file.partial"
trap 'rm -f -- "$partial_file"' EXIT
docker compose --env-file "$env_file" -f "$repo_root/deploy/compose.yaml" \
  exec -T db sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --user="$MYSQL_USER" --single-transaction --quick --hex-blob --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"' \
  | gzip > "$partial_file"
gzip -t -- "$partial_file"
mv -- "$partial_file" "$backup_file"
printf 'Database backup saved: %s\n' "$backup_file"
