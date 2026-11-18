#!/usr/bin/env bash
# Backup/restore rehearsal (D353). LOCAL ONLY: throw-away Docker containers on this machine, SYNTHETIC data only.
# Never point this script at a real, staging or cloud database. See docs/BACKUP_RESTORE_REHEARSAL.md.
#
#   scripts/backup-restore-rehearsal.sh
#
# Flow: source container -> Flyway (owner role, every per-module location) -> runtime login role joins opes_app
#       -> seed two synthetic tenants (rows written by the runtime role under RLS) -> pg_dumpall --roles-only + pg_dump -Fc
#       -> restore into a SECOND fresh container -> checks (a)-(e). Exit code != 0 on any failed check.
set -euo pipefail

# Pinned images. Postgres major matches docker-compose.local.yml (postgres:16-alpine); Flyway matches its major (11).
PG_IMAGE="${PG_IMAGE:-postgres:16.4-alpine}"
FLYWAY_IMAGE="${FLYWAY_IMAGE:-flyway/flyway:11.3.4-alpine}"

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MIGRATIONS="${REPO_ROOT}/src/main/resources/db/migration"
# Every per-module folder, discovered at run time (never the folder root's V1 baseline, never db/demo, which lives outside db/migration).
# scripts/check-migrate-locations.sh fails if this discovery and the compose migrate steps ever disagree with the tree.
MODULES=()
for d in "${MIGRATIONS}"/*/; do n="${d%/}"; n="${n##*/}"; [[ "${n}" == demo ]] && continue; MODULES+=("${n}"); done

RUN_ID="opes-rehearsal-$$-$(date +%s)"
NET="${RUN_ID}-net"
SRC="${RUN_ID}-src"
DST="${RUN_ID}-dst"
DB=opes
OWNER=opes_owner_rehearsal
RUNTIME=opes_app_login_rehearsal
# LOCAL-ONLY throw-away passwords, generated per run (override via env only for debugging; never real values).
OWNER_PW="${REHEARSAL_OWNER_PW:-$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')}"
RUNTIME_PW="${REHEARSAL_RUNTIME_PW:-$(od -An -N16 -tx1 /dev/urandom | tr -d ' \n')}"
TENANT_A=ten_rehearsal_a
TENANT_B=ten_rehearsal_b
WORK="$(mktemp -d)"
FAILURES=0

log() { printf '[rehearsal] %s\n' "$*"; }
fail() { printf '[rehearsal] CHECK FAILED: %s\n' "$*" >&2; FAILURES=$((FAILURES + 1)); }
die() { printf '[rehearsal] ERROR: %s\n' "$*" >&2; exit 2; }

cleanup() {
    docker rm -f "${SRC}" "${DST}" >/dev/null 2>&1 || true
    docker network rm "${NET}" >/dev/null 2>&1 || true
    rm -rf "${WORK}"
}
trap cleanup EXIT

command -v docker >/dev/null 2>&1 || die "docker is not installed"
docker info >/dev/null 2>&1 || die "the docker daemon is not reachable"
[[ -d "${MIGRATIONS}/platform" ]] || die "migration folders not found under ${MIGRATIONS}"

# psql inside a container. $1=container $2=user $3=password, remaining args passed to psql.
psql_in() {
    local container="$1" user="$2" pw="$3"
    shift 3
    docker exec -i -e PGPASSWORD="${pw}" "${container}" psql -h 127.0.0.1 -U "${user}" -d "${DB}" -v ON_ERROR_STOP=1 -X -q "$@"
}
owner_sql() { psql_in "$1" "${OWNER}" "${OWNER_PW}" -At -c "$2"; }
runtime_sql() { psql_in "$1" "${RUNTIME}" "${RUNTIME_PW}" -At -c "$2"; }

start_pg() {
    local name="$1"
    docker run -d --name "${name}" --network "${NET}" \
        -e POSTGRES_DB="${DB}" -e POSTGRES_USER="${OWNER}" -e POSTGRES_PASSWORD="${OWNER_PW}" \
        "${PG_IMAGE}" >/dev/null
    local i
    for i in $(seq 1 60); do
        if docker exec "${name}" pg_isready -h 127.0.0.1 -U "${OWNER}" -d "${DB}" >/dev/null 2>&1; then return 0; fi
        sleep 1
        [[ "${i}" -eq 60 ]] && die "${name} did not become ready"
    done
}

