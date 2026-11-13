# Decisions Log (autonomous overnight run)

Every decision taken on the owner's behalf. Safest reversible option is chosen when unclear.

| # | Date | Item | Decision | Rationale / how to reverse |
|---|------|------|----------|----------------------------|
| D1 | 2026-11-12 | PR 1 | Pushed PR 1 corrections as a new commit on top of the remote branch (no force push). | History of the already-open PR is preserved. |
| D2 | 2026-11-12 | 01 | RLS policies are PERMISSIVE (default), not RESTRICTIVE as the plan text said. | A RESTRICTIVE-only policy set denies every row. Isolation is still enforced with USING + WITH CHECK on tenant_id. |
| D3 | 2026-11-12 | 01 | RLS tests use Zonky embedded PostgreSQL (real PostgreSQL binaries, no Docker) instead of Testcontainers. | The build VM has no Docker. Same real-PostgreSQL semantics; CI can still add Testcontainers later. |
| D4 | 2026-11-12 | 01 | New code lives in `com.opeshealth.<module>`; the legacy `com.opeshealth.mobileclinic` scaffold stays untouched and is retired module by module. The application class moves to `com.opeshealth` so both are scanned. | Keeps the legacy 7 tests green; additive only. |
| D5 | 2026-11-12 | 01 | Flyway versions are block-allocated per module (platform 1000-1999, patient_access 2000-2999, ...), one folder per module under `db/migration/<module>`. The legacy root `V1__init_15_domains_schema.sql` is not on the Flyway location list. | No version clashes; legacy file kept for reference. |
| D6 | 2026-11-12 | 01 | Demo sandbox tenant is seeded only from `db/demo/platform` (separate Flyway location, enabled only in the `demo` profile). | Production never receives demo data. |

## D7 Security mode flag
opes.security.mode defaults to "disabled" (permit-all, legacy behaviour) so existing tests/React flows keep working; "keycloak" enables JWT resource server + TenantContextFilter. Step-up secret has no default (min 32 bytes); header auth fails startup unless environment is demo/test/local. Realm export has REPLACE_ME redirect URIs; conditional-OTP flow for staff to be configured in Keycloak (see realm _notes).

## D8 Firestore patients facility isolation (5a)
/patients now requires saas_admin custom claim OR admin whose /users/{uid}.facilityId equals the patient facilityId; facility cannot be re-parented. Server header auth is already off in production (isHeaderAuthAllowed in src/middleware/auth.ts, tested); client localStorage demo sessions NOT changed to avoid breaking the live app (log for review). Rules are deployed by the owner only; not deployed by agent. Rules unit tests are regex-text checks (no emulator); emulator tests belong in CI.

## D9 Hard-coded admin email removed (5b)
Replaced by saas_admin custom claim. OWNER MUST SET the saas_admin claim on their account (firebase admin SDK setCustomUserClaims) BEFORE deploying these rules, or they lose admin access. Alternative: add their uid to /admins.

## D10 Sync (item 7)
Default conflict policy is reject-on-version-mismatch for all entities (placeholder, per-entity rules need clinical owner). medication_order/medication_administration mismatches go to platform.sync_review_queue and never change the server record. Feature flag opes.sync.enabled=false by default; controller and service beans do not exist when off.
