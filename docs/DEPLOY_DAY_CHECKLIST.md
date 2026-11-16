# Deploy day checklist and readiness review

Read-only review of origin/main at `6bb11d3` (2026-11-16). Nothing was deployed, applied or contacted: no terraform, no gcloud/firebase, no real data, no secrets. Only local builds were run. Status values: PASS (verified here), FAIL (defect found), NEEDS-OWNER (a decision or an action only the owner can take), NOT-RUN (not executed here, command given).

Caveat: the builds ran in a working tree that also held uncommitted files from other sessions (`src/api/*`, `src/components/BillingAdminPanel.tsx`, and similar). Re-run section 8 on a clean checkout of main HEAD before deploying.

Related: [GO_LIVE_RUNBOOK](GO_LIVE_RUNBOOK.md) | [CLINIC_ONBOARDING_CHECKLIST](CLINIC_ONBOARDING_CHECKLIST.md) | [LAUNCH_BLOCKERS](LAUNCH_BLOCKERS.md) | [RELEASE_AND_ROLLBACK](RELEASE_AND_ROLLBACK.md) | [INFRA_REVIEW](INFRA_REVIEW.md) | [CERTIFICATION_REGISTER](CERTIFICATION_REGISTER.md) | [PLATFORM_FLAG_ADMIN](PLATFORM_FLAG_ADMIN.md)

## Summary

| # | Item | Status |
|---|---|---|
| 1 | Frontend production build, demo seed off | PASS (build). Note: demo data literals are still inside the bundle, gated off at run time |
| 2 | Backend jar builds | PASS |
| 3 | Flyway: no duplicate versions | PASS (205 migrations, 0 duplicates). First deploy needs an EMPTY database |
| 4 | `api.<module>` flags default OFF | PASS by code. Docs say 14 or 17 modules; code has 92 |
| 5 | Keycloak and secrets | NEEDS-OWNER (realm has no `amr` mapper; `platform_admin` not in realm; two secrets missing from terraform per runbook) |
| 6 | RLS and role split | PASS by migration text; runtime check on staging is NEEDS-OWNER |
| 7 | Certification register | NEEDS-OWNER (all rows `pending`) |
| 8 | CI | FAIL as evidence: Actions blocked by billing, so nothing has verified main. Run the local list below |

## 1. Frontend production build
- `npm run build:prod` (`VITE_DEMO_SEED=false vite build`): exit 0, `dist/` produced. PASS.
- `src/db/demoMode.ts`: demo mode is ON only when `VITE_DEMO_SEED=true`, or when it is unset and no API runtime is configured. With `"false"` it is off for all callers (`demoOnly()` returns `[]`; `offlineSqlEngine` returns `[]`). The built bundle contains the literal `VITE_DEMO_SEED:`false`` in its env object, so the gate is baked closed.
- Finding: the sample rows (for example "Maria Elena Santos", "Salle d'Operation A") are NOT tree-shaken. They are present in the JS bundle and only returned when the gate is open. "Cannot ship in the prod bundle" is therefore true for behaviour, not for bytes. If the owner wants the bytes gone, that needs a code change (dynamic import of the demo data); not done here.
- Build with the flag set explicitly everywhere: `deploy/compose/Dockerfile.web` defaults it to false; `.env.example` sets false. NEEDS-OWNER: whichever host serves the SPA (Firebase Hosting or other) must build with `VITE_DEMO_SEED=false`, `VITE_OPES_API_BASE_URL`, `VITE_OPES_API_AUTH_MODE`.

## 2. Backend jar
`flock /tmp/mvn-agents.lock mvn -o -q -DskipTests package` exit 0, `target/mobileclinic-platform-2.5.0-SNAPSHOT.jar` produced. PASS. Tests were not run here (see section 8). The Dockerfile uses the same package step and has never been built in a Docker daemon (runbook 2.2): NOT-RUN.

## 3. Flyway
Folders under `src/main/resources/db/migration/` (205 versioned files): platform (71, V1000 to V60010), patient_access (12), outpatient_clinical (10), orders_medication (12), diagnostics (7), inpatient_acute (10), specialties (17), public_health (2), patient_engagement (7), revenue_cycle (15), hospital_operations (8), workforce (8), research_ctms (9), analytics_ai (3), governance (13). Separate, never for production: `db/demo/platform` (V1900, V1901).

Duplicate check (read-only, committed as `scripts/check-flyway-duplicates.sh`; groups by version over `db/migration/**`):
```
scripts/check-flyway-duplicates.sh origin/main     # reads git objects of that ref
scripts/check-flyway-duplicates.sh                 # working tree
```
Result on origin/main: `migrations: 205`, `no duplicate versions`. PASS. Re-run it after any merge before deploy.

