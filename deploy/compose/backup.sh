#!/bin/sh
# Nightly logical backup: pg_dump (custom format) + 30-day retention. Runs inside the backup container (postgres:16-alpine, POSIX sh).
# Connection comes from PG* env vars (PGHOST, PGUSER, PGPASSWORD, PGDATABASE). Nothing is printed that contains a secret.
set -eu
: "${BACKUP_DIR:=/backups}"
: "${RETENTION_DAYS:=30}"
ts=$(date -u +%Y%m%dT%H%M%SZ)
out="${BACKUP_DIR}/opes-${ts}.dump"
mkdir -p "${BACKUP_DIR}"
umask 077
if pg_dump --format=custom --no-owner --file="${out}.partial"; then
  mv "${out}.partial" "${out}"
  echo "backup ok: ${out}"
else
  rm -f "${out}.partial"
  echo "backup FAILED" >&2
  exit 1
fi
# retention: delete dumps older than RETENTION_DAYS
find "${BACKUP_DIR}" -name 'opes-*.dump' -type f -mtime "+${RETENTION_DAYS}" -print -delete
