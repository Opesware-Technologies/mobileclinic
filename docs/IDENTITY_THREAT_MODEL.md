# Identity and access bridge: threat model (8A, written BEFORE the code)

Scope: how a request from the React SPA (Firebase Auth sign-in) or an offline device becomes a `TenantContext` in the Java backend, and who may manage
that mapping. Out of scope: the legacy `com.opeshealth.mobileclinic` controllers, the Express server, Firebase/Keycloak console configuration (nothing live
was touched), patient-portal accounts (I5). Companion documents: `IDENTITY_BRIDGE_DECISION.md` (options A/B/C, owner decision), `OFFLINE_AUTH_PROTOCOL.md`.

Method: assets, trust boundaries, STRIDE per boundary, then the test that proves each control (all in `src/test/java/com/opeshealth/platform/Identity*Test.java`,
synthetic RSA keys generated in the test, JWKS behind a fake port, no network) and the residual risks the owner must accept or close.

## 1. Assets
| # | Asset | Why it matters |
|---|---|---|
| A1 | Patient and clinical records of each tenant | Confidentiality and integrity; isolated by PostgreSQL RLS on `app.tenant_id` |
| A2 | The tenant binding of a request (`TenantContext.tenantId`) | Whoever controls it controls which tenant's rows RLS exposes |
| A3 | Facility scope (`allowedFacilityIds`) | Application-layer isolation between sites of one tenant |
| A4 | Roles and catalogue permissions | Decide writes, exports, role management, control plane |
| A5 | Membership table and its history | The authority for A2-A4 in membership mode; must be tamper-evident |
| A6 | Token signing keys (Google's for Firebase; the exchange secret in option B; Keycloak realm keys in C) | Forgery of any identity |
| A7 | Audit attribution (`actorId`) | Clinical and financial records must name the real actor |
| A8 | Availability of sign-in | A clinic cannot work if authentication is down |

## 2. Trust boundaries
| # | Boundary | Trusted side | Untrusted side |
|---|---|---|---|
| B1 | Browser / device -> backend HTTP | Backend | Everything in the request: headers, body, query, the bearer token until verified |
| B2 | Backend -> identity provider key endpoint (JWKS) | The pinned HTTPS endpoint and its TLS chain | The network path, DNS, response size and content |
| B3 | Verified token claims -> tenant binding | Server-side membership table (or a claim signed by an issuer the OWNER controls) | Claims an end user or another Firebase project can influence |
| B4 | Tenant admin -> membership management endpoints | The admin's own tenant, facilities and roles | Any id the admin types (subjects, facility ids, role names, user ids) |
| B5 | Application role `opes_app` -> database | RLS policies, column grants, triggers | Application bugs (SQL built from input, missing tenant binding) |
| B6 | Offline device storage -> sync push | The token presented at push time | Queued operations, client clocks, the device itself |
| B7 | Deployment configuration -> runtime | The reviewed `config/application-prod.yml` + secret manager | Environment overrides, the shipped permit-all default |

## 3. STRIDE
Control ids are referenced by the tests. "Mode A/B/C" = the options of `IDENTITY_BRIDGE_DECISION.md`.

### B1/B2/B3: token acceptance
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| T1 | S | Forged token with `alg=none` or an unsigned token | Only `RS256` accepted (allow-list of one), checked before any key lookup; unsecured and HMAC tokens rejected | `algNoneIsRejected`, `hmacSignedWithThePublicKeyIsRejected` |
| T2 | S | Algorithm confusion: HS256 signed with the RSA public key as the secret | Same allow-list; the verifier never builds a MAC verifier from a JWKS key | `hmacSignedWithThePublicKeyIsRejected` |
| T3 | S | `kid` confusion: unknown kid, missing kid, a kid naming an attacker key, a kid of a real key with another key's signature, kid with path/URL characters | Key comes only from the injected `JwksSource` (pinned endpoint); `jku`, `jwk`, `x5u`, `x5c` headers are refused outright; a known kid with a wrong signature fails | `unknownKid...`, `missingKid...`, `kidOfAnotherKey...`, `embeddedJwkHeaderIsRejected` |
| T4 | S | Audience confusion: a valid Google-signed Firebase token minted for ANOTHER Firebase project (anyone can create one) | `aud` must be exactly one value equal to the configured project id AND `iss` must equal `https://securetoken.google.com/<project id>` | `tokenOfAnotherFirebaseProjectIsRejected`, `multipleAudiencesAreRejected` |
| T5 | S | Issuer confusion (Google ID token, service-account token, session cookie issuer) | Exact issuer match; `sub` required, non-blank, at most 128 chars | `wrongIssuerIsRejected`, `missingSubjectIsRejected` |
| T6 | S/T | Expired, not-yet-valid or over-long tokens; replay of a captured token | `exp`, `iat` (and `auth_time`, `nbf` when present) checked against an injected clock with bounded skew (default 60 s, hard maximum 300 s); lifetime `exp - iat` must not exceed 1 h (Firebase's), so the replay window of a stolen token is at most 1 h + skew; revocation does NOT wait for expiry (T12) | `expiredTokenIsRejected`, `tokenIssuedInTheFutureIsRejected`, `overLongLifetimeIsRejected`, `skewIsBoundedAtBothEdges` |
| T7 | T | Oversized or malformed token used to exhaust the parser | Token length capped (8 KiB) before parsing; exactly three segments | `oversizedAndMalformedTokensAreRejected` |
| T8 | D | Flood of random `kid` values forcing a JWKS fetch per request | Unknown-kid refresh is rate limited (at most one fetch per `min-refresh-interval`, default 60 s); response size capped | `unknownKidDoesNotRefetchWithinTheMinimumInterval` |
| T9 | D/S | JWKS endpoint unreachable, or returns garbage | Last good key set is served until `max-stale` (default 24 h), then authentication fails CLOSED (401 for everyone, never permit-all); a malformed response never replaces good keys | `fetchFailureServesLastGoodKeysThenFailsClosed`, `garbageResponseDoesNotReplaceGoodKeys` |
| T10 | S | JWKS fetched from an attacker host (config typo, redirect) | URI must be `https` and its host on an allow-list (`www.googleapis.com` for mode A); the HTTP adapter does not follow redirects | `jwksUriMustBeHttpsOnAnAllowedHost` |
| T11 | I | Error text tells an attacker which check failed, or echoes token content | One fixed 401 problem body for every verification failure, one fixed 403 for every membership failure; the precise reason goes to the log as an enum only (no token, no claims) | `http401And403BodiesAreFixed` |

### B3: tenant, facility and role derivation
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| T12 | E | A disabled or suspended user keeps working until the token expires | Membership is read from the database on EVERY request (no cache); status must be `active` | `disabledAndSuspendedUsersFailClosed`, `disableTakesEffectOnTheNextRequest` |
| T13 | E | A deprovisioned tenant's users keep working | Tenant status is read with the membership; blocked statuses (default `deprovisioned`; the owner may add `suspended`) fail closed | `deprovisionedTenantFailsClosed` |
| T14 | E/S | Tenant switching: the client names another tenant (`X-Tenant-Id` header, query, body, a self-set profile field, a `tenant_id` custom claim) | In membership mode the tenant comes ONLY from the row keyed by the verified `(issuer, subject)`; headers and bodies are never read; a `tenant_id` claim that disagrees with the membership is a hard failure (not a silent override) | `tenantHeaderIsIgnored`, `conflictingTenantClaimIsRejected` |
| T15 | E | One subject in two tenants picks the more privileged one | `(issuer, subject)` is unique across ALL tenants: one identity, one tenant. Multi-tenant staff need a second identity (owner decision) | `subjectCannotBelongToTwoTenants` |
| T16 | E | Missing tenant: a verified token without membership (any Google account can sign in to Firebase) | No membership row = 403; there is no default tenant, no auto-provisioning, no "first user becomes admin" | `verifiedTokenWithoutMembershipIsForbidden`; mode C: `missingTenantClaimFailsClosed` |
| T17 | E | Cross-tenant facility injection: a membership (or a claim) lists a facility id of ANOTHER tenant, or an id that does not exist | Facility ids are validated against `platform.facilities` of the SAME tenant at write time (RLS) and filtered again at resolution time; unknown ids never reach `TenantContext` | `facilityOfAnotherTenantCannotBeGranted`, `staleFacilityIdIsDroppedAtResolution` |
| T18 | E | Role injection through a claim (`role: admin` custom claim, `realm_access`) in mode A | Mode A reads NO role from the token; roles come from the membership row, restricted to the known login roles; unknown roles are dropped | `rolesInTheFirebaseTokenAreIgnored` |
| T19 | E | A tenant-issued identity obtains `platform_admin` (control plane, blocker I6) | Membership-sourced roles: honoured only when the membership's tenant equals the configured platform tenant (`opes.security.identity.platform-admin-tenant-id`, unset = never); never grantable through the tenant endpoints. Keycloak tokens: accepted as merged by 6I (D200, no MFA flag); setting the same property strips the role from every other tenant's token | `platformAdminOnlyFromThePlatformTenant`, `platformAdminCanBeRestrictedToThePlatformTenant` |
| T20 | E | MFA claimed without a second factor | `mfaVerified` only from the signed `firebase.sign_in_second_factor` claim (mode A) / `amr` (Keycloak), and only for staff roles | `mfaOnlyFromTheSignedSecondFactorClaim` |

### B4/B5: membership management
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| T21 | E | A non-admin manages users; an API key reaches the endpoints | Admin login role required (default deny); routes are product `platform`, which no API key scope maps to | `nonAdminIsForbidden`, `apiKeysCannotReachIdentityRoutes` |
| T22 | E | Privilege escalation by an admin: granting `saas_admin` / `platform_admin`, widening its own scope, re-enabling itself | Grantable login roles are a closed list (placeholder: `admin`, `clinician`); an admin cannot change its OWN membership; it can only hand out facilities it can access itself (`*` needs `*`), and cannot touch a user whose scope exceeds its own | `adminCannotGrantPlatformRoles`, `adminCannotChangeItself`, `facilityScopedAdminCannotWidenScope` |
| T23 | T/R | History rewritten or deleted to hide a grant | `identity_membership_events` is insert-only for `opes_app` and UPDATE/DELETE raise a trigger error even for the owner; user rows are never deleted (no DELETE grant); every state change writes its event in the same transaction | `historyIsAppendOnlyEvenForTheOwner`, `usersCannotBeDeleted` |
| T24 | I | Tenant A's admin lists or edits tenant B's users | RLS (enabled + forced) on both tables, read AND write; the pre-tenant lookup policy exposes only the single row matching the verified issuer and subject set by the authenticator | `rlsIsolatesMembershipReadAndWrite`, `lookupPolicyExposesOnlyTheVerifiedSubject` |
| T25 | I | Subject enumeration: creating a user reveals that a subject exists in another tenant | Accepted residual (R4): the conflict answer is a generic 409 with no tenant information | `duplicateSubjectAnswersGeneric409` |
| T26 | T | Lost update between two admins | Optimistic `version` required on every change; a stale version is 409 | `staleVersionIsAConflict` |
| T27 | R | The actor of a change is taken from the body | `actor_id` is always the verified `TenantContext.actorId` | covered by every write test |

### B6: offline devices (design only, see `OFFLINE_AUTH_PROTOCOL.md`)
| Id | STRIDE | Threat | Control |
|---|---|---|---|
| T28 | S/R | Queued operations pushed under another user's token; shared tablets | The push is attributed to the user whose token is presented; the client must not merge queues across sign-ins; the queue is bound to the subject that created it and refused by the client otherwise |
| T29 | E | A user disabled while the device was offline pushes on reconnect | Membership is checked at push time: the push is refused (403) and nothing is applied; the queue stays on the device for a supervisor (owner decision O-1 of the protocol) |
| T30 | T | Client clock used to defeat token expiry | Token validity uses the SERVER clock only; client timestamps are data, never authorisation |
| T31 | I | Long-lived credential on a lost device | No device secret is introduced; the Firebase refresh token stays in Firebase's own storage; revocation = disable the membership (immediate, server side) plus Firebase session revocation by the owner (runbook) |

### B7: configuration
| Id | STRIDE | Threat | Control | Test |
|---|---|---|---|---|
| T32 | E | Permit-all (`opes.security.mode` != keycloak) reaches production through an env override or a missing overlay | (1) `ProductionSecurityGuard` refuses to start when a production-like Spring profile is active and the mode is not `keycloak`; (2) `scripts/preflight-check.sh` fails on it and on an unknown or half-configured identity provider | `permitAllCannotStartUnderAProductionProfile`, `scripts/preflight-selftest.sh` |
| T33 | E | Unknown `identity.provider` value silently falls back to something weaker | Unknown value = startup failure; a provider whose required settings are missing = startup failure | `unknownProviderFailsStartup`, `firebaseProviderWithoutProjectIdFailsStartup` |
| T34 | I | Secrets or real keys in the repository or tests | Tests generate RSA keys at run time; no key, token or project id of a real system is committed; the exchange secret (mode B) is read from configuration only and must be at least 32 bytes | review + `exchangeSecretMustBeStrong` |

## 4. Residual risks (owner must accept or close)
| # | Risk | Why it remains | Proposed owner action |
|---|---|---|---|
| R1 | A stolen Firebase ID token is usable for up to 1 h (+ skew) from any device | Firebase ID tokens are bearer tokens without `jti` or sender constraint; mode A cannot shorten them | Accept for the trial, or choose mode B (5 min backend token) or DPoP later; disabling the membership cuts it immediately |
| R2 | Trust in Google's signing keys and in whoever administers the Firebase project (can mint tokens for any uid, can add sign-in providers) | Inherent to using Firebase Auth as the identity provider | Restrict Firebase project IAM, enable MFA for staff in Firebase, review enabled sign-in providers (email enumeration protection, no anonymous sign-in) |
| R3 | Every request does one membership query (no cache) | Chosen so that disable/deprovision is immediate | Accept; measure on staging; a cache would add a revocation delay equal to its TTL |
| R4 | Creating a user reveals (by a 409) that a subject is already registered somewhere | `(issuer, subject)` must be globally unique to prevent T15 | Accept; Firebase uids are not secrets and the answer carries no tenant |
| R5 | The first admin of a tenant is created by owner SQL (runbook), outside the application audit trail | No tenant admin exists before the first one; the control plane is not in use (I6) | Two-person review of the provisioning ticket (already O8) |
| R6 | `opes_app` can resolve any `(issuer, subject)` to its tenant by setting the lookup settings | Authentication must resolve a subject before a tenant is known (same shape as the API-key prefix lookup, V1050) | Accept; it exposes one row per known subject and no patient data |
| R7 | Membership login roles are still the placeholder roles (`admin`, `clinician`); per-facility roles do not exist | Blocker I3 / D144 are owner decisions | Decide I3; catalogue roles can already be assigned per subject |
| R8 | Mode B and mode C adapters are unit-tested but never ran against a real Firebase project or Keycloak realm; mode A never verified a real Google-signed token | Hard limit: no live system, no real keys | A staging proof with a synthetic account is the exit criterion of I1 |
| R9 | Rate limiting of failed authentications is not implemented | No shared store (Redis not built, S8) | Rely on the load balancer / Cloud Armor; revisit with S8 |
| R10 | Offline: operations queued by a user who is later disabled are refused at push and stay on the device | Accepting them would let a revoked user write; discarding them may lose clinical data | Owner decision O-1 in `OFFLINE_AUTH_PROTOCOL.md` (supervisor re-submission) |
| R11 | Suspended tenants (unpaid subscription) are NOT blocked by default, only deprovisioned ones | Locking a clinic out of patient records is a clinical-risk decision that was not invented here | Owner sets `opes.security.identity.blocked-tenant-statuses` |
