# Single cheap VPS runbook (Docker Compose)

Prepared, NOT executed. Works on any Linux VPS (Namecheap, Hetzner, etc.) with Docker Engine + Compose v2. Pair with `docs/PILOT_DEPLOY_CHECKLIST.md` (what to supply, order of steps) and `docs/GO_LIVE_RUNBOOK.md` (platform detail).

1. Server: a recent Ubuntu/Debian LTS, firewall allowing only 22, 80, 443. Sizing is the owner's call: the JVM, the Postgres and the SPA build run on one host, so check RAM before choosing a plan (build the images elsewhere or add swap if memory is tight).
2. DNS: point an A/AAAA record for the chosen domain at the server BEFORE first start (Caddy needs it to obtain a certificate).
3. `git clone` the repo, `cd deploy/compose`, `cp .env.example .env`, `chmod 600 .env`, fill every value (see checklist). Never commit `.env`.
4. Start: `docker compose --env-file .env up -d --build`. Order is automatic: db -> migrate (Flyway as owner; every per-module folder under `db/migration` is discovered at run time, see `scripts/check-migrate-locations.sh`) -> roles (runtime login role joins `opes_app`) -> app -> web (Caddy). Check `docker compose ps` and `docker compose logs migrate app`.
5. Verify: `curl -fsS https://<domain>/actuator/health/liveness`; `curl -i https://<domain>/api/v1/platform/api-flags` must answer 401 without a token.
6. First platform admin and flags: follow the checklist (all module flags stay OFF).
7. Backups: see "Backups and point-in-time recovery" below (WAL archiving + weekly base backups for PITR, nightly dumps of the clinical and Keycloak databases, encryption, optional off-server copy).
8. Restore drills (once before the pilot, then monthly): `./restore-test.sh` (newest dump into a throw-away database) and `./pitr-restore-test.sh` (base backup + WAL into a throw-away container). Neither touches the live database.
9. Update: `git pull`, `docker compose --env-file .env up -d --build` (migrate re-runs, forward-only). Take a manual backup first: `docker compose exec backup backup.sh dump` and `backup.sh base`.
10. Rollback: check out the previous git tag and rebuild; for schema problems restore from the pre-update dump (Flyway has no undo).
11. Logs contain no PHI by design (`config/application-prod.yml`); do not lower logger levels.

