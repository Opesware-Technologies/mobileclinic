# Medicabria mobile app

Expo (SDK 58) · React Native 0.88 · TypeScript (strict) · Expo Router. One app with two experiences, picked from the Keycloak realm roles:

- **Practitioner**: `triage_nurse`, `clinician`, `pharmacist`, `lab_technician`, `radiographer`, `cashier`, `admin`, `saas_admin`, `platform_admin`.
- **Patient**: `patient`. Data comes from the patient-portal endpoints, which only return records linked to the signed-in account.

The server is always the authority. The app hides screens a role cannot use (`src/auth/roles.ts` mirrors
`src/test/resources/authz/expected-roles.json`), but a 403 from the server still shows the "Not authorised" state.

*Medicabria · Developed by Opes Health Systems*

## Run it

```bash
cd mobile
npm ci
npx expo start            # press a / i, or scan the QR code with Expo Go
npx expo start --dev-client   # with a development build (needed for Face ID / SecureStore biometrics)
```

Demo mode shows synthetic data without a server. It is used for screenshots and is never enabled in store builds:

```bash
EXPO_PUBLIC_DEMO=1 npx expo start --web     # add ?demoRole=clinician|triage_nurse|pharmacist|lab_technician|patient
```

Checks:

```bash
npx tsc --noEmit && npx jest && npx eslint . && npx expo-doctor
npx expo export --platform web      # bundling sanity check
npx expo prebuild --no-install      # native project generation check (do not commit ios/ android/)
```

`mobile/` has its own `package.json`. It is excluded from the web build, the root `tsconfig.json`, vitest and the root ESLint config.
API contract types come from `../src/api/generated/opes-v1.d.ts` as a type-only import.

## Environment

| Variable | Default |
|---|---|
| `EXPO_PUBLIC_API_BASE_URL` | `https://medicabria.com` |
| `EXPO_PUBLIC_KEYCLOAK_ISSUER` | `https://medicabria.com/auth/realms/opes` |
| `EXPO_PUBLIC_KEYCLOAK_CLIENT_ID` | `medicabria-mobile` |
| `EXPO_PUBLIC_DEMO` | unset (`1` = synthetic demo data) |

These values are inlined at build time and none of them is a secret. The EAS profiles in `eas.json` set them.

## EAS builds

```bash
npm i -g eas-cli && eas login
eas build:configure                         # once: links the project (adds extra.eas.projectId)
eas build -p android --profile preview      # installable APK for testers
eas build -p android --profile production   # AAB for Google Play
eas build -p ios --profile development      # dev client for simulators/devices
eas build -p ios --profile production       # App Store / TestFlight
eas submit -p android|ios --profile production
```

The `preview` profile is the installable live build: an APK pointed at `https://medicabria.com` (API) and
`https://medicabria.com/auth/realms/opes` (Keycloak client `medicabria-mobile`), signed with the EAS keystore whose SHA-256 is in
`deploy/mobile-app-links/.well-known/assetlinks.json`, so the website sign-in link returns to the app.

## Local Android build (no Expo account)

Needs JDK 17 or 21 (`JAVA_HOME`) and the Android SDK (Android Studio, or the command-line tools with `platform-tools`,
`platforms;android-<compileSdk>`, `build-tools;<version>` and the NDK version that `expo prebuild` asks for), with `ANDROID_HOME`
pointing at it (Windows default `%LOCALAPPDATA%\Android\Sdk`).

```bash
# same live values as the preview profile (also the defaults in app.config.ts / src/config.ts)
export EXPO_PUBLIC_API_BASE_URL=https://medicabria.com
export EXPO_PUBLIC_KEYCLOAK_ISSUER=https://medicabria.com/auth/realms/opes
export EXPO_PUBLIC_BROWSER_SIGNIN=1
npx expo prebuild --platform android --clean   # generates android/ (never committed)
cd android && ./gradlew assembleRelease         # android/app/build/outputs/apk/release/app-release.apk
```

Without a release keystore configured in `android/app/build.gradle`, the generated project signs `assembleRelease` with the debug key.
Such an APK installs and works with the in-app sign-in form, but its certificate is not in `assetlinks.json`, so Android does not verify the
`https://<host>/app/auth` App Link: the optional "Sign in with the Medicabria website" link then ends in the browser instead of the app,
and passkeys are not offered. Use the EAS `preview` APK for that path.

## Keycloak client

