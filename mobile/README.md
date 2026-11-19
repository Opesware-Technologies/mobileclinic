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

## Keycloak client

The realm export (`config/keycloak/opes-realm-export.json`) contains the public client **`medicabria-mobile`**:
- public client: no secret (RFC 8252 native app)
- standard flow only, with PKCE `S256`; implicit flow and direct access grants are off
- redirect URIs `medicabria://auth` and `com.opeshealth.medicabria:/oauthredirect`
- default client scope `opes-tenant`, which supplies the `opes-api` audience mapper, `tenant_id`, `allowed_facility_ids`, realm roles and `amr`. This matches the SPA client `opes-web`.

`KeycloakRealmImportTest` asserts these settings. On an existing realm, create the same client by hand or re-import it.

## Sign-in and biometric unlock

1. **Sign-in** uses OIDC Authorization Code + PKCE through `expo-auth-session` and the system browser. Password and MFA (TOTP for every
   non-patient user) happen on Keycloak's own page; the app never sees the password.
2. **Tokens**: access and ID tokens are kept in memory only. The refresh token is written to `expo-secure-store` only when the user turns on
   **Unlock with fingerprint / Face ID** (Settings). It is stored with `requireAuthentication: true` (iOS Keychain access control or an
   Android Keystore key bound to user authentication) and `WHEN_UNLOCKED_THIS_DEVICE_ONLY`. Reading it therefore needs a fresh biometric
   check or device passcode. Where the store cannot bind to biometrics, the app shows an explicit `expo-local-authentication` prompt first.
3. **Unlock** releases the refresh token locally. The app then refreshes it with Keycloak, so the server still validates the session, and a
   revoked or expired session sends the user back to a full sign-in. Biometrics never replace server authentication.
4. **Auto-lock** happens after inactivity (1, 2, 5, 10 or 15 minutes; default 5) and whenever the app goes to the background. Locking drops
   the access token. Without biometrics, a lock means a full sign-in.
5. **Sign out / Switch user** revokes the refresh token at Keycloak (`/protocol/openid-connect/revoke`), wipes SecureStore and clears the
   offline cache, the write queue and the data-encryption key. This is the shared-device flow for nurses.

## Offline

**Encryption at rest**: everything the app writes to AsyncStorage (the persisted query cache, which holds patient data, and the offline
write queue) is encrypted with AES-256-GCM (`@noble/ciphers`). The 256-bit key is random per install and kept in `expo-secure-store`
(`WHEN_UNLOCKED_THIS_DEVICE_ONLY`, never backed up). Each value has its own random 96-bit nonce and uses the storage key name as associated
data, so a tampered or moved blob reads as absent. Sign-out and Switch user delete the key and every `mb.*` entry, unsent writes included
(the user is warned first), so any copy taken earlier can no longer be read.


- Reads: the TanStack Query cache is persisted to encrypted AsyncStorage (24 h maximum age, bound to the signed-in user, wiped on sign-out). Offline,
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
