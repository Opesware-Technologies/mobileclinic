# Go-live runbook: empty environment to 4 clinics live (3-month trial)

Status: DRAFT written from the repository only. **Nothing here has been executed**: no terraform apply, no gcloud, no deployment, no database was touched. Every command is for the platform operator to run, after review, in the operator's own environment. Commands marked `[owner SQL]` are run by the migration/owner database role, never by the application role.

Read together with: `docs/LAUNCH_BLOCKERS.md` (what must be closed before real patient data goes in), `docs/CLINIC_ONBOARDING_CHECKLIST.md` (per-clinic tasks), `docs/HEALTHCHECK.md`, `docs/FRONTEND_SWITCH_PLAN.md`, `docs/SECURITY_REVIEW.md`.

## 0. How the platform is switched on (read first)
1. The shipped `application.yml` is a LEGACY/DEMO configuration: in-memory H2, `ddl-auto: update`, H2 console on, permit-all security. The production profile overlay is `config/application-prod.yml` (profile `prod`, copied into the image by the `Dockerfile`).
2. The React app keeps working on its offline/browser path for every module until that module's per-tenant flag `api.<module>` is ON for the tenant (flag absent = OFF; OFF = the controller answers 404 and the SPA uses `offlineDb`). So "go-live" for a clinic is: backend healthy, tenant and users provisioned, legacy browser data imported, then flags enabled one module at a time (section 7). A clinic can be partly live; every flag is individually reversible.
3. Flag-admin endpoint (D200-D204, migration V1072): a `platform_admin` can read, set and clear a tenant's `api.<module>` flag at `GET|PUT|DELETE /api/v1/platform/control-plane/tenants/{id}/api-flags[/{module}]` (fixed module list, `Idempotency-Key`, audited in the platform chain). `opes_app` still has SELECT only on `platform.tenant_feature_flags`; the write goes through SECURITY DEFINER functions. It is usable only once a token can carry `platform_admin` (identity issuance is still open, blocker I6); until then flags are written by the owner role with SQL (section 7). The caller's own flags are readable at `GET /api/v1/platform/api-flags`. See `docs/PLATFORM_FLAG_ADMIN.md`.
4. A tenant control plane exists since migration V1070 (checklist module 85: `/api/v1/platform/control-plane/**`, flag `api.platform_admin` on the OPERATOR's own tenant, placeholder role `platform_admin` plus MFA for impersonation), `platform_admin` is now in `KeycloakJwtConverter.KNOWN_ROLES` (D200: that role only, no MFA flag), but it is not in the realm export and its issuance is an owner/security decision, so no real token carries it yet (blocker I6). For the 4-clinic trial the supported path is therefore owner-role SQL (section 6); the control plane is the follow-up once I6 is decided. It never switches module flags on: provisioned tenants start with every flag OFF.

## 1. Environments
| Environment | Purpose | Data | Notes |
|---|---|---|---|
| local | developer laptop | synthetic only | `docker-compose.local.yml`; permit-all legacy mode, demo environment |
| staging | rehearsal of this whole runbook | synthetic only (demo Flyway location allowed) | same topology as production, `opes.security.environment=staging`; practise every step, including rollback, here first |
| production | the 4 clinics | real | profile `prod`, Keycloak mode, no demo location, no sandbox seeding |

Infrastructure files exist under `infra/terraform` (WRITE-ONLY, never applied or validated; `terraform validate/plan` still to be run by the owner; region and project id have no defaults; Cloud SQL private connectivity is left to the owner, see BLOCKERS item 4). The Keycloak realm comes from `config/keycloak/opes-realm-export.json`. Network egress restriction for webhooks (W7) is an infra task.

## 2. Build and image
1. CI gate on the release commit: `mvn -B -U -Dmaven.artifact.threads=1 verify`, `npx tsc --noEmit`, `npx vitest run`.
2. Image: `docker build -t <registry>/opes-api:<git-sha> .` (multi-stage, Java 21, non-root uid 10001, no secrets, profile `prod` default). The existing `jib` plugin is an alternative; pick one pipeline. **The Dockerfile was written without a Docker daemon in the authoring environment and has NOT been built**: build it once in CI and fix anything the first build shows before relying on it.
3. Run `scripts/preflight-check.sh --env-file <the env file for this environment>` (read-only). It must print `0 FAIL`. Treat every WARN as a conscious decision.
4. Rollback: do not deploy; nothing to undo.

## 3. PostgreSQL and Flyway
### 3.1 Database and roles (platform DBA, once per environment)
| Role | Kind | Purpose |
|---|---|---|
| migration/owner role (name chosen by the operator) | LOGIN, owns the database and schemas | runs Flyway; creates schemas, tables, policies, the roles below. Not used by the app at runtime |
| `opes_app` | NOLOGIN, NOSUPERUSER, NOCREATEDB, NOCREATEROLE, **NOBYPASSRLS** (created by migration V1000 if absent) | group role holding every table GRANT; RLS applies to it |
| runtime login role (name chosen, e.g. `opes_app_login`) | LOGIN, NOBYPASSRLS, **member of `opes_app`** | what `OPES_DB_USER` connects as. It must be a NON-owner so tenant isolation (RLS) is enforced on it |
| `opes_tenant_lister` | NOLOGIN, NOBYPASSRLS (created by migration V1004) | owns the SECURITY DEFINER function `platform.list_tenant_ids()` that lets background jobs enumerate tenants without any RLS bypass (D65). Can read ONE column of ONE table |
| `opes_platform_admin` | NOLOGIN, NOSUPERUSER, NOBYPASSRLS (created by migration V1070) | owns the SECURITY DEFINER `platform.cp_*` functions of the control plane (cross-tenant registry, subscriptions, impersonation sessions). The `cp_*` tables are not granted to `opes_app`; the role may SELECT/INSERT `platform.tenants` and `platform.facilities` through its own policies only. Same membership rule as 3.3 |

### 3.2 Flyway: locations and order
- Flyway orders by version across locations. Each module owns a version block: platform V1000-V1999, patient_access V2000-, outpatient_clinical V3000-, orders_medication V4000-, diagnostics V5000-, inpatient_acute V6000-, specialties V7000-, public_health V8000-, patient_engagement V9000-, revenue_cycle V10000-, hospital_operations V11000-, workforce V12000-, research_ctms V13000-, analytics_ai V14000-, governance V15000-.
- **Locations = the 15 per-module folders under `src/main/resources/db/migration/`, exactly as `RlsCoverageTest` loads them. Do NOT use the folder root**: `V1__init_15_domains_schema.sql` there is the legacy H2-era baseline (an `opes_transactional_outbox` table for the legacy JPA kernel) and is not part of the per-module PostgreSQL set. **Never include `db/demo/*`** (synthetic tenant `ten_opes_demo_sandbox`; refused in production by design, D6).
- Run as a separate step with the owner role, not at application start (`spring.flyway.enabled=false` in the prod profile; the runtime role has no DDL rights). Example (Flyway CLI; `docker-compose.local.yml` shows the full location list):
  `flyway -url=jdbc:postgresql://<host>:5432/<db> -user=<owner> -password=<from secret> -locations=filesystem:db/migration/platform,filesystem:db/migration/patient_access,...,filesystem:db/migration/governance migrate`
- Run `flyway validate` and `flyway info` first on staging; keep the `flyway info` output with the release record.
- Rollback: Flyway community has no automatic undo and none of these migrations has an undo script. Rollback = restore from backup/point-in-time recovery taken immediately before the migration (take and verify it first; the terraform file enables PITR and REGIONAL availability). Migrations are forward-only in production; fix forward with a new version.

### 3.3 Why the migration role needs role membership (and what to grant)
- `V1004` does `GRANT opes_tenant_lister TO CURRENT_USER` and then `ALTER FUNCTION platform.list_tenant_ids() OWNER TO opes_tenant_lister`. PostgreSQL requires the executing role to be a member of the new owner role, and the schema CREATE privilege that the migration grants and revokes for that one statement. `V1070` repeats the pattern for `opes_platform_admin` (`GRANT opes_platform_admin TO CURRENT_USER`, temporary `GRANT CREATE ON SCHEMA platform`, `ALTER FUNCTION ... OWNER TO opes_platform_admin`), so the migration role needs the same membership/ADMIN rights for all three roles.
- If the migration role itself CREATEs the roles (V1000/V1004 do, with `IF NOT EXISTS`), it needs `CREATEROLE` and, on PostgreSQL 16+, receives ADMIN on roles it creates. If a DBA pre-creates the roles instead, the DBA must run, before Flyway: `GRANT opes_app TO <migration_role> WITH ADMIN OPTION; GRANT opes_tenant_lister TO <migration_role> WITH ADMIN OPTION;` `GRANT opes_platform_admin TO <migration_role> WITH ADMIN OPTION;`. Managed Postgres services that withhold SUPERUSER (for example Cloud SQL) must be checked on staging: this is the most likely first-run failure.
- After migrating: `[owner SQL] GRANT opes_app TO <runtime login role>;`
- Note: `platform.enable_tenant_rls` applies FORCE ROW LEVEL SECURITY to PUBLIC, so the owner role is also bound by RLS unless it is a superuser or has BYPASSRLS. Provisioning statements therefore first run `select set_config('app.tenant_id', '<tenant>', true)` inside the same transaction (section 6).

### 3.4 Verify the database (read-only, as the owner role)
```
select version, description, success from flyway_schema_history order by installed_rank desc limit 5;
select rolname, rolsuper, rolbypassrls, rolcanlogin from pg_roles where rolname in ('opes_app','opes_tenant_lister','<runtime login role>');
   -- opes_app and opes_tenant_lister: NOT super, NOT bypassrls; the runtime login role: NOT super, NOT bypassrls, can login
select pg_has_role('<runtime login role>', 'opes_app', 'member');                       -- true
select n.nspname, c.relname from pg_class c join pg_namespace n on n.oid=c.relnamespace
 where n.nspname in ('platform','patient_access','outpatient_clinical','orders_medication','diagnostics','inpatient_acute','specialties','public_health','patient_engagement','revenue_cycle','hospital_operations','workforce','governance','research_ctms','analytics_ai')
   and c.relkind in ('r','p') and not (c.relrowsecurity and c.relforcerowsecurity);      -- expect zero rows (RlsCoverageTest asserts this in CI)
```

## 4. Secrets inventory (NAMES only; values live in the secret manager, never in git, images or tickets)
| Secret / variable | Used by | Required | Notes |
|---|---|---|---|
| `OPES_DB_PASSWORD` | `spring.datasource.password` | yes | runtime login role password (terraform name `db-app-password`) |
| migration role password | Flyway step | yes (ops only) | not given to the app |
| `OPES_SECURITY_STEP_UP_SECRET` | `opes.security.step-up-secret`, step-up MFA | yes | terraform name `step-up-secret` |
| `EXPORT_HMAC_MASTER_SECRET` | `opes.platform.hmac-master-secret` | yes | the shipped fallback literal must never run; preflight rejects it. **Not in the terraform secret list: add it** |
| `OPES_WEBHOOKS_SECRET_KEY` | `opes.webhooks.secret-key` (AES-256-GCM key, base64, 32 bytes) | only when `api.webhooks` is used | without it webhook creation answers 503. Not in the terraform list |
| Keycloak DB password, admin password | Keycloak | yes | terraform names `db-keycloak-password`, `keycloak-admin-password` |
| `OPES_AI_MODEL` | analytics_ai | no (stays blank: fail closed) | name only, owner decision, BLOCKERS item 9 |
| partner/API-key related | `opes.api-keys.*` | no | OFF at launch |

Non-secret required variables: `OPES_DB_URL` (jdbc:postgresql://...), `OPES_DB_USER`, `OPES_JWT_ISSUER_URI` (https Keycloak realm issuer; without it the resource server cannot validate tokens), `JAVA_PORT` (default 8080).

## 5. Required properties (grepped from `application.yml`, `config/application-prod.yml`, `@ConfigurationProperties`, `@ConditionalOnProperty`, `@Value`)
| Property | Prod value | Source / effect |
|---|---|---|
| `opes.security.mode` | `keycloak` | `SecurityProperties`; default `disabled` = `anyRequest().permitAll()` (SECURITY_REVIEW 1). In keycloak mode only `/actuator/health/**` is open |
| `opes.security.environment` | `production` (or `staging`) | `ProductionSecurityGuard`: header auth refused outside demo/test/local |
| `opes.security.header-auth-enabled` | `false` | demo only |
| `opes.security.step-up-secret` | secret | creates `StepUpMfaService` (`@ConditionalOnProperty`) |
| `spring.security.oauth2.resourceserver.jwt.issuer-uri` | https issuer | token validation (NOT in the shipped yml: only the prod overlay carries it) |
| `opes.api.v1.enabled` | `true` | **76 module controllers/beans** are `@ConditionalOnProperty` on it; without it no API exists |
| `opes.legacy.enabled` | `false` | disables the legacy H2-era `/api/v1/domain-*` controllers (D233); set in `config/application-prod.yml`, enforced by `scripts/preflight-check.sh` |
| `spring.datasource.*` | PostgreSQL | shipped default is in-memory H2 |
| `spring.jpa.hibernate.ddl-auto` | `none` | shipped `update` must never touch the Flyway schema (SECURITY_REVIEW 11) |
| `spring.h2.console.enabled` | `false` | shipped `true` (SECURITY_REVIEW 3) |
| `spring.flyway.enabled` | `false` | migrations run as a separate owner step |
| `management.endpoint.health.show-details` | `never` | shipped `always` (SECURITY_REVIEW 2); `management.endpoints.web.exposure.include` = `health,info` |
| `server.error.include-message` / `include-binding-errors` | `never` | SECURITY_REVIEW 4. Frontend dependency on error text to be confirmed (blocker S4) |
| `springdoc.swagger-ui.enabled`, `springdoc.api-docs.enabled` | `false` | hardening choice in the prod overlay (D172) |
| `opes.platform.hmac-master-secret` | secret | export HMAC; legacy research controller |
| `opes.platform.strict-firebase-auth` | `true` | legacy research endpoints |
| `opes.jobs.enabled` | `false` at launch | outbox relay + pharmacy stock consumer (`DispenseJob`); see section 8 |
| `opes.jobs.batch-size`, `interval-ms`, `initial-delay-ms` | defaults 100 / 5000 | tuning only |
| `opes.jobs.webhooks.enabled`, `opes.webhooks.worker.tenant-ids`, `opes.webhooks.*` | `false` / empty | webhook worker; OFF at launch |
| `opes.sync.enabled` | `false` until the sync protocol is approved | `docs/SYNC_PROTOCOL.md` says AWAITING APPROVAL; see blocker O5 |
| `opes.api-keys.enabled` | `false` | partner keys; OFF at launch |
| `opes.sandbox.seed.enabled` | `false` | demo/test/local only |
| `opes.revenue.invoice-start` / `payment-start`, `opes.diagnostics.accession-start` / `study-start` | defaults 81 / 101 / 81 / 81 | numbering start values are PLACEHOLDERS the owner must confirm per clinic (onboarding checklist) |

`scripts/preflight-check.sh` automates the security-relevant subset of this table (and fails on the shipped insecure defaults).

## 6. Tenant, facilities, identity (per clinic: see the onboarding checklist)
Two ways to create a tenant: (i) trial default, owner-role SQL below; (ii) the control plane `POST /api/v1/platform/control-plane/tenants` (provisions tenant, first facility, profile and subscription in one transaction with the platform audit chain, flags OFF, AI off, no plan price shipped: the fee is explicit or set by `PUT /plans/{id}/price`). (ii) needs the operator tenant's flag `api.platform_admin`, the `platform_admin` role in the token and MFA, which no Keycloak token can carry until blocker I6 is closed; platform administrators are not a clinic tenant's staff.

Order inside one environment: (a) Keycloak realm imported and issuer URL known; (b) database migrated and verified; (c) tenant + facilities rows; (d) Keycloak users; (e) application started.

`[owner SQL]` tenant and facilities (identifiers are the operator's choice; the JWT `tenant_id` claim must equal `tenant_id` exactly, `allowed_facility_ids` must contain `facility_id` values):
```
begin;
select set_config('app.tenant_id', '<tenant_id>', true);
insert into platform.tenants (tenant_id, display_name, is_demo, ai_enabled) values ('<tenant_id>', '<display name>', false, false);
insert into platform.facilities (tenant_id, facility_id, display_name, facility_level) values ('<tenant_id>', '<facility_id>', '<display name>', '<level>');
commit;
```
`is_demo=false`, `ai_enabled=false` (AI stays off). Rollback: `delete` the same rows in the same way (only possible while no business data references them; after that use a corrective record, never a cascade).

Keycloak (realm `opes`, clients `opes-web` public, `opes-api` bearer-only, `opes-fhir-partner`): per user set attributes `tenant_id` and `allowed_facility_ids` (the realm mappers emit them as claims), assign one of the realm roles `admin`, `clinician` (the only two staff roles server modules accept today besides `saas_admin`/`research_officer`), require TOTP (`CONFIGURE_TOTP`): staff without an `amr` of `otp` or `mfa` get `mfaVerified=false`. Platform catalogue roles (`triage_nurse`, `pharmacist`, `cashier`, ...) are assigned in the database through `POST /api/v1/platform/roles/assignments/grant`, not in Keycloak (ROLE_MIGRATION_PLAN). A user with no `tenant_id` claim is refused (fail closed).

### 6b. Identity bridge with Firebase sign-in (D230-D249): only when the owner has chosen option A or B (`docs/IDENTITY_BRIDGE_DECISION.md`)
Keycloak mode needs nothing from this section. `OPES_SECURITY_MODE` is `keycloak` (default) or `firebase`; anything else is permit-all and refuses to start under the `prod` profile.

| Variable | A custom claims (D230-D232) | A membership-enforced (D237) | B exchange (D243) | Secret |
|---|---|---|---|---|
| `OPES_SECURITY_MODE` | `firebase` | `firebase` | `firebase` | no |
| `OPES_FIREBASE_PROJECT_ID` | required | required | required | no |
| `OPES_IDENTITY_CLAIM_SOURCE` | `token` (default) | `membership` | (ignored) | no |
| `OPES_IDENTITY_EXCHANGE_ENABLED` | - | - | `true` | no |
| `OPES_IDENTITY_EXCHANGE_SECRET` | - | - | required, at least 32 bytes | YES (secret manager) |
| `OPES_SECURITY_IDENTITY_PLATFORM_ADMIN_TENANT_ID` | - | needed for `platform_admin` to work (D245) | same | no |
| `OPES_SECURITY_IDENTITY_BLOCKED_TENANT_STATUSES` | - | optional, must contain `deprovisioned` | same | no |
| Custom claims published by an Admin SDK adapter | REQUIRED (does not exist yet, D232) | not needed | not needed | - |

`OPES_JWT_ISSUER_URI` stays required by the overlay (any https value; it is not used in firebase mode). `OPES_SECURITY_IDENTITY_PLATFORM_ADMIN_TENANT_ID` is also recommended in keycloak mode. SPA build: `VITE_OPES_API_BASE_URL` plus `VITE_OPES_API_AUTH_MODE=firebase` (D264; both A variants and B), and for B additionally `VITE_OPES_IDENTITY_BRIDGE=exchange`; unset = OFF, the SPA behaves as before.

Order for the membership-enforced variants: (a) migrate (V1088, V1230); (b) tenant + facility rows (above); (c) FIRST ADMIN of each tenant: with a `platform_admin` token use `POST /api/v1/platform/control-plane/tenants/{id}/first-admin` (D330, migration V1231, audited, refused when the tenant already has an active admin; see docs/CLINIC_PROVISIONING.md and `scripts/provision-clinic.sh`). The `[owner SQL]` below remains the fallback when no `platform_admin` token exists yet, two-person review (the subject is the user's id in the identity provider, e.g. the Firebase uid; no e-mail is stored):
```
begin;
select set_config('app.tenant_id', '<tenant_id>', true);
insert into platform.user_memberships (tenant_id, subject_id, display_name, status, facility_ids, login_roles, created_at, created_by, updated_at, updated_by)
values ('<tenant_id>', '<subject>', '<label>', 'active', '{*}', '{admin}', now(), '<operator>', now(), '<operator>');
insert into platform.user_membership_events (event_id, tenant_id, subject_id, action, detail, actor_id, reason, occurred_at)
values (gen_random_uuid(), '<tenant_id>', '<subject>', 'create', 'first admin: login_roles admin, facilities *', '<operator>', '<ticket>', now());
commit;
```
(d) that admin creates the other memberships with `POST /api/v1/platform/user-memberships`, gives them login roles with `PUT /api/v1/platform/user-memberships/{subjectId}/login-roles` and catalogue roles with `POST /api/v1/platform/roles/assignments/grant` (same subject). Rollback of a membership: `POST .../suspension` (rows are never deleted). Rollback of the option: set `OPES_IDENTITY_CLAIM_SOURCE=token` (or `OPES_SECURITY_MODE=keycloak`) and redeploy; V1230 can stay.

Revoking a person: suspend the membership (effective on the next request in the membership-enforced variants; at token expiry in claim mode) AND revoke the user's sessions in the identity provider console. A lost device: the same two steps (`docs/OFFLINE_AUTH_PROTOCOL.md`).

Before every deploy: `scripts/preflight-check.sh --env-file <file>` (fails on permit-all and on a half-configured bridge); `scripts/preflight-selftest.sh` proves the script itself.

## 7. Per-tenant flag enable ORDER
How to flip (`[owner SQL]`, one tenant at a time; the transaction-local setting is required because the table is FORCE-RLS):
```
begin;
select set_config('app.tenant_id', '<tenant_id>', true);
insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('<tenant_id>', 'api.patient_access', true)
  on conflict (tenant_id, flag) do update set enabled = excluded.enabled, updated_at = now();
commit;
-- rollback of a step: the same statement with false
```
Once a `platform_admin` token exists, the same step is `PUT /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` with `{"enabled": true}` and an `Idempotency-Key` (audited; `DELETE` clears it back to OFF); the owner-SQL path stays valid and is not audited.
Verify as the tenant's user: `GET /api/v1/platform/api-flags` lists the 92 module flags of `ApiModules.ALL` (including `platform_admin`).

Gate for EVERY step: the clinic's legacy browser export for that module has been imported and reconciled (section 7.2) BEFORE the flag is switched, per `docs/FRONTEND_SWITCH_PLAN.md` ("enable a flag only after the browser export was imported"). Smoke-test with one user, then the rest of the clinic.

| # | Flag | Needs first | Notes / what stays refused in API mode | Launch posture |
|---|---|---|---|---|
| 1 | `api.patient_access` | tenant, facilities, users, numbering confirmed | every later module resolves patients here (inpatient/revenue/outpatient flows send server patient ids; D62). Clinic-number prefix `MC` is owner-confirmed, first value is a default to confirm | **first, ON** |
| 2 | `api.orders_medication` | stock lots imported or received; physical count done (D57); `api.outpatient_clinical` decision | server deducts stock from the encounter dispensing event; the Dispense button is refused in the SPA; shortfalls need a pharmacist reviewer. `opes.jobs.enabled` is needed for the deduction job (section 8). Enable together with, or just before, step 3 | ON only after the stock and job conditions |
| 3 | `api.outpatient_clinical` | `api.patient_access`; clinical sign-off of triage/CDS rules (blocker C1) ; encounters must reach pharmacy (`orders_medication` consuming `encounter.recorded`) | server owns the triage score; auto-invoice and LIS dispatch from the consult screen are refused | ON after clinical sign-off |
| 4 | `api.diagnostics` | `api.patient_access`; lab lead review of import rejections (D70) | critical-result notification is an event only (blocker C5) | ON after sign-off |
| 5 | `api.inpatient_acute` | `api.patient_access`; ward-by-ward census reconciliation (D73) | discharge auto-billing refused (D96) | ON after census |
| 6 | `api.revenue_cycle` | `api.patient_access`; tariffs loaded; finance sign-off (blocker F1-F4); client co-pay calculation moved or confirmed (D97) | payment gateways, subscriptions stay offline | ON only after finance sign-off |
| 7 | `api.hospital_operations` | none beyond tenant | shifts stay offline (refused in API mode) | optional ON |
| 8 | `api.governance` | clinical forms approved | change requests arrive as pending; audit trail | ON after form approval |
| 9 | `api.workforce` | payroll validation (blocker F5) | the flag covers payslips AND the staff directory; payroll figures are NOT validated statute | **keep OFF until payroll is signed off**, or accept the staff directory only by owner decision |
| 10 | `api.patient_engagement` | message wording verification, consent/opt-out (blocker P2) | no delivery provider exists; dispatch only queues | **OFF** (staff chat only by owner decision) |
| 11 | `api.specialties` | HIV confidentiality decision (blocker P3) | HIV enrolments readable by synced devices (D77) | **OFF** until decided |
| 12 | `api.public_health` | publish-role decision | `Protocol acknowledgement` refused in API mode | optional |
| 13 | `api.research_ctms`, `api.analytics_ai`, `api.keys`, `api.webhooks` | see section 10 | | **OFF** |
| 14 | `api.platform_admin` | blocker I6 | control plane; read on the OPERATOR's own tenant only, never on a clinic tenant (it is one of the 92 flags returned by `GET /api/v1/platform/api-flags` and stays OFF there) | **OFF** on all four clinic tenants |

The table orders the original 14 rows only. The remaining flags of `ApiModules.ALL` (specialty, standards, operations and governance packs and later typed modules) have no enable order yet: keep them OFF until the owner adds them here.

### 7.1 Data import order (per clinic, per facility; admin token; every call has `dryRun`)
Endpoints are `POST /api/v1/<module>/migrations` (revenue cycle also `/migrations/cash`). Body: `{ "facilityId": "...", "dryRun": true|false, "data": <the legacy export JSON> }`. The export is the legacy `exportJson` browser state, produced on the clinic's existing device. Max 10,000 records per entity per call; rejections list capped at 200.
Order (later importers reject records whose patient or parent is unknown):
1. patient-access (patients, insurance policies, appointments as supported)
2. outpatient-clinical (visits, encounters, follow-ups; acuity stays as stored, not re-scored: D56)
3. orders-medication (pharmacy stock opening balances: confirm by physical count first, D57)
4. diagnostics (lab and radiology; D70, D71)
5. inpatient-acute (wards, beds, admissions, nursing notes; D73)
6. revenue-cycle (invoices and payments), then revenue-cycle `/migrations/cash` (payer conventions, letters of guarantee, CLOSED cashier shifts only; open shifts must be closed in the legacy app first, D75)
7. hospital-operations, workforce (draft payslips only that match the ported recomputation, D76), patient-engagement (SMS log rows are imported as `queued` with creator `legacy-import`: exclude them from any future gateway), governance (legacy `approved_deployed` change requests arrive as draft)
Specialties, public health, research and analytics have no importer: they start empty.

### 7.2 Dry run and reconciliation procedure
1. Take a database backup/PITR marker. Confirm the flag for the module is OFF or the clinic has stopped entering data (freeze the legacy device; record the freeze time).
2. Call the module endpoint with `dryRun=true`. Nothing is written. Read the `Report`: per entity `source`, `imported`, `skippedExisting`, `rejected`, `rejections[]`, `sourceChecksum`, `targetChecksum`, `checksumMatch`, plus `warnings` and overall `reconciled`. Invariant: `source = imported + skippedExisting + rejected`.
3. Triage every rejection and warning with the module's owner (clinical lead, lab lead, nursing lead, finance owner: see `CLINICAL_REVIEW_TODO.md` Pass 4C/5B/5C entries). Rejections are never silently repaired; decide fix-in-source, accept-and-record, or manual entry.
4. Re-run with `dryRun=false` only when the dry run is accepted in writing. Imports are idempotent: a repeat skips existing records (`skippedExisting`), so an interrupted run can be repeated.
5. Re-run once more (`dryRun=false`): expect `imported = 0`, `skippedExisting = source - rejected`, `reconciled = true`, and matching checksums. File the JSON report with the clinic's go-live record (it contains patient-linked identifiers: store it as restricted).
6. Spot-check 10 records per entity by hand against the legacy screens (names, balances, stock quantities, bed occupancy).
7. Rollback: an import cannot be "unrun" by the application (append-only history on purpose). Rollback = restore from the pre-import backup/PITR marker if the clinic has produced no new server-side data since, else corrective records by authorised users. Keep the flag OFF until the reconciliation is accepted, so the clinic keeps working on the legacy path meanwhile.

## 8. Background jobs
`opes.jobs.enabled=false` at launch. Before enabling: (a) outbox relay runs only when a `MessagePublisherPort` bean exists; none is wired by default (Pub/Sub adapter wiring and its emulator tests are open, BLOCKERS item 3), so the relay stays idle; (b) `DispenseJob` runs per tenant only when the tenant flag `api.orders_medication` is ON and stock lots are loaded, otherwise shortfall rows accumulate; (c) the tenant lister (V1004) must be verified. Decision to enable is blocker O3.

## 9. Smoke checks (after every deployment and after each flag step)
1. `GET /actuator/health/readiness` returns UP (docs/HEALTHCHECK.md).
2. `GET /api/v1/platform/api-flags` without a token returns 401; with a clinic admin token returns the 92 flags of `ApiModules.ALL`, all `false` before section 7.
3. `GET /h2-console` and `/swagger-ui.html` return 404/401 (not a page).
4. A token for tenant A cannot read tenant B data (use two staging tenants; RLS read and write isolation is asserted by the test suite, this is the end-to-end confirmation).
5. After flag 1: register one SYNTHETIC test patient via the SPA in staging (never in production), confirm the clinic number follows the configured prefix, then confirm a retry with the same Idempotency-Key does not duplicate.
6. After flags 2-6: one encounter with a prescription deducts stock (or creates a visible shortfall), one invoice and one payment follow the finance-approved rules.
7. Logs show tenant id, job name and counts but no patient data.
8. Roll back test: switch the flag OFF and confirm the SPA returns to the offline path and the endpoint answers 404.

## 10. What stays OFF at launch
`opes.jobs.enabled`, `opes.jobs.webhooks.enabled`, `opes.api-keys.enabled`, `opes.sandbox.seed.enabled`, `opes.sync.enabled` (until approved), springdoc UI/docs, metrics/prometheus exposure; flags `api.keys`, `api.webhooks`, `api.research_ctms`, `api.analytics_ai`, `api.patient_engagement`, `api.specialties` (HIV), `api.workforce` (payroll) until their blockers close; partner access of any kind; header authentication; the demo Flyway location; AI model calls (`OPES_AI_MODEL` blank, `ai_enabled=false`); the prescribing guard (placeholder, not wired); legacy Express-era `/mobileclinic` controllers must be reviewed (see blocker S6).

## 11. Operations during the trial
- Daily: readiness probe, 5xx rate, database backups verified, `flyway_schema_history` unchanged without a ticket.
- Weekly: review the sync review queue (`platform.sync_review_queue`) if sync is enabled; review `legacy-import` provenance rows; export the audit hash-chain head off-database if the owner decided so (blocker S7).
- Incident: use the placeholders in the onboarding checklist; first action is always "switch the module flag OFF for the tenant" (clinic continues on the legacy path), then investigate. Do not delete data to recover.
- End of trial: documented exit criteria in `docs/CLINIC_ONBOARDING_CHECKLIST.md` section 11.

## 12. Rollback summary
| Step | Rollback |
|---|---|
| Image/deploy | redeploy the previous image tag; flags can stay as they are only if the schema is unchanged |
| Migration | restore backup/PITR taken before the run; forward fix for anything after clinics have written data |
| Tenant/facility rows | delete only if no business data exists |
| Keycloak users | disable (never delete) users |
| Flag | set `enabled=false` for the tenant: instant, per module, per clinic; data stays in PostgreSQL |
| Import | see 7.2 step 7 |
| Jobs | set `opes.jobs.enabled=false` and redeploy |
