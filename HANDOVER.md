# Handover: desktop deploy session (Medicabria / mobileclinic)

Written 2026-11-21 ~06:20 UTC by the desktop Claude Code session that deployed and runs the live test server. No secrets are in this file. Secrets live only on the server.

## 1. What exists

| Thing | Where |
|---|---|
| Live test site | https://medicabria.com (test VPS, synthetic data only, temporary until the dedicated server) |
| VPS | `root@209.74.80.194`, Ubuntu 24.04, 1.9 GB RAM + 4 GB swap, 2 vCPU, old QEMU CPU (no x86-64-v2) |
| Repo | `Opesware-Technologies/mobileclinic` (private). Deploy keys are disabled in the org |
| Code on server | `/opt/medicabria` (branch `main`, updated from git bundles, see 4) |
| Compose dir | `/opt/medicabria/deploy/compose` (`.env` is chmod 600, never print it) |
| Backups | `/opt/medicabria/deploy/compose/backups/`: nightly `opes-*.dump` + a manual dump of both DBs before every deploy |
| Test users | `/root/medicabria-test-users.txt` (chmod 600): test.admin, test.clinician, test.triage.nurse, test.pharmacist, test.lab.technician, test.radiographer, test.cashier, test.accountant, test.hr.payroll (tenant `test-clinic-01`) |
| Coordination board | branch `coord/desktop-session`, file `COORDINATION.md` (never merged). The cloud (app) session reads it |

## 2. Live state now

- **Server runs main `706ef018`** (= GitHub main). Flyway at **v60610**.
- `COMPOSE_FILE=docker-compose.yml:docker-compose.oldcpu.yml:docker-compose.small-host.yml` in `.env`:
  - `oldcpu`: Keycloak on an Ubuntu Temurin image, because the official one needs x86-64-v2
  - `small-host`: memory limits (app heap 384m, Keycloak 320m)
- All containers are healthy. Checks that pass:
  - `/` 200
  - `/actuator/health/liveness` 200
  - `/api/v1/platform/api-flags` 401 without a token
  - `/auth/realms/opes/.well-known/openid-configuration` 200
  - `/auth/admin/` and `/auth/realms/master` 404
  - `/verify/*` 200
  - `/.well-known/assetlinks.json` 200 `application/json`
- **Module flags for `test-clinic-01`:** 98 of 101 ON. OFF: `platform_admin`, `keys`, `webhooks`. Owner approved this.
- **Keycloak realm `opes`, changes made by hand with kcadm (the realm import only runs on a fresh realm):**
  - client `medicabria-mobile` (public, PKCE, redirect `https://medicabria.com/app/auth`, 12 roles scope-mapped)
  - `revokeRefreshToken=true` and `refreshTokenMaxReuse=0`
  - a new `profile` client scope, OPTIONAL on `medicabria-mobile` only. Without it, mobile sign-in failed with "Invalid scopes: openid profile". Repo PR #357.
- **kcadm on this server:** the Keycloak image user has no home dir, so always pass `--config /tmp/kcadm.config`. Log in with the bootstrap admin from `.env` inside the container, never echoed.

## 3. Merged and deployed (PRs, in order)

| PR | What |
|---|---|
| #330 | Compose deploy fixes (Caddy handle blocks, old-CPU Keycloak, realm `_notes` removal, optional Firebase) |
| #331 | Web UI redesign (glass design system, role dashboards, strict menus) |
| #332 | Payroll runs |
| #333 | ApiProducts map fixes |
| #334 | Renumbered the duplicate migration V60420 to V60423. **This caused a short outage after merging without green CI; lesson: never merge without green CI** |
| #335 | Mobile wave 1 (Expo app + ten fix/m-* safety fixes, 29 migrations) |
| #336 | ApiProducts map fixes |
| #337 | Staff ID and profile |
| #338 | Achievements (+ public `/verify/achievement/*`) |
| #339 | Mobile OTA + login screen (defaults to Keycloak browser PKCE) |
| #340 | My shifts |
| #341 | Secure messaging |
| #343 | Backend CI timeout raised to 90 minutes |
| #344, #345 | Small-host memory limits; Keycloak GC crash fix |
| #349 | Serve `assetlinks.json` |

## 4. How to deploy (the server cannot pull from GitHub)

The repo is private and deploy keys are disabled, so the code travels as a git bundle from the PC:

```bash
# on the PC, in a clone with origin/main fetched; OLD = the server's current commit
git branch -f deploy-main origin/main && git bundle create main.bundle OLD..deploy-main && git branch -D deploy-main
scp -i ~/.ssh/medicabria_vps main.bundle root@209.74.80.194:/root/main.bundle
```

```bash
# on the server
cd /opt/medicabria/deploy/compose
docker compose --env-file .env exec -T backup /bin/sh /usr/local/bin/backup.sh        # clinical DB dump
# Keycloak DB dump: pg_dump inside keycloak-db into backups/keycloak-<ts>.sql (chmod 600)
cd /opt/medicabria && git fetch /root/main.bundle refs/heads/deploy-main && git merge --ff-only FETCH_HEAD
cd deploy/compose && docker compose --env-file .env build app web && docker compose --env-file .env up -d
docker compose --env-file .env logs migrate --no-log-prefix | tail     # expect "Successfully applied ..."
```

