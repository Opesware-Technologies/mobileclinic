# Native in-app sign-in API (Medicabria mobile) — contract v1

Branch: `feat/native-auth` (backend). Status: v1 implemented and tested (NativeAuthTest, KeycloakNativeBrokerTest).
All bodies JSON (`Content-Type: application/json`). No cookies, no redirects, no web view. Errors are RFC 9457 `application/problem+json`
`{type, title, status, detail, code}`; the app should switch on `code` (stable) and show its own EN/FR text, never `detail`.

Base: `https://<api-host>/api/v1/auth/native`. Feature switch (server): `opes.native-auth.enabled=true` (routes are 404 when off). Keycloak setup: config/keycloak/README.md.

## PKCE binding (all login paths)
Before starting, the app generates `codeVerifier` (43-128 chars, `[A-Za-z0-9-._~]`, 32 random bytes base64url) and sends
`codeChallenge = base64url(SHA-256(codeVerifier))`, `codeChallengeMethod: "S256"`. Tokens are only released at `/token` to the holder of the verifier.

## Flow: identifier + password (+ 2FA)
1. `POST /start` `{identifier, codeChallenge, codeChallengeMethod:"S256"}`
   - `tenant` (optional): the clinic code; REQUIRED to sign in with a staff ID (staff IDs are unique per clinic only; resolved through
     `workforce.staff_login_subject`). Without it a staff ID matches nothing (same uniform answers).
   - `identifier`: email, phone (any format; `6XXXXXXXX` / `237...` / `00237...` normalised to E.164, default country +237) or staff ID.
   - 200 ALWAYS the same shape (anti-enumeration; does not reveal whether the account exists):
     `{flowId, methods:["password"], expiresIn:300}` (passkey sign-in is switched off, see below)
   - 400 `code=invalid_request` only for a missing/oversized field or bad challenge. 429 `code=rate_limited` + `Retry-After` header (seconds).
2. `POST /password` `{flowId, password}` → 200 one of:
   - `{next:"code", code, expiresIn:60}` — done, go to step 4
   - `{next:"otp", flowId}` — ask the 6-digit authenticator code, go to step 3
   - (`otp_enroll` is no longer sent.) 403 `code=second_factor_required` — a staff account (any role other than patient) without a Keycloak OTP:
     it must set up two-step verification through the web sign-in first; the app never enrols a staff authenticator with the password alone.
     403 `code=not_permitted` — saas_admin / admin accounts never sign in through the app.
   - 401 `code=invalid_credentials` (same body for unknown account, wrong password, disabled account; Keycloak-OTP accounts too: the password is checked before `otp` is asked). 429 `code=rate_limited` / `code=locked` + `Retry-After`.
   - 400 `code=flow_invalid` (expired after 5 min, already used, unknown) → restart at /start.
3. `POST /otp` `{flowId, code}` (6 digits) → 200 `{next:"code", code, expiresIn:60}`; 401 `code=invalid_otp` (flow stays usable until attempts run out:
   max 5 per flow, then `flow_invalid`). SMS OTP: not available yet (no provider) — `methods` never contains `sms`.
4. `POST /token` `{code, codeVerifier}` → 200
   `{accessToken, refreshToken, tokenType:"Bearer", expiresIn, refreshExpiresIn, idToken|null}`; 400 `code=invalid_grant` (wrong verifier, expired (60 s), reused).
   Store the refresh token in secure storage (Keychain / Keystore), access token in memory.

## Flow: passkey (WebAuthn / FIDO2), no identifier needed (discoverable credential)
1. `POST /passkey/options` `{codeChallenge, codeChallengeMethod:"S256"}` → 200
   `{flowId, expiresIn:300, publicKey:{challenge, rpId, timeout, userVerification:"required", allowCredentials:[]}}` (WebAuthn `PublicKeyCredentialRequestOptions`, binary fields base64url).
   Pass `publicKey` to the platform API (Android Credential Manager `GetPublicKeyCredentialOption(requestJson)` / iOS `ASAuthorizationPlatformPublicKeyCredentialProvider`).
2. `POST /passkey/verify` `{flowId, credential:{id, rawId, type:"public-key", response:{clientDataJSON, authenticatorData, signature, userHandle}}}`
   (all base64url; this is exactly the JSON Credential Manager returns) → currently ALWAYS 403 `code=method_unavailable` after the assertion is
   verified: issuing tokens needed broker impersonation, removed in the PR #342 security review. 401 `code=invalid_credentials` (unknown/revoked
   credential, bad signature, counter regression). Registering and revoking passkeys still works.

## Refresh / logout
Tokens are issued to the server-side confidential client `medicabria-native-broker`, so refresh/logout go through the broker (no secret in the app):
- `POST /refresh` `{refreshToken}` → same token response as `/token` (refresh token ROTATES: always replace the stored one; a reused one ends the session). 401 `code=invalid_grant` → sign in again.
- `POST /logout` `{refreshToken}` → 204 (always 204, idempotent).

## Signed-in endpoints (Authorization: Bearer <accessToken>; tenant flag `api.mobile_practitioner`; every staff role + patient)
- `GET  /otp/enroll` → `{enrolled:boolean, keycloakOtp:boolean, enrollment:{enrollmentId, secret, otpauthUri, digits, period, algorithm}|null}` (a fresh pending secret, valid 5 min, when not enrolled)
- `POST /otp/enroll` `{enrollmentId, code}` → 201 `{enrolled:true}`; 400 `invalid_otp`; 409 already enrolled.
- `POST /passkeys/register/options` `{}` → `{registrationId, expiresIn:300, publicKey:<PublicKeyCredentialCreationOptions JSON: rp{id,name}, user{id,name,displayName}, challenge, pubKeyCredParams[-7,-257], authenticatorSelection{residentKey:"required", userVerification:"required"}, excludeCredentials, attestation:"none", timeout}>}`
- `POST /passkeys/register/verify` `{registrationId, name, credential:{id, rawId, type:"public-key", response:{clientDataJSON, attestationObject, transports?}}}` → 201 Passkey
- `GET  /passkeys` → `{items:[Passkey]}`; Passkey = `{id, name, createdAt, lastUsedAt|null, transports:[...], version}`
- `POST /passkeys/{id}/revoke` header `If-Match: <version>` → 200 `{status:"revoked"}`; 412 on stale version; 404 unknown/other user.

## RP / origins (server config)
`opes.native-auth.webauthn.rp-id` (default `medicabria.com`); allowed origins: `https://<rpId>` (iOS associated domain `webcredentials:medicabria.com`)
and `android:apk-key-hash:<base64url SHA-256 of signing cert>` from `opes.native-auth.webauthn.android-apk-key-hashes`.
Android needs `/.well-known/assetlinks.json` with `delegate_permission/common.get_login_creds`; iOS needs `apple-app-site-association` `webcredentials`.

## Notes for the app
- Staff ID: case-insensitive, with or without the dash (`pharm000123` = `PHARM-000123`). Phone: `6XXXXXXXX`, `+237 6XX...`, `00237...` all work.
- Patients without 2FA get `next:"code"` straight after the password; every other role must pass a second factor (enrolled on first sign-in if missing).
- `otp` allows 5 attempts per flow; 5 failed attempts per identifier in 15 min lock it for the rest of the window (`code=locked`, `Retry-After`).
- Flows and codes live in the memory of one API instance (single replica today); after a deploy/restart the app just restarts at `/start` on `flow_invalid`.
- Passkey registration needs `api.mobile_practitioner` ON for the tenant (signed-in routes); passkey sign-in itself is public.
- Sign-in errors never say which part was wrong; show one generic message.
