#!/bin/sh
# Backup sidecar for the compose stack (image: Dockerfile.backup = postgres:16-alpine + gnupg + rclone). POSIX sh.
#   backup.sh loop     default entrypoint: ships WAL every BACKUP_WAL_SHIP_SECONDS, nightly dumps, weekly base backup, retention, remote copy
#   backup.sh dump     pg_dump of the clinical DB and the Keycloak DB now (encrypted when BACKUP_ENCRYPTION_KEY is set)
#   backup.sh base     pg_basebackup of the clinical DB now (start point for point-in-time recovery)
#   backup.sh wal      move archived WAL segments from /wal-archive into ${BACKUP_DIR}/wal (gzip + encrypt)
#   backup.sh remote   copy ${BACKUP_DIR} off the server with rclone (no-op unless BACKUP_REMOTE_URL is set)
#   backup.sh prune    apply retention
#   backup.sh status   print what exists and when it last succeeded
# Clinical DB connection: PGHOST/PGUSER/PGPASSWORD/PGDATABASE. Keycloak DB: KEYCLOAK_PGHOST/KEYCLOAK_PGUSER/KEYCLOAK_PGPASSWORD/KEYCLOAK_PGDATABASE.
# Nothing printed here contains a secret. Plain files never leave the server: remote copy refuses to run without encryption.
set -eu
: "${BACKUP_DIR:=/backups}"
: "${WAL_ARCHIVE_DIR:=/wal-archive}"
: "${RETENTION_DAYS:=30}"                       # logical dumps
: "${BACKUP_BASE_RETENTION_DAYS:=35}"           # base backups = PITR window
: "${BACKUP_INTERVAL_SECONDS:=86400}"           # dumps
: "${BACKUP_BASE_INTERVAL_SECONDS:=604800}"     # base backups (weekly)
: "${BACKUP_WAL_SHIP_SECONDS:=60}"
: "${BACKUP_REMOTE_INTERVAL_SECONDS:=3600}"
: "${BACKUP_ENCRYPTION_KEY:=}"
: "${BACKUP_REMOTE_URL:=}"
: "${KEYCLOAK_PGHOST:=}"
: "${KEYCLOAK_PGDATABASE:=keycloak}"
STATE="${BACKUP_DIR}/.state"
export GNUPGHOME="${GNUPGHOME:-/tmp/gnupg}"
umask 077
mkdir -p "${BACKUP_DIR}/wal" "${BACKUP_DIR}/base" "${STATE}" "${GNUPGHOME}"
chmod 700 "${GNUPGHOME}"

log() { echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) backup: $*"; }
now() { date -u +%s; }
stamp() { now > "${STATE}/$1"; }
since() { if [ -f "${STATE}/$1" ]; then echo $(( $(now) - $(cat "${STATE}/$1") )); else echo 999999999; fi; }
enc_ext() { if [ -n "${BACKUP_ENCRYPTION_KEY}" ]; then echo .gpg; fi; }

# seal IN OUT: encrypt IN to OUT (AES-256, passphrase from env via stdin, never argv) or rename when no key; IN is removed.
seal() {
  if [ -n "${BACKUP_ENCRYPTION_KEY}" ]; then
    printf '%s' "${BACKUP_ENCRYPTION_KEY}" | gpg --batch --yes --quiet --pinentry-mode loopback --passphrase-fd 0 \
      --symmetric --cipher-algo AES256 --compress-algo none -o "$2.partial" "$1"
    mv "$2.partial" "$2"; rm -f "$1"
  else
    mv "$1" "$2"
  fi
}

warn_key() {
  [ -n "${BACKUP_ENCRYPTION_KEY}" ] || log "WARNING: BACKUP_ENCRYPTION_KEY is not set; backup files are written UNENCRYPTED and remote copy is disabled"
}

dump_one() { # label, then env assignments are already exported by caller
  ts=$(date -u +%Y%m%dT%H%M%SZ)
  out="${BACKUP_DIR}/$1-${ts}.dump"
  if pg_dump --format=custom --no-owner --file="${out}.plain"; then
    seal "${out}.plain" "${out}$(enc_ext)"
    log "dump ok: $(basename "${out}$(enc_ext)")"
  else
    rm -f "${out}.plain"; log "dump FAILED: $1" >&2; return 1
  fi
}

do_dump() {
  rc=0
  dump_one opes || rc=1
  if [ -n "${KEYCLOAK_PGHOST}" ]; then
    ( export PGHOST="${KEYCLOAK_PGHOST}" PGUSER="${KEYCLOAK_PGUSER}" PGPASSWORD="${KEYCLOAK_PGPASSWORD}" PGDATABASE="${KEYCLOAK_PGDATABASE}"
      dump_one keycloak ) || rc=1
  fi
  [ "${rc}" = 0 ] && stamp last_dump_ok
  return "${rc}"
}

