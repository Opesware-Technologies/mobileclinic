# SaaS readiness: onboarding 4 clinics (D330-D339)

The question: can the owner onboard four clinics onto the platform? This page lists what each automated check proves, what it does NOT, and what only the owner can do. All checks use synthetic data and a fake identity provider.

## What is proven by tests (run in `mvn verify`)
| Check | Test | Proves | Does NOT prove |
|---|---|---|---|
| Whole onboarding in one story | `OnboardingRehearsalE2eTest` (8 ordered tests, own tenants `ten_9e_*`, own application context in membership mode) | operator provisions a tenant (plan price + entitlements, trial subscription, first facility) and a second clinic; the runbook flag order via the flag admin (audited, idempotent); first admin; that admin signs in through the real bridge (verified RS256 token, membership read per request); staff memberships for every catalogue role; clinic-number prefix `MC`; register, triage, encounter, prescription/lab/imaging orders, worklist items per desk, dispense deducts stock once, administered treatment charges the invoice at the clinic tariff, payment closes bill and cashier queue; clinic B sees nothing of A; suspending a user and suspending the tenant refuse the NEXT request and are undone by reactivation; audit chain intact | a live identity provider, real tokens, real keys, network, deployment, performance under real load |
| First tenant admin bootstrap (D330) | same class, test 3; `AuthorizationMatrixE2eTest` | role before body (403 for any non-`platform_admin` with any body), RFC 9457 problems, 404 unknown tenant, 409 when an active admin exists or the identity is taken, exactly one admin under a race, membership + 2 events + audit entry written together, a clinic admin cannot reach it | that the operator's own `platform_admin` identity exists in the real provider (see owner tasks) |
| Authorization of every route | `AuthorizationMatrixE2eTest`, `docs/AUTHORIZATION_MATRIX.md` | the new route allows `platform_admin` only | |
| Tenant isolation | RLS tests, `RlsCoverageTest`, the rehearsal's clinic B checks | other tenants' rows are invisible and unwritable | |
| Provisioning script | `scripts/provision-clinic-selftest.sh` (CI) | dry run is default and prints the exact order; token never printed; stops on failure; resume | that it works against the real host and token |
| Pricing and plan limits | `PricingConfigTest`, `docs/PRICING.md` | band, entitlements, invoice preview, trial health | the real prices (owner) |
| Identity bridge | `IdentityMembershipTest`, `IdentitySecurityChainTest`, `IdentityTokenVerifierTest` | token verification rules, membership enforcement | Google's real keys and issuer behaviour |

## What is NOT proven (needs something this repository cannot provide)
1. A LIVE identity provider: a staging proof with a synthetic account (blocker I1, never done: no live system was touched). The rehearsal's provider is a key pair generated at run time behind the JWKS fetcher port.
2. Real credentials and configuration: the Firebase project id, `platform-admin-tenant-id`, the operator's `platform_admin` token, and secrets (none exist in the repository).
3. A deployment: image, database, Flyway migration on the real instance (V1231 is new), network, TLS, backups, monitoring (`docs/GO_LIVE_RUNBOOK.md`, `docs/DEPLOY_DAY_CHECKLIST.md`).
4. Clinical and finance sign-offs per module (flags `outpatient_clinical`, `diagnostics`, `revenue_cycle` need them), data import and reconciliation of each clinic's browser data.
5. Offline behaviour of a suspended user or tenant (PR #121 exception is held for the owner; this work does not touch it).
6. Real-world staff roles: the nurse, pharmacist and cashier catalogue roles have no login role yet, so those users are denied by default (owner decision, `docs/ROLE_MIGRATION_PLAN.md`); a tenant admin cannot grant `pharmacist`.

## What the owner must do for four clinics
1. Create the operator tenant, the `platform_admin` identity and its membership (owner setup, once); set `OPES_SECURITY_MODE=firebase`, `OPES_IDENTITY_CLAIM_SOURCE=membership`, the project id and the platform-admin tenant id; add `suspended` to the blocked tenant statuses if a suspended clinic must be locked out (decision R11).
2. Decide and enter plan prices, limits and included modules (`docs/PRICING.md`); decide what happens when a trial ends.
3. Per clinic: create the administrator's account in the identity provider, then run `scripts/provision-clinic.sh` (dry run first) and the clinic-side steps of `docs/CLINIC_PROVISIONING.md`; follow `docs/CLINIC_ONBOARDING_CHECKLIST.md`.
4. Decide the login-role mapping for the nurse, pharmacist and cashier roles.
5. Run the staging proof with a synthetic account, then the smoke checks, before the first real clinic.
6. Review and merge; migration V1231 and the new route go live with the deploy.

## Honest status
The platform-side onboarding path (tenant, plan, flags, first admin, sign-in, staff, daily workflow, isolation, suspension) is automated and rehearsed with no manual SQL except the operator's own tenant and identity. It is not "ready to go live" until items 1 to 5 above are done.