Out-of-order: each module owns a version block, but modules were developed in parallel, so the apply order interleaves modules and later PRs added lower versions than already-used higher ones (platform reaches V60010 while other modules stop near V40000 to V53010). Flyway applies by version across all locations.
- Decision for the FIRST deployment: run against an EMPTY database, with Flyway defaults (`outOfOrder=false`, `validateOnMigrate=true`). On an empty database every file is applied in one sorted pass, so ordering history is irrelevant.
- Do not use `outOfOrder=true` for the first run; it is only a policy for a database that already holds a higher applied version. Using it later is an owner decision per release; the safe default is to keep it false and add new migrations above the current maximum.
- Use the 15 per-module locations, never the folder root (legacy `V1__` H2 baseline) and never `db/demo/*` (runbook 3.2).
- The migration role must be able to create/join the roles (runbook 3.3); on Cloud SQL this is the most likely first-run failure. Rehearse on staging: NEEDS-OWNER.
- Rollback is restore from backup/PITR; no undo scripts.

## 4. Feature flags
- Storage: `platform.tenant_feature_flags`, FORCE RLS. `JdbcTenantFeatureFlags.isEnabled` returns false when no row exists, so default is OFF (controller answers 404). No migration under `db/migration` inserts a flag row; the only seed is `db/demo/platform/V1901` (demo, excluded). PASS. Provisioning via the control plane also starts with all flags OFF.
- Doc drift: `ApiModules.ALL` now has 92 modules. The runbook text says "the 14 module flags" and PLATFORM_FLAG_ADMIN says 17. Do not rely on those counts; read the list from `GET /api/v1/platform/control-plane/tenants/{id}/api-flags`.
- How an admin turns one on:
  - API (needs a token with realm role `platform_admin`, and `api.platform_admin` ON for the operator tenant): `PUT /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` body `{"enabled": true}` with an `Idempotency-Key`; `GET` lists; `DELETE` clears to OFF. Audited. Blocker I6: no Keycloak token can carry `platform_admin` yet, so this path is unusable until the owner decides issuance.
  - Owner SQL (the supported trial path): in one transaction `select set_config('app.tenant_id','<tenant>',true);` then `insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('<tenant>','api.<module>',true) on conflict (tenant_id, flag) do update set enabled = excluded.enabled, updated_at = now();`. Not audited.
  - A clinic reads its own flags at `GET /api/v1/platform/api-flags`.
- Order and posture per module: GO_LIVE_RUNBOOK section 7 and 10. Everything except `api.patient_access` stays OFF at first deploy.

## 5. Auth, Keycloak, environment
Code facts:
- `opes.security.mode=keycloak` in prod; JWT validated against `OPES_JWT_ISSUER_URI`. Missing `tenant_id` claim is refused.
- MFA: `KeycloakJwtConverter.mfaVerified` is true only when the token claim `amr` contains `otp` or `mfa`, and only for staff roles. The realm export (`config/keycloak/opes-realm-export.json`) has the `tenant_id` and `allowed_facility_ids` attribute mappers and the required action `CONFIGURE_TOTP`, but NO explicit `amr` mapper. Whether Keycloak emits `amr` depends on the Keycloak version and flow configuration. NEEDS-OWNER: on staging, decode a real admin token after TOTP login and confirm `amr` contains `otp`; if not, add an `amr` mapper or an authentication-flow setting. Without it every MFA-gated step (step-up, advanced e-signature, and others) fails closed.
- Realm roles in the export: `saas_admin`, `research_officer`, `admin`, `clinician`, `patient`, `fhir_partner`. `KNOWN_ROLES` also accepts `platform_admin`, which is NOT in the export (decision I6). Other catalogue roles (triage_nurse, pharmacist, cashier, and so on) are assigned in the database, not in Keycloak.
- Clients: `opes-web` (public), `opes-api` (bearer-only), `opes-fhir-partner`. Per user attributes `tenant_id`, `allowed_facility_ids` must be set.
- Identity bridge (Firebase sign-in) is only for options A or B in IDENTITY_BRIDGE_DECISION; Keycloak mode needs none of it.