do_base() {
  ts=$(date -u +%Y%m%dT%H%M%SZ)
  work="${BACKUP_DIR}/base/.${ts}.partial"
  rm -rf "${work}"; mkdir -p "${work}"
  if pg_basebackup -D "${work}/raw" -Ft -z -X fetch -c fast --no-password --label="opes-${ts}"; then
    for f in "${work}"/raw/*; do seal "${f}" "${work}/$(basename "${f}")$(enc_ext)"; done
    rmdir "${work}/raw"
    mv "${work}" "${BACKUP_DIR}/base/${ts}"
    stamp last_base_ok
    log "base backup ok: base/${ts}"
  else
    rm -rf "${work}"; log "base backup FAILED" >&2; return 1
  fi
}

do_wal() {
  [ -d "${WAL_ARCHIVE_DIR}" ] || return 0
  n=0
  for f in "${WAL_ARCHIVE_DIR}"/*; do
    [ -f "${f}" ] || continue
    case "${f}" in *.part) continue ;; esac
    name=$(basename "${f}")
    gzip -c "${f}" > "${BACKUP_DIR}/wal/${name}.gz.tmp"
    seal "${BACKUP_DIR}/wal/${name}.gz.tmp" "${BACKUP_DIR}/wal/${name}.gz$(enc_ext)"
    rm -f "${f}"
    n=$((n + 1))
  done
  [ "${n}" = 0 ] || { stamp last_wal_ok; log "shipped ${n} WAL file(s)"; }
}

do_prune() {
  find "${BACKUP_DIR}" -maxdepth 1 -type f \( -name 'opes-*.dump*' -o -name 'keycloak-*.dump*' \) -mtime "+${RETENTION_DAYS}" -print -delete
  # keep the newest base backup whatever its age; delete older ones past retention
  newest=$(find "${BACKUP_DIR}/base" -mindepth 1 -maxdepth 1 -type d ! -name '.*' | sort | tail -n 1)
  find "${BACKUP_DIR}/base" -mindepth 1 -maxdepth 1 -type d ! -name '.*' -mtime "+${BACKUP_BASE_RETENTION_DAYS}" | while read -r d; do
    [ "${d}" = "${newest}" ] || { rm -rf "${d}"; echo "pruned ${d}"; }
  done
  # WAL is only useful after the oldest kept base backup: delete segments older than it
  oldest=$(find "${BACKUP_DIR}/base" -mindepth 1 -maxdepth 1 -type d ! -name '.*' | sort | head -n 1)
  if [ -n "${oldest}" ]; then
    find "${BACKUP_DIR}/wal" -type f ! -newer "${oldest}" -mmin +60 -print -delete | sed 's/^/pruned /' | tail -n 3
  fi
}

do_remote() {
  [ -n "${BACKUP_REMOTE_URL}" ] || return 0
  if [ -z "${BACKUP_ENCRYPTION_KEY}" ]; then log "remote copy SKIPPED: BACKUP_ENCRYPTION_KEY is not set (refusing to send plain backups off the server)" >&2; return 1; fi
  if rclone copy "${BACKUP_DIR}" "${BACKUP_REMOTE_URL}" --filter '- .*/**' --filter '- *.partial' --filter '+ *.gpg' --filter '- *' --no-traverse --transfers 2 --stats-log-level NOTICE; then
    stamp last_remote_ok; log "remote copy ok"
  else
    log "remote copy FAILED" >&2; return 1
  fi
}

do_status() {
  for s in last_dump_ok last_base_ok last_wal_ok last_remote_ok; do
    if [ -f "${STATE}/${s}" ]; then echo "${s}: $(date -u -d "@$(cat "${STATE}/${s}")" +%Y-%m-%dT%H:%M:%SZ) ($(since "${s}")s ago)"; else echo "${s}: never"; fi
  done
  echo "encryption: $([ -n "${BACKUP_ENCRYPTION_KEY}" ] && echo on || echo OFF)   remote: $([ -n "${BACKUP_REMOTE_URL}" ] && echo on || echo off)"
  echo "dumps: $(find "${BACKUP_DIR}" -maxdepth 1 -name 'opes-*.dump*' | wc -l) clinical, $(find "${BACKUP_DIR}" -maxdepth 1 -name 'keycloak-*.dump*' | wc -l) keycloak"
  echo "base backups: $(find "${BACKUP_DIR}/base" -mindepth 1 -maxdepth 1 -type d ! -name '.*' | sort | tr '\n' ' ')"
  echo "wal: $(find "${BACKUP_DIR}/wal" -type f | wc -l) shipped, $(find "${WAL_ARCHIVE_DIR}" -type f 2>/dev/null | wc -l) waiting"
}

do_loop() {
  warn_key
  [ -n "${KEYCLOAK_PGHOST}" ] || log "WARNING: KEYCLOAK_PGHOST not set; Keycloak database is not dumped"
  last_remote=0
  while true; do
    do_wal || log "WAL ship FAILED" >&2
    if [ "$(since last_base_ok)" -ge "${BACKUP_BASE_INTERVAL_SECONDS}" ]; then do_base || true; fi
    if [ "$(since last_dump_ok)" -ge "${BACKUP_INTERVAL_SECONDS}" ]; then do_dump || true; do_prune || true; last_remote=0; fi
    if [ $(( $(now) - last_remote )) -ge "${BACKUP_REMOTE_INTERVAL_SECONDS}" ]; then do_remote || true; last_remote=$(now); fi
    sleep "${BACKUP_WAL_SHIP_SECONDS}"
  done
}

case "${1:-dump}" in
  loop) do_loop ;;
  dump) warn_key; do_dump ;;
  base) warn_key; do_base ;;
  wal) do_wal ;;
  remote) do_remote ;;
  prune) do_prune ;;
  status) do_status ;;
  *) echo "usage: backup.sh loop|dump|base|wal|remote|prune|status" >&2; exit 2 ;;
esac