log "images: ${PG_IMAGE}, ${FLYWAY_IMAGE}"
docker network create "${NET}" >/dev/null
start_pg "${SRC}"

# 1. Runtime login role exactly as GO_LIVE_RUNBOOK 3.1 (NOBYPASSRLS, non-owner). opes_app itself is created by V1000.
owner_sql "${SRC}" "CREATE ROLE ${RUNTIME} LOGIN PASSWORD '${RUNTIME_PW}' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS" >/dev/null

# 2. Flyway as the owner role over the every per-module location (never the folder root, never db/demo).
LOCATIONS=""
for m in "${MODULES[@]}"; do LOCATIONS+="filesystem:/migrations/${m},"; done
LOCATIONS="${LOCATIONS%,}"
log "applying Flyway migrations (${#MODULES[@]} locations)"
docker run --rm --network "${NET}" -v "${MIGRATIONS}:/migrations:ro" "${FLYWAY_IMAGE}" \
    -url="jdbc:postgresql://${SRC}:5432/${DB}" -user="${OWNER}" -password="${OWNER_PW}" \
    -locations="${LOCATIONS}" -connectRetries=10 migrate > "${WORK}/flyway.log" 2>&1 \
    || { tail -40 "${WORK}/flyway.log" >&2; die "Flyway migrate failed"; }
owner_sql "${SRC}" "GRANT opes_app TO ${RUNTIME}" >/dev/null

# 3. Seed two synthetic tenants. Tenants/facilities are provisioned by the owner (runbook section 6, app.tenant_id set
#    in the same transaction because FORCE RLS binds the owner too); tenant rows are then written by the RUNTIME role.
log "seeding synthetic tenants ${TENANT_A}, ${TENANT_B}"
for t in "${TENANT_A}" "${TENANT_B}"; do
    psql_in "${SRC}" "${OWNER}" "${OWNER_PW}" <<SQL
BEGIN;
SELECT set_config('app.tenant_id', '${t}', true);
INSERT INTO platform.tenants (tenant_id, display_name) VALUES ('${t}', 'Synthetic rehearsal tenant ${t}');
INSERT INTO platform.facilities (tenant_id, facility_id, display_name) VALUES ('${t}', 'fac_1', 'Synthetic facility');
COMMIT;
SQL
    psql_in "${SRC}" "${RUNTIME}" "${RUNTIME_PW}" <<SQL
BEGIN;
SELECT set_config('app.tenant_id', '${t}', true);
INSERT INTO platform.idempotency_keys (tenant_id, idempotency_key, request_hash)
     SELECT '${t}', 'rehearsal-key-' || g, md5(g::text) FROM generate_series(1, 3) g;
INSERT INTO platform.outbox_events (event_id, tenant_id, aggregate_type, aggregate_id, event_type, payload)
     SELECT gen_random_uuid(), '${t}', 'Rehearsal', 'agg-' || g, 'rehearsal.seeded', '{"synthetic":true}'::jsonb FROM generate_series(1, 2) g;
COMMIT;
SQL
done

# Exact row count of every table in the module schemas (owner of this throw-away DB is the container superuser, so it sees all rows).
SCHEMA_LIST="$(printf "'%s'," "${MODULES[@]}")"
SCHEMA_LIST="${SCHEMA_LIST%,}"
count_rows() {
    psql_in "$1" "${OWNER}" "${OWNER_PW}" -At -F '|' <<SQL
SELECT format('SELECT %L, count(*) FROM %I.%I', n.nspname, n.nspname, c.relname)
  FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
 WHERE n.nspname IN (${SCHEMA_LIST}) AND c.relkind IN ('r','p') AND NOT c.relispartition
 ORDER BY 1 \gexec
SQL
}
rls_tables() {
    owner_sql "$1" "SELECT n.nspname || '.' || c.relname || '|' || c.relrowsecurity || '|' || c.relforcerowsecurity
                      FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                     WHERE n.nspname IN (${SCHEMA_LIST}) AND c.relkind IN ('r','p') AND (c.relrowsecurity OR c.relforcerowsecurity)
                     ORDER BY 1"
}
count_rows "${SRC}" | awk -F'|' '{s[$1]+=$2} END {for (k in s) print k "|" s[k]}' | sort > "${WORK}/counts.src"
rls_tables "${SRC}" > "${WORK}/rls.src"

