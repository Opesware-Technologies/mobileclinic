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
