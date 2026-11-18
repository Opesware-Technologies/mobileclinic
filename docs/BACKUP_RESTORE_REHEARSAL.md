# Backup/restore rehearsal (D353)

LOCAL ONLY. `scripts/backup-restore-rehearsal.sh` runs entirely in throw-away Docker containers on your own machine with SYNTHETIC data.
It never touches a cloud project, staging or production, and must never be pointed at one. It turns `docs/OPERATIONS.md` section 3
(what a backup must contain, RLS after a restore) and `docs/GO_LIVE_RUNBOOK.md` section 3 (roles, Flyway locations) into a repeatable,
checked drill.

## Prerequisites
- Docker with a running daemon (`docker info` must succeed), bash 4+, about 1 GB free disk, network access to pull the two pinned images
  (`postgres:16.4-alpine`, same major as `docker-compose.local.yml`; `flyway/flyway:11.3.4-alpine`, same major as the compose `migrate` service).
  Override with `PG_IMAGE=` / `FLYWAY_IMAGE=` only to rehearse a version change; keep the pin in the script in line with production.
- Nothing else: no Java build, no Maven, no credentials. Passwords are random per run and die with the containers.

## How to run
```
scripts/backup-restore-rehearsal.sh
```
Takes a few minutes (Flyway applies every module migration once). Exit code 0 = all checks passed, 1 = at least one check failed,
2 = environment problem (no Docker, Flyway or `pg_restore` error). Containers, the network and the dump files are removed on exit,
also on failure (`trap`).

## What it does
1. Starts container SRC. Its `POSTGRES_USER` (`opes_owner_rehearsal`) plays the migration/owner role; as in `docker-compose.local.yml` it is
   a superuser of the throw-away database (in production the migration role is NOT a superuser, runbook 3.3).
2. Creates the runtime login role `opes_app_login_rehearsal` (LOGIN, NOSUPERUSER, NOCREATEDB, NOCREATEROLE, NOBYPASSRLS), runs Flyway as the
   owner over every per-module location (discovered from `db/migration` at run time) (never the folder root, never `db/demo`), then `GRANT opes_app TO` the runtime role (runbook 3.1-3.3).
3. Seeds two synthetic tenants (`ten_rehearsal_a`, `ten_rehearsal_b`): `platform.tenants`/`facilities` by the owner (provisioning path), then
   3 `platform.idempotency_keys` and 2 `platform.outbox_events` rows per tenant written by the RUNTIME role with
   `set_config('app.tenant_id', ..., true)` in the same transaction, exactly what `RlsTenantScopedTransactions` does.
4. Backup: `pg_dumpall --roles-only --no-role-passwords` + `pg_dump -Fc`.
5. Starts a SECOND fresh container DST, replays the roles file, sets the runtime password again (dumps carry no passwords; in production it
   comes from the secret store), `pg_restore --exit-on-error`.

## The checks and what each proves
| Check | Proves |
|---|---|
| (a) row counts per module schema identical in SRC and DST | the dump is the whole database, not a subset, and the restore loaded every row (OPERATIONS 3.1) |
| (b) every table with `relrowsecurity`/`relforcerowsecurity` keeps identical flags, and each is both enabled AND forced | RLS survives dump/restore; nothing became enabled-but-not-forced (OPERATIONS 3.3) |
| (c) runtime role is NOSUPERUSER, NOBYPASSRLS, LOGIN, member of `opes_app`, owns 0 relations; `opes_app` NOBYPASSRLS | the role restore did not silently turn isolation off by making the app login an owner or a bypasser |
| (d) as the runtime role with tenant A bound: 0 tenant-B rows visible, its own 3 rows visible, an INSERT for tenant B fails with a row-level security error | tenant isolation actually holds on the restored database, not just the flags |
| (e) `flyway_schema_history` restored, no failed rows, and each module folder has at least one of its versions applied | the next `flyway migrate` will not try to re-apply scripts (OPERATIONS 3.1) |

