# Release and rollback sequence

Companion to `docs/GO_LIVE_RUNBOOK.md` (sections 3, 7, 8, 9, 12). Nothing here is run by an agent. Each step names its check and its rollback. Read-only verification: `scripts/staging-smoke.sh` (needs `OPES_BASE_URL` and `OPES_BEARER_TOKEN` in the environment; GET only; never prints the token).

## Principles
- Migrations are additive (expand/contract): a new version only adds tables/columns/functions. The previous image must keep working against the new schema, which is what makes an image rollback safe.
- There is no automatic undo for any migration (Flyway community, no undo scripts). The database rollback is a restore (point-in-time recovery or backup), and it discards everything written after the restore point.
- Business history is append-only on purpose (audit chain, ledger-style records, imports): it is corrected by new records, never deleted.
- The first rollback action for any clinical module problem is to switch that module flag OFF for the tenant; the clinic continues on the legacy path.

## Sequence
| # | Step | Who | Check before moving on | Rollback | Cannot be rolled back |
|---|---|---|---|---|---|
| 0 | Preflight: `scripts/preflight-check.sh --env-file <env file>` prints `0 FAIL`; the CI is green on the release commit; `terraform plan` reviewed (INFRA_REVIEW) | Engineering lead | `0 FAIL` | nothing changed yet | - |
| 1 | **Backup marker**: take an on-demand Cloud SQL backup and note the timestamp (PITR marker); verify it is listed | DBA / platform owner | backup visible, timestamp recorded in the release record | - | - |
| 2 | **Migrate with the OWNER role** (not the runtime role): `flyway validate`, `flyway info`, then `migrate` over the 15 per-module locations (runbook 3.2). Staging first, identical order | DBA | `flyway info` shows all applied, none failed; runbook 3.4 queries return zero rows for the RLS coverage check; `GRANT opes_app TO <runtime login role>` done | A failed migration: stop, do not edit applied files (checksums); fix forward with a new version. Schema problem with no clinic data yet: restore to the step 1 marker | Anything written by clinics after migration cannot survive a restore to the step 1 marker |
| 3 | **Deploy the app with jobs OFF**: `OPES_JOBS_ENABLED=false`, `opes.sync.enabled=false`, all tenant flags OFF, profile prod, secrets from the secret manager | Engineering lead | Cloud Run revision healthy; liveness and readiness UP | Route 100 percent of traffic back to the previous revision (Cloud Run) or redeploy the previous image tag. Safe because migrations are additive | - |
| 4 | **Smoke** `scripts/staging-smoke.sh` (readiness, 401 without token, authenticated `identity/me` and `api-flags`); `/h2-console` and `/swagger-ui.html` not a page; two-tenant isolation check (runbook 9.4) | QA / engineering lead | all PASS | as step 3 | - |
| 5 | **Enable flags per tenant in the documented order** (runbook section 7 table: 1 `api.patient_access`, then 2 `orders_medication` with 3 `outpatient_clinical`, 4 `diagnostics`, 5 `inpatient_acute`, 6 `revenue_cycle`, optional 7 `hospital_operations`, 8 `governance`; 9-14 stay OFF). One tenant, one flag at a time; legacy export imported and reconciled first (runbook 7.2); smoke with one user, then the clinic | Platform owner (owner SQL, two-person review) | smoke after each flag; `GET /api/v1/platform/api-flags` shows the expected flags | Set `enabled=false` for that tenant and flag (instant, per module, per clinic); the endpoint answers 404 and the SPA returns to the offline path | Records already written through the API stay in PostgreSQL (append-only); correct them with corrective records |
| 6 | **Enable jobs on ONE instance** (only after blocker O3 is decided): deploy a single instance or a dedicated revision with `OPES_JOBS_ENABLED=true` (max instances 1 for that service or a separate Cloud Run service), stock lots loaded and `api.orders_medication` ON. Watch logs for tenant id, job name and counts (no patient data) | Platform owner | job counts as expected, no shortfall flood | Set `OPES_JOBS_ENABLED=false` and redeploy | Stock deductions and outbox rows already produced stay (append-only); fix with corrective stock records |
| 7 | Hand over to the clinic (onboarding checklist, training, cutover day) | Clinic lead + support | clinic confirms | flag OFF per tenant | - |

## What cannot be rolled back (state this to the owner before step 2)
1. **Append-only data**: audit hash chain, imported legacy records and provenance rows, ledger/payment/dispense events, sync review resolutions. They are never deleted by design; mistakes are corrected by new, authorised records.
2. **Applied migrations**: the schema stays at the new version; only a database restore removes it.
3. **Notifications or exports already sent** (none are wired at launch: no delivery provider, webhooks OFF).
4. **Keycloak users**: disable, never delete (runbook 12).

## Database restore expectations
- Restore means Cloud SQL point-in-time recovery or backup restore into a NEW instance (the original is not overwritten), then repointing the app by connection name. It takes minutes to hours depending on size; the RTO/RPO are the owner's decisions and are not stated here (blocker O4).
- Everything written after the restore point is lost: once any clinic has produced server-side data, prefer a forward fix; restore only when the clinic has produced none, or the owner accepts re-entering the gap from the legacy path.
- After a restore: re-run runbook 3.4 verification, `GRANT opes_app TO <runtime login role>` if the roles were not restored, re-check the flag table per tenant (flags live in `platform.tenant_feature_flags`, so they revert to their state at the restore point), then smoke.
- Practise a restore on staging once before the first real clinic.
