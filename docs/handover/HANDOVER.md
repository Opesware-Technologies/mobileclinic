# Cloud session handover: Medicabria mobile + backend features (2026-11-21)

Written for the next session or account. Repo: Opesware-Technologies/mobileclinic. The supporting plans and specs sit next to this file in `docs/handover/`.

## 1. Ground rules (owner)
- Never push to main, deploy, or touch production, Google Cloud or Firebase. The **desktop session** merges, deploys, runs kcadm and owns the live server and flags.
- The **web app (repo-root `src/`) belongs to desktop.** This session only writes web specs.
- No secrets or real patient data in commits. No invented clinical numbers: anything clinical written from memory must be configurable and marked "verification required".
- Maven runs one at a time: `flock /tmp/mvn-agents.lock mvn ...`. Never pkill mvn, java or node.
- Flyway versions are global and unique, and each feature gets its own block. Used so far:
  - 60560/60620s native-auth
  - 60580s staff-id
  - 60590s shifts
  - 60600s achievements
  - 60610s messaging
  - 60630s worklist
  - 60640s audit
  - 60650s alerting
  - 60660s handoff
  - 60680s care plans
  - 60700s workspaces
  - 60710–29 RBAC tightening (in progress)
- After API changes:
  - update `src/test/resources/authz/expected-roles.json` and commit the regenerated `docs/AUTHORIZATION_MATRIX.md`
  - map new paths in `ApiProducts`, or tag self-service routes `platform`
  - regenerate openapi/SDK/docs
  - exempt cursor-less lists in `src/__tests__/openapiContract.test.ts`, with a reason
- Coordinate with desktop by reading `git show origin/coord/desktop-session:COORDINATION.md` and through PR comments.

## 2. Merged into main (live or deployable)
- #337 staff ID + profile
- #340 My shifts
- #338 My achievements
- #339 OTA updates + login screen
- #341 secure messaging (Health Chats)

#342 native in-app sign-in: desktop owns the security fixes. It stays OFF on live (`OPES_NATIVE_AUTH_ENABLED=false`) until the kcadm steps are verified. Staff-ID sign-in needs a `tenant` field (the app already sends a clinic code).

## 3. Open draft PRs from this session (desktop to merge in this order)
| PR | Branch | What |
|---|---|---|
| #347 | feat/worklist | Unified per-person worklist (chat acks, result loop, inbox tasks). V60630-31 |
| #348 | feat/handoff | Continue on PC: QR/code pairing with number match, transfers, server drafts + leases. V60660-61 |
| #350 | feat/alerting | Severity model/channels, critical-result escalation steps, NEWS2 window, emergency codes, radiographer/cashier dashboards. V60650-52 |
| #351 | feat/care-plans | Care plans module (flag `api.care_plans`). V60680-89. V60689 re-declares the flag list. Review `CarePlanBilling` |
| #352 | feat/workspaces | Service-based workspaces (hide, never block), pharmacy_assistant role, fix for the category CHECK that blocked pharmacy provisioning. V60700-07 + kcadm doc |
| #356 | feat/audit-trail | Audit vocabulary (100 actions), structured columns, daily chain verify/anchor, Keycloak import (off), activity history, auditor role, Health Chat disclosure log, telemetry. V60640-49 + kcadm doc. CI fix in progress (see §6) |
| #353 | feat/mobile-ux-polish | Mobile: safe area, Android channels, bell, Health Chats rename, text size/contrast, role-based home |
| #354 | feat/mobile-alerting (base #353) | Mobile: 7 alert channels, emergency code screens |
| #355 | feat/mobile-workspace (base #353) | Mobile: workspace-driven tabs/home, pharmacy_assistant, demo facility picker |
| #358 | feat/mobile-health-chat-privacy | Mobile: capture lock, iOS screenshot logging, share purpose picker, resolve actions |
| #359 | feat/mobile-chat-composer-fix | Mobile: real fix for the Health Chat composer (edge-to-edge insets, keyboard, compact layout). Shipped as OTA 1.0.3 |

Follow-ups noted in the PRs:
- Swap the audit action constants in #347/#348/#350 to the #356 names once #356 is merged.
- The chat service accepts a quote-only message, but the DB check `cm_message_content_ck` rejects it.
- `care_plans.chat_disclosure` should be unified with the audit-trail disclosure table.

## 4. In progress at handover
- **feat/rbac-tightening** (from feat/workspaces), owner-approved:
  - pharmacy_assistant: sell/dispense against an existing prescription, stock read, take payment; no verify, no price or stock changes
  - admins lose routine clinical access, replaced by a generic audited break-glass session (`POST /platform/break-glass-sessions`)
  - cashier removed from Health Chats
  - clinician removed from invoices
  - new `ward_nurse` role (ward work without the triage queue; existing triage_nurse users keep everything)
  - kcadm doc to follow

  If it isn't pushed, restart it from the brief in BUILD-WAVE-6.md plus the list above.
- **CI fix for #356 backend-verify:** an agent found the cause and was regenerating files. Check the PR for its push/comment.

