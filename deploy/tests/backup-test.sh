#!/usr/bin/env bash
# Exercise backup failure handling without Docker or a database.
set -euo pipefail
script_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
fixture="$(mktemp -d)"
cleanup() {
  rm -f -- "$fixture/docker" "$fixture/docker.log" "$fixture/output.log" "$fixture/backup.sh" "$fixture"/backups/*
  rmdir -- "$fixture/backups" "$fixture"
}
trap cleanup EXIT
mkdir -- "$fixture/backups"
cp -- "$script_dir/backup.sh" "$fixture/backup.sh"
cat > "$fixture/docker" <<'STUB'
#!/usr/bin/env bash
set -euo pipefail
printf '%s\n' "$*" >> "$FAKE_DOCKER_LOG"
case "$1" in
  ps)
    [[ "$*" == *'label=com.docker.compose.project=test-forum'* ]]
    [[ "$*" == *'label=com.docker.compose.service=db'* ]]
    [[ "$*" == *'status=running'* ]]
    case "$FAKE_DOCKER_MODE" in
      missing) exit 0 ;;
      ambiguous) printf 'db-one\ndb-two\n' ;;
      list-failure) exit 17 ;;
      *) printf 'db-one\n' ;;
    esac
    ;;
  exec)
    [[ "$2" == db-one && "$3" == sh && "$4" == -c ]]
    printf '%s\n' '-- test dump' 'CREATE TABLE example (id INT);'
    [[ "$FAKE_DOCKER_MODE" != dump-failure ]]
    ;;
  *) exit 18 ;;
esac
STUB
chmod +x "$fixture/docker"
export PATH="$fixture:$PATH"
export COMPOSE_PROJECT_NAME=test-forum DEPLOY_BACKUP_DIR="$fixture/backups"
export FAKE_DOCKER_LOG="$fixture/docker.log" FAKE_DOCKER_MODE=success

# Also works when copied out of the repository, with no .env file.
bash "$fixture/backup.sh" > "$fixture/output.log" 2>&1
shopt -s nullglob
files=("$fixture"/backups/*.sql.gz)
[[ ${#files[@]} -eq 1 ]]
gzip -t -- "${files[0]}"
[[ "$(gzip -dc -- "${files[0]}")" == $'-- test dump\nCREATE TABLE example (id INT);' ]]
if [[ "$(uname -s)" == Linux* ]]; then
  [[ "$(stat -c %a "${files[0]}")" == 600 ]]
fi
rm -- "${files[0]}"

expect_failure() {
  : > "$FAKE_DOCKER_LOG"
  if "$@" > "$fixture/output.log" 2>&1; then
    printf 'Expected backup to fail: %s\n' "$*" >&2
    exit 1
  fi
  files=("$fixture"/backups/*)
  [[ ${#files[@]} -eq 0 ]]
  ! grep -q 'Database backup saved:' "$fixture/output.log"
}
for mode in missing ambiguous list-failure dump-failure; do
  export FAKE_DOCKER_MODE="$mode"
  expect_failure bash "$fixture/backup.sh"
done
expect_failure env -u COMPOSE_PROJECT_NAME bash "$fixture/backup.sh"
[[ ! -s "$FAKE_DOCKER_LOG" ]]
expect_failure env -u DEPLOY_BACKUP_DIR bash "$fixture/backup.sh"
expect_failure env COMPOSE_PROJECT_NAME='invalid project' bash "$fixture/backup.sh"
expect_failure env DEPLOY_BACKUP_DIR=relative/backups bash "$fixture/backup.sh"
expect_failure env DEPLOY_BACKUP_DIR=/ bash "$fixture/backup.sh"
printf 'Backup tests passed: success and 9 failure cases (stub Docker).\n'
