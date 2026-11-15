# Single cheap VPS runbook (Docker Compose)

Prepared, NOT executed. Works on any Linux VPS (Namecheap, Hetzner, etc.) with Docker Engine + Compose v2. Pair with `docs/PILOT_DEPLOY_CHECKLIST.md` (what to supply, order of steps) and `docs/GO_LIVE_RUNBOOK.md` (platform detail).

1. Server: a recent Ubuntu/Debian LTS, firewall allowing only 22, 80, 443. Sizing is the owner's call: the JVM, the Postgres and the SPA build run on one host, so check RAM before choosing a plan (build the images elsewhere or add swap if memory is tight).
2. DNS: point an A/AAAA record for the chosen domain at the server BEFORE first start (Caddy needs it to obtain a certificate).
3. `git clone` the repo, `cd deploy/compose`, `cp .env.example .env`, `chmod 600 .env`, fill every value (see checklist). Never commit `.env`.
4. Start: `docker compose --env-file .env up -d --build`. Order is automatic: db -> migrate (Flyway as owner, 15 module folders) -> roles (runtime login role joins `opes_app`) -> app -> web (Caddy). Check `docker compose ps` and `docker compose logs migrate app`.
5. Verify: `curl -fsS https://<domain>/actuator/health/liveness`; `curl -i https://<domain>/api/v1/platform/api-flags` must answer 401 without a token.
6. First platform admin and flags: follow the checklist (all module flags stay OFF).
7. Backups: the `backup` service runs `pg_dump` (custom format) every 24 h into `deploy/compose/backups/`, deleting dumps older than 30 days. This is a logical backup on the SAME disk: copy `backups/` off the server (object storage or another host) and enable provider snapshots. There is no point-in-time recovery in this setup (RPO up to 24 h).
8. Restore test (do this once before the pilot and monthly): `./restore-test.sh` restores the newest dump into a throw-away database and checks `flyway_schema_history`, then drops it. It never touches the live database.
9. Update: `git pull`, `docker compose --env-file .env up -d --build` (migrate re-runs, forward-only). Take a manual backup first: `docker compose exec backup /bin/sh /usr/local/bin/backup.sh`.
10. Rollback: check out the previous git tag and rebuild; for schema problems restore from the pre-update dump (Flyway has no undo).
11. Logs contain no PHI by design (`config/application-prod.yml`); do not lower logger levels.

## Keycloak (primary identity broker, D1510)
12. Services `keycloak-db` (separate Postgres, never the clinical DB) and `keycloak` (image `quay.io/keycloak/keycloak:26.0`, `start --import-realm`) are in `docker-compose.yml`. The realm comes from `config/keycloak/opes-realm-export.json` (roles equal the app's role names; `tenant_id` and `allowed_facility_ids` claim mappers; audience mapper `opes-api`; TOTP required for every user without the `patient` role). All values come from `.env` (placeholders in `.env.example`); no user or secret is in the file.
13. Caddy serves Keycloak under `/auth` and answers 404 for `/auth/admin*` and `/auth/realms/master*`. Administer Keycloak through an SSH tunnel: `ssh -L 8080:localhost:8080 <host>` after `docker compose port keycloak 8080`, or `docker compose exec keycloak /opt/keycloak/bin/kcadm.sh` (the compose file publishes no Keycloak port). Change the bootstrap admin password after first login and remove the bootstrap user once a named admin with TOTP exists.
14. The import runs only when the realm does not exist yet. A later change to the realm file is applied by hand in the admin console (or `kcadm.sh`), never by wiping `kcdata`. Back up the Keycloak database too (`docker compose exec keycloak-db pg_dump -U $KEYCLOAK_DB_USER keycloak > keycloak.dump`); the `backup` service covers the clinical database only.
15. Revocation: set the user's membership to suspended (platform user-memberships admin API) and the next API call is refused (with `OPES_IDENTITY_CLAIM_SOURCE=membership`, the default in this compose file); then also disable the Keycloak user and log out their sessions so no new token is issued. With `claim-source=token` a suspension takes effect only when the access token expires (realm setting: 5 minutes).
16. Not yet proven (staging): Keycloak 26 hostname/proxy settings behind Caddy, the `amr` claim after TOTP, and the first import on a clean volume. Nothing here has been started.
