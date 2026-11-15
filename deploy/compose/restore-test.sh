#!/usr/bin/env bash
# Restore test: restores the newest (or given) dump into a THROW-AWAY database and checks the schema is present. Never touches the live database.
# Usage (on the VPS, from deploy/compose):  ./restore-test.sh [backups/opes-YYYYMMDDTHHMMSSZ.dump]
# Needs: docker compose stack running (db service) and OPES_DB_OWNER_USER in .env.
set -euo pipefail
cd "$(dirname "$0")"
set -a
# shellcheck disable=SC1091
. ./.env
set +a
dump="${1:-$(find backups -name 'opes-*.dump' -type f | sort | tail -n 1)}"
[ -n "${dump}" ] && [ -f "${dump}" ] || { echo "no dump found" >&2; exit 1; }
tmpdb="opes_restore_test_$(date -u +%s)"
dc() { docker compose --env-file .env -f docker-compose.yml "$@"; }
cleanup() { dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d postgres -c "DROP DATABASE IF EXISTS ${tmpdb}" >/dev/null 2>&1 || true; }
trap cleanup EXIT
dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE ${tmpdb}"
dc exec -T db pg_restore -U "${OPES_DB_OWNER_USER}" -d "${tmpdb}" --no-owner --exit-on-error < "${dump}"
n=$(dc exec -T db psql -U "${OPES_DB_OWNER_USER}" -d "${tmpdb}" -tAc "select count(*) from flyway_schema_history where success")
echo "restored ${dump}: ${n} successful migrations in flyway_schema_history"
[ "${n}" -gt 0 ] || { echo "RESTORE TEST FAILED" >&2; exit 1; }
echo "RESTORE TEST OK (temp database ${tmpdb} dropped)"