## 5. Mobile app / builds / OTA
- Expo project @opesware/medicabria, projectId 4a2c1465-7ca7-4316-b589-3906dae8156e. Package/bundle: `com.opeshealth.medicabria`.
- The Expo token is saved as an environment network secret for api.expo.dev (proxy-injected). Run `EXPO_TOKEN=proxy-injected-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa npx eas-cli@16.28.0 …`.
- **Current APK: build 5, v1.0.2**, code signing OFF because the Expo Starter plan rejects signed updates.
  - Download: https://expo.dev/artifacts/eas/P7BoKlEjzZ1wPZC9I3LlpuJRTK7HpHC--fV1XGTR5bA.apk
  - runtime `4a051fd892e925cab0823ab7cb2e69ec9260aba1`, channel `preview`
  - OTA **1.0.3** (composer fix) published: update group 7b124bee-49e0-4580-bdb1-cbafcba9e310
- **Building:** EAS needs a clean mobile-only snapshot. The repo is too big to upload, and the snapshot must use the same `.gitignore` or the fingerprint changes.
  - Integration of all branches was done in a local worktree (`int/mobile-apk`, never pushed). Recreate it by merging main plus the open mobile branches.
  - `docs/handover/ota-publish.sh` builds a snapshot, verifies the fingerprint and publishes unsigned to `preview`. Never publish when the runtime doesn't match.
- **Signing:**
  - The OTA code-signing certificate is in `mobile/certs/certificate.pem`. The private key was generated in the old session's scratchpad and must be kept by the owner, never in git.
  - Re-enable signing (Expo Production plan) before a Play Store launch. The owner confirmed 2FA on Expo.
- **Next native build should include:**
  - `ACCESS_NOTIFICATION_POLICY` (DND bypass for emergency channel)
  - optionally react-native-keyboard-controller
  - iOS critical-alerts entitlement once the Apple Team ID arrives (owner is providing it)

