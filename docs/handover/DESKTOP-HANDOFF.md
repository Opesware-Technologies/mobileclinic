# Handoff to the desktop session: deploy the backend for the mobile app

All code is pushed to GitHub. There is one PR per feature on Opesware-Technologies/mobileclinic, and every branch already includes main a028fb83.

## Merge order (squash, after all 7 checks are green)
1. #337 feat/staff-id-profile: staff ID (e.g. PHARM-000123) + staff profile. Migrations V60580-81 (the staff-ID lookup security fix is in progress on this PR).
2. #340 feat/staff-my-shifts: My shifts, swaps, time off, unavailability, shift alerts with sound. Migrations V60590-91.
3. #338 feat/staff-achievements: My achievements + share card verify. Migrations V60600-04 (desktop is fixing CI on this PR).
4. #341 feat/secure-messaging: clinical messaging with RBAC-checked in-app attachments. Migration V60610.
5. #342 feat/native-auth: in-app sign-in. Migration V60560. Desktop is fixing the security review on this PR. Merge it only after the blocker is fixed.
6. #339 feat/mobile-ota-login: OTA updates, release notes, new login screen. No migrations.
Before each merge, merge main and regenerate the generated files (openapi, sdk/typescript, docs/developer, docs/AUTHORIZATION_MATRIX.md); don't hand-merge them.

## Flags (default OFF; turn ON for test-clinic-01 only with the owner's OK)
- `api.workforce`: staff profile, my shifts, my achievements
- `api.patient_engagement`: secure messaging
- `api.mobile_practitioner` (already ON) + `opes.native-auth.enabled=true` (`OPES_NATIVE_AUTH_ENABLED`): native sign-in, only after the #342 findings 2-6 are fixed

## Server env (generate on the server with `openssl rand -base64 48`; never commit or print)
- `OPES_NATIVE_BROKER_SECRET`, `OPES_NATIVE_VERIFY_SECRET`, `OPES_NATIVE_TOTP_KEY`
- `opes.native-auth.keycloak.base-url` (e.g. http://keycloak:8080/auth)
Preflight refuses to start when these are missing while native auth is enabled.

## Keycloak (kcadm --config /tmp/kcadm.config)
- #342: steps in docs/deploy/keycloak-changes/feat-native-auth.md (they are being rewritten by the security fix, so use the version that lands)
- #337: `staffId` user attribute (declared in the user profile)

## Caddy / public routes
- `/.well-known/assetlinks.json` from deploy/mobile-app-links (application/json, no redirect) after #339
- `/verify/*` is already served by the SPA catch-all; the public achievements verify API route is pinned in preflight

## App identity
- Expo project: @opesware/medicabria (projectId 4a2c1465-7ca7-4316-b589-3906dae8156e)
- Android package / iOS bundle ID: com.opeshealth.medicabria
- Android signing SHA-256 is already in assetlinks.json; the Apple Team ID is still needed from the owner for iOS universal links
- OTA: expo-updates with a fingerprint runtime version. Channels: preview (APK), production (store). Phones only receive OTA updates after installing a build that contains #339.

## After deploy
Tell the cloud session. It will publish OTA updates (with version notes) only when the owner says go.
