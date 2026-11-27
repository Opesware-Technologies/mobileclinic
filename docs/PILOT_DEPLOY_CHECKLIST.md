# Pilot deploy checklist (owner)

Nothing is deployed by this repo. Items below are what YOU must supply and the order to do them. Never put real values in git.

## What the owner must supply
1. Hosting choice (VPS / AWS / GCP) and the data-residency decision (docs/DEPLOYMENT_OPTIONS.md).
2. Domain name with DNS you control; an email address for TLS certificate notices.
3. Database: name, owner role + password, runtime role + password (strong, unique).
4. Identity (owner decision 2026-11-15, baseline item 38: Keycloak OIDC is the primary broker, D1510): `OPES_SECURITY_MODE=keycloak`, `OPES_JWT_ISSUER_URI=https://<domain>/auth/realms/opes`, `OPES_KEYCLOAK_AUDIENCE=opes-api`, `OPES_IDENTITY_CLAIM_SOURCE=membership`, plus a Keycloak DB user/password and a bootstrap admin user/password (all placeholders in `deploy/compose/.env.example`; values only on the server). Firebase (`OPES_SECURITY_MODE=firebase`) is no longer the preferred option and stays only as a fallback (docs/IDENTITY_BRIDGE_DECISION.md part 3).
5. Two random secrets: `OPES_SECURITY_STEP_UP_SECRET`, `EXPORT_HMAC_MASTER_SECRET`.
6. SMTP host/port/user/password (Hostinger: `smtp.hostinger.com`, port 465, implicit SSL): the public website forms (contact, proposals, sign-up requests) are e-mailed to `OPES_INTAKE_NOTIFY_TO` (default medicabria@opeshealthsystems.com) from `OPES_INTAKE_MAIL_FROM` (default `SMTP_USER`). Without them the submissions are still stored and listed in Platform admin; set `OPES_WEBSITE_INTAKE_HASH_SALT` and `OPES_ARTICLE_FEEDBACK_HASH_SALT` too.
7. Off-server backup destination (storage bucket or second host).
8. A named person who runs the monthly restore test.

## Order of steps
1. Resolve open launch blockers that apply to real patient data: `docs/LAUNCH_BLOCKERS.md`.
2. Build the image once (`docker build -t opes-api:test .`) and the SPA; fix anything the first build shows.
3. Provision the host/database; point DNS.
4. Fill the environment (`deploy/compose/.env` or provider secret manager). Set `VITE_DEMO_SEED=false` for the SPA build (the compose web image forces it). Never enable demo seed, `db/demo`, or `OPES_SANDBOX_SEED_ENABLED` in a pilot.
5. Run `scripts/preflight-check.sh --env-file <file>`; it must show 0 FAIL.
6. Migrations with Flyway as the owner role over every per-module folder under `db/migration` (the compose `migrate` service discovers them at run time; `scripts/check-migrate-locations.sh`, run by the preflight self-test, fails if a folder is not covered); then grant `opes_app` to the runtime role (compose `roles` service). Keep the `flyway info` output.
7. Start the app (profile `prod`); check `/actuator/health/liveness`. With Keycloak: `docker compose logs keycloak` must show the `opes` realm imported; `curl -fsS https://<domain>/auth/realms/opes/.well-known/openid-configuration` must answer and `https://<domain>/auth/admin/` and `/auth/realms/master` must answer 404 (not exposed). The app refuses to start in keycloak mode under `prod` without `OPES_KEYCLOAK_AUDIENCE`.
7a. Keycloak users (GO_LIVE_RUNBOOK section 6): per person set attributes `tenant_id` and `allowed_facility_ids`, assign realm roles, and create the matching `platform.user_memberships` row (the row decides at every request). Every non-patient user is forced to enrol TOTP at first login by the realm flow `opes-browser`. Before real patient data: in staging confirm (a) the access token carries `aud` containing `opes-api`, `realm_access.roles`, `tenant_id`, `allowed_facility_ids`, (b) whether Keycloak emits an `amr` claim of `otp`/`mfa` after TOTP (the backend sets `mfaVerified` only from it; if absent, step-up routes refuse, which is fail closed and needs an `amr` mapper or the acr-based adaptation), (c) suspending a membership makes the next API call 403.
8. Create the first platform admin using the existing bootstrap: the control-plane function `platform.cp_create_first_admin` (migration V1231) via the `platform_admin` path, or the owner-SQL path in docs/GO_LIVE_RUNBOOK.md section 6 while identity issuance (blocker I6) is still open.
9. Provision the pilot tenant (docs/CLINIC_PROVISIONING.md, docs/CLINIC_ONBOARDING_CHECKLIST.md).
10. All module flags (`api.<module>`) start OFF; the clinic works on the offline path. Enable one module at a time per GO_LIVE_RUNBOOK section 7 only after that module's legacy data is imported and reconciled. Keep `api.workforce`, `api.keys`, `api.webhooks`, AI and others OFF until their blockers close.
11. Run a backup, then `restore-test.sh`, before the first real record.
12. Smoke checks (GO_LIVE_RUNBOOK section 9), then clinic training (docs/CLINIC_TRAINING.md).
12a. Single-VPS test bring-up with Keycloak, step by step (`.env`, DNS/TLS, realm import, first admin with `tenant_id` + TOTP, verification, open decisions): `deploy/compose/RUNBOOK.md`, section "Bring-up on one VPS for testing". Not executed here.
13. Rollback is always: flag OFF per module; redeploy previous image; restore from backup for schema problems.
