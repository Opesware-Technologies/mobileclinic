# Mobile App Links / Universal Links (S-05)

The Medicabria mobile app signs in with the Keycloak client `medicabria-mobile` whose ONLY redirect URI is
`https://<OPES_DOMAIN>/app/auth` (authorization code + PKCE). The OS hands this URL to the app only when the domain proves the
association, so no other app can intercept the authorization response (RFC 8252 section 7.2). The custom schemes
`medicabria://auth` and `com.opeshealth.medicabria:/oauthredirect` are no longer accepted.

Serve these two files from the public web origin (reverse proxy / static hosting; the web app itself is not changed):

| URL | File | Content-Type |
| --- | --- | --- |
| `https://<OPES_DOMAIN>/.well-known/assetlinks.json` | `.well-known/assetlinks.json` | `application/json` |
| `https://<OPES_DOMAIN>/.well-known/apple-app-site-association` | `.well-known/apple-app-site-association` (no extension) | `application/json` |

Fill in before go-live:
- Android: the SHA-256 currently in `sha256_cert_fingerprints` is the **EAS internal-distribution keystore** (the APKs built by EAS
  today). When publishing to Google Play, ADD the Play App Signing certificate SHA-256 (Play Console > App integrity) as a second
  entry in the same array; keep the EAS one while internal builds are in use.
- iOS: **PENDING OWNER (Apple Team ID).** `apple-app-site-association` still contains `REPLACE_WITH_TEAM_ID`. Do NOT serve this file
  until the owner fills in the Apple Developer Team ID. The app declares `associatedDomains: applinks:<host>` (mobile/app.config.ts).

Requirements: HTTPS with a valid certificate, no redirects on these two URLs, HTTP 200. `/app/auth` itself may return any page
(it is only reached by a browser when the app is not installed; it should say "open the Medicabria app").

Verify: `adb shell pm get-app-links com.opeshealth.medicabria` (state `verified`); on iOS, Settings > Developer > Universal Links diagnostics.
Development builds against a local Keycloak need their own redirect URI on a separate dev client, never on the production client.

## Passkeys (native sign-in)

The `delegate_permission/common.get_login_creds` relation (and `webcredentials`) only matters once native sign-in (#342) is enabled;
until then it is harmless.

The app signs in with passkeys for the relying party `opes.native-auth.webauthn.rp-id` (default `medicabria.com`):
- iOS: the app declares `webcredentials:<host>` (mobile/app.config.ts); `apple-app-site-association` must contain
  `"webcredentials": { "apps": ["<TEAM_ID>.com.opeshealth.medicabria"] }` next to `applinks`.
- Android: `assetlinks.json` must list BOTH relations for the app's statement:
  `"relation": ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"]`, and the server's
  `opes.native-auth.webauthn.android-apk-key-hashes` must hold the base64url SHA-256 of the same signing certificates.
