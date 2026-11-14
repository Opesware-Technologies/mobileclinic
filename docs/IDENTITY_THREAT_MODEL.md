# Identity and access threat model (Firebase option A, D230/D231)

Assets: tenant isolation (RLS), PHI, financial and payroll data, the audit chain, API keys and webhook secrets.

Trust boundaries: browser or device (untrusted) | Firebase Auth and Google JWKS (trusted issuer, reached over HTTPS only) | Java API (verifies) | Postgres (RLS, defence in depth).

| # | STRIDE | Threat | Control | Test / status |
|---|---|---|---|---|
| T1 | Spoofing | Forged token (alg=none, HS256 confusion, other key) | RS256 only, key from JWKS by kid | FirebaseTokenTest: algNone, hmac, otherKey |
| T2 | Spoofing | Token of another Firebase project replayed here | audience exactly the project, issuer pinned | aTokenOfAnotherFirebaseProject..., wrongIssuerOrAudience... |
| T3 | Spoofing | Keycloak or other IdP token accepted | issuer pinned; `realm_access` ignored | keycloakStyleToken... , unknownRoles... |
| T4 | Tampering | Payload edited to switch tenant | signature check | aTokenSignedByAnotherKeyOrTampered... |
| T5 | Repudiation / Replay | Stolen token reused | short expiry (about 1h), skew capped at 2 min; revocation by refresh token revocation only | RESIDUAL RISK: no per-request revocation list; decision needed (owner) |
| T6 | Elevation | Client-supplied tenant, facility or role | only verified custom claims; unknown roles dropped; no header auth in prod (ProductionSecurityGuard) | missingTenantClaimFailsClosed, unknownRolesAreDropped |
| T7 | Elevation | Cross-tenant access with a valid token | TenantContext from claims; RLS WITH CHECK per tenant | existing RLS tests; e2e suite |
| T8 | Elevation | MFA bypass for staff-only actions | mfa only with second factor and staff role | mfaIsTrueOnly... |
| T9 | DoS | JWKS fetch on every request | Nimbus caches the key set; no network in tests | design |
| T10 | Info disclosure | Token or claims logged | not logged by this code; 401/403 banner stores status/path only | review |
| T11 | Config | Firebase mode without a project id, or permit-all in prod | startup fails; preflight script flags `disabled` mode | validator test; scripts/preflight-check.sh |
| T12 | Provisioning | Wrong or stale membership in claims | authoritative `user_memberships` + role assignments; claims derived server-side only; suspend yields empty disabled claims; unique identity per tenant | UserMembershipTest; the Admin SDK publisher is NOT implemented (needs live credentials) |

Residual risks to accept or fix before launch: T5 (revocation latency), T12 (provisioning), JWKS availability (fail closed: no key means no access).

---

# Part 2 (8A part 2, D237-D249): membership-enforced bridge, written BEFORE its code

Part 1 above covers option A with signed custom claims (D230-D232, `opes.security.mode=firebase`). It leaves two residual risks open: **T5** (a suspended
user or a stolen token works until the token expires; no per-request revocation) and **T12** (nothing publishes the custom claims: the Admin SDK adapter
needs live credentials). Part 2 is the threat model of the opt-in hardening that closes both without a live system: with
`opes.security.identity.claim-source=membership` the backend verifies the Firebase ID token itself (JWKS behind an injected port) and reads the D232
membership row on EVERY request; tenant, facilities and roles never travel as claims. It also covers the option B and C adapters, the membership
login-role endpoint, the production start-up guard and offline devices (`OFFLINE_AUTH_PROTOCOL.md`).

Scope: how a request from the SPA or an offline device becomes a `TenantContext`, and who may change that mapping. Out of scope: the legacy
`com.opeshealth.mobileclinic` controllers, the Express server, Firebase/Keycloak console configuration (nothing live was touched), patient-portal accounts
(I5). All tests use RSA keys generated in the test and a fake JWKS fetcher: no real key, no network.