## 6. Owner decisions (2026-11-21)
1. pharmacy_assistant scope as in §4: yes.
2. Turn on `api.workforce`, `api.secure_comms`, `api.care_plans` and `api.patient_engagement` for test-clinic-01: yes. Desktop does this (posted on #352).
3. Patient "who viewed my record": turn it ON (desktop, after #356).
4. Chat ack counts as result ack: yes (default).
5. Admins: break-glass only. 6. ward_nurse: yes. 7. Cashier out of chats, clinician out of invoices: yes. These are covered by feat/rbac-tightening.
8. iOS critical alerts: yes, once the Apple account exists.
9. Apple Team ID: the owner provides it.
10. Expo 2FA and key saved: yes.
11. Shift notifications with sound: yes (already).
12. Achievement share card design: parked **until everything above is deployed**. Must be classic, no frame, guilloché/DNA-inspired, highest resolution.

Earlier decisions:
- Services-based workspaces that hide and never block.
- Health Chat is internal to one facility, for data sharing, and not for emergencies.
- Patients chat only with their own care team (care plans).
- Every share needs a purpose and is logged (who, whose data, to whom, when, purpose, resolved).

## 7. Desktop needs to (posted on #352 and #339)
- Merge and deploy the PRs in order, applying each PR's kcadm doc (pharmacy_assistant, auditor, ward_nurse).
- Set flags and settings.
- Serve `/.well-known/assetlinks.json` from `deploy/mobile-app-links`. Until then, website sign-in doesn't return to the app.
- Build the web screens from the specs: HANDOFF-WEB-SPEC.md, CAREPLANS-WEB-SPEC.md, WORKSPACES-WEB-SPEC.md, plus the admin screens listed in the #350/#356 PR bodies.
- Optional env: `OPES_AUDIT_ANCHOR_KEY`, `opes.push.ios-critical-entitlement`.

## 8. Known gaps / next work
- After deploy: publish an OTA with the mobile PRs merged, then a new APK with the native items from §5.
- The flaky backend test `CategoryExportEnginePgTest.fhirBundleExport…` fails intermittently on unrelated PRs. It needs a root-cause fix; don't skip it.
- See GAPS-2.md and ROLE plan sections, which are summarised in the PR bodies:
  - staff Health Chats from the Inbox tab
  - per-type dashboard tiles
  - patient notification read state
  - tenant-override editor for workspaces
  - patient self-reported values in care plans
  - facility calendar for "their day"
- No mobile consultation editor (handoff for encounters and treatments is PC-only on mobile).

## 9. Added after handover was written (requests from the desktop session)
- **feat/health-chat-attachments** (Flyway V60730-39): image, PDF and in-app record attachments in Health Chat, end to end.
  - Backend: upload with type/size/EXIF checks, limits exposed via GET, read-time re-authorisation, thumbnails, audit.
  - Mobile: camera, gallery and PDF; progress, retry and failure states; viewer; share only where policy allows.
  - Builds on #359. The agent opens a draft PR when green.
- **feat/mobile-clinical-flow** (from feat/mobile-workspace; Flyway V60740-49 if a backend change is needed): fixes the desktop's "owner-requested mobile workflow review" (COORDINATION.md).
  - Triage queue sorted by acuity and auto-refreshing.
  - Route to a doctor or service point after vitals.
  - Doctor "Ready for consult" list.
  - Home shows real work rows.
  - Worklists sorted STAT, then urgent, then routine.
  - The draft PR includes a coverage table against #353/#355/#347/#350/#354.
- If either branch has no PR when you pick this up, restart that work from this description.

## 10. State on 2026-11-27 (supersedes §2–§4 where they differ)
**Merged into main:** #337, #338, #339, #340, #341, #342 (off on live), #350, #353, #354, #355, #358, #359, #362. Desktop also merged #371 (clinical fixes), #374 (RBAC audit with clinical-only break-glass) and the sign-in fixes (#357, #377, #380, #382).

**Ready to merge (all checks green on main b79131b44):**
- #347 worklist (V60630-31). Review findings fixed.
- #361 mobile clinical flow. Mobile only.
- #393 mobile ward_nurse home. Mobile only; additive role gating.

**Draft, backend check being fixed** (stale generated files after merging main: authorization matrix, expected-roles, openapi, SDK):
- #348 handoff, #351 care plans, #352 workspaces, #356 audit trail, #370 Health Chat attachments.
- #352 also gains workspace catalogue entries for achievements, nfcTap and nfcWrite.
- #356's audit vocabulary must be the union with main's (V60672 and #374).

**#365 RBAC tightening** (base #352): being reconciled with #374. Main's clinical break-glass wins; the branch keeps pharmacy_assistant grants, ward_nurse, cashier out of Health Chats and clinician out of invoices. The reconciliation merge in the old worktree was never pushed; if the branch on GitHub does not contain a merge of main after #374, redo it.

**Phone app:** build 5 (v1.0.2) is current. OTAs published to it: 1.0.3 (chat composer), 1.0.4 (hide switched-off modules), 1.0.5 (expired session and sign-in errors). The "routes broken" report was a failed sign-in (Keycloak scopes, fixed live and in #357), not missing modules. Next OTA: after desktop deploys the PRs above.

**Flyway blocks now also used:** 60670-73 (main, #363/#364), 60710-14 RBAC, 60730 attachments. 60740-49 is reserved for clinical flow and unused.

**Known issue on main (desktop's):** mobile `shell.test.ts` fails since #363 (react-native-nfc-manager licence entry).

**Open owner questions:** (a) close the remaining admin clinical access (specialty records, form records, clinician inbox, sync pull)? (b) may ward nurses write inpatient nursing notes? (c) confirm untriaged patients sort above triaged-routine in the triage queue. Apple Team ID still pending.

## 11. State on 2026-11-27, after the merge-everything integration (supersedes §3, §4, §10)
- **Everything is merged and deployed.** Desktop combined all 13 open PRs into #394 (main `4ba10b8b`), deployed to medicabria.com at 06:52 UTC. The original PRs (#347, #348, #351, #352, #356, #360, #361, #365, #370, #393) are closed with a link to it. #365's migrations were renumbered to V60800-04.
- **New owner rule:** one small PR at a time from the latest main, merged the same day by whoever opened it once all checks are green and the automated review is clean. No long-lived or stacked PRs. Flyway versions must be above main's maximum.
- **Merged since by this session:**
  - #395 worklist review fixes (facility check on quoted lab results, no new work on a replayed chat ack, priority order before paging). Adds V60812 (two indexes). **Not deployed yet**: desktop includes it in the next deploy.
  - #397 phone native items: `ACCESS_NOTIFICATION_POLICY`, `expo-document-picker` 58.0.5, version 1.1.0 with EN/FR release notes.
- **Current APK: build 6, v1.1.0**, from main `307408aa`, channel `preview`, code signing off.
  - Download: https://expo.dev/artifacts/eas/oIaEfXMvGka8Drb7cO-n5s9AnQT2XHeDe69nCHO-ZbE.apk
  - Runtime (fingerprint) `dd82e714e89fc8cb76e10d360c65f0ae880b45cb`. OTAs must match this hash; build 5 (`4a051fd8…`) can no longer receive updates built from main because #363 added a native NFC module.
  - Build recipe: `git archive origin/main mobile/` into a fresh folder, `git init` and commit, `npm ci` (or link a `node_modules` installed from the same lockfile), check the fingerprint, then `eas build --profile preview --platform android`.
- **Open follow-ups (each a small PR):**
  - The chat disclosure log writes a row with a quoted result's patient ID for every recipient, including one restricted from that result's facility. Who can read those rows has not been checked.
  - From #394: #370 file-view disclosure logging is a no-op; #347/#348 still record placeholder audit action names; confirm the phone composer sends a `purpose` for attachment-only patient-chat messages; ward_nurse access is wider than #365's table.
  - `expo-doctor` reports patch-version drift on 11 Expo packages (bumping changes the fingerprint, so do it only with a new build).
  - No in-app PDF viewer; iOS critical-alerts entitlement waits on the Apple Team ID.
- **Open owner questions:** unchanged from §10, plus: in a patient conversation, should acknowledging a message that quotes a result you cannot access still create a follow-up item for the message itself (current behaviour) or none?
