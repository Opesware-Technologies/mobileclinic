# Platform flag administration and the `platform_admin` role (D200-D204)

Status: built, flags default OFF. PR #82 (`docs/LAUNCH_BLOCKERS.md`, `docs/GO_LIVE_RUNBOOK.md`) had not merged when this was written, so those files are NOT edited here; the coordinator should reconcile as listed at the end.

## 1. The role reaches the control plane (blocker I6, part a)
- `KeycloakJwtConverter.KNOWN_ROLES` now contains `platform_admin`. A token whose `realm_access.roles` contains it gets authority `ROLE_platform_admin` and nothing else; every other role maps exactly as before and an unknown role (`root`, `platform`, `PLATFORM_ADMIN`, `platform_admin_x`) is still dropped (`SecurityTest.platformAdminRealmRoleMapsToThatRoleOnlyAndOtherRolesAreUnchanged`).
- It is deliberately NOT added to the converter's staff set: `mfaVerified` stays false for a token that only carries `platform_admin`, so the MFA-gated control-plane step (impersonation) remains unreachable until the owner decides the MFA policy. All other control-plane and flag operations need only the role.
- `platform_admin` has no matrix role in the role catalogue (`RoleCatalogueDefaults.JWT_ROLES` and `MATRIX_ROLE_OF_JWT_ROLE` are untouched).
- Still an OWNER/SECURITY decision (not made here): the role must be issued only by the platform operator's identity setup (a separate realm or client), never as a tenant-issued claim; the realm export does not define it yet. Whether it replaces or sits beside `saas_admin` and its MFA policy are undecided. Until the identity side exists, no token carries it and the control plane stays unreachable in practice.

## 2. Set / clear / read a tenant's `api.<module>` flag (part b)
Endpoints (product `platform`: no API key can reach them; flag `api.platform_admin` of the CALLER's tenant, default OFF => 404; then role `platform_admin` => 403):

| Operation | Notes |
|---|---|
| `GET /api/v1/platform/control-plane/tenants/{id}/api-flags` | The fixed module list for that tenant: `module`, `enabled`, `explicit` (false = no row, default OFF). 404 unknown tenant. |
| `PUT /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` body `{"enabled": true|false}` | `Idempotency-Key` required. Returns the new and previous state. |
| `DELETE /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` | `Idempotency-Key` required. Clears the flag (row removed, back to default OFF). |

Guarantees (`TenantFlagAdminTest`, 9 tests on real PostgreSQL as the NOBYPASSRLS app role):
- `opes_app` keeps SELECT only on `platform.tenant_feature_flags` (V1003 unchanged; no write grant added). Writes go through SECURITY DEFINER functions `platform.cp_set_tenant_flag` / `cp_get_tenant_flags` (migration `V1072`) owned by the NOLOGIN, NOBYPASSRLS role `opes_platform_admin` (V1004/V1070 pattern). Both start with `platform.cp_guard()` and fail closed without the verified `app.platform_actor`, which the application sets only after its `platform_admin` check.
- Only the 17 modules of `ApiFlagsController.MODULES` (now `ApiModules.ALL`) can be written, checked in Java AND again in SQL (`cp_flag_modules()`; a test asserts both lists are identical). No arbitrary flag name can be set or read.
- One transaction: flag change + platform audit chain entry (`CONFIG_UPDATED`, written to the administrator's own tenant chain like the rest of the control plane) with actor, tenant, flag, old value and new value (`unset (off)`, `on`, `off`). No audit row means no change. An idempotent replay writes neither a second change nor a second audit row; the same key with a different request is a 409.
- Tenant isolation: a change touches exactly the named tenant; ordinary tenants still read only their own flags through RLS.
- Safety guard (new, not an owner rule): the platform administrator's own tenant cannot switch `platform_admin` off or clear it (409), to avoid locking the control plane out.

## 3. What is NOT done / owner decisions
- No two-person approval or change ticket; the audit row is the only record. The runbook rule "two-person review for flag changes" (O8) remains a process decision.
- The SPA is not wired to these endpoints (no UI); use any HTTP client with a `platform_admin` token. Owner-SQL flag changes remain possible and are not audited.
- Granting a flag does not check module prerequisites (for example whether the tenant's roles or facility ids are ready); see the launch blockers for each module.

## 4. For the coordinator when PR #82 merges
- `LAUNCH_BLOCKERS.md` I6: part (a) done (converter), identity issuance still open; O8: the "no flag endpoint" half is closed once the identity side exists.
- `GO_LIVE_RUNBOOK.md`: the owner-SQL flag steps can become `PUT .../api-flags/{module}` calls (with an `Idempotency-Key`) once a `platform_admin` token can be issued.
