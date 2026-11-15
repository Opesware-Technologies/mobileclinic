# Clinic provisioning (D330-D339)

How the platform operator adds ONE clinic to the SaaS, with the API and `scripts/provision-clinic.sh`. The same sequence is rehearsed end to end, on a real database and the real identity bridge with a fake identity provider, by `OnboardingRehearsalE2eTest`. What that rehearsal can and cannot prove is in `docs/SAAS_READINESS.md`.

## Who and what you need
- A `platform_admin` bearer token, issued by the operator's identity setup (decision I6: never a tenant-issued claim). The control plane answers only when the OPERATOR's own tenant has `api.platform_admin` ON and `opes.security.identity.platform-admin-tenant-id` names that tenant (membership mode). Clinic tenants never get `api.platform_admin`.
- The clinic administrator's identity-provider account already exists; you need its subject id (the Firebase uid). No e-mail, no password and no credential is ever sent to the platform.
- The plan is configured (price inside the band, entitlements): `docs/PRICING.md`. Prices and limits are owner decisions; nothing is defaulted.

## The ordered steps
| # | Step | Call (all under `/api/v1/platform/control-plane`) | Audited | Notes |
|---|---|---|---|---|
| 1 | Provision tenant, first facility, profile, subscription | `POST /tenants` | `FACILITY_PROVISIONED` | One transaction. Flags start OFF except the plan's modules. Duplicate tenant id or MINSANTE code is 409. |
| 2 | Switch modules on, one by one, in runbook order | `PUT /tenants/{id}/api-flags/{module}` with `{"enabled":true}` and an `Idempotency-Key` | `CONFIG_UPDATED` | Order: patient_access, orders_medication, outpatient_clinical, diagnostics, inpatient_acute, revenue_cycle, hospital_operations, governance (`GO_LIVE_RUNBOOK.md` section 7). Each module still needs its own go-live gate (imports reconciled, sign-offs). |
| 3 | Create the FIRST administrator | `POST /tenants/{id}/first-admin` body `{subjectId, displayName?, facilityIds?, reason}` | `CONFIG_UPDATED` | D330. See below. |
| 4 | Clinic admin signs in and takes over | clinic side, not this script | tenant audit chain | `GET /api/v1/platform/identity/me`, then `PUT /api/v1/patient-access/numbering/default` (prefix, `MC` confirmed), staff memberships `POST /api/v1/platform/user-memberships`, login roles, catalogue roles, tariffs, stock. |
| 5 | Verify | `GET /tenants/{id}/api-flags`, `GET /tenants/{id}`, `GET /tenants/{id}/health` | | Then the smoke checks of `GO_LIVE_RUNBOOK.md` section 9. |

## `POST /tenants/{id}/first-admin` (D330)
- `platform_admin` only; flag `api.platform_admin` of the CALLER's tenant (OFF is 404); no API key can reach it. The role is checked BEFORE the body: a caller without the role gets 403 whatever it sends.
- Writes ONE active membership with login role `admin` (facilities default to `*`, the whole tenant; named facilities must exist in that tenant) and the two append-only membership events, plus a `CONFIG_UPDATED` platform audit entry, in one transaction. No audit row means no membership.
- Refuses with 409 (RFC 9457 problem) when the tenant already has an ACTIVE admin, or the identity already belongs to a tenant (one subject, one tenant). Two simultaneous calls create exactly one admin (advisory lock, tested). After the first admin exists, every further membership is created by that admin through the tenant API, never by the operator.
- How it is safe: the application database role still cannot write another tenant's memberships. Migration V1231 adds one SECURITY DEFINER function owned by the NOLOGIN, NOBYPASSRLS control-plane role (same pattern as V1070 and V1072); it fails closed unless the application first set the verified platform actor, and it can only insert that one membership. If the tenant's plan limits active staff users, the first admin is NOT counted against the limit at creation (the first later creation or reactivation is checked as usual).
- Replaces the owner-SQL block of `GO_LIVE_RUNBOOK.md` section 6; that block stays valid as a fallback when no `platform_admin` token exists yet.

## The script
`scripts/provision-clinic.sh` is a thin curl wrapper over steps 1 to 3 plus two read-only checks.
- DRY RUN BY DEFAULT: prints the exact ordered steps (method, path, body, idempotency key) and makes no request. `--apply` executes.
- Reads `OPES_BASE_URL` and `OPES_OPERATOR_TOKEN` only from the environment (needed only with `--apply`); the token is handed to curl on stdin and is never printed or put on a command line. `https://` is required (plain http only for localhost).
- Stops at the first failed step and says so; later steps are not attempted. `--resume` treats an "already exists" 409 of the tenant and of the first admin as done, so an interrupted run can be repeated (flag steps are idempotent through their keys).
- Refuses `api.platform_admin` as a clinic module. Exit codes: 0 done, 1 step failed, 2 usage.
- `scripts/provision-clinic-selftest.sh` (also in CI) runs it against a local fake control plane: dry-run order, usage errors, success, stop on 401 and on a failed flag step, no first admin after a failed step, resume, and the token is never printed.

Example (dry run; every value is a placeholder):
```
scripts/provision-clinic.sh --tenant ten_clinic_x --name "Clinic X" --facility fac_clinic_x --code MIN-123 \
  --category "Integrated Health Centre (CSI)" --region Centre --district Mfoundi --address "1 Road" \
  --admin-email admin@example.invalid --admin-name "A. Admin" --first-admin-subject <uid> --reason "onboarding ticket 42"
```

## Operating notes found while rehearsing (owner decisions, nothing changed)
1. `opes.security.identity.blocked-tenant-statuses` defaults to `deprovisioned` only. A SUSPENDED tenant is refused on the next request only when `suspended` is added (the rehearsal does). Set `OPES_SECURITY_IDENTITY_BLOCKED_TENANT_STATUSES` accordingly (decision R11).
2. Catalogue roles `triage_nurse`, `pharmacist` and `cashier` have no login role: such a user authenticates and is denied by default on every clinical endpoint until the owner maps them (`docs/ROLE_MIGRATION_PLAN.md`). A tenant admin cannot grant `pharmacist` or `super_admin` (the admin does not hold `dispense_pharmacy` or the owner permissions). In practice clinic staff work as `clinician` or `admin` today.
3. A suspended user keeps a valid identity-provider token but is refused on the next request (membership read per request). Offline-sync behaviour for suspended users (PR #121) is NOT changed here and is held for the owner.
4. The operator's own tenant and its `platform_admin` membership cannot be created by the control plane (it is the control plane); they remain owner setup (`GO_LIVE_RUNBOOK.md`, identity section).