# 4. Backup: roles (no passwords) + custom-format dump.
log "pg_dumpall --roles-only and pg_dump -Fc"
docker exec -e PGPASSWORD="${OWNER_PW}" "${SRC}" pg_dumpall -h 127.0.0.1 -U "${OWNER}" --roles-only --no-role-passwords > "${WORK}/roles.sql"
docker exec -e PGPASSWORD="${OWNER_PW}" "${SRC}" pg_dump -h 127.0.0.1 -U "${OWNER}" -d "${DB}" -Fc > "${WORK}/opes.dump"
log "dump size: $(wc -c < "${WORK}/opes.dump") bytes"

# 5. Restore into a SECOND fresh container. The owner role already exists there (POSTGRES_USER), so its CREATE ROLE
#    line errors harmlessly; every other role must be created. Passwords are not in the dump: set the runtime one again.
start_pg "${DST}"
log "restoring roles and database into ${DST}"
docker exec -i -e PGPASSWORD="${OWNER_PW}" "${DST}" psql -h 127.0.0.1 -U "${OWNER}" -d postgres -X -q < "${WORK}/roles.sql" > "${WORK}/roles-restore.log" 2>&1 || true
owner_sql "${DST}" "ALTER ROLE ${RUNTIME} PASSWORD '${RUNTIME_PW}'" >/dev/null
docker exec -i -e PGPASSWORD="${OWNER_PW}" "${DST}" pg_restore -h 127.0.0.1 -U "${OWNER}" -d "${DB}" --exit-on-error < "${WORK}/opes.dump" \
    || die "pg_restore failed"

count_rows "${DST}" | awk -F'|' '{s[$1]+=$2} END {for (k in s) print k "|" s[k]}' | sort > "${WORK}/counts.dst"
rls_tables "${DST}" > "${WORK}/rls.dst"

# (a) Row counts per schema.
if diff -u "${WORK}/counts.src" "${WORK}/counts.dst" > "${WORK}/counts.diff"; then
    log "(a) OK row counts per schema match ($(wc -l < "${WORK}/counts.src") schemas, $(awk -F'|' '{t+=$2} END {print t}' "${WORK}/counts.dst") rows)"
else
    fail "(a) row counts differ:"; cat "${WORK}/counts.diff" >&2
fi

# (b) RLS enabled/forced flags preserved, and nothing in the module schemas is enabled-but-not-forced.
if diff -u "${WORK}/rls.src" "${WORK}/rls.dst" > "${WORK}/rls.diff"; then
    log "(b) OK relrowsecurity/relforcerowsecurity identical on $(wc -l < "${WORK}/rls.dst") tables"
else
    fail "(b) RLS flags differ after restore:"; cat "${WORK}/rls.diff" >&2
fi
not_forced="$(grep -v '|true|true$' "${WORK}/rls.dst" || true)"   # bool || text renders true/false
[[ -z "${not_forced}" ]] || fail "(b) tables with RLS not both enabled and forced: ${not_forced}"
[[ -s "${WORK}/rls.dst" ]] || fail "(b) no RLS table found at all after restore"

# (c) Runtime role: NOBYPASSRLS, not superuser, member of opes_app, owns no relation.
role_line="$(owner_sql "${DST}" "SELECT rolsuper || '|' || rolbypassrls || '|' || rolcanlogin || '|' || pg_has_role('${RUNTIME}', 'opes_app', 'member') FROM pg_roles WHERE rolname = '${RUNTIME}'")"
owned="$(owner_sql "${DST}" "SELECT count(*) FROM pg_class c JOIN pg_roles r ON r.oid = c.relowner WHERE r.rolname = '${RUNTIME}'")"
app_line="$(owner_sql "${DST}" "SELECT rolsuper || '|' || rolbypassrls FROM pg_roles WHERE rolname = 'opes_app'")"
if [[ "${role_line}" == "false|false|true|true" && "${owned}" == "0" && "${app_line}" == "false|false" ]]; then
    log "(c) OK ${RUNTIME}: NOSUPERUSER NOBYPASSRLS LOGIN, member of opes_app, owns 0 relations; opes_app NOBYPASSRLS"
