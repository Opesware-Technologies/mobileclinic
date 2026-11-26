# Single cheap VPS runbook (Docker Compose)

Prepared, NOT executed. Works on any Linux VPS (Namecheap, Hetzner, etc.) with Docker Engine + Compose v2. Pair with `docs/PILOT_DEPLOY_CHECKLIST.md` (what to supply, order of steps) and `docs/GO_LIVE_RUNBOOK.md` (platform detail).

1. Server: a recent Ubuntu/Debian LTS, firewall allowing only 22, 80, 443. Sizing is the owner's call: the JVM, the Postgres and the SPA build run on one host, so check RAM before choosing a plan (build the images elsewhere or add swap if memory is tight).
2. DNS: point an A/AAAA record for the chosen domain at the server BEFORE first start (Caddy needs it to obtain a certificate).
3. `git clone` the repo, `cd deploy/compose`, `cp .env.example .env`, `chmod 600 .env`, fill every value (see checklist). Never commit `.env`.
4. Start: `docker compose --env-file .env up -d --build`. Order is automatic: db -> migrate (Flyway as owner; every per-module folder under `db/migration` is discovered at run time, see `scripts/check-migrate-locations.sh`) -> roles (runtime login role joins `opes_app`) -> app -> web (Caddy). Check `docker compose ps` and `docker compose logs migrate app`.
5. Verify: `curl -fsS https://<domain>/actuator/health/liveness`; `curl -i https://<domain>/api/v1/platform/api-flags` must answer 401 without a token.
6. First platform admin and flags: follow the checklist (all module flags stay OFF).
7. Backups: the `backup` service runs `pg_dump` (custom format) every 24 h into `deploy/compose/backups/`, deleting dumps older than 30 days. This is a logical backup on the SAME disk: copy `backups/` off the server (object storage or another host) and enable provider snapshots. There is no point-in-time recovery in this setup (RPO up to 24 h).
8. Restore test (do this once before the pilot and monthly): `./restore-test.sh` restores the newest dump into a throw-away database and checks `flyway_schema_history`, then drops it. It never touches the live database.
9. Update: `git pull`, `docker compose --env-file .env up -d --build` (migrate re-runs, forward-only). Take a manual backup first: `docker compose exec backup /bin/sh /usr/local/bin/backup.sh`.
10. Rollback: check out the previous git tag and rebuild; for schema problems restore from the pre-update dump (Flyway has no undo).
11. Logs contain no PHI by design (`config/application-prod.yml`); do not lower logger levels.