## Expected output (shape)
```
[rehearsal] images: postgres:16.4-alpine, flyway/flyway:11.3.4-alpine
[rehearsal] applying Flyway migrations (15 locations)
[rehearsal] seeding synthetic tenants ten_rehearsal_a, ten_rehearsal_b
[rehearsal] pg_dumpall --roles-only and pg_dump -Fc
[rehearsal] dump size: <n> bytes
[rehearsal] restoring roles and database into opes-rehearsal-...-dst
[rehearsal] (a) OK row counts per schema match (<n> schemas, <n> rows)
[rehearsal] (b) OK relrowsecurity/relforcerowsecurity identical on <n> tables
[rehearsal] (c) OK opes_app_login_rehearsal: NOSUPERUSER NOBYPASSRLS LOGIN, member of opes_app, owns 0 relations; opes_app NOBYPASSRLS
[rehearsal] (d) OK as opes_app_login_rehearsal with tenant A: 0 tenant-B rows visible, 3 own rows visible, insert for tenant B refused by RLS
[rehearsal] (e) OK flyway_schema_history restored (<n> applied versions), all 15 module locations present
[rehearsal] RESULT: PASSED (checks a-e). Containers and dump files are removed on exit.
```
A failed check prints `CHECK FAILED: (x) ...` with the diff, and the script ends with `RESULT: FAILED`.
The role replay prints a harmless "role already exists" for the owner role into a log that is not shown.

## Adapting to managed PostgreSQL (do NOT run anything against cloud from this script)
The script rehearses the logical-dump half. With a managed service the primary mechanism is point-in-time recovery (WAL archiving); a drill
there is the same sequence with different first steps, done by the operator in an isolated project:
1. Restore/clone the instance to a timestamp into a NEW isolated instance (never in place).
2. Roles: managed services restore roles with the instance; a logical dump does not. Compare `pg_roles` against the kept `--roles-only` file.
3. Run checks (b)-(e) as the SQL in this script and runbook 3.4, as the owner role; run (d) with two synthetic tenants that exist only in
   the drill instance, or read-only (visibility half only) if the drill must not write.
4. Run `flyway validate` (owner), start the app with the RUNTIME role, and verify the audit chains
   (`POST /api/v1/governance/audit-log-entries/verifications` per tenant).
5. Record the measured time to a usable restore (that is your observed RTO) and the timestamp gap (observed RPO). Destroy the drill instance.
Managed services that withhold SUPERUSER may fail the roles replay or the Flyway role-ownership steps; check on staging (runbook 3.3).

## Owner decisions (questions, no values are assumed here)
- Retention: how long are PITR logs and daily logical dumps kept? Is there a legal minimum for medical records in Cameroon/CEMAC that applies
  to backups too, and a maximum (backups that outlive a deletion request)?
- Encryption: who holds the key for dump files (provider-managed or customer-managed key)? Where is the second copy kept, in which country?
- RPO: how much data loss is acceptable (minutes of WAL, or one day of dumps)?
- RTO: how long may the service be down during a restore?
- Drill cadence and owner: who runs this rehearsal and the managed PITR drill, how often, and where is the evidence kept?
- Who may hold restored copies (they contain PHI), and how are drill instances destroyed and that destruction recorded?

## Execution record
2026-11-14, in the development sandbox (local Docker 29, `postgres:16.4-alpine`, `flyway/flyway:11.3.4-alpine`), synthetic data only:
`RESULT: PASSED (checks a-e)`: 15 schemas and 50 rows matched, RLS flags were identical on 131 tables (all enabled and forced), the runtime role was NOSUPERUSER/NOBYPASSRLS/LOGIN, a member of `opes_app` and owned 0 relations, tenant isolation held after the restore (0 foreign rows visible, cross-tenant insert refused), and 53 Flyway versions were present across all 15 locations. The containers were removed afterwards.
The first execution found two defects in the script's own checks. PostgreSQL renders `boolean || text` as `true`/`false`, not `t`/`f`, so checks (b) and (c) compared against the wrong strings; they are now fixed. A Docker Hub pull rate limit (HTTP 429) is an environment issue: retry, or pre-pull the images.
