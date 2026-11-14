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
