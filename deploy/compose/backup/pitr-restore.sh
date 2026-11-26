#!/bin/sh
# Point-in-time restore into a THROW-AWAY Postgres inside this container (never the live database). POSIX sh, runs as root.
#   pitr-restore.sh run           restore newest suitable base backup + WAL up to PITR_TARGET_TIME, then run the check query
#   pitr-restore.sh fetch F P     restore_command helper (decrypt + gunzip ${BACKUP_DIR}/wal/F to P)
# Env: BACKUP_DIR (/backups, may be read-only), BACKUP_ENCRYPTION_KEY (when files are .gpg), PGUSER (the cluster's owner/superuser role),
#      PGDATABASE, PITR_TARGET_TIME ("YYYY-MM-DD HH:MM:SS" UTC; empty = replay all WAL), PITR_BASE (base dir name; default = newest before target),
#      PITR_CHECK_SQL (default: count of successful flyway_schema_history rows; must return a number > 0), PITR_KEEP=1 (leave it running, for manual SQL).
set -eu
: "${BACKUP_DIR:=/backups}"
: "${BACKUP_ENCRYPTION_KEY:=}"
: "${PITR_TARGET_TIME:=}"
: "${PITR_BASE:=}"
: "${PITR_CHECK_SQL:=select count(*) from flyway_schema_history where success}"
: "${PITR_KEEP:=0}"
: "${PITR_WORK:=/tmp/pitr}"
export GNUPGHOME="${PITR_WORK}/gnupg"

# open FILE: write plain content of FILE (.gpg decrypted) to stdout
open_file() {
  case "$1" in
    *.gpg)
      [ -n "${BACKUP_ENCRYPTION_KEY}" ] || { echo "$1 is encrypted but BACKUP_ENCRYPTION_KEY is not set" >&2; return 1; }
      printf '%s' "${BACKUP_ENCRYPTION_KEY}" | gpg --batch --quiet --pinentry-mode loopback --passphrase-fd 0 -d "$1" ;;
    *) cat "$1" ;;
  esac
}

if [ "${1:-}" = fetch ]; then
  # reads the copy made by "run" (backup files are root-only 0600; the restored server runs as postgres)
  src="${PITR_WORK}/wal/$2.gz.gpg"; [ -f "${src}" ] || src="${PITR_WORK}/wal/$2.gz"
  [ -f "${src}" ] || exit 1
  open_file "${src}" | gunzip -c > "$3.tmp" && mv "$3.tmp" "$3"
  exit $?
fi
[ "${1:-}" = run ] || { echo "usage: pitr-restore.sh run | fetch F P" >&2; exit 2; }
: "${PGUSER:?PGUSER (cluster owner role) is required}"
: "${PGDATABASE:?PGDATABASE is required}"

if [ -z "${PITR_BASE}" ]; then
  want=$(printf '%s' "${PITR_TARGET_TIME:-9999-12-31 23:59:59}" | cut -c1-19 | tr -d ' :-')   # YYYYMMDDHHMMSS
  for d in $(find "${BACKUP_DIR}/base" -mindepth 1 -maxdepth 1 -type d ! -name '.*' -exec basename {} \; | sort); do
    [ "$(printf '%s' "${d}" | tr -d 'TZ')" -lt "${want}" ] && PITR_BASE="${d}"
  done
fi
[ -n "${PITR_BASE}" ] && [ -d "${BACKUP_DIR}/base/${PITR_BASE}" ] || { echo "no base backup older than the target found" >&2; exit 1; }
echo "pitr: base=${PITR_BASE} target=${PITR_TARGET_TIME:-end of WAL}"

data="${PITR_WORK}/data"
rm -rf "${PITR_WORK}"; mkdir -p "${data}/pg_wal" "${GNUPGHOME}"; chmod 700 "${data}" "${GNUPGHOME}"
base="${BACKUP_DIR}/base/${PITR_BASE}"
f=$(ls "${base}"/base.tar.gz* | head -n 1); open_file "${f}" | tar -xzf - -C "${data}"
f=$(ls "${base}"/pg_wal.tar.gz* 2>/dev/null | head -n 1 || true); [ -z "${f}" ] || open_file "${f}" | tar -xzf - -C "${data}/pg_wal"
cat >> "${data}/postgresql.auto.conf" <<EOF
# --- pitr-restore.sh (throw-away restore) ---
restore_command = '/bin/sh /usr/local/bin/pitr-restore.sh fetch %f %p'
recovery_target_action = 'promote'
archive_mode = 'off'
listen_addresses = ''
shared_buffers = '32MB'
fsync = 'off'
hba_file = '${data}/pg_hba.conf'
EOF
[ -z "${PITR_TARGET_TIME}" ] || echo "recovery_target_time = '${PITR_TARGET_TIME}+00'" >> "${data}/postgresql.auto.conf"
touch "${data}/recovery.signal"
# Copy (still encrypted) the WAL needed after this base backup: segments from its start segment on, plus timeline history files.
start=$(sed -n 's/^START WAL LOCATION: .*(file \([0-9A-F]\{24\}\)).*/\1/p' "${data}/backup_label")
[ -n "${start}" ] || { echo "cannot read START WAL LOCATION from backup_label" >&2; exit 1; }
mkdir -p "${PITR_WORK}/wal"
for w in "${BACKUP_DIR}"/wal/*; do
  [ -f "${w}" ] || continue
  n=$(basename "${w}"); seg=${n%%.*}
  case "${n}" in
    *.history.gz*) cp "${w}" "${PITR_WORK}/wal/" ;;
    *) [ "$(printf '%s\n%s\n' "${start}" "${seg}" | sort | head -n 1)" = "${start}" ] && cp "${w}" "${PITR_WORK}/wal/" ;;
  esac
done
echo "pitr: start segment ${start}, $(ls "${PITR_WORK}/wal" | wc -l) WAL file(s) staged"
chown -R postgres:postgres "${PITR_WORK}"

# command-line settings override anything copied from the live server's config
su-exec postgres pg_ctl -D "${data}" -l "${PITR_WORK}/server.log" -w -t 900 \
  -o "-c fsync=off -c archive_mode=off -c listen_addresses='' -c hba_file=${data}/pg_hba.conf -c unix_socket_directories=${PITR_WORK}" start \
  || { tail -n 30 "${PITR_WORK}/server.log" >&2; exit 1; }
q() { su-exec postgres psql -h "${PITR_WORK}" -U "${PGUSER}" -d "${PGDATABASE}" -v ON_ERROR_STOP=1 -tAc "$1"; }
i=0
until [ "$(q 'select pg_is_in_recovery()')" = f ]; do
  i=$((i + 1)); [ "${i}" -lt 900 ] || { echo "recovery did not finish" >&2; tail -n 30 "${PITR_WORK}/server.log" >&2; exit 1; }
  sleep 1
done
grep -E 'recovery stopping|consistent recovery|redo done|selected new timeline' "${PITR_WORK}/server.log" | sed 's/^/pitr: /' || true
n=$(q "${PITR_CHECK_SQL}")
echo "pitr: check query returned ${n}"
if [ "${PITR_KEEP}" = 1 ]; then echo "pitr: PITR_KEEP=1, server left running (psql -h ${PITR_WORK} -U ${PGUSER} ${PGDATABASE})"; exec tail -f "${PITR_WORK}/server.log"; fi
su-exec postgres pg_ctl -D "${data}" -m fast stop >/dev/null
[ "${n}" -gt 0 ] 2>/dev/null || { echo "PITR RESTORE TEST FAILED" >&2; exit 1; }
echo "PITR RESTORE TEST OK"