The realm export (`config/keycloak/opes-realm-export.json`) contains the public client **`medicabria-mobile`**:
- public client: no secret (RFC 8252 native app)
- standard flow only, with PKCE `S256`; implicit flow and direct access grants are off
- ONE redirect URI, the claimed https URL `https://<OPES_DOMAIN>/app/auth` (Android App Links / iOS Universal Links; association files
  in `deploy/mobile-app-links/`). The custom-scheme redirects were removed (S-05): another app could register `medicabria://`.
- `fullScopeAllowed=false` with explicit realm-role scope mappings (all app roles; not `fhir_partner`, not `offline_access`)
- refresh-token rotation with reuse detection (realm `revokeRefreshToken=true`, `refreshTokenMaxReuse=0`): every refresh returns a new
  refresh token, and presenting an old one ends the session
- lifetimes: access token 5 min, client session idle 30 min, max 10 h (one shift); the app auto-locks after 5 min idle by default
- default client scope `opes-tenant`, which supplies the `opes-api` audience mapper, `tenant_id`, `allowed_facility_ids`, realm roles and `amr`. This matches the SPA client `opes-web`.

`KeycloakRealmImportTest` asserts these settings. On an existing realm, create the same client by hand or re-import it.

## Releases: versions, OTA updates and store builds

- **Version** `APP_VERSION` in `app.config.ts` (semantic, started at 1.0.0). **Build numbers** are kept by EAS (`appVersionSource: remote`,
  `autoIncrement` on preview/production builds); never edit them by hand.
- **Runtime version** = `{ policy: 'fingerprint' }`: a hash of the native project. An OTA update reaches only builds with exactly the same
  native code, so it can never load JS that needs a native module the build lacks. Chosen over `appVersion` because it cannot be
  forgotten. `fingerprint.config.js` = Expo's default "balanced" skips + the `extra` section (JS-only values and the release notes), so a
  version bump or new notes do not change the runtime.
- **Channels**: each EAS build profile has its channel (`development`, `preview`, `production` in eas.json); publish to the branch of the
  same name.
- **In the app** (`src/release/`): checks on launch and on return to foreground (at most every 30 min; About > Check for updates forces
  it), downloads in the background, then shows "Update ready — Restart to update" with the notes. Restart now or Later (snoozed 4 h).
  The banner is hidden while any form has unsaved input (`useDraft` / `useUnsavedGuard`) and Restart is held while offline writes are
  replaying or waiting to send. Nothing ever reloads by itself (`checkAutomatically: NEVER`). After an update applied, What's new opens once.
- **Release notes**: `CHANGELOG.md` (Keep a Changelog, English + Français per release) -> `npm run release:notes` regenerates
  `src/release/notes.ts` (a test fails if it is stale). The latest entry is also embedded in the update manifest (`extra.release`).

**When OTA is allowed** (JS, styles, strings, images, new screens using existing native modules):

```bash
npm run release:update -- --notes "Faster patient search" --notes-fr "Recherche de patients plus rapide" --private-key-path ~/medicabria-ota/private-key.pem [--channel production] [--dry-run]
```

It bumps the patch version, prepends the changelog entry, regenerates the notes and runs
`eas update --branch <channel> --message "<version>: <notes>" --private-key-path <key>`. Commit the four changed files afterwards.

**OTA code signing: currently OFF.** EAS Update code signing requires the EAS Production (or Enterprise) plan; on the current
Starter plan signed updates are refused, so `updates.codeSigningCertificate`/`codeSigningMetadata` are removed from app.config.ts and
updates are published **unsigned**.
- Without signing, anyone who controls the Expo account can push code to every installed app: the Expo account **must have 2FA** enabled
  (and as few members as possible).
- `release:update` publishes unsigned when no key is given and prints a loud warning; `--private-key-path <file>` / `OTA_PRIVATE_KEY_PATH`
  still work for when signing is back.
- The public certificate stays in `certs/certificate.pem` (CN "Medicabria OTA"); the private key stays with the owner, outside the repo
  (`keys/`, `*.key`, `private-key.pem` are git-ignored).
- **Before a Play Store launch, signing must be re-enabled** (requires the Production plan): restore
  `codeSigningCertificate: './certs/certificate.pem'` and `codeSigningMetadata: { keyid: 'main', alg: 'rsa-v1_5-sha256' }`, which changes the
  fingerprint, so a new store build is required, then pass `--private-key-path` on every `eas update`.

