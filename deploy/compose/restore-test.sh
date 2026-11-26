#!/usr/bin/env bash
# Restore test: restores the newest (or given) clinical dump into a THROW-AWAY database and checks the schema is present. Never touches the live database.
# Usage (on the VPS, from deploy/compose):  ./restore-test.sh [backups/opes-YYYYMMDDTHHMMSSZ.dump[.gpg]]
# Needs: docker compose stack running (db and backup services), OPES_DB_OWNER_USER in .env, and BACKUP_ENCRYPTION_KEY for .gpg dumps.
set -euo pipefail
cd "$(dirname "$0")"
set -a
# shellcheck disable=SC1091
. ./.env
set +a
dump="${1:-$(find backups -maxdepth 1 -name 'opes-*.dump*' -type f ! -name '*.partial' ! -name '*.plain' | sort | tail -n 1)}"
[ -n "${dump}" ] && [ -f "${dump}" ] || { echo "no dump found" >&2; exit 1; }
tmpdb="opes_restore_test_$(date -u +%s)"
dc() { docker compose --env-file .env -f docker-compose.yml "$@"; }
cleanup() { dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d postgres -c "DROP DATABASE IF EXISTS ${tmpdb}" >/dev/null 2>&1 || true; }
trap cleanup EXIT
# Decrypt inside the backup container (gpg lives there; the key is already in its environment, never on a command line).
open_dump() {
  case "${dump}" in
    *.gpg) dc exec -T backup sh -c 'printf %s "$BACKUP_ENCRYPTION_KEY" | gpg --batch --quiet --homedir /tmp/gnupg --pinentry-mode loopback --passphrase-fd 0 -d "/backups/$1"' _ "${dump#backups/}" ;;
    *) cat "${dump}" ;;
  esac
}
dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE ${tmpdb}"
open_dump | dc exec -T db pg_restore -U "${OPES_DB_OWNER_USER}" -d "${tmpdb}" --no-owner --exit-on-error
n=$(dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d "${tmpdb}" -tAc "select count(*) from flyway_schema_history where success")
echo "restored ${dump}: ${n} successful migrations in flyway_schema_history"
[ "${n}" -gt 0 ] || { echo "RESTORE TEST FAILED" >&2; exit 1; }
echo "RESTORE TEST OK (temp database ${tmpdb} dropped)"