## Keycloak (primary identity broker, D1510)
12. Services `keycloak-db` (separate Postgres, never the clinical DB) and `keycloak` (image `quay.io/keycloak/keycloak:26.0`, `start --import-realm`) are in `docker-compose.yml`. The realm comes from `config/keycloak/opes-realm-export.json` (roles equal the app's role names; `tenant_id`, `allowed_facility_ids`, `realm_access.roles`, `amr` mappers; audience mapper `opes-api`; public SPA client `opes-web` with PKCE S256 and an exact redirect URI `https://<domain>/`; TOTP required for every user without the `patient` role). The file contains no users, no credentials and no client secrets.
13. Caddy serves Keycloak under `/auth` and answers 404 for `/auth/admin*` and `/auth/realms/master*`. Administer Keycloak through an SSH tunnel or `docker compose exec keycloak /opt/keycloak/bin/kcadm.sh` (the compose file publishes no Keycloak port). Change the bootstrap admin password after first login and remove the bootstrap user once a named admin with TOTP exists.
14. The import runs only when the realm does not exist yet. A later change to the realm file is applied by hand in the admin console (or `kcadm.sh`), never by wiping `kcdata`. Back up the Keycloak database too (`docker compose exec keycloak-db pg_dump -U $KEYCLOAK_DB_USER keycloak > keycloak.dump`); the `backup` service covers the clinical database only.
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

## Small host memory limits (opt-in, ~2 GB VPS)

Use when the host has about 2 GB RAM and `free -h` shows swap in use or Keycloak is slow (seconds per request). On a normal dedicated server leave it off.
Without it the app JVM sizes its heap from the HOST RAM (75% = ~1.5 GB on a 1.9 GB VPS) and pushes everything else into swap.

- Enable: in `.env` set `COMPOSE_FILE=docker-compose.yml:docker-compose.oldcpu.yml:docker-compose.small-host.yml` (omit `oldcpu` if not needed), then `docker compose --env-file .env up -d`.
- Limits: app 640m (heap 384m), keycloak 576m (heap 320m), db 192m, keycloak-db 128m, web 64m, backup 64m; ~1.63 GB total.
- Check: `docker stats --no-stream --format "{{.Name}} {{.MemUsage}}"` (each container under its limit), `free -h` (swap use should fall),
  and `docker inspect -f '{{.Name}} {{.State.OOMKilled}} {{.RestartCount}}' opes-pilot-app-1 opes-pilot-keycloak-1` (expect `false 0`).
- If a container is OOM-killed or keeps restarting, raise its `mem_limit` (and the matching heap) in docker-compose.small-host.yml.

## Synthetic clinical dataset (TEST servers only)
`ClinicalJourneySeeder` (package `com.opeshealth.sandbox`) loads ~120 synthetic patient journeys (registration, queue, triage + NEWS2, consultation, labs, imaging, prescription verified and dispensed, ~35% admissions with eMAR injections and discharge, follow-ups, invoices and payments) plus institutional catalogues (74 lab tests with reference ranges, 31 imaging/ECG procedures, 500 drugs as catalogue items, approved tariffs, pharmacy stock items and ATC identifiers). Every step goes through the application services as the clinic's own staff logins (read from `platform.user_memberships`), so roles, RLS, audit and outbox apply. It is OFF unless `opes.seed.clinical.enabled=true`, refuses environments other than demo/test/local, refuses the `prod` profile unless `opes.seed.clinical.allow-prod-profile=true` is also set, and refuses any tenant whose `platform.tenants.is_demo` is false.

1. Back up both databases (`docker compose --env-file .env exec -T backup /bin/sh /usr/local/bin/backup.sh`; `docker compose --env-file .env exec -T keycloak-db pg_dump -U "$KEYCLOAK_DB_USER" keycloak > backups/keycloak-<ts>.sql; chmod 600 backups/keycloak-<ts>.sql`).
2. Build the seeder image from a SEPARATE worktree (never switch `/opt/medicabria` off main, never restart `app`): `git -C /opt/medicabria worktree add /opt/medicabria-seed <branch>`; `docker build -t opes-clinical-seed:<sha> /opt/medicabria-seed`.
3. From `/opt/medicabria/deploy/compose`: `SEED_IMAGE=opes-clinical-seed:<sha> TENANT=test-clinic-01 FACILITY=fac-main bash /opt/medicabria-seed/scripts/seed/run-clinical-seed.sh`. It flags that one tenant `is_demo=true`, runs a throw-away container (web server on an unpublished random port, runtime DB role) and exits; the log line `clinical seed: ...` lists created/failed counts per step. It also switches ON the clinic gates `triage_scoring` and `news2_scoring` for that tenant (audited, sign-off `SYNTHETIC-TEST-CLINIC-SEED`).
4. Idempotent: a re-run replays recorded steps (markers `clinical-seed:v1:*` in `platform.idempotency_keys`) and continues where a failed run stopped; the final marker `clinical-seed:v1:done` is written only when no step failed.
5. Removal: `docker compose --env-file .env exec -T db psql -U "$OPES_DB_OWNER_USER" -d "$OPES_DB_NAME" -v tenant=test-clinic-01 -f - < /opt/medicabria-seed/scripts/seed/remove-clinical-seed.sql` (dry run, prints counts), then again with `-v apply=1`. Append-only trails (outbox, audit) are kept by design.
6. Afterwards the catalogues are ordinary clinic data: names and active flag in the revenue catalogue screen, prices through tariff changes (maker-checker), lab reference ranges in diagnostics controls, stock items in pharmacy stock.
