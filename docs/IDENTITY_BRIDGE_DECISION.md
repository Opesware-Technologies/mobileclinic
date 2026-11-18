# Identity bridge: Firebase Auth tokens vs the Java backend (launch blocker I1)

Status: OPTION A IMPLEMENTED behind `opes.security.mode=firebase` (D230/D231, default OFF: the default stays `disabled`/legacy and production must use `keycloak` or `firebase`, never permit-all; see `scripts/preflight-check.sh`). The owner still has to choose A, B or C for the production launch.

## The problem
The SPA signs users in with Firebase Auth. The Java backend only accepted Keycloak-style JWTs (`opes.security.mode=keycloak`), so nothing connected the browser session to the API.

## Options
| | A. Backend verifies Firebase ID tokens directly (IMPLEMENTED) | B. Token exchange endpoint | C. Keycloak identity brokering |
|---|---|---|---|
| How | Spring resource server with a Firebase decoder: RS256 only, key from Google's JWKS by `kid`, issuer and audience pinned to the project, exp/nbf/iat with a 2 minute skew cap. Tenant, facilities and roles come from custom claims. | The SPA posts a Firebase ID token, the backend verifies it and issues a short-lived backend token. | Keycloak federates Firebase (OIDC/SAML); the SPA talks to Keycloak. |
| Pros | No extra service; smallest change; works offline-first with Firebase's token refresh; claims are server-set. | One place for session policy and revocation; backend token carries exactly what the API needs. | Single IdP for staff, partners and API; Keycloak MFA and admin UI. |
| Cons | Revocation is limited to the Firebase token lifetime (about 1 hour) unless refresh tokens are revoked; custom claims need a provisioning step (Admin SDK) and a 1000 byte limit. | New component to run and secure; token signing keys to manage. | Largest migration; a second IdP to operate; Firebase must still be the user store. |
| Not built | | Interface point: `FirebaseTokens` + a signing port. | Realm config as code. |

Recommendation: A for the 3 month, 4 clinic trial (least moving parts), with B or C evaluated before scale-up. Decision needed from the owner.

## What option A guarantees (tested in `FirebaseTokenTest`)
- Wrong project (audience or issuer), expired, not-yet-valid, future `iat`/`auth_time`, alg=none, HS256 with the public key as secret, another signing key, tampered payload: all rejected.
- Tenant, facility scope and roles come ONLY from verified custom claims `tenant_id`, `allowed_facility_ids`, `roles` (set server-side; a client cannot add them). A token without `tenant_id` has no context (403). Unknown roles are dropped. `realm_access` from a Firebase token is ignored.
- MFA is true only when Firebase recorded `firebase.sign_in_second_factor` and the user has a staff role.
- Startup fails closed in firebase mode without `opes.security.firebase-project-id`.

