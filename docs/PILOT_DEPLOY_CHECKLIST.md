# Pilot deploy checklist (owner)

Nothing is deployed by this repo. Items below are what YOU must supply and the order to do them. Never put real values in git.

## What the owner must supply
1. Hosting choice (VPS / AWS / GCP) and the data-residency decision (docs/DEPLOYMENT_OPTIONS.md).
2. Domain name with DNS you control; an email address for TLS certificate notices.
3. Database: name, owner role + password, runtime role + password (strong, unique).
4. Identity: Keycloak realm issuer URL, OR a Firebase project id (`OPES_FIREBASE_PROJECT_ID`) and Firebase web config for the SPA with `OPES_SECURITY_MODE=firebase`. Decision pending in docs/IDENTITY_BRIDGE_DECISION.md.
5. Two random secrets: `OPES_SECURITY_STEP_UP_SECRET`, `EXPORT_HMAC_MASTER_SECRET`.
6. SMTP host/port/user/password: only if email is wanted; the backend has no mail integration wired today, so this is a placeholder in `.env.example`.
7. Off-server backup destination (storage bucket or second host).
8. A named person who runs the monthly restore test.

## Order of steps
1. Resolve open launch blockers that apply to real patient data: `docs/LAUNCH_BLOCKERS.md`.
2. Build the image once (`docker build -t opes-api:test .`) and the SPA; fix anything the first build shows.
3. Provision the host/database; point DNS.
4. Fill the environment (`deploy/compose/.env` or provider secret manager). Set `VITE_DEMO_SEED=false` for the SPA build (the compose web image forces it). Never enable demo seed, `db/demo`, or `OPES_SANDBOX_SEED_ENABLED` in a pilot.
5. Run `scripts/preflight-check.sh --env-file <file>`; it must show 0 FAIL.
6. Migrations with Flyway as the owner role over the 15 per-module folders (compose `migrate` service does this); then grant `opes_app` to the runtime role (compose `roles` service). Keep the `flyway info` output.
7. Start the app (profile `prod`); check `/actuator/health/liveness`.
8. Create the first platform admin using the existing bootstrap: the control-plane function `platform.cp_create_first_admin` (migration V1231) via the `platform_admin` path, or the owner-SQL path in docs/GO_LIVE_RUNBOOK.md section 6 while identity issuance (blocker I6) is still open.
9. Provision the pilot tenant (docs/CLINIC_PROVISIONING.md, docs/CLINIC_ONBOARDING_CHECKLIST.md).
10. All module flags (`api.<module>`) start OFF; the clinic works on the offline path. Enable one module at a time per GO_LIVE_RUNBOOK section 7 only after that module's legacy data is imported and reconciled. Keep `api.workforce`, `api.keys`, `api.webhooks`, AI and others OFF until their blockers close.
11. Run a backup, then `restore-test.sh`, before the first real record.
12. Smoke checks (GO_LIVE_RUNBOOK section 9), then clinic training (docs/CLINIC_TRAINING.md).
13. Rollback is always: flag OFF per module; redeploy previous image; restore from backup for schema problems.