Environment variables and secrets (names only). Required by `config/application-prod.yml` with no default:
`OPES_DB_URL`, `OPES_DB_USER`, `OPES_DB_PASSWORD` (secret), `OPES_JWT_ISSUER_URI`, `OPES_SECURITY_STEP_UP_SECRET` (secret), `EXPORT_HMAC_MASTER_SECRET` (secret).
Optional with defaults in the overlay: `OPES_CORS_ALLOWED_ORIGINS`, `OPES_TRUSTED_PROXY_HOPS`, `OPES_FIREBASE_PROJECT_ID`, `OPES_IDENTITY_CLAIM_SOURCE`, `OPES_IDENTITY_EXCHANGE_ENABLED`, `OPES_IDENTITY_EXCHANGE_SECRET` (secret), `OPES_IDENTITY_SUSPENDED_OFFLINE_SYNC`, `JAVA_PORT`, `STRICT_FIREBASE_AUTH`.
Other names from the runbook: `OPES_SECURITY_MODE`, `OPES_SECURITY_ENVIRONMENT`, `OPES_WEBHOOKS_SECRET_KEY` (secret, only with `api.webhooks`), `OPES_AI_MODEL` (leave blank), `OPES_SECURITY_IDENTITY_PLATFORM_ADMIN_TENANT_ID`, `OPES_SECURITY_IDENTITY_BLOCKED_TENANT_STATUSES`. Properties `opes.api.v1.enabled=true` (without it no API exists), `opes.jobs.enabled=false`, `opes.sync.enabled=false`.
Terraform inputs (`infra/terraform/variables.tf`): `project_id`, `region` (no defaults), `environment`, `github_repository`, `api_image`, `keycloak_image`, `alert_email`, `db_tier` (has default). Terraform secret ids: `db-app-password`, `db-keycloak-password`, `step-up-secret`, `keycloak-admin-password`, `hmac-master-secret`, `webhooks-secret-key`, `identity-exchange-secret`, `db-migration-password`.
- Check: the runbook (written earlier) says `EXPORT_HMAC_MASTER_SECRET` is missing from terraform; main.tf now lists `hmac-master-secret`. Confirm in `terraform validate` that the Cloud Run env wires it to `EXPORT_HMAC_MASTER_SECRET`, not only creates the secret. NEEDS-OWNER (terraform was never validated or applied; INFRA_REVIEW defects D1 to D8 are listed in that doc).
- Frontend build-time: `VITE_DEMO_SEED`, `VITE_OPES_API_BASE_URL`, `VITE_OPES_API_AUTH_MODE`, and `VITE_OPES_IDENTITY_BRIDGE` only for option B.
- Run `scripts/preflight-check.sh --env-file <file>` (read-only); it must print `0 FAIL`.

## 6. Row-level security and roles
- `V1000`: `CREATE ROLE opes_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS` (comment: never owner, never superuser, never BYPASSRLS). `V1004` (`opes_tenant_lister`), `V1070` and `V1072`/`V1231` (`opes_platform_admin`) are all NOLOGIN, NOBYPASSRLS. PASS by text.
- Owner split: the migration/owner role (operator-named, LOGIN) owns schemas and runs Flyway; the runtime login role (`OPES_DB_USER`) must be a non-owner, NOBYPASSRLS member of `opes_app`. `docs/GO_LIVE_RUNBOOK.md` 3.1 and 3.3. FORCE RLS applies to the owner too unless it is superuser/BYPASSRLS.
- Tests that assert it: `RlsCoverageTest` (every table has RLS enabled and forced; app role is neither superuser nor BYPASSRLS), `LaunchSmokeTest`.
- NEEDS-OWNER on staging after migration, run the read-only verify queries in runbook 3.4 (role flags, `pg_has_role(<runtime role>,'opes_app','member')` true, zero tables without forced RLS). Managed Postgres may add BYPASSRLS to some admin roles; the runtime role must not have it.

