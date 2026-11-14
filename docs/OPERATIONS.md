# Operations guide (OPES platform backend)

Status: written from the repository only (Pass 6M, D270-D279). Nothing here has been executed against a real environment. Commands are for the
platform operator to review and run in their own environment. `[owner SQL]` means run as the migration/owner database role, never as the application
role. Read together with `docs/GO_LIVE_RUNBOOK.md` (provisioning, roles, Flyway order) and `docs/LAUNCH_BLOCKERS.md`.

## 1. What the process looks like

- One Spring Boot process (`OpesHealthPlatformApplication`), stateless apart from PostgreSQL. Profile `prod` loads `config/application-prod.yml`
  (copied to `/app/config/` by the Dockerfile). `ProdConfigTest` checks that this file loads and keeps the settings below.
- **Health probes** (D273, actuator; production exposes only `health` and `info`, details `never`):
  - liveness `/actuator/health/liveness`: the process is alive. Restart the container only when this fails.
  - readiness `/actuator/health/readiness`: the process may take traffic. It includes database reachability and the migration state. It goes DOWN
    when PostgreSQL is unreachable, and the process keeps running so it can recover by itself. Route traffic on readiness only.
- **Startup with the database down** fails fast. Hibernate and the connection pool need the database at boot, so the orchestrator restarts the
  container until the database is back. An outage AFTER startup does not crash the process: readiness goes DOWN and comes back UP on its own.
- **Graceful shutdown** (D274): `server.shutdown=graceful`, `spring.lifecycle.timeout-per-shutdown-phase=30s`. The order is:
  1. The tenant-job scheduler is stopped first (SmartLifecycle, highest phase). A running pass ends at the next tenant boundary, because each
     tenant's work is its own transaction. No new pass starts.
  2. The web server stops accepting requests and finishes in-flight ones (at most 30 s).
  3. The task scheduler waits up to 30 s for an in-flight job (`spring.task.scheduling.shutdown.await-termination`).

  Give the container a termination grace period of at least 70 s (2 x 30 s + margin). Otherwise the platform kills it mid-transaction, which is
  safe (transactions roll back, jobs are idempotent) but wasteful.
- **Background jobs** (`opes.jobs.enabled`, default OFF in prod): the outbox relay, the pharmacy dispense consumer and webhook delivery. Every job is
  idempotent (consumers dedupe on event id), so a restart or a second replica never double-applies anything. When several replicas run, the jobs
  should still run on one replica only. That needs an owner decision (leader election or a dedicated job replica); until then enable
  `opes.jobs.enabled` on exactly one instance.

## 2. Logging rules (D276)

- Application code logs ids, counts and exception CLASS names only, never request bodies, patient fields, tokens or API keys.
- The framework loggers that write request bodies, SQL bind parameters or auth headers at DEBUG/TRACE are pinned at INFO in both
  `application.yml` and `application-prod.yml`. Raising the root level therefore cannot expose patient data. The pinned loggers are:
  - `org.springframework.web`, `.jdbc`, `.security`, `.transaction`, `.orm`
  - `org.postgresql`
  - `org.hibernate.SQL`, `org.hibernate.orm.jdbc.bind`, `org.hibernate.type`
  - `org.apache.catalina`, `org.apache.coyote`, `org.apache.tomcat`
  - `com.zaxxer.hikari`, `org.flywaydb`
- **Never lower those loggers in an environment that holds real data.** `LogRedactionE2eTest` runs the clinical flow, sync, a legacy import, API-key
  use and a forged token with the root logger at TRACE. It fails if a synthetic name, phone, diagnosis, note, API key or token appears in any log
  event.
- To debug SQL, use a copy of the database with synthetic data, never production.

## 3. Backup and restore (PostgreSQL)

### 3.1 What a backup must contain

- The whole database, not a schema subset. Data is split across the per-module schemas (`platform`, `patient_access`, `outpatient_clinical`,
  `orders_medication`, `diagnostics`, `inpatient_acute`, `specialties`, `public_health`, `patient_engagement`, `revenue_cycle`,
  `hospital_operations`, `workforce`, `governance`, `research_ctms`, `analytics_ai`). Rows in one schema reference others through the patient id
  and the outbox, so a partial restore produces orphans and an outbox that replays events for rows that no longer exist.
- The Flyway history tables. Every module folder is a separate Flyway location, so restore the history together with the data or the next
  migration run will try to re-apply scripts.
