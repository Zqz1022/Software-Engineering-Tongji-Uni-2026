#!/usr/bin/env bash
# Run on the Docker host, including from a copy outside Dokploy's checkout.
set -euo pipefail
umask 077
: "${COMPOSE_PROJECT_NAME:?Set COMPOSE_PROJECT_NAME to the running Dokploy Compose project}"
: "${DEPLOY_BACKUP_DIR:?Set DEPLOY_BACKUP_DIR to a persistent absolute host directory}"
if [[ ! "$COMPOSE_PROJECT_NAME" =~ ^[a-z0-9][a-z0-9_-]*$ ]]; then
  printf 'Invalid Compose project name.\n' >&2
  exit 1
fi
if [[ "$DEPLOY_BACKUP_DIR" != /* || "$DEPLOY_BACKUP_DIR" == / ]]; then
  printf 'DEPLOY_BACKUP_DIR must be an absolute directory other than /.\n' >&2
  exit 1
fi

# Exact project/service labels prevent backing up a different app's database.
# Credentials are read inside the selected container, never from the checkout.
db_container="$(docker ps --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME" \
  --filter 'label=com.docker.compose.service=db' --filter 'status=running' --format '{{.ID}}')"
if [[ -z "$db_container" || "$db_container" == *$'\n'* ]]; then
  printf 'Expected exactly one running db container for project %s.\n' "$COMPOSE_PROJECT_NAME" >&2
  exit 1
fi

mkdir -p -- "$DEPLOY_BACKUP_DIR"
partial_file="$(mktemp "$DEPLOY_BACKUP_DIR/$COMPOSE_PROJECT_NAME-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX.sql.gz.partial")"
backup_file="${partial_file%.partial}"
trap 'rm -f -- "$partial_file"' EXIT
docker exec "$db_container" sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --user="$MYSQL_USER" --single-transaction --quick --hex-blob --no-tablespaces --set-gtid-purged=OFF "$MYSQL_DATABASE"' \
  | gzip > "$partial_file"
gzip -t -- "$partial_file"
mv -- "$partial_file" "$backup_file"
printf 'Database backup saved: %s\n' "$backup_file"