## Still to do (not done, needs owner input or a live project)
1. Provisioning: the authoritative membership record, its admin API and the server-side claim derivation now EXIST (D232: `/api/v1/platform/user-memberships`, `GET .../claims`). What is NOT done is the last hop: a `ClaimsPublisher` adapter that calls the Firebase Admin SDK to set the custom claims. It needs live credentials, so the default adapter publishes nothing and says so (`published=false`).
2. Revocation policy and refresh behaviour for offline devices (see threat model T5).
3. Frontend: attach `Authorization: Bearer <Firebase ID token>` in the typed client (the 401/403 banner from #96 already surfaces refusals).
4. Role mapping per module (docs/ROLE_MIGRATION_PLAN.md).

---

# Part 2 (8A part 2, D237-D249): membership-enforced bridge, options B and C as adapters - OWNER DECISION STILL PENDING

**Nothing here is decided and nothing above is changed.** With no extra configuration the behaviour is exactly part 1 (`keycloak`, or `firebase` with custom
claims). Part 2 adds opt-in settings under `opes.security.identity.*`, a threat model (`IDENTITY_THREAT_MODEL.md` part 2), the offline protocol
(`OFFLINE_AUTH_PROTOCOL.md`) and the SPA flag.

## Why a second variant of option A
Option A as merged derives tenant, facilities and roles from Firebase **custom claims**. That needs (1) a `ClaimsPublisher` adapter with live Admin SDK
credentials, which does not exist, so today no real token can carry a tenant; and (2) accepts that a suspended user, a changed facility scope or a
deprovisioned tenant stays effective until the ID token expires (up to 1 hour; residual T5/T12). The membership-enforced variant removes both: the token
only proves WHO the user is, and the D232 membership row is read on every request.

## The seam
```
bearer token --> IdentityBridge.authenticate(token) --> TenantContext        (application port)
                  |-- TokenVerifier        : token -> ExternalIdentity(issuer, subject, second factor)   [crypto, per option]
                  '-- IdentityClaimMapper  : ExternalIdentity -> TenantContext                           [authority for tenant/facility/role]
                         |-- MembershipClaimMapper : platform.user_memberships (D232) + login_roles (V1230), read per request
                         '-- SignedClaimMapper     : claims signed by an issuer the owner controls (Keycloak tenant_id claim)
```

| `opes.security.mode` | `identity.claim-source` | `identity.exchange.enabled` | Option | Bearer verified by | Tenant / facilities / roles from | Status |
|---|---|---|---|---|---|---|
| keycloak | token (default) | - | Keycloak, also C when it brokers the sign-in | Spring resource server | signed Keycloak claims | unchanged |
| keycloak | membership | - | C hardened | Spring resource server | membership row; the token's `tenant_id` must agree | adapter, tested, no realm configured |
| firebase | token (default) | false | A with custom claims (part 1) | Spring decoder (D230) | Firebase custom claims | unchanged; needs a claims publisher |
| firebase | membership | false | **A membership-enforced** | `FirebaseTokenVerifier` (JWKS behind a port) | membership row, every request | **implemented and tested** |
| firebase | (ignored) | true | B token exchange | `BackendTokenService` (5 min HS256) after one Firebase verification | membership row, every request | adapter, tested, no staging proof |

Any other mode is permit-all and cannot start under a production profile; a typo in these settings refuses to start.

## Comparison
| Criterion | A custom claims (part 1) | A membership-enforced | B exchange | C brokering |
|---|---|---|---|---|
| New infrastructure | Admin SDK credentials + publisher adapter | none | none (one secret) | Keycloak cluster + database |
| SPA change | `VITE_OPES_API_AUTH_MODE=firebase` (D264) | same flag | same flag + `VITE_OPES_IDENTITY_BRIDGE=exchange` | new login flow |
| Replay window of a stolen bearer | <= 1 h | <= 1 h | <= 5 min | realm setting (typ. 5 min) |
| Suspension / scope change takes effect | token expiry (<= 1 h) or session revocation | next request | next request | with `claim-source=membership`: next request; otherwise token lifetime |
| Deprovisioned tenant refused | not checked | yes | yes | with `claim-source=membership` |
| Database work per request | none | one membership lookup | one membership lookup | none, or one lookup |
| Works after long offline | yes (refresh on reconnect) | yes | exchange on reconnect | refresh/offline tokens: to design |
| Standards / future partners | proprietary issuer | proprietary issuer | proprietary token | OIDC |
| Effort to a staging proof | publisher adapter + days | days | days + secret custody | weeks |

Costs of the membership-enforced variant: one indexed lookup per request (no cache, on purpose: R3), trust in Google's keys and in the Firebase project
administrators stays (R2), a stolen ID token still lives up to 1 h unless the membership is suspended (R1).

## Recommendation (not a decision)
**Trial (4 clinics): option A, membership-enforced** (`mode=firebase`, `claim-source=membership`): the only variant that works end to end without new
infrastructure or live Admin SDK credentials, and the only A variant in which suspending a user is immediate. **Target: option C with
`claim-source=membership`** once Keycloak is operated for other reasons (partners, MFA policy, a separate `platform_admin` realm): the mapper and the
table stay, the switch is configuration. Option B is worth choosing only if the owner wants a 5-minute bearer without running Keycloak; its shared
secret should become an asymmetric KMS key first. This refines, and does not contradict, the recommendation of part 1 (A for the trial).

## What the owner must decide
1. A (custom claims or membership-enforced), B or C for the trial; and the target.
2. The Firebase project id per environment (configuration, not a secret) and confirmation that staff MFA is enforced in Firebase.
3. Whether a suspended tenant is blocked (R11) and the grantable login roles (placeholder `admin`, `clinician`; blocker I3).
4. `platform_admin` (I6, D200/D245): name the platform operator's tenant (`opes.security.identity.platform-admin-tenant-id`).
5. What the `roles` custom claim should carry if claim mode is kept (finding F1 of the threat model).
6. Offline rules O-1..O-4 in `OFFLINE_AUTH_PROTOCOL.md`.
7. Exit criterion of I1: a staging proof with a synthetic account (never done here: no live system was touched).

---

# Part 3 (D1510-D1514): owner decision 2026-11-15 - Keycloak OIDC is the primary identity broker

Owner baseline item 38. Option C (Keycloak) is the production path; Firebase remains only as a fallback. Not deployed or run anywhere yet.
- D1510: `opes.security.mode=keycloak` is the primary path. Tokens are verified by `KeycloakTokens`: RS256 signature from the realm keys (alg none / HS* refused), issuer pinned to the realm, audience must contain `opes-api`, exp/nbf with 60 s skew, non-empty sub. Activated by `opes.security.keycloak-audience` (`OPES_KEYCLOAK_AUDIENCE`); under a strict profile with a realm issuer-uri the app refuses to start without it.
- D1511: realm as code in `config/keycloak/opes-realm-export.json`: realm roles equal `KeycloakJwtConverter.KNOWN_ROLES` (platform_admin deliberately absent, blocker I6), claim mappers `tenant_id`, `allowed_facility_ids`, `realm_access.roles`, audience `opes-api`; browser flow `opes-browser` requires TOTP for every user without the `patient` role.
- D1512: compose deployment defaults to `OPES_IDENTITY_CLAIM_SOURCE=membership`: tenant, facilities and roles are read from the membership row on every request and the token's `tenant_id` must agree; a suspended user, a removed facility or a blocked tenant is refused on the next request (tested in `KeycloakIdentityChainTest`).
- D1513: with `claim-source=token` the signed claims decide (unchanged); revocation then waits for the 5 minute token lifetime.
- D1514: open for staging: Keycloak `amr` emission (MFA flag is false without it, fail closed), hostname/proxy behaviour behind Caddy, first import on a clean volume.