## 7. Known open risks and what must stay OFF
- Register: `docs/CERTIFICATION_REGISTER.md` states "Rows marked `pending` were written from the author's recall of the standard, not from the published text." Every row (PAED-001 to 007, ONC-001 to 006) is `pending` with an empty verifier. None may be relied on clinically until a named verifier signs. The newer standards table (scores, medication safety, blood compatibility) is also all `pending`: "certification status stays `pending` until a named clinical lead signs".
- Modules a clinic must NOT enable until a clinician certifies them: `api.outpatient_clinical` clinical scores (GCS, qSOFA, CURB-65, SOFA, APACHE II, Cockcroft-Gault, CKD-EPI) and the `clinical_scores` gate; `api.orders_medication` medication safety engine and `medication_safety` gate (engine only, no pharmacology data ships, interactions and renal dosing unusable without a licensed dataset); `api.blood_bank` and the `blood_compatibility` gate; paediatrics growth z-scores and EPI schedule (module 24, under `api.inpatient_acute`); oncology staging, CTCAE, ICD-O (module 28, under `api.specialties`, which is also held back by the HIV decision P3). Also hold `api.emar` high-alert rules and time windows until the clinic sets and approves its own configuration.
- Other launch-posture items that stay OFF (runbook 10): jobs, sync, API keys, webhooks, research, analytics_ai, patient_engagement (P2), workforce (F5), springdoc, header auth, demo location. Open blockers are the rows of `docs/LAUNCH_BLOCKERS.md`.
- Known open items found in this review: the Dockerfile has never been built; terraform never validated; `platform_admin` issuance (I6) undecided so the control plane is unreachable; `opes_jobs`/Pub/Sub publisher not wired; flag count docs out of date (section 4); demo literals remain in the SPA bundle (section 1).
- Backup/restore: `scripts/backup-restore-rehearsal.sh` is LOCAL-ONLY (throw-away Docker containers, synthetic data, never against a real or cloud database). It was not run here (no Docker use, disk tight). NEEDS-OWNER: run it once on a machine with Docker and keep the output.

## 8. CI is not evidence: run locally on main HEAD
GitHub Actions are blocked by billing, so no CI has verified main. From a clean checkout of origin/main (needs Docker for Testcontainers; the Pub/Sub emulator step in `ci-verify.yml` is `docker run` based):
```
git fetch origin && git checkout --detach origin/main && git status --short   # must be empty
scripts/check-flyway-duplicates.sh
mvn -B -U -Dmaven.artifact.threads=1 clean verify
npm ci
npx tsc --noEmit
npx vitest run
npm run build:prod
scripts/preflight-selftest.sh
```
Any failure stops the deploy. `mvn verify` runs ArchUnit, Spring Modulith and the PostgreSQL integration tests (RLS, flag admin, launch smoke). Not run in this review: tests (disk, no Docker).

## 9. Deploy-day runbook (owner actions, in order)
1. Decide the open questions below and record them.
2. Run section 8 on a clean main HEAD; record results.
3. Create or choose the cloud project and region; run `terraform validate` then `plan` in a safe project and read the plan with INFRA_REVIEW; only then apply (owner action, not done here).
4. Create secrets out-of-band with the names in section 5; run `scripts/preflight-check.sh --env-file <file>` until `0 FAIL`.
5. Create an EMPTY database; create roles per runbook 3.1/3.3; take a backup marker; run Flyway as the owner role with the 15 module locations; run `flyway info` and keep it; `GRANT opes_app TO <runtime login role>`; run verify queries (3.4).
6. Import the Keycloak realm; confirm `amr` in a real TOTP token; set the issuer URL; create the first admin(s) with two-person review.
7. Deploy the API with `prod` profile, jobs OFF, all flags OFF. Smoke: readiness UP, `/api/v1/platform/api-flags` 401 without a token, swagger and h2-console absent, two-tenant isolation check.
8. Build and host the SPA with `VITE_DEMO_SEED=false`; confirm no sample patients appear for a new tenant.
9. Create tenant and facility rows (`is_demo=false`, `ai_enabled=false`); enable `api.patient_access` for ONE tenant after import and reconciliation; then follow runbook 7 order, one module and tenant at a time, only for modules whose blockers are closed and that are NOT in the section 7 hold list.
10. Start trial monitoring (readiness, 5xx, backup check). First incident action: switch the module flag OFF for the tenant.

Decisions needed from the owner (no values assumed here):
- What are the environment names (staging and production) and is there a separate staging project?
- Which Google Cloud project id(s) and which region? (terraform has no defaults; see also `scripts/measure-gcp-region-latency.sh`.)
- Which public domain(s) for the API, the SPA and Keycloak, and who manages DNS and certificates?
- Which `OPES_CORS_ALLOWED_ORIGINS` value?
- Which image path: `Dockerfile` (`opes-api`) or Jib? Which registry? (Terraform comment says Jib; the runbook builds the Dockerfile.)
- Where is the SPA hosted (Firebase Hosting or the compose web image)?
- Which identity option: Keycloak only, or the Firebase bridge A or B (IDENTITY_BRIDGE_DECISION)? How is `platform_admin` issued (I6), and does it need MFA?
- Is the TOTP/`amr` behaviour acceptable as configured, and who is the first admin per clinic?
- Which SMTP provider and which SMS provider? (No delivery provider exists; `api.patient_engagement` stays OFF until chosen and consent rules approved.)
- Who is the named clinical verifier for the CERTIFICATION_REGISTER rows, and which modules will the clinics use at launch?
- Which clinics (tenant ids, facility ids, display names, numbering start values, clinic-number prefix) go first, and is any legacy data to be imported?
- Who owns backup restore drills, on-call and incident contacts, and the alert e-mail for terraform?
- Is `outOfOrder` to stay false for future releases (recommended), and who approves the first Flyway run on staging?

