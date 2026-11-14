# Identity bridge: options, trade-offs and recommendation (blocker I1) - OWNER DECISION PENDING

The SPA signs users in with Firebase Auth; the Java backend accepted only Keycloak-style JWTs. **Nothing here is decided.** All three options sit behind
one port and one configuration key; the shipped production default is unchanged (`opes.security.mode=keycloak`, `opes.security.identity.provider=keycloak`),
so merging this work changes no running behaviour. Threats and tests: `IDENTITY_THREAT_MODEL.md`. Offline devices: `OFFLINE_AUTH_PROTOCOL.md`.

## The seam
```
bearer token --> IdentityBridge.authenticate(token) --> TenantContext        (application port)
                  |-- TokenVerifier        : token -> ExternalIdentity(issuer, subject, mfa, claims)   [crypto, per provider]
                  '-- IdentityClaimMapper  : ExternalIdentity -> TenantContext                          [tenant/facility/role authority]
                         |-- MembershipClaimMapper : server-side table platform.identity_users (V1230)
                         '-- SignedClaimMapper     : claims signed by an issuer the owner controls (Keycloak tenant_id claim)
```
`opes.security.mode` keeps its meaning (anything but `keycloak` is permit-all and cannot start under a production profile).
`opes.security.identity.provider` selects the adapter. An unknown value or a half-configured provider refuses to start.

| provider | Option | Verifier | Tenant / facility / role authority | Status in this PR |
|---|---|---|---|---|
| `keycloak` (default) | C when Keycloak brokers Firebase/Google; also plain Keycloak | Spring resource server (issuer discovery), unchanged | signed claims `tenant_id`, `allowed_facility_ids`, `realm_access.roles` (default) or the membership table with `claim-source=membership` | existing path untouched; membership variant implemented and tested, realm not configured |
| `firebase` | A | `FirebaseTokenVerifier` (RS256 only, pinned issuer + audience, bounded skew, JWKS behind a port) | membership table only | **implemented and tested** |
| `exchange` | B | `BackendTokenService` (HS256, 5 min, `jti`) after a one-off Firebase verification at `POST /api/v1/platform/identity/token-exchange` | membership table at exchange time, re-checked on every request | implemented and unit-tested as an adapter; no staging proof |

## Option A: the backend validates Firebase ID tokens directly
How: the SPA keeps sending `Authorization: Bearer <Firebase ID token>`. The backend verifies the RS256 signature against Google's `securetoken` JWKS
(fetched through an injected port, cached, rate limited, fail closed), pins `iss = https://securetoken.google.com/<project>` and `aud = <project>`, bounds
clock skew and lifetime, and then ignores every authorisation claim: tenant, facilities and roles come from `platform.identity_users`.

- For: no new infrastructure, no change to sign-in, works with the SPA as it is (D62), offline devices keep one credential, smallest moving part count for a
  4-clinic trial. Revocation is immediate because the membership is read per request.
- Against: the backend trusts Google's keys and the Firebase project administrators (R2); a stolen token lives up to 1 h (R1); no standard OIDC features
  (back-channel logout, fine-grained client policies); the Keycloak realm in `config/keycloak` stays unused for staff.
- Cost: one membership query per request (R3).

## Option B: token exchange
How: the SPA posts its Firebase ID token once to the exchange endpoint, receives a backend token (5 minutes, `jti`, tenant/user/membership version inside),
and uses that as the bearer. The Firebase token is verified exactly as in A.

- For: the bearer on the wire is short-lived and minted by the backend (smaller replay window, R1); the token format is under the owner's control; the
  identity provider can change later without touching API clients.
- Against: a new secret to custody and rotate (HS256 here; an asymmetric key in a KMS would be the production form), a new unauthenticated endpoint to
  protect and rate limit, more client logic (refresh every few minutes, impossible offline: the device must exchange again on reconnect), and it does
  not remove the trust in Firebase. With the per-request membership re-check kept (it is: fail closed) it saves no database work compared with A.

## Option C: Keycloak identity brokering
How: Keycloak becomes the only issuer the backend knows. Staff sign in through Keycloak (which brokers Google/Firebase as an upstream identity provider or
holds the accounts itself); realm mappers put `tenant_id`, `allowed_facility_ids` and realm roles in the token; the SPA replaces the Firebase sign-in
by an OIDC code flow.

- For: one standard OIDC issuer, MFA/step-up, session revocation and brute-force protection out of the box, the existing converter and realm export are
  reused, `platform_admin` can live in a separate realm/client (I6).
- Against: the largest change: a Keycloak deployment to run, secure, back up and patch (new availability dependency for sign-in, A8), the SPA login is
  rewritten (the legacy login and Firestore listeners still need a Firebase session until they are retired), offline first sign-in needs a design, and
  tenant claims managed in Keycloak attributes duplicate the membership table unless `claim-source=membership` is used.

## Comparison
| Criterion | A direct | B exchange | C brokering |
|---|---|---|---|
| New infrastructure | none | none (one secret) | Keycloak cluster + database |
| SPA change | flag only | token provider + refresh | new login flow |
| Replay window of a stolen bearer | <= 1 h | <= 5 min | realm setting (typ. 5 min) |
| Immediate disable | yes (membership) | yes (membership re-check) | with `claim-source=membership`; otherwise token lifetime |
| Tenant authority | server table | server table | signed claim or server table |
| Works after long offline | yes (refresh on reconnect) | exchange on reconnect | refresh/offline tokens: to design |
| Standards / future partners | proprietary issuer | proprietary token | OIDC |
| Effort to staging proof | days | days + secret custody | weeks |

## Recommendation (not a decision)
**Trial (4 clinics): option A with the membership table.** It is the only option that needs no new infrastructure and no login rewrite, its residual risks
(R1, R2) are bounded and listed, and the membership table it introduces is needed by every option. **Target: option C with `claim-source=membership`**
once Keycloak is operated for other reasons (partners, MFA policy, `platform_admin` realm): the switch is a configuration change on the backend because the
mapper and the table stay. Option B is worth choosing only if the owner wants a 5-minute bearer without running Keycloak.

## What the owner must decide
1. A, B or C for the trial; and the target.
2. The Firebase project id per environment (configuration, not a secret) and confirmation that staff MFA is enforced in Firebase.
3. Whether a suspended tenant is blocked (R11) and the grantable login roles (placeholder `admin`, `clinician`; blocker I3).
4. Issuance of `platform_admin` (I6, D200/D240): name the platform operator's tenant (`opes.security.identity.platform-admin-tenant-id`) so that no other tenant's identity can carry the role; required before the role works in options A/B.
5. Offline rules O-1..O-4 in `OFFLINE_AUTH_PROTOCOL.md`.
6. Exit criterion of I1: a staging proof with a synthetic account (never done here: no live system was touched).