else
    fail "(c) runtime role check (super|bypassrls|login|member)=${role_line}, owned=${owned}, opes_app (super|bypassrls)=${app_line}"
fi

# (d) Tenant isolation as the runtime role, tenant A bound.
visible_b="$(psql_in "${DST}" "${RUNTIME}" "${RUNTIME_PW}" -At <<SQL | tail -1
BEGIN;
SELECT set_config('app.tenant_id', '${TENANT_A}', true) \g /dev/null
SELECT (SELECT count(*) FROM platform.idempotency_keys WHERE tenant_id = '${TENANT_B}')
     + (SELECT count(*) FROM platform.outbox_events WHERE tenant_id = '${TENANT_B}')
     + (SELECT count(*) FROM platform.tenants WHERE tenant_id = '${TENANT_B}');
COMMIT;
SQL
)"
visible_a="$(psql_in "${DST}" "${RUNTIME}" "${RUNTIME_PW}" -At <<SQL | tail -1
BEGIN;
SELECT set_config('app.tenant_id', '${TENANT_A}', true) \g /dev/null
SELECT count(*) FROM platform.idempotency_keys;
COMMIT;
SQL
)"
if psql_in "${DST}" "${RUNTIME}" "${RUNTIME_PW}" > "${WORK}/insert-b.log" 2>&1 <<SQL
BEGIN;
SELECT set_config('app.tenant_id', '${TENANT_A}', true);
INSERT INTO platform.idempotency_keys (tenant_id, idempotency_key, request_hash) VALUES ('${TENANT_B}', 'cross-tenant', 'x');
COMMIT;
SQL
then
    insert_refused=no
else
    insert_refused=yes
fi
if [[ "${visible_b}" == "0" && "${visible_a}" == "3" && "${insert_refused}" == "yes" ]] && grep -q "row-level security" "${WORK}/insert-b.log"; then
    log "(d) OK as ${RUNTIME} with tenant A: 0 tenant-B rows visible, 3 own rows visible, insert for tenant B refused by RLS"
else
    fail "(d) isolation: tenant-B rows visible=${visible_b}, own rows=${visible_a}, cross-tenant insert refused=${insert_refused}"
    cat "${WORK}/insert-b.log" >&2 || true
fi

# (e) Flyway history restored, and every module location has at least one applied version in it.
history="$(owner_sql "${DST}" "SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL")" \
    || { fail "(e) flyway_schema_history missing after restore"; history=""; }
failed_rows="$(owner_sql "${DST}" "SELECT count(*) FROM flyway_schema_history WHERE NOT success" 2>/dev/null || echo "?")"
[[ "${failed_rows}" == "0" ]] || fail "(e) flyway_schema_history has failed rows: ${failed_rows}"
missing=()
for m in "${MODULES[@]}"; do
    found=no
    for f in "${MIGRATIONS}/${m}"/V*__*.sql; do
        [[ -e "${f}" ]] || continue
        v="$(basename "${f}")"; v="${v#V}"; v="${v%%__*}"; v="${v//_/.}"
        if grep -qx "${v}" <<< "${history}"; then found=yes; break; fi
    done
    [[ "${found}" == "yes" ]] || missing+=("${m}")
done
if [[ ${#missing[@]} -eq 0 && -n "${history}" ]]; then
    log "(e) OK flyway_schema_history restored ($(wc -l <<< "${history}") applied versions), all ${#MODULES[@]} module locations present"
else
    fail "(e) modules without applied versions in the restored history: ${missing[*]:-<history empty>}"
fi

if [[ "${FAILURES}" -gt 0 ]]; then
    printf '[rehearsal] RESULT: FAILED (%d check(s)). Do not rely on this backup procedure.\n' "${FAILURES}" >&2
    exit 1
fi
log "RESULT: PASSED (checks a-e). Containers and dump files are removed on exit."