## 2.1 Assets
| # | Asset | Why it matters |
|---|---|---|
| A1 | Patient and clinical records of each tenant | Confidentiality and integrity; isolated by PostgreSQL RLS on `app.tenant_id` |
| A2 | The tenant binding of a request (`TenantContext.tenantId`) | Whoever controls it controls which tenant's rows RLS exposes |
| A3 | Facility scope (`allowedFacilityIds`) | Application-layer isolation between sites of one tenant |
| A4 | Roles and catalogue permissions | Decide writes, exports, role management, control plane |
| A5 | Membership table (`platform.user_memberships`, D232) and its history | The authority for A2-A4 in membership mode; must be tamper-evident |
| A6 | Token signing keys (Google's for Firebase; the exchange secret in option B; Keycloak realm keys in C) | Forgery of any identity |
| A7 | Audit attribution (`actorId`) | Clinical and financial records must name the real actor |
| A8 | Availability of sign-in | A clinic cannot work if authentication is down |

## 2.2 Trust boundaries
| # | Boundary | Trusted side | Untrusted side |
|---|---|---|---|
| B1 | Browser / device -> backend HTTP | Backend | Everything in the request: headers, body, query, the bearer token until verified |
| B2 | Backend -> identity provider key endpoint (JWKS) | The pinned HTTPS endpoint and its TLS chain | The network path, DNS, response size and content |
| B3 | Verified token claims -> tenant binding | Server-side membership table (or a claim signed by an issuer the OWNER controls) | Claims an end user or another Firebase project can influence |
| B4 | Tenant admin -> membership management endpoints | The admin's own tenant, facilities and roles | Any id the admin types (subjects, facility ids, role names, user ids) |
| B5 | Application role `opes_app` -> database | RLS policies, column grants, triggers | Application bugs (SQL built from input, missing tenant binding) |
| B6 | Offline device storage -> sync push | The token presented at push time | Queued operations, client clocks, the device itself |
| B7 | Deployment configuration -> runtime | The reviewed `config/application-prod.yml` + secret manager | Environment overrides, the shipped permit-all default |

## 2.3 STRIDE
Control ids (M..) are referenced by the tests in `IdentityTokenVerifierTest`, `IdentityMembershipTest`, `IdentitySecurityChainTest`. "Mode A/B/C" = the options of `IDENTITY_BRIDGE_DECISION.md`.

### B1/B2/B3: token acceptance
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| M1 | S | Forged token with `alg=none` or an unsigned token | Only `RS256` accepted (allow-list of one), checked before any key lookup; unsecured and HMAC tokens rejected | `algNoneIsRejected`, `hmacSignedWithThePublicKeyIsRejected` |
| M2 | S | Algorithm confusion: HS256 signed with the RSA public key as the secret | Same allow-list; the verifier never builds a MAC verifier from a JWKS key | `hmacSignedWithThePublicKeyIsRejected` |
| M3 | S | `kid` confusion: unknown kid, missing kid, a kid naming an attacker key, a kid of a real key with another key's signature, kid with path/URL characters | Key comes only from the injected `JwksSource` (pinned endpoint); `jku`, `jwk`, `x5u`, `x5c` headers are refused outright; a known kid with a wrong signature fails | `unknownKid...`, `missingKid...`, `kidOfAnotherKey...`, `embeddedJwkHeaderIsRejected` |
| M4 | S | Audience confusion: a valid Google-signed Firebase token minted for ANOTHER Firebase project (anyone can create one) | `aud` must be exactly one value equal to the configured project id AND `iss` must equal `https://securetoken.google.com/<project id>` | `tokenOfAnotherFirebaseProjectIsRejected`, `multipleAudiencesAreRejected` |
| M5 | S | Issuer confusion (Google ID token, service-account token, session cookie issuer) | Exact issuer match; `sub` required, non-blank, at most 128 chars | `wrongIssuerIsRejected`, `missingSubjectIsRejected` |
| M6 | S/T | Expired, not-yet-valid or over-long tokens; replay of a captured token | `exp`, `iat` (and `auth_time`, `nbf` when present) checked against an injected clock with bounded skew (default 60 s, hard maximum 300 s); lifetime `exp - iat` must not exceed 1 h (Firebase's), so the replay window of a stolen token is at most 1 h + skew; revocation does NOT wait for expiry (M12) | `expiredTokenIsRejected`, `tokenIssuedInTheFutureIsRejected`, `overLongLifetimeIsRejected`, `skewIsBoundedAtBothEdges` |
| M7 | T | Oversized or malformed token used to exhaust the parser | Token length capped (8 KiB) before parsing; exactly three segments | `oversizedAndMalformedTokensAreRejected` |
| M8 | D | Flood of random `kid` values forcing a JWKS fetch per request | Unknown-kid refresh is rate limited (at most one fetch per `min-refresh-interval`, default 60 s); response size capped | `unknownKidDoesNotRefetchWithinTheMinimumInterval` |
| M9 | D/S | JWKS endpoint unreachable, or returns garbage | Last good key set is served until `max-stale` (default 24 h), then authentication fails CLOSED (401 for everyone, never permit-all); a malformed response never replaces good keys | `fetchFailureServesLastGoodKeysThenFailsClosed`, `garbageResponseDoesNotReplaceGoodKeys` |
| M10 | S | JWKS fetched from an attacker host (config typo, redirect) | URI must be `https` and its host on an allow-list (`www.googleapis.com` for mode A); the HTTP adapter does not follow redirects | `jwksUriMustBeHttpsOnAnAllowedHost` |
| M11 | I | Error text tells an attacker which check failed, or echoes token content | One fixed 401 problem body for every verification failure, one fixed 403 for every membership failure; the precise reason goes to the log as an enum only (no token, no claims) | `http401And403BodiesAreFixed` |

### B3: tenant, facility and role derivation
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| M12 | E | A suspended user keeps working until the token expires (residual T5 of part 1) | Membership is read from the database on EVERY request (no cache); status must be `active` | `suspendedUsersFailClosedOnTheNextRequest`, chain test `membershipBridgeBindsTheTenantFromTheMembershipOnly` |
| M13 | E | A deprovisioned tenant's users keep working | Tenant status is read with the membership; blocked statuses (default `deprovisioned`; the owner may add `suspended`) fail closed | `deprovisionedTenantFailsClosed` |
| M14 | E/S | Tenant switching: the client names another tenant (`X-Tenant-Id` header, query, body, a self-set profile field, a `tenant_id` custom claim) | In membership mode the tenant comes ONLY from the row keyed by the verified subject; headers and bodies are never read; a `tenant_id` claim that disagrees with the membership is a hard failure (not a silent override) | `tenantHeaderIsIgnored`, `conflictingTenantClaimIsRejected` |
| M15 | E | One subject in two tenants picks the more privileged one | The subject is unique across ALL tenants (D232 index): one identity, one tenant. Multi-tenant staff need a second identity (owner decision) | `subjectCannotBelongToTwoTenants` |
| M16 | E | Missing tenant: a verified token without membership (any Google account can sign in to Firebase) | No membership row = 403; there is no default tenant, no auto-provisioning, no "first user becomes admin" | `verifiedTokenWithoutMembershipIsForbidden`; mode C: `missingTenantClaimFailsClosed` |
| M17 | E | Cross-tenant facility injection: a membership (or a claim) lists a facility id of ANOTHER tenant, or an id that does not exist | Write time: `UserMembershipService` accepts only facility ids of the caller's own tenant (`platform.facilities` under RLS) or `*` (finding F2, fixed here). Authentication: the authenticator again keeps only ids that exist in the membership's OWN tenant, so a row written around the service never widens `TenantContext` | `facilityOfAnotherTenantCannotBeGrantedAndNeverReachesTheContext` |
| M18 | E | Role or scope injection through a claim (stale or wrong custom claims, `realm_access`) | In membership mode NO role, facility or tenant is read from the token; they come from the membership row, restricted to the known login roles | `rolesAndScopeInTheFirebaseTokenAreIgnored` |
| M19 | E | A tenant-issued identity obtains `platform_admin` (control plane, blocker I6) | Membership-sourced roles: honoured only when the membership's tenant equals the configured platform tenant (`opes.security.identity.platform-admin-tenant-id`, unset = never); never grantable through the tenant endpoints. Keycloak tokens: accepted as merged by 6I (D200, no MFA flag); setting the same property strips the role from every other tenant's token | `platformAdminOnlyFromThePlatformTenant`, `platformAdminCanBeRestrictedToThePlatformTenant` |
| M20 | E | MFA claimed without a second factor | `mfaVerified` only from the signed `firebase.sign_in_second_factor` claim (mode A) / `amr` (Keycloak), and only for staff roles | `mfaOnlyFromTheSignedSecondFactorClaim` |

### B4/B5: membership management
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| M21 | E | A non-admin changes login roles; an API key reaches the endpoints | Admin login role required (default deny); routes are product `platform`, which no API key scope maps to | `nonAdminIsForbidden`, `apiKeysCannotReachIdentityRoutes` |
| M22 | E | Privilege escalation by an admin: granting `saas_admin` / `platform_admin`, changing its own roles | Grantable login roles are a closed list (placeholder: `admin`, `clinician`); an admin cannot change its OWN login roles and cannot touch a user whose facility scope exceeds its own (facilities and status keep the D232 guards) | `adminCannotGrantPlatformRoles`, `adminCannotChangeItself`, `facilityScopedAdminCannotTouchWiderUsers` |
| M23 | T/R | History rewritten or deleted to hide a grant; a membership deleted or moved to another tenant | `user_membership_events` (D232) is insert-only for `opes_app` and its trigger also binds the owner; V1230 adds a trigger on `user_memberships`: never deleted, tenant/subject/creation data frozen, version must increase by exactly one; every role change writes its event in the same transaction | `staleVersionIsAConflictAndHistoryIsAppendOnly`, `membershipsCannotBeDeletedOrMoved` |
| M24 | I | Tenant A's admin reads or edits tenant B's users | RLS (enabled + forced) on both tables, read AND write; the pre-tenant lookup policy exposes only the single row matching the verified subject set by the authenticator, SELECT only | `rlsIsolatesLoginRolesReadAndWrite`, `lookupPolicyExposesOnlyTheVerifiedSubject` |
| M26 | T | Lost update between two admins | ONE optimistic `version` shared by status, facility and role changes; a stale version is 409 | `staleVersionIsAConflictAndHistoryIsAppendOnly` |
| M27 | R | The actor of a change is taken from the body | `actor_id` is always the verified `TenantContext.actorId` | covered by every write test |

### B6: offline devices (design only, see `OFFLINE_AUTH_PROTOCOL.md`)
| Id | STRIDE | Threat | Control |
|---|---|---|---|
| M28 | S/R | Queued operations pushed under another user's token; shared tablets | The push is attributed to the user whose token is presented; the client must not merge queues across sign-ins; the queue is bound to the subject that created it and refused by the client otherwise |
| M29 | E | A user suspended while the device was offline pushes on reconnect | OWNER DECISION (D247 amended): the push IS accepted, with a warning, on `POST /api/v1/sync/push` only; every other route is 403; deprovisioned tenant, unknown subject and invalid token still refused; switch `suspended-user-offline-sync=refuse`. Accepted residual R10 |
| M30 | T | Client clock used to defeat token expiry | Token validity uses the SERVER clock only; client timestamps are data, never authorisation |
| M31 | I | Long-lived credential on a lost device | No device secret is introduced; the Firebase refresh token stays in Firebase's own storage; revocation = disable the membership (immediate, server side) plus Firebase session revocation by the owner (runbook) |

### B7: configuration
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| M32 | E | Permit-all (`opes.security.mode` other than keycloak/firebase) reaches production through an env override or a missing overlay | (1) `ProductionSecurityGuard` refuses to start when a production-like Spring profile is active and the mode is neither `keycloak` nor `firebase`; (2) `scripts/preflight-check.sh` fails on it and on a half-configured identity bridge | `permitAllCannotStartUnderAProductionProfile`, `scripts/preflight-selftest.sh` |
| M33 | E | A typo in the bridge settings silently falls back to something weaker | Unknown `claim-source`, exchange outside firebase mode, missing project id, foreign JWKS host, weak exchange secret: startup failure | `unknownClaimSourceFailsStartup`, `membershipBridgeWithoutProjectIdFailsStartup`, `misconfiguredBridgeFailsStartup` |
| M34 | I | Secrets or real keys in the repository or tests | Tests generate RSA keys at run time; no key, token or project id of a real system is committed; the exchange secret (mode B) is read from configuration only and must be at least 32 bytes | review + `exchangeSecretMustBeStrong` |

## 2.4 Residual risks (owner must accept or close)
| # | Risk | Why it remains | Proposed owner action |
|---|---|---|---|
| R1 | A stolen Firebase ID token is usable for up to 1 h (+ skew) from any device | Firebase ID tokens are bearer tokens without `jti` or sender constraint; mode A cannot shorten them | Accept for the trial, or choose mode B (5 min backend token) or DPoP later; disabling the membership cuts it immediately |
| R2 | Trust in Google's signing keys and in whoever administers the Firebase project (can mint tokens for any uid, can add sign-in providers) | Inherent to using Firebase Auth as the identity provider | Restrict Firebase project IAM, enable MFA for staff in Firebase, review enabled sign-in providers (email enumeration protection, no anonymous sign-in) |
| R3 | Every request does one membership query (no cache) | Chosen so that disable/deprovision is immediate | Accept; measure on staging; a cache would add a revocation delay equal to its TTL |
| R4 | The membership table holds no issuer: a deployment has ONE identity provider; changing provider means re-provisioning the subjects | The D232 table is keyed by subject only | Accept for the trial; add an issuer column if two providers must coexist |
| R5 | The first admin of a tenant (and any `platform_admin`) is created by owner SQL (runbook 6b), outside the application audit trail | No tenant admin exists before the first one; the control plane is not in use (I6) | Two-person review of the provisioning ticket (already O8) |
| R6 | `opes_app` can resolve any subject to its tenant by setting the lookup setting | Authentication must resolve a subject before a tenant is known (same shape as the API-key prefix lookup, V1050) | Accept; it exposes one row per known subject and no patient data |
| R7 | Login roles are still the placeholder roles (`admin`, `clinician`); per-facility roles do not exist | Blocker I3 / D144 are owner decisions | Decide I3; catalogue roles can already be assigned per subject |
| R8 | Mode B and mode C adapters are unit-tested but never ran against a real Firebase project or Keycloak realm; mode A never verified a real Google-signed token | Hard limit: no live system, no real keys | A staging proof with a synthetic account is the exit criterion of I1 |
| R9 | Rate limiting of failed authentications is not implemented | No shared store (Redis not built, S8) | Rely on the load balancer / Cloud Armor; revisit with S8 |
| R10 | A suspended user can keep writing through sync push: the server cannot tell when a record was created on the device, and no time limit was decided | Owner decision of 2026-11-14: queued offline work must not be lost | Accepted by the owner. To tighten later: set the switch to `refuse`, add a grace period after suspension, or route such records to the review queue |
| R11 | Suspended tenants (unpaid subscription) are not blocked, only deprovisioned ones | OWNER DECISION of 2026-11-14: staff keep working and are warned; nothing is deleted | Decided. The warning is in `identity/me`; no screen shows it yet |

## 2.5 Findings on the merged part 1 (F1 fixed by the coordinator in #116, D236; F2-F4 fixed here at the coordinator's request)
| # | Finding | Effect | Suggested owner/coordinator action |
|---|---|---|---|
| F1 | `UserMembershipService.claims()` publishes `roles` = the subject's CATALOGUE role assignments (`facility_director`, `senior_doctor`, ...), while `FirebaseJwtConverter.roles()` keeps only the login roles of `KNOWN_ROLES` (`admin`, `clinician`, ...). The two sets do not intersect | In claim mode a correctly provisioned user would arrive with NO login role and every module check (`ctx.roles()`) refuses | Decide what the `roles` claim carries. In membership mode the question does not arise: login roles are the `login_roles` column (V1230) and catalogue roles are read from the database by `PermissionChecker` |
| F2 | `UserMembershipService` validated that the caller can access a facility id but not that the id exists in the tenant | An admin with `*` could store another tenant's facility id or a made-up one; in claim mode it would be published | FIXED here: create and set-facilities refuse an id that is not a facility of the caller's tenant (400 `unknown facility id`); the fixtures of `UserMembershipTest` now seed the facilities they use (no expectation changed) |
| F3 | The claim-mode decoder (`FirebaseTokens.decoder`) fetched the JWKS from `opes.security.firebase-jwks-uri` with no host allow-list | A mistyped or hostile URI would be trusted for keys | FIXED here: `FirebaseTokens.requireTrustedJwksUri` (https, host `www.googleapis.com`, no user-info) fails startup otherwise; one allow-list shared with the membership bridge; preflight checks the same. Spring's own cache/retry of the fetch stays untested (no network in tests) |
| F4 | `scripts/preflight-check.sh` on main required `opes.security.mode=keycloak`, so a correct firebase-mode deployment failed preflight | Option A could not pass the pre-deploy check | Fixed here: keycloak or firebase are accepted, and firebase mode needs a valid project id |
