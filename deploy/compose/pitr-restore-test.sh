#!/usr/bin/env bash
# Point-in-time restore drill: restores base backup + WAL into a THROW-AWAY container (own Postgres, no network, backups mounted read-only)
# up to a target time, then checks flyway_schema_history. Never touches the live database or the running stack.
# Usage (on the VPS, from deploy/compose):
#   ./pitr-restore-test.sh                          # replay all shipped WAL (latest recoverable state)
#   ./pitr-restore-test.sh "2026-11-26 09:30:00"    # stop at this UTC time
#   PITR_KEEP=1 ./pitr-restore-test.sh "..."        # leave the restored server running for manual SQL (Ctrl-C to discard)
# Needs: the opes-backup:local image (built by `docker compose up --build`), .env with OPES_DB_OWNER_USER, OPES_DB_NAME, BACKUP_ENCRYPTION_KEY.
# Memory: capped at 256 MB (fits the 1.9 GB host next to the stack; the restored server uses shared_buffers=32MB).
set -euo pipefail
cd "$(dirname "$0")"
set -a
# shellcheck disable=SC1091
. ./.env
set +a
export PGUSER="${OPES_DB_OWNER_USER}" PGDATABASE="${OPES_DB_NAME}" PITR_TARGET_TIME="${1:-}" PITR_BASE="${PITR_BASE:-}" PITR_KEEP="${PITR_KEEP:-0}"
export BACKUP_ENCRYPTION_KEY="${BACKUP_ENCRYPTION_KEY:-}"
tty=(); [ "${PITR_KEEP}" = 1 ] && tty=(-it)
# -e NAME (no value) passes the variable from this shell, so the key never appears in argv or `ps`.
exec docker run --rm "${tty[@]}" --network none --memory 256m --name "opes-pitr-test-$(date -u +%s)" \
  -v "${PWD}/backups:/backups:ro" \
  -e BACKUP_ENCRYPTION_KEY -e PGUSER -e PGDATABASE -e PITR_TARGET_TIME -e PITR_BASE -e PITR_KEEP ${PITR_CHECK_SQL:+-e PITR_CHECK_SQL} \
  --entrypoint /bin/sh "${BACKUP_IMAGE:-opes-backup:local}" /usr/local/bin/pitr-restore.sh run