- The ROLES and GRANTS, which `pg_dump` of a single database does not include:
  - `opes_app` (NOBYPASSRLS group role holding every table grant)
  - the runtime login role (member of `opes_app`, NOT the owner)
  - `opes_tenant_lister` and `opes_platform_admin` (owners of the SECURITY DEFINER functions)
  - the migration/owner role

  Dump them with `pg_dumpall --roles-only` [owner SQL] and keep that file with the backup, without passwords. Passwords live in the secret store.

### 3.2 Recommended method (operator decision; starting points, not tested here)

- Use managed PostgreSQL point-in-time recovery (WAL archiving), plus a daily logical dump (`pg_dump -Fc`) of the database kept in a separate
  location and encrypted. It contains PHI: apply the same access controls as production.
- Restore drills: restore into an isolated instance at least monthly. Then:
  - run the Flyway `validate` step as the owner role;
  - start the app with the RUNTIME role;
  - run the RLS check in 3.3;
  - verify the audit chains (`POST /api/v1/governance/audit-log-entries/verifications` per tenant, admin).

### 3.3 RLS after a restore

- Every tenant table has row level security ENABLED and FORCED with tenant policies (`platform.enable_tenant_rls`). `pg_restore` keeps them, but
  check:
  - `SELECT relname FROM pg_class WHERE relrowsecurity AND NOT relforcerowsecurity;` must return nothing in the module schemas;
  - the runtime login role must be `NOBYPASSRLS` and must NOT own the tables. If the restore was done by a role that then became the app's login
    role, isolation is silently off: owners bypass RLS unless it is forced, and superusers always bypass it.
- Check isolation with two synthetic tenants before opening traffic. The test suite does the same on embedded PostgreSQL in every module test.

### 3.4 Restore and the append-only tables

- The audit chains (`governance.audit_entry`, `audit_chain_head`), the stock and licence ledgers, the accounting journal, the scrubbing log and the
  sync review resolutions cannot be updated or deleted by the app role. A restore to an earlier point therefore truncates history consistently.
  Never "patch" a restored chain by hand; run the verification instead. A point-in-time restore ends the chain at that time and verifies intact.
- After a restore to an earlier point, offline devices still hold changes newer than the server. They push them again: the sync protocol
  re-applies by opId and version, and stale versions of never-auto-merge entities land in the review queue (section 5.2).

## 4. What to monitor and alert on

The metrics are Micrometer (D270-D272). They carry no tenant, facility, patient or actor tags. Use them for trends; investigate per tenant from the
database. Thresholds are STARTING values to tune in the first weeks; they are operational, not clinical.

| Signal | Source | Alert when (starting value) | Why |
|---|---|---|---|
| Readiness | `/actuator/health/readiness` | DOWN for > 2 min | DB unreachable or migrations not applied |
| Liveness | `/actuator/health/liveness` | DOWN | process wedged; restart |
| Outbox backlog / lag | outbox unpublished gauge + oldest-age gauge | lag > 10 min, or backlog growing for 15 min | relay stuck: webhooks and the dispense consumer stop (pharmacy stock not deducted) |
| Job failures | job run/failure counters per job | any job failing in 3 consecutive passes | see 5.1 |
| Sync outcomes | per-record outcome counter (entity, status) | REJECTED or CONFLICT share > 20 % for an hour; any REVIEW_QUEUED | devices out of date, flag OFF for a tenant (D160/D210/D251), or real conflicts awaiting a human |
| Review queue size | `GET /api/v1/platform/sync-review?status=pending` per tenant (admin) | pending items older than 1 working day | money and medication changes wait for a decision (D124, D260) |
| API-key auth failures / rate-limit hits | counters by reason | sudden spikes | credential stuffing or a misconfigured partner |
| Webhook delivery | outcome counter | failure share > 10 % for 30 min | partner endpoint down; deliveries are retried |
| Idempotency replays | counter | sustained high rate | a client retry loop |
| Audit chain verification | `POST /api/v1/governance/audit-log-entries/verifications` (daily, per tenant) | `intact=false` | tampering or a manual DB edit: security incident |
| DB | managed PostgreSQL metrics | connections > 80 % of pool; disk > 80 %; replication lag | capacity |

## 5. Runbooks

### 5.1 Stuck outbox (backlog grows, lag rises)

1. Check readiness and the job-failure counters. A failing `platform.outbox_relay` pass logs `tenant job failed job=... tenant=... error=<ExceptionClass>`.
   The log carries only the class name, on purpose.