**A new store build is required** (minor/major version bump, `eas build`, store review) for anything native: adding/upgrading a package
with native code, an Expo SDK upgrade, config plugins, permissions, `ios`/`android` sections of app.config.ts (icons, associated domains,
intent filters), splash screen. Check with `npx expo-updates fingerprint:generate` (or `eas fingerprint:compare`): a changed fingerprint
means the update would reach no installed build.

## Sign-in and biometric unlock

1. **Sign-in is native, in the app** (no browser): `app/login.tsx` + `src/auth/native/`. One field takes a phone number (country code
   picker, Cameroon +237 by default; `6XXXXXXXX`, `237…`, `00237…` and `+…` are normalised to E.164), a staff ID or an email; a chip
   shows the detected type. Password with show/hide, or **Sign in with passkey** (`react-native-passkeys` 0.4.2, discoverable credential,
   no identifier). When the server asks, a 6-digit authenticator code (one input behind six boxes: auto-advance, paste, iOS/Android
   one-time-code autofill) or first-time 2FA enrolment (QR + manual key). It talks to the broker `POST /api/v1/auth/native/*`
   (start, password, otp, passkey/options, passkey/verify, token, refresh, logout) with PKCE S256; errors are mapped from the problem
   `code` to generic EN/FR text ("Check your details and try again"; rate limit / lockout show the Retry-After wait). Tokens go to the
   same session manager (`src/auth/session.ts`); refresh and revoke are routed to whoever issued the refresh token
   (`src/auth/native/routing.ts`: broker by default, Keycloak when the token's `azp` is `medicabria-mobile`).
   - Passkeys need `webcredentials:<host>` (iOS, set in app.config.ts) and `delegate_permission/common.get_login_creds` in
     `/.well-known/assetlinks.json` (Android); see `deploy/mobile-app-links/README.md`.
   - **Hidden fallback**: the previous Keycloak browser flow (authorization code + PKCE, claimed https redirect) is kept in
     `src/auth/native/BrowserSignIn.tsx` and only shown with `EXPO_PUBLIC_BROWSER_SIGNIN=1` (off by default).
2. **Tokens**: access and ID tokens are kept in memory only. The refresh token is written to `expo-secure-store` only when the user turns on
   **Unlock with fingerprint / Face ID** (Settings). It is stored with `requireAuthentication: true` (iOS Keychain access control or an
   Android Keystore key bound to user authentication) and `WHEN_UNLOCKED_THIS_DEVICE_ONLY`. Reading it therefore needs a fresh biometric
   check or device passcode. Where the store cannot bind to biometrics, the app shows an explicit `expo-local-authentication` prompt first.
3. **Unlock** releases the refresh token locally. The app then refreshes it with the broker (or Keycloak for fallback sessions), so the server still validates the session, and a
   revoked or expired session sends the user back to a full sign-in. Biometrics never replace server authentication.
4. **Auto-lock** happens after inactivity (1, 2, 5, 10 or 15 minutes; default 5) and whenever the app goes to the background. Locking drops
   the access token. Without biometrics, a lock means a full sign-in.
5. **Sign out / Switch user** removes the push registration on the server, invalidates the OS push token on the device, revokes the
   refresh token at Keycloak (`/protocol/openid-connect/revoke`, which ends the SSO session) and wipes SecureStore and the read cache.
   From the **lock screen**, tokens are not in memory: the biometric prompt releases the stored refresh token, the app exchanges it once
   (to remove the push registration with a valid token) and revokes the rotated token. If the prompt is cancelled, the session ends on
   the device only; the server session expires by its idle timeout and the push registration moves to the next user who registers the
   device (the server keeps one user per push token / device id).
6. **Every end of session** (lock, auto-lock, background, refresh failure, sign-out, cold start) clears the in-memory query cache and
   deletes the persisted cache and its key (`src/auth/sessionGuard.ts`). A sign-in by a different user wipes again.
7. **Unsynced clinical writes** are never part of that wipe: they stay encrypted under a key per user and replay only under that user's
   token. Switch user shows how many are pending and asks whether to keep them for the next sign-in or discard them permanently
   (discard destroys the entry and its key).

## Screen privacy

Screenshots and screen recording are blocked (`expo-screen-capture`: Android `FLAG_SECURE`, iOS capture blanking) on every route except
an allow-list without patient data (`login`, `lock`, `about`, `settings`; `src/auth/privacy.ts`). New screens are protected by default.
When the app is not active (iOS `inactive` happens before the app-switcher snapshot), an opaque cover hides the UI.

## Certificate pinning and root / jailbreak detection (stance)

- **No certificate pinning.** TLS uses the platform trust store. Pinning to the issuing CA or leaf would brick every installed app on an
  unplanned certificate rotation (Let's Encrypt / cloud LB), and the threat it addresses (a user-installed or MDM CA) is out of scope for
  managed clinic devices. Android release builds do not trust user-added CAs (default network security config, API 24+). Revisit if a
  deployment requires it, with at least two backup pins and a remote kill switch.
- **No root / jailbreak detection.** Client-side checks are bypassable and give false assurance. The defenses are server-side: short
  access tokens, refresh-token rotation with reuse detection, every request authorised with RLS, biometric-bound refresh token storage,
  `allowBackup=false`, encrypted storage with keys in Keystore / Keychain. Managed devices should use MDM compliance policies instead.
- Identifiers: Idempotency-Keys and the per-install device id are CSPRNG UUIDs (`expo-crypto`); no `Math.random` in security paths.

## Offline

**Encryption at rest**: everything the app writes to AsyncStorage (the persisted query cache, which holds patient data, and the offline
write queue) is encrypted with AES-256-GCM (`@noble/ciphers`). The 256-bit key is random per install and kept in `expo-secure-store`
(`WHEN_UNLOCKED_THIS_DEVICE_ONLY`, never backed up). Each value has its own random 96-bit nonce and uses the storage key name as associated
data, so a tampered or moved blob reads as absent. The read cache has its own key, deleted at every end of session; the write queue has one
key per user, deleted only when that user's unsent writes are explicitly discarded, so any copy taken earlier can no longer be read.


- Reads: the TanStack Query cache is persisted to encrypted AsyncStorage (24 h maximum age, bound to the signed-in user, wiped at every lock and sign-out). Offline,
  the last data is shown read-only with an "Offline" note.
- Writes (triage/vitals `POST nursing/preconsults`, eMAR `POST …/administer`): if the device is offline or the request fails transiently
  (network, 5xx, 429), the write is queued **per user** with its original `Idempotency-Key` and replayed when the device is back online.
  Refusals (400/403/409/412/422) are shown on the Sync status screen with the server's RFC 9457 detail, where the user can retry or
  discard them. A 401 triggers one token refresh; 403 shows "Not authorised"; 409/412 show "Changed by someone else".

## Screens

Practitioner: role home (hero band and KPIs for queue, doses due, inbox, lab, work queue and invoices, depending on role) · patient search
(iPad: sidebar + list + chart) · patient chart (banner + Summary/Vitals/Notes/Orders/Results/Meds/Billing) · registration (2 steps) ·
queue (call/serve) · triage and vitals (plausibility limits copied from the web) · consultation summary · eMAR doses due (wristband
check, administer, not given) · lab worklist and results · pharmacy dispensing queue · other work queues · clinician inbox ·
notifications · verify document · sync status · settings (EN/FR, biometrics, auto-lock, facility, switch user, sign out) · about.

Patient: home · appointments · results · prescriptions · documents (opens the QR verification link) · bills · profile.
Where the server has no endpoint yet, the screen says **Not available yet** and never shows invented data.

## Store-readiness checklist

- [ ] `eas build:configure`, then set `extra.eas.projectId`, the Apple team and the Play service account
- [ ] Create the `medicabria-mobile` client on the production realm and test sign-in on a device (Android Custom Tabs, iOS ASWebAuthenticationSession)
- [ ] Test Face ID, Touch ID and Android BiometricPrompt on real devices, including the passcode fallback and lock-out
- [ ] Have OEM devices checked for icon masks (adaptive, monochrome/themed) as the brand README advises
- [ ] Complete the privacy policy URL, App Store privacy labels and the Play Data Safety form (health data, no tracking)
- [ ] Write the export compliance answer (`ITSAppUsesNonExemptEncryption=false`: only standard HTTPS)
- [ ] Prepare screenshots (6.7", 6.5", 12.9" iPad; Play phone and tablet) from a production build
- [ ] Run accessibility checks with VoiceOver/TalkBack at the largest text size, plus a French layout review
- [ ] Do a security review of the token handling and confirm `allowBackup=false` on Android
- [ ] Turn off demo mode (`EXPO_PUBLIC_DEMO` unset) in every store profile