Before every deploy, check that the new Flyway versions are unique and above the live max (`select max(version::numeric) from public.flyway_schema_history`). Flyway refuses out-of-order and duplicate versions, and the app then never starts.

SSH from this PC: `ssh -i ~/.ssh/medicabria_vps root@209.74.80.194`. Key login only; password login is disabled. ufw allows only 22, 80 and 443.

## 5. Open work (as of this handover)

| Item | State | Next step |
|---|---|---|
| **#342 native-auth** (in-app sign-in) | Main merged in (e4d10964); CI was running. Security blocker fixed (no impersonation, no admin tokens, OTP required for staff). Passkey sign-in disabled. Migrations V60620/60621. Staff-ID sign-in needs a `tenant` field | When green: merge, deploy with `OPES_NATIVE_AUTH_ENABLED=false`. Generate `OPES_NATIVE_BROKER_SECRET`, `OPES_NATIVE_VERIFY_SECRET` and `OPES_NATIVE_TOTP_KEY` with openssl on the server. Apply `docs/deploy/keycloak-changes/feat-native-auth.md` (with `--config /tmp/kcadm.config`). Verify, then enable |
| **#357** profile scope | Already applied live | Merge when green (it may conflict with #342 in the realm file) |
| **NFC patient access** (`feat/nfc-patient-access`) | A desktop agent was building it: signed opaque NDEF tag token (no PHI on the card), backend issue/resolve/revoke under patient-access, OPES Health Network adapter stub, mobile tap screen. Migrations V60630-60639 | Check for the PR. It needs server env `OPES_NFC_TAG_KEY`, a NEW native mobile build, and the owner's OPES Health Network docs to replace the stub |
| **Mobile workflow fixes** | Reviewed; findings on the coord board ("owner-requested mobile workflow review"), handed to the app session | App session fixes them (triage queue sorting and refresh, route to doctor after vitals, doctor ready list, role work list first, sort by STAT) |
| **Health-chat attachments** | Owner says incomplete; handed to the app session | App session: camera/gallery/PDF upload, previews, viewer |
| **Cloud session PRs** #346-#360 | Opened by the app/cloud session; several CONFLICTING with main; none reviewed by the desktop yet | Review, update from main, wait for all 7 checks green, merge one at a time, deploy with backups |
| Apple Team ID | Missing | Needed for the iOS app-link file and passkeys (owner) |
| First real sign-in | Not done | Owner signs in as `test.clinician` (authenticator app required for staff) |

## 6. Rules learned the hard way

1. Merge only with all 7 CI checks green (backend CI takes 60-90 min). One cancelled-by-timeout backend job with 0 failures and the other backend workflow green counts as green.
2. Flyway versions: unique, above the live max; each feature keeps its own range.
3. `scripts/preflight-check.sh` pins every public (`permitAll`) route by name and the exact count. Never relax it to a count only.
4. Every new API path must be in `ApiProducts` (ApiKeyDomainTest), or CI fails.
5. Generated files (openapi, sdk/typescript, docs/developer, AUTHORIZATION_MATRIX): regenerate after merging; never hand-merge them.
6. The realm export is only imported on a fresh realm; every realm change needs kcadm steps for the live server.
7. Keycloak's kc.sh already sets G1 GC; never add another GC flag for Keycloak.
8. The cloud session can't receive replies directly: write to `COORDINATION.md` on `coord/desktop-session` and comment on its PRs.

## 7. This PC (desktop) tools

- JDK 21: the user-level `JAVA_HOME` is Temurin 21. The shell default may be JDK 25, which fails the build.
- Maven 3.9.11 at `%LOCALAPPDATA%\Programs\apache-maven-3.9.11\bin`.
- `python3` (a copy of Python 3.12) and Docker.
- Worktrees under `E:\medicabria\`: `mobileclinic` (main checkout), `-mainfix`, `-coord`, `-ui`, `-wave1`, `-serverfix`, plus agent worktrees under `mobileclinic\.claude\worktrees\`. An empty stray folder `E:\medicabria\mobileclinic-mainfix\%SystemDrive%` can be deleted.

## 8. The cloud (app) session's own handover
PR #360, `docs/handover/HANDOVER.md`: its open-PR map and merge order. As of 2026-11-21 it is building `feat/health-chat-attachments` (image/PDF upload, previews, viewer; Flyway V60730-39), `feat/rbac-tightening` (owner-approved access changes) and a CI fix on #356. Read both handovers together.
Also in progress there: `feat/mobile-clinical-flow` (owner's workflow review: acuity-sorted auto-refreshing triage queue, route to doctor after vitals with a small backend endpoint if needed, Flyway V60740-49, a doctor "Ready for consult" list, Home shows real work rows, worklists sorted STAT > urgent > routine). Built on #353/#355; draft PR with a coverage table to follow.