2. Make sure exactly one instance has `opes.jobs.enabled=true`, and that it is running. A shutdown ends a pass at a tenant boundary, so a crash loop
   means no progress.
3. Find the oldest unpublished event per tenant [owner SQL, read only]:
   `SELECT tenant_id, event_type, attempts, occurred_at FROM platform.outbox_events WHERE published_at IS NULL ORDER BY occurred_at LIMIT 20;`
   A row with high `attempts` that blocks its tenant is a poison event.
4. Do NOT delete or edit outbox rows. Fix the cause: a consumer bug (deploy the fix) or a downstream endpoint (webhooks retry by themselves).
   Consumers are idempotent, so after the fix the backlog drains without duplicates.
5. While the dispense consumer is stuck, pharmacy stock is not deducted. Tell the pharmacy that on-hand figures are stale until the backlog drains.

### 5.2 A device keeps conflicting (sync)

1. Look at the per-record outcomes for that device's tenant: `REJECTED` with "module API not enabled for this tenant" means the tenant's module flag
   is OFF (D160, D210, D251; LAUNCH_BLOCKERS M4). Switch the flag through the flag-admin path, not by SQL on business tables.
2. `CONFLICT` with a server version means the device pushes on an old base version: it must pull (`/api/v1/sync/pull`) and re-push. A device that
   keeps failing has a clock or cache problem. Re-sync it from a fresh pull and do not delete server records.
3. `REVIEW_QUEUED` (medication, invoice, payment, stock receipt) is by design: an admin resolves each item at `/api/v1/platform/sync-review`
   (`accept_server`, `reject`, or `reapply_client`, which re-validates through the normal path). Never edit `platform.sync_records` or business
   tables to "unstick" a device.
4. A device that sends changes for another facility gets "facility not allowed": check the user's facility assignment, not the device.

### 5.3 Audit chain head locked or contended

- Every audited write appends to the tenant chain and takes a row lock on `governance.audit_chain_head` (D250). Writes of ONE tenant serialise on
  it, and that is intended.
- Symptom: requests of one tenant slow down or time out together, and `pg_locks` shows waits on `audit_chain_head`.
  1. Find the blocking session [owner SQL, read only]:
     `SELECT pid, state, xact_start, query FROM pg_stat_activity WHERE pid IN (SELECT pid FROM pg_locks l JOIN pg_class c ON c.oid = l.relation WHERE c.relname = 'audit_chain_head');`
  2. A long-open transaction holding it is almost always a stuck request or a manual session left open. Let it time out, or terminate THAT
     backend (`pg_terminate_backend(pid)`). Its business change rolls back together with its audit entry.
  3. Never update `audit_chain_head` or `audit_entry` by hand: the hashes would no longer verify. Run the chain verification afterwards; it must
     report `intact=true`.
- If contention is chronic under real load, that is the cost recorded in D250. Raise it with the owner; do not remove auditing.

### 5.4 Readiness DOWN but liveness UP

The database is unreachable or migrations are not applied. Check the managed DB, the network path and credential expiry. Do not restart the app
in a loop: it recovers by itself once the DB is back. If migrations are missing, run the Flyway step with the owner role (runbook section 3);
the app role cannot migrate.

## 6. Configuration guardrails (prod)

- Production exposes `health` and `info` only, with health details `never`. Metrics and Prometheus endpoints stay unexposed publicly (D273). Scrape
  them, if needed, through a private management port or sidecar, which is an operator decision.
- `opes.legacy.enabled=false` and `opes.security.mode=keycloak` in prod.
- The prod YAML must load with Spring's strict YAML loader: a duplicate top-level key makes startup fail. `ProdConfigTest` guards this; it caught
  a duplicate `opes:` key in this pass (D275).

## Appendix: backup/restore rehearsal and tenant offboarding export (D353-D354)

Complements section 3.

A local, synthetic, checked backup/restore drill is in `scripts/backup-restore-rehearsal.sh` (Docker only, never cloud). It applies the
15 Flyway locations as the owner, seeds two synthetic tenants through the runtime role, dumps roles + database, restores into a second
container and checks row counts, RLS flags, the runtime role, tenant isolation and Flyway history. See `docs/BACKUP_RESTORE_REHEARSAL.md`.
Tenant offboarding export: specification only, `docs/TENANT_OFFBOARDING_EXPORT.md` (D354).
