# Tenant offboarding data export: specification (D354)

Status: SPECIFICATION ONLY. Nothing here is implemented. No endpoint, job or table described below exists yet.

## 1. What exists today (and what does not)
There is NO full-tenant export in the code. What exists and can be reused:
| Existing piece | Where | Reuse for offboarding |
|---|---|---|
| Tenant-scoped transaction binding `app.tenant_id` with `set_config(..., true)` | `platform.application.TenantScopedTransactions`, `platform.infrastructure.persistence.RlsTenantScopedTransactions` | every read of the export runs inside it, as the runtime role |
| Background tenant enumeration without RLS bypass | `platform.list_tenant_ids()` (owner `opes_tenant_lister`, D65), `JdbcTenantDirectory`, `PlatformJobsConfig` | job runner pattern (one tenant per transaction) |
| Export job lifecycle: Idempotency-Key, status, artefact record with checksum, one job per tenant-scoped transaction | `research_ctms.application.ExportService`, `research_ctms.domain.ExportJobs`, `research_ctms.api.DeidExportsController` (`POST/GET /api/v1/research-ctms/deid-exports`, D135-D139) | the job/status/artefact/idempotency shape. NOT its payload: it is de-identified, patients-only, JSON only, research consent-gated |
| Release port that always refuses | `research_ctms.infrastructure.DisabledExportRelease` (`ExportJobs.ReleasePort`) | the same pattern: no delivery path exists until the owner chooses one |
| Idempotency keys | `platform.idempotency_keys`, `IdempotencyKeys` | job creation and resume |
| Step-up MFA token, scope `CLINICAL_PHI_EXPORT` | `platform.application.StepUpMfaService` (bean only when `opes.security.step-up-secret` is set, `SecurityConfig`) | gate for creating and releasing the export. Today no new-stack endpoint enforces it: wiring is missing |
| Audit chain verification | `POST /api/v1/governance/audit-log-entries/verifications` (`AuditLogEntriesController`), `governance.application.AuditService`, `governance.audit_entry` + `audit_chain_head` | verification proof included in the archive |
| Control plane (cross-tenant registry, subscriptions) | `platform.cp_*` SECURITY DEFINER functions owned by `opes_platform_admin` (V1070, V1072) | platform-admin side of the request; tenant status change after offboarding |
| Flyway history | `flyway_schema_history` | schema version recorded in the manifest |

Missing: a full-tenant export job and table, per-table serialisers for all 15 module schemas, archive encryption, a delivery channel, the
tenant-admin confirmation step, an offboarding state on the tenant, and the deletion/anonymisation job. No attachment/blob storage exists in the
module schemas today; if one is added, it joins the scope (3).

## 2. Trigger and authorization
- Requested by a platform admin (`saas_admin`, through a new `cp_*` function, recorded in the platform audit trail) AND confirmed by an admin of
  the tenant inside the tenant (tenant audit trail). Neither alone starts the job (four eyes, two parties).
- Both actions require a valid step-up token (`StepUpMfaService`, scope `CLINICAL_PHI_EXPORT`, bound to tenant and actor, 15 min TTL).
- `Idempotency-Key` required on creation; one ACTIVE offboarding export per tenant.
- Not available to API keys or partner clients.

## 3. Scope
- Every table with a `tenant_id` in the 15 module schemas (`platform` ... `governance`), discovered from the catalogue at run time and checked
  against the `RlsCoverageTest` list; a table present in one but not the other fails the job (a new table cannot be silently left out).
- Excluded by design: cross-tenant control-plane tables (`platform.cp_*`) except the tenant's own subscription rows read through `cp_*`;
  secrets (API key hashes, webhook secrets, pseudonym salts) are exported as presence flags, never values.
- Audit chains included in full, plus the result of the verification endpoint at export time (intact flag, head hash, entry count) as
  `audit-verification.json`.
- Attachments: none exist today (see 1).

## 4. Format
- One file per table: NDJSON (default, preserves types and jsonb) or CSV (owner choice), named `<schema>.<table>.ndjson`, rows ordered by
  primary key so a re-run produces identical bytes.
- `manifest.json`: tenant id, job id, created/finished timestamps, actor ids (request + confirmation), Flyway schema version (highest applied
  `version` and full `flyway_schema_history` checksum list), application version, per file: name, row count, SHA-256; and a SHA-256 of the
  manifest itself recorded in the job row and the audit entry.
- Packaged as one archive, then encrypted (5).

## 5. PHI handling
- The archive is PHI. Encrypted at rest with a key the owner chooses (5 / decisions); plain files never leave the worker's temporary storage,
  which is wiped after packaging.
- Delivery: through an `ExportJobs.ReleasePort`-style port whose only implementation refuses until the owner chooses a channel (same rule as
  `DisabledExportRelease`). Key and archive travel by different channels.
- Retention of the archive on our side: deleted after the tenant confirms receipt and checksum, or at a deadline; both owner decisions.
- Legal hold: a hold flag on the tenant blocks both archive deletion and the later data deletion until lifted by the owner.

## 6. RLS and execution
- Runs as the RUNTIME role, one tenant only, each table read inside `TenantScopedTransactions` (`app.tenant_id` bound). Never superuser, never
  the owner role, never BYPASSRLS. A sanity row count per table compares against a count read the same way at the end (no concurrent writes:
  the tenant is set read-only/suspended before the export starts).
- Each per-table read is its own transaction with a stable snapshot keyed by the export start (or one REPEATABLE READ transaction if the size
  allows; implementation choice).

## 7. Idempotency and resume
- Job state per table (`pending|written|verified`) with the file SHA-256 stored after write. On restart, verified files are kept, others
  re-written. Deterministic ordering makes a rewrite byte-identical, so the manifest hash is stable.
- Creation replays return the same job (Idempotency-Key).

## 8. Audit entries
Tenant audit chain (`AuditService`): requested, confirmed, started, finished (manifest hash), released, receipt confirmed, archive deleted,
data deletion started/finished. Platform audit trail: request and every state change seen from the control plane. No PHI in audit detail.

## 9. After the export: deletion or anonymisation
- Only after confirmed receipt, expiry of the retention period chosen by the owner and no legal hold.
- Append-only tables (audit chains, ledgers, journal, scrubbing log, sync review) cannot be deleted by the app role by design; deletion is an
  owner-role operation run per tenant with `app.tenant_id` bound (FORCE RLS binds the owner too), recorded in the platform audit trail.
- Backups and PITR logs still contain the tenant until they age out; the retention decision in `docs/BACKUP_RESTORE_REHEARSAL.md` governs it.
- Anonymisation instead of deletion (keeping aggregate statistics) is an owner/legal choice; if chosen, it reuses `DeidEngine` rules, not new ones.

## 10. Owner decisions (none of these is assumed)
1. Retention law: which periods apply to medical records in Cameroon/CEMAC (and per tenant country) and whether offboarding may delete before them.
2. Delete or anonymise after export; what may be kept (aggregate metrics, invoices for tax).
3. Archive format default (NDJSON or CSV or both) and whether FHIR is required by tenants.
4. Encryption key custody (who generates, who holds, how it is handed to the tenant).
5. Delivery channel (download link with expiry, SFTP, physical media) and who may receive it.
6. Retention of the archive on our side and deadline for the tenant to confirm receipt.
7. Who may place and lift a legal hold.
8. Whether the tenant admin confirmation may be replaced by a signed letter when no admin remains.
9. Treatment of backups/PITR copies still holding the tenant's data after deletion.
10. Whether step-up MFA (`CLINICAL_PHI_EXPORT`) must be enforced in production before this ships (it is not wired to any new-stack endpoint today).