## Keycloak (primary identity broker, D1510)
12. Services `keycloak-db` (separate Postgres, never the clinical DB) and `keycloak` (image `quay.io/keycloak/keycloak:26.0`, `start --import-realm`) are in `docker-compose.yml`. The realm comes from `config/keycloak/opes-realm-export.json` (roles equal the app's role names; `tenant_id`, `allowed_facility_ids`, `realm_access.roles`, `amr` mappers; audience mapper `opes-api`; public SPA client `opes-web` with PKCE S256 and an exact redirect URI `https://<domain>/`; TOTP required for every user without the `patient` role). The file contains no users, no credentials and no client secrets.
13. Caddy serves Keycloak under `/auth` and answers 404 for `/auth/admin*` and `/auth/realms/master*`. Administer Keycloak through an SSH tunnel or `docker compose exec keycloak /opt/keycloak/bin/kcadm.sh` (the compose file publishes no Keycloak port). Change the bootstrap admin password after first login and remove the bootstrap user once a named admin with TOTP exists.
14. The import runs only when the realm does not exist yet. A later change to the realm file is applied by hand in the admin console (or `kcadm.sh`), never by wiping `kcdata`. The `backup` service dumps the Keycloak database nightly too (`backups/keycloak-*.dump[.gpg]`).
15. Revocation: set the user's membership to suspended (platform user-memberships admin API) and the next API call is refused (with `OPES_IDENTITY_CLAIM_SOURCE=membership`, the default in this compose file); then also disable the Keycloak user and log out their sessions so no new token is issued. With `claim-source=token` a suspension takes effect only when the access token expires (realm setting: 5 minutes).

## Bring-up on one VPS for testing (db, migrate, roles, keycloak, app, web)
NOT EXECUTED HERE: there was no Docker daemon where this was written. `docker compose config` and the migrate folder-discovery snippet were checked; nothing below has been started.

A. Prerequisites: DNS A/AAAA record for `<domain>` pointing at the VPS, ports 80/443 open, Docker Engine + Compose v2. Caddy obtains the TLS certificate on first start; Keycloak and the app both depend on that public https URL (the app fetches the realm keys from `https://<domain>/auth/realms/opes`, so the VPS must be able to reach its own public name).

B. `.env` (copy `.env.example`, `chmod 600`; values only on the server):
   - `OPES_DOMAIN`, `ACME_EMAIL`; `OPES_DB_NAME`, `OPES_DB_OWNER_USER`/`_PASSWORD`, `OPES_DB_USER`/`_PASSWORD` (runtime role, different from the owner).
   - `OPES_SECURITY_MODE=keycloak`, `OPES_JWT_ISSUER_URI=https://<domain>/auth/realms/opes` (no trailing slash), `OPES_KEYCLOAK_AUDIENCE=opes-api`, `OPES_IDENTITY_CLAIM_SOURCE=membership`.
   - `KEYCLOAK_DB_USER`/`_PASSWORD`, `KEYCLOAK_ADMIN_USER`/`_PASSWORD` (bootstrap admin, temporary).
   - `OPES_SECURITY_STEP_UP_SECRET`, `EXPORT_HMAC_MASTER_SECRET` (32+ random bytes each), `OPES_CORS_ALLOWED_ORIGINS=https://<domain>`.
   - SPA: `VITE_OPES_API_BASE_URL=` (empty = same origin), `VITE_OPES_API_AUTH_MODE=keycloak`, `VITE_OPES_KEYCLOAK_ISSUER=https://<domain>/auth/realms/opes`, `VITE_OPES_KEYCLOAK_CLIENT_ID=opes-web`. Leave the issuer empty to keep the existing Firebase/offline login only.
   - Then `bash ../../scripts/preflight-check.sh --env-file .env`: 0 FAIL required.

C. Start: `docker compose --env-file .env up -d --build`. Order: db -> migrate -> roles -> app; keycloak-db -> keycloak; web (Caddy) last. `docker compose logs migrate` prints the discovered `flyway locations:` list (every module folder) before migrating.
   - Old virtual CPUs: if `docker compose logs keycloak` shows `Fatal glibc error: CPU does not support x86-64-v2` (check beforehand with `grep -qw sse4_2 /proc/cpuinfo || echo "old CPU"`), add `COMPOSE_FILE=docker-compose.yml:docker-compose.oldcpu.yml` to `.env`. That override runs the same Keycloak distribution on an Ubuntu-based Java image (`Dockerfile.keycloak`). Hosts with a normal CPU do not need it.
   - Preflight reads only `.env`, not the compose file: add `OPES_DB_URL=jdbc:postgresql://db:5432/<OPES_DB_NAME>` and `OPES_TRUSTED_PROXY_HOPS=1` to `.env` (the same values compose passes to the app) or preflight reports a FAIL for `spring.datasource.url`.

D. Realm import: on the first start `keycloak` imports `opes` from the mounted realm file (`${OPES_DOMAIN}` is substituted from the container environment). Check `docker compose logs keycloak | grep -i import` and `curl -fsS https://<domain>/auth/realms/opes/.well-known/openid-configuration` (its `issuer` must equal `OPES_JWT_ISSUER_URI` exactly).

E. First admin user (tenant admin, not platform_admin):
   1. Tunnel to the admin console (`ssh -L 8080:<keycloak container ip>:8080 <vps>` or use `kcadm.sh` inside the container) and sign in to the master realm with the bootstrap admin.
   2. In realm `opes`: Users -> Create; set username and email; Attributes: `tenant_id=<tenant id>` and `allowed_facility_ids=<facility id>` (one value per facility); Role mapping: realm role `admin`; Required user actions: `Configure OTP` (the `opes-browser` flow also forces TOTP enrolment for every non-patient user); Credentials: set a temporary password.
   3. Create the tenant and the matching `platform.user_memberships` row for that user's Keycloak `sub` (docs/GO_LIVE_RUNBOOK.md section 6, owner-role SQL); with `claim-source=membership` the row decides tenant, facilities and roles on every request and the token's `tenant_id` must agree.
   4. Sign in at `https://<domain>/` with "Sign in with Keycloak (MFA)", change the password and enrol TOTP.

F. Verify:
   - `curl -fsS https://<domain>/actuator/health/liveness` -> `{"status":"UP"}`.
   - `curl -i https://<domain>/api/v1/platform/api-flags` without a token -> `401`.
   - `curl -i https://<domain>/auth/admin/` and `/auth/realms/master` -> `404`.
   - With a token of the user from E: decode it and confirm `iss`, `aud` contains `opes-api`, `tenant_id`, `allowed_facility_ids`, `realm_access.roles`, and `amr` contains `otp` after a TOTP login.

G. Open owner decisions (not settled by this repo): (1) how `platform_admin` is issued (blocker I6: deliberately not in the realm, so no token carries it and the control plane stays unreachable); (2) confirming on a real Keycloak 26 token that `amr` contains `otp` after TOTP (the backend sets `mfaVerified` only from `amr`; without it MFA-gated steps refuse, i.e. fail closed); (3) Keycloak 26 hostname/proxy behaviour behind Caddy and the first import on a clean volume are unproven.

## Enable native sign-in / NFC (#342, #363)

One script, run as root from `deploy/compose`, safe to re-run. It never prints a secret value (only `generated X` / `kept X`).
```sh
git pull                                                   # the checkout must contain #342 and #363
sh scripts/enable-native-auth-nfc.sh --dry-run --native --nfc   # read the plan (names only), changes nothing
sh scripts/enable-native-auth-nfc.sh --native --nfc        # or only --native / only --nfc
```
What it does: (1) backs up `.env` (`.env.bak-<time>`, chmod 600) before its first change and keeps `.env` chmod 600; (2) generates with `openssl rand` the
missing `OPES_NATIVE_BROKER_SECRET`, `OPES_NATIVE_VERIFY_SECRET` (base64 48), `OPES_NATIVE_TOTP_KEY` (base64 32), `OPES_NFC_TAG_KEY` (base64 48); an
existing value is never replaced (rotating the NFC key invalidates every written card; rotating the TOTP key loses app-enrolled TOTP); (3) with
`--native` (or no flag), applies steps 1-4 of `docs/deploy/keycloak-changes/feat-native-auth.md` with kcadm in the keycloak container (flows
`opes-native-direct-grant` / `opes-native-password-check`, clients `medicabria-native-broker` / `medicabria-native-verify` with the `.env` secrets piped in,
flow bindings, broker role scope, service account view-users/query-users) and checks the result; (4) checks key lengths, then sets
`OPES_NATIVE_AUTH_ENABLED=true` / `OPES_NFC_ENABLED=true`, runs `docker compose --env-file .env up -d app` (only if `.env` changed) and waits for
`/actuator/health/liveness`; with `--native` it also checks that `POST /api/v1/auth/native/start` answers (400) instead of 404.
Without `--native`/`--nfc` it only prepares (secrets + Keycloak) and restarts nothing. `--skip-keycloak` leaves Keycloak alone (NFC alone never touches it).

- Keycloak login: it uses `KC_BOOTSTRAP_ADMIN_*` from the keycloak container's own environment. If the bootstrap admin was removed or its password changed,
  log in once yourself (password prompted) and re-run; the script reuses that session:
  `docker compose --env-file .env exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --config /tmp/kcadm.config --server http://localhost:8080/auth --realm master --user <admin>`
- It stops (no flag flipped) when the realm shows an older version of the native-auth note (realm direct-grant flow changed, admin roles in the broker
  scope, extra service-account roles): do step 0 of that note by hand, then re-run.
- After enabling: per clinic, the mobile features need the tenant flag `api.mobile_practitioner` (NFC cards, passkey registration). Then run the staging
  checks of the Keycloak note (patient sign-in, staff without OTP -> `second_factor_required`, admin -> `not_permitted`).
- Mobile builds: native sign-in needs a store build containing #339 (2026-11-21, `react-native-passkeys`); the in-app form is the app's main sign-in, so
  turn the server flag on before (or with) shipping such a build. NFC needs a NEW store build containing #363 (`react-native-nfc-manager`, iOS NFC entitlement);
  an OTA update cannot deliver it (runtime version = native fingerprint).
- Rollback: `sh scripts/enable-native-auth-nfc.sh --disable` (both) or `--disable --native` / `--disable --nfc`: flag false, app restarted, routes 404. Secrets
  and Keycloak clients stay (inert while off); delete the two clients by hand only if native sign-in is abandoned. Or restore the `.env.bak-*` file and
  `docker compose --env-file .env up -d app`.
- Self-test without a server: `sh scripts/enable-native-auth-nfc-selftest.sh` (stub docker/curl, temp `.env`).

## Keycloak e-mail (password reset, staff invitation, security notices)

Keycloak sends its own e-mails (password reset, staff invitation = "execute actions", e-mail verification, security notices) only once the realm
has an SMTP server. One script, run as root from `deploy/compose`, safe to re-run; it never prints a secret value.
```sh
git pull                                                              # the checkout must contain config/keycloak/themes/medicabria/email
docker compose --env-file .env up -d keycloak                         # only if keycloak was started before the pull (picks up the theme)
sh scripts/enable-keycloak-email.sh --dry-run                         # read the plan (setting names only), changes nothing
sh scripts/enable-keycloak-email.sh --test-to medicabria@opeshealthsystems.com
```
What it does: reads `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD` (optional `SMTP_FROM`, `SMTP_FROM_NAME`) from `.env` (the same values the
app uses); sets realm `opes` `smtpServer` (host, port, port 465 = SSL / 587 = STARTTLS, auth, user, from/reply-to, display name "Medicabria") and
pipes the password into kcadm through stdin (never a command-line argument, never a file); sets `emailTheme=medicabria`; re-reads the realm and
checks it. A second run prints `kept ...` and changes nothing. With `--test-to`, it sends Keycloak's own (branded) test e-mail: Keycloak mails the
signed-in admin, so the script puts the address on that admin user for the test and restores the previous value right after.

- Mailbox password rotated: update `SMTP_PASSWORD` in `.env`, then `sh scripts/enable-keycloak-email.sh --update-password --test-to <address>`.
- Templates: `config/keycloak/themes/medicabria/email` (HTML + text, English and French, logo and seal from `https://medicabria.com/email/`).
  Keycloak caches templates in production: after changing a template, `docker compose --env-file .env restart keycloak`.
  Previews as received from a real Keycloak 26.0: `docs/email-previews/keycloak-*.html|txt|png`.
- Language: French e-mails go to users whose locale is `fr`, which needs realm internationalization (`en`, `fr`) switched on (admin console:
  Realm settings -> Localization). Without it every e-mail is English.
- "Forgot password?" on the sign-in page needs Realm settings -> Login -> Forgot password (`resetPasswordAllowed`). The admin "Send reset e-mail"
  and the staff invitation both use the invitation template (Keycloak 26 behaviour); a password-only request gets password wording in the body.
- Security notices (`event-*` templates: password changed, authenticator added/removed, failed sign-in, account locked) are sent only when the
  realm event listener `email` is enabled (Realm settings -> Events) and only to users with a verified e-mail address.
- Self-test without a server: `sh scripts/enable-keycloak-email-selftest.sh` (stub docker + kcadm, temp `.env`).

## Small host memory limits (opt-in, ~2 GB VPS)

Use when the host has about 2 GB RAM and `free -h` shows swap in use or Keycloak is slow (seconds per request). On a normal dedicated server leave it off.
Without it the app JVM sizes its heap from the HOST RAM (75% = ~1.5 GB on a 1.9 GB VPS) and pushes everything else into swap.

- Enable: in `.env` set `COMPOSE_FILE=docker-compose.yml:docker-compose.oldcpu.yml:docker-compose.small-host.yml` (omit `oldcpu` if not needed), then `docker compose --env-file .env up -d`.
- Limits: app 640m (heap 384m), keycloak 576m (heap 320m), db 192m, keycloak-db 128m, web 64m, backup 96m; ~1.66 GB total.
- Check: `docker stats --no-stream --format "{{.Name}} {{.MemUsage}}"` (each container under its limit), `free -h` (swap use should fall),
  and `docker inspect -f '{{.Name}} {{.State.OOMKilled}} {{.RestartCount}}' opes-pilot-app-1 opes-pilot-keycloak-1` (expect `false 0`).
- If a container is OOM-killed or keeps restarting, raise its `mem_limit` (and the matching heap) in docker-compose.small-host.yml.

## Synthetic clinical dataset (TEST servers only)
`ClinicalJourneySeeder` (package `com.opeshealth.sandbox`) loads ~120 synthetic patient journeys (registration, queue, triage + NEWS2, consultation, labs, imaging, prescription verified and dispensed, ~35% admissions with eMAR injections and discharge, follow-ups, invoices and payments) plus institutional catalogues (74 lab tests with reference ranges, 31 imaging/ECG procedures, 500 drugs as catalogue items, approved tariffs, pharmacy stock items and ATC identifiers). Every step goes through the application services as the clinic's own staff logins (read from `platform.user_memberships`), so roles, RLS, audit and outbox apply. It is OFF unless `opes.seed.clinical.enabled=true`, refuses environments other than demo/test/local, refuses the `prod` profile unless `opes.seed.clinical.allow-prod-profile=true` is also set, and refuses any tenant whose `platform.tenants.is_demo` is false.

1. Back up both databases: `docker compose --env-file .env exec -T backup backup.sh dump` (clinical and Keycloak dumps, encrypted when the key is set).
2. Build the seeder image from a SEPARATE worktree (never switch `/opt/medicabria` off main, never restart `app`): `git -C /opt/medicabria worktree add /opt/medicabria-seed <branch>`; `docker build -t opes-clinical-seed:<sha> /opt/medicabria-seed`.
3. From `/opt/medicabria/deploy/compose`: `SEED_IMAGE=opes-clinical-seed:<sha> TENANT=test-clinic-01 FACILITY=fac-main bash /opt/medicabria-seed/scripts/seed/run-clinical-seed.sh`. It flags that one tenant `is_demo=true`, runs a throw-away container (web server on an unpublished random port, runtime DB role) and exits; the log line `clinical seed: ...` lists created/failed counts per step. It also switches ON the clinic gates `triage_scoring` and `news2_scoring` for that tenant (audited, sign-off `SYNTHETIC-TEST-CLINIC-SEED`).
4. Idempotent: a re-run replays recorded steps (markers `clinical-seed:v1:*` in `platform.idempotency_keys`) and continues where a failed run stopped; the final marker `clinical-seed:v1:done` is written only when no step failed.
5. Removal: `docker compose --env-file .env exec -T db psql -U "$OPES_DB_OWNER_USER" -d "$OPES_DB_NAME" -v tenant=test-clinic-01 -f - < /opt/medicabria-seed/scripts/seed/remove-clinical-seed.sql` (dry run, prints counts), then again with `-v apply=1`. Append-only trails (outbox, audit) are kept by design.
6. Afterwards the catalogues are ordinary clinic data: names and active flag in the revenue catalogue screen, prices through tariff changes (maker-checker), lab reference ranges in diagnostics controls, stock items in pharmacy stock.

## Backups and point-in-time recovery
What runs (service `backup`, image `opes-backup:local` from `Dockerfile.backup`, script `backup/backup.sh`):
- `db` runs with `archive_mode=on`, `archive_timeout=900`: each finished WAL segment is copied to the `walarchive` volume; the backup service gzips, encrypts and moves it into `backups/wal/` within a minute. RPO about 15 minutes or less.
- Weekly `pg_basebackup` into `backups/base/<UTC timestamp>/` (the first one right after the service starts). Kept 35 days (`BACKUP_BASE_RETENTION_DAYS` = the PITR window); the newest is never deleted; WAL older than the oldest kept base backup is deleted.
- Nightly `pg_dump` of the clinical database (`backups/opes-*.dump`) and the Keycloak database (`backups/keycloak-*.dump`), kept 30 days (`BACKUP_RETENTION_DAYS`).
- Encryption: with `BACKUP_ENCRYPTION_KEY` set every file is GnuPG symmetric AES-256 (`*.gpg`); the key reaches gpg on stdin, never on a command line. Without it the service logs a WARNING at start and writes plain files.
- Off-server copy (opt-in): with `BACKUP_REMOTE_URL` set, `rclone copy` uploads the `*.gpg` files hourly and after each nightly dump. Refused while encryption is off. It never deletes remotely: set a lifecycle rule on the bucket (e.g. 40 days).
- `db` uses `backup/pg_hba.conf` via `-c hba_file=...`: the image's defaults plus replication over the internal network, which `pg_basebackup` needs. Port 5432 stays unpublished.
- Memory: backup service limit 96m on the small host (measured ~3 MiB idle).

Enable on the server (for the desktop session; NOT done by this change):
1. Back up the current state with the OLD image first: `docker compose --env-file .env exec -T backup /bin/sh /usr/local/bin/backup.sh` (clinical dump), and the Keycloak dump: `docker compose --env-file .env exec -T keycloak-db pg_dump -U "$KEYCLOAK_DB_USER" -Fc keycloak > backups/keycloak-pre-pitr.dump; chmod 600 backups/keycloak-pre-pitr.dump`.
2. `git pull` (after the PR is merged). Edit `.env` with an editor (not `echo`, which lands in shell history): add `BACKUP_ENCRYPTION_KEY=` with the output of `openssl rand -base64 48`, generated on the server. Store a copy in the owner's password manager, OFF this server: lose it and every encrypted backup is unreadable. Optional: `BACKUP_REMOTE_URL` and the `BACKUP_REMOTE_S3_*` (or `_SFTP_*`) values.
3. Apply (`COMPOSE_FILE` in `.env` already lists the override files): `docker compose --env-file .env up -d --build db backup`. This restarts `db` once (a few seconds; the app reconnects) to turn archiving on, and builds the backup image.
4. Verify:
   - `docker compose --env-file .env exec db psql -U "$OPES_DB_OWNER_USER" -d "$OPES_DB_NAME" -tAc "show archive_mode; select archived_count, failed_count from pg_stat_archiver"`: `on`, failed_count `0`.
   - `docker compose --env-file .env exec backup backup.sh status`: `encryption: on`, one base backup listed, a dump of each database, WAL shipped (`0 waiting` most of the time). With a remote, `last_remote_ok` is set and the files appear in the bucket.
   - `docker compose --env-file .env logs --tail 30 backup`: no WARNING, no FAILED.
5. Run both restore drills below and record the result (date, backup used, output line).

Watch: if `pg_stat_archiver.failed_count` grows or `backup.sh status` shows WAL "waiting" piling up, Postgres keeps WAL in `pg_wal` until archiving works again and the disk fills. Check `docker compose logs backup`, `df -h`, `du -sh backups`.

On demand: `docker compose exec backup backup.sh dump` (both dumps now), `backup.sh base` (base backup now, e.g. before an upgrade), `backup.sh remote`, `backup.sh prune`, `backup.sh status`.

Restore drills (never touch the live database):
- Logical: `./restore-test.sh [backups/opes-<ts>.dump.gpg]` restores into a temporary database in `db`, checks `flyway_schema_history`, drops it. Decryption runs inside the backup container.
- Point in time: `./pitr-restore-test.sh "2026-11-26 09:30:00"` (UTC; no argument = replay all shipped WAL). It starts a throw-away container from `opes-backup:local` (`--network none`, 256 MB, `backups/` read-only), takes the newest base backup older than the target, replays WAL up to the target and checks `flyway_schema_history`. Output ends with `PITR RESTORE TEST OK`; the `recovery stopping before commit ...` line shows where it stopped. `PITR_KEEP=1 ./pitr-restore-test.sh "..."` keeps it running for manual SQL (`docker exec -it <name> psql -h /tmp/pitr -U <owner> <db>`); Ctrl-C discards it.
- Keycloak: decrypt a `keycloak-*.dump.gpg` the same way and `pg_restore -l` it (readable); a full restore follows the logical pattern against `keycloak-db`.

Real recovery (bad change or data loss at a known time): stop the app (`docker compose stop app`), run the PITR drill with `PITR_KEEP=1` to the chosen time and check the data there, then either copy the needed rows out, or for a full rollback: stop `db`, keep the old `pgdata` volume (never delete it), restore the base backup into a fresh volume with the `restore_command` / `recovery_target_time` settings that `backup/pitr-restore.sh` writes, start `db`, check, start `app`. After any PITR the server is on a new timeline: take a base backup at once (`backup.sh base`). Two people and the owner's go-ahead.

Tested locally (Docker Desktop, compose with the oldcpu and small-host overrides): archiving on, base backup, encrypted WAL shipping, 100 rows before a target time and 50 after it; PITR to the target returned 100 rows, to end of WAL 150; `restore-test.sh` restored the encrypted clinical dump; the Keycloak dump decrypted and listed; rclone copy to a local path sent only `*.gpg` files and was refused without a key. Not yet run on the VPS.