## Appendix A. Earlier step table (kept unchanged from the previous version of this page)

Links: [GO_LIVE_RUNBOOK](GO_LIVE_RUNBOOK.md) | [CLINIC_ONBOARDING_CHECKLIST](CLINIC_ONBOARDING_CHECKLIST.md) | [LAUNCH_BLOCKERS](LAUNCH_BLOCKERS.md) | [RELEASE_AND_ROLLBACK](RELEASE_AND_ROLLBACK.md) | [INFRA_REVIEW](INFRA_REVIEW.md)

Blocker keys are the rows of LAUNCH_BLOCKERS. "Close before N" means the blocker is closed (or accepted in writing by the named role) before step N starts. Nothing here is decided by this page; every number and rule stays the owner's. Never put real patient or staff data into staging.

| # | Step | Owner / role | Close before this step | Reference |
|---|---|---|---|---|
| 1 | Choose project and region; review INFRA_REVIEW defects D1-D8; `terraform validate` and `plan` in a safe project; create secrets and set values out-of-band (names in INFRA_REVIEW section 3) | Platform owner | O1 | Runbook 1, 4 |
| 2 | CI green on the release commit (`ci-full.yml`); optional manual `build-image.yml` container smoke; one image path chosen | Engineering lead | O6, O7 | Runbook 2 |
| 3 | Preflight `scripts/preflight-check.sh --env-file <file>` shows `0 FAIL`; security defaults confirmed | Security lead | S1, S2, S3, S4, S5, S6 | Runbook 5 |
| 4 | Keycloak realm imported; issuer URL known; identity bridge option chosen and proven on staging | Platform owner + security lead | I1 (choice and staging proof) | Runbook 6, 6b |
| 5 | Backup marker, then Flyway as the OWNER role on staging, then production; runtime login role joined to `opes_app` | DBA | O2 | Runbook 3; Release step 1-2 |
| 6 | Deploy app with jobs OFF, all flags OFF | Engineering lead | steps 3, 5 done | Release step 3 |
| 7 | `scripts/staging-smoke.sh` all PASS; two-tenant isolation check | QA | - | Runbook 9; Release step 4 |
| 8 | Per clinic: tenant and facility rows, numbering, first admin (two-person review), staff accounts and roles | Platform owner + clinic lead | I2, I3, O8, O9, P1, P4, C7 | Onboarding 0-4 |
| 9 | Support and incident contacts filled in; offline devices and training scheduled | Operations lead + clinic lead | O4 (and O5 if offline devices) | Onboarding 8-10 |
| 10 | Legacy data import dry run, reconciliation accepted, then real import (M1, M3 only if those data are imported) | Clinical lead + clinic lead | M1/M3 if applicable | Runbook 7.1, 7.2 |
| 11 | Enable `api.patient_access` for ONE tenant; smoke; then the other three tenants one at a time | Platform owner | steps 7-10, I1, I2, I3 | Runbook 7 row 1 |
| 12 | Enable remaining flags in the documented order, only when their blockers are closed: orders_medication C2, C3, O3; outpatient_clinical C1; diagnostics C4, C5; inpatient_acute C6; revenue_cycle F1-F4, F6; governance C11 | Platform owner + module leads | the C/F blockers shown | Runbook 7 table |
| 13 | Enable jobs on ONE instance | Platform owner | O3 and step 12 row 2 done | Runbook 8; Release step 6 |
| 14 | Clinic cutover day and training | Clinic lead + support | steps 9-11 | Onboarding 10 |
| 15 | Trial monitoring started (daily readiness, 5xx, backup check) | Operations lead | step 14 | Runbook 11 |

Stays OFF at launch (Runbook 10): jobs until step 13, `api.workforce` (F5), `api.patient_engagement` (P2), `api.specialties` (P3), `api.keys`, `api.webhooks`, `api.research_ctms`, `api.analytics_ai`, `api.platform_admin` on clinic tenants, offline sync (M4, C8, O5).

Abort rule: any failed check stops the sequence. Roll back the latest step only, per RELEASE_AND_ROLLBACK, and record it. First incident action is always "switch the module flag OFF for the tenant".
