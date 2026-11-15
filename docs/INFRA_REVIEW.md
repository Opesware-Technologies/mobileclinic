# Infrastructure review (infra/terraform): unvalidated assumptions

Status: **READ-ONLY REVIEW by reading** (D320). The `terraform` binary is not available in the sandbox, so neither `terraform fmt` nor `terraform validate` was run, nothing was initialised and nothing was planned or applied. Every statement below is an assumption until the owner runs `terraform init && terraform validate && terraform plan` against a real project. No project id or region is invented: both stay variables without defaults (blocker O1).

Only one edit was made to the Terraform: the secret NAME list in `google_secret_manager_secret.secrets` was extended (see section 3). It is untested for the same reason.

## 1. Resources (what the files create)
APIs enabled (run, sqladmin, secretmanager, artifactregistry, storage, monitoring, iamcredentials, sts, pubsub); Artifact Registry repo; 3 service accounts (api, keycloak, deployer); Workload Identity pool + GitHub provider restricted to `var.github_repository`; Cloud SQL Postgres 16 (REGIONAL, PITR, 7 days logs, deletion protection); databases `opes` and `keycloak_db`; Secret Manager secrets; exports bucket; Pub/Sub topic + DLQ topic; Cloud Run services api and keycloak; 2 alert policies + email channel.

## 2. Defects and gaps found (fix or consciously accept before the first apply)
| # | Finding | Why it matters |
|---|---|---|
| D1 | **Cloud SQL has `ipv4_enabled = false` and no `private_network`**. No IP at all, so Cloud Run cannot reach it | Needs either private IP (VPC, private service access, Serverless VPC connector or Direct VPC egress on Cloud Run) or a public IP with authorised connection through the Cloud SQL connector. Decision belongs to the owner (BLOCKERS item 4) |
| D2 | The `cloudsql` volume is declared on both Cloud Run services but **no `volume_mounts` block** mounts it | The socket will not exist; the JDBC URL cannot use `/cloudsql/<connection>` |
| D3 | API service has **no database variables**: `OPES_DB_URL`, `OPES_DB_USER`, `OPES_DB_PASSWORD` (secret `db-app-password` exists but is not injected) | The app cannot start in profile prod (fails closed by design) |
| D4 | API service lacks `SPRING_PROFILES_ACTIVE=prod`, `OPES_JWT_ISSUER_URI`, `OPES_API_V1_ENABLED=true`, `OPES_JOBS_ENABLED=false` | Without `OPES_API_V1_ENABLED` no module controller exists (runbook section 5); jobs must be explicitly OFF |
| D5 | **No `google_sql_user` and no role setup**: nothing creates the runtime login role, the migration/owner role, or `GRANT opes_app TO <login role>` | See section 5. Roles are a manual DBA step per runbook 3.1/3.3 |
| D6 | No `google_cloud_run_v2_service_iam_member` for `roles/run.invoker` | Services are private by default; the SPA and clinics cannot call the API until the owner decides public invoker vs IAP vs a load balancer. The API does its own JWT validation |
| D7 | Keycloak: no admin password env, no hostname/proxy settings, no realm file shipped in the image (the `--import-realm` expects `config/keycloak` baked into `var.keycloak_image`); `keycloak-admin-password` secret has no `env` reference; the keycloak DB user and its grants are not created | Keycloak will not start as written |
| D8 | No readiness/startup probes, CPU/memory limits, `max_instance_count`, request timeout or ingress setting on the API | Defaults apply; Spring Boot start-up of 60 s+ needs a startup probe on `/actuator/health/liveness` |
| D9 | `deployer` has `run.developer` and `act as api` only: it cannot act as the keycloak SA and has no Secret Manager rights (fine: it should not read secrets) | Confirm Cloud Run deploys of the keycloak service are manual or add actAs |
| D10 | Pub/Sub: topics only; no subscriptions, no dead-letter policy, no publisher wiring (outbox relay has no `MessagePublisherPort` bean, BLOCKERS item 3) | Harmless while `opes.jobs.enabled=false` |
| D11 | Alert policy `sql_cpu` has no `database_id` filter; `api_5xx` threshold (5 over 5 min) is a placeholder | Tune after staging |
| D12 | Exports bucket is created and the API granted `objectUser`, but no code path is verified to use it | Remove or confirm |
| D13 | `api_image` is described as "Jib-built" while a Dockerfile also exists (`build-image.yml` smoke-tests the Dockerfile, `cd-cloud-run.yml` uses Jib) | Pick one image path for production (blocker O7) |
| D14 | Provider `~> 6.0` and `ssl_mode = "ENCRYPTED_ONLY"`, `auto {}` replication, `deletion_protection` attribute on the SQL instance | Argument names depend on the provider minor version; `validate` must confirm |
| D15 | No remote backend for Terraform state | State holds no secret values (secrets are created empty) but must be stored somewhere durable; owner choice |

## 3. Secrets by NAME (values are set out-of-band, never in Terraform, git or tickets)
Terraform names are prefixed `opes-<environment>-`. Status of each against `docs/GO_LIVE_RUNBOOK.md` section 4:

| Terraform secret | Maps to | In the original file | Now |
|---|---|---|---|
| `db-app-password` | `OPES_DB_PASSWORD` | yes | yes (NOT yet injected into Cloud Run: D3) |
| `step-up-secret` | `OPES_SECURITY_STEP_UP_SECRET` | yes | yes (injected) |
| `db-keycloak-password` | Keycloak `KC_DB_PASSWORD` | yes | yes (injected) |
| `keycloak-admin-password` | Keycloak admin | yes | yes (not injected: D7) |
| `hmac-master-secret` | `EXPORT_HMAC_MASTER_SECRET` | **MISSING** | added (names only), API accessor granted, **not injected as env yet** |
| `webhooks-secret-key` | `OPES_WEBHOOKS_SECRET_KEY` (base64, 32 bytes; only when `api.webhooks` is used) | **MISSING** | added, accessor granted, not injected |
| `identity-exchange-secret` | `OPES_IDENTITY_EXCHANGE_SECRET` (at least 32 bytes; only for identity option B) | **MISSING** | added, accessor granted, not injected |
| `db-migration-password` | migration/owner role password (ops only) | **MISSING** | added, **no accessor for the API** (deliberate: the app must never hold the owner password); grant it to the person or job running Flyway only |

Adding a secret name does not set its value: the owner must add a version for each (`gcloud secrets versions add`, by the owner, not by this repository). `scripts/preflight-check.sh` rejects the shipped fallback HMAC literal, so the app will not start in prod without `EXPORT_HMAC_MASTER_SECRET`.

## 4. IAM and networking assumptions
- Least privilege is assumed correct: api SA gets `cloudsql.client`, `pubsub.publisher`, accessor on named secrets, `objectUser` on the bucket; keycloak SA gets `cloudsql.client` and its two secrets. Verify no Editor/Owner is granted elsewhere in the project (not visible from these files).
- Workload Identity Federation is restricted by `attribute.repository`. Assumption: the owner sets `var.github_repository` to the exact `owner/repo`; consider also restricting by branch/ref.
- Egress restriction for the webhook worker (blocker S8) is not in the Terraform.
- No VPC, firewall, Cloud Armor, custom domain or TLS certificate resources exist: all are owner decisions.

## 5. Cloud SQL roles and RLS compatibility (must match runbook section 3)
1. The app must connect as a NON-owner, NOBYPASSRLS login role that is a member of `opes_app`; `opes_app` itself is created by migration V1000. Terraform must not make the app connect as `postgres` or as the owner.
2. The migration/owner role must be able to `GRANT ... TO CURRENT_USER` for `opes_tenant_lister` and `opes_platform_admin` and run `ALTER FUNCTION ... OWNER TO` (V1004, V1070). On Cloud SQL there is no SUPERUSER: the built-in `cloudsqlsuperuser` membership (granted to users created via `google_sql_user`) must be checked on staging; this is the most likely first-run failure (blocker O2).
3. FORCE RLS applies to the owner role too unless it has BYPASSRLS, so provisioning SQL must `set_config('app.tenant_id', ...)` first (runbook 3.3).
4. `google_sql_user` would put a password into Terraform state; the review recommends creating users out-of-band (or IAM database authentication, not implemented in the app) rather than adding `google_sql_user` blindly.
5. Database flags: only `log_checkpoints`. Nothing sets `row_security`; do not set `row_security=off` anywhere.

## 6. Cloud Run settings assumptions
`min_instance_count = 1` for the API (keeps a warm instance; jobs stay OFF so several instances are safe), 2 for Keycloak. Not set: max instances, concurrency, CPU/memory, timeout, startup probe, ingress, `launch_stage`. Graceful shutdown is configured in `config/application-prod.yml` (30 s) and must be <= Cloud Run's termination grace (10 s default window is shorter: set the API's termination period or accept the cut). Treat as unvalidated.

## 7. Migration step (OWNER role)
Not in Terraform and must not run inside the app (`spring.flyway.enabled=false`). Run Flyway with the 15 per-module locations (runbook 3.2, `docker-compose.local.yml` shows the list) using the owner role from a trusted machine or a Cloud Run **job** with the `db-migration-password` secret. A Cloud Run job resource for it is not defined here (owner decision). Release order and rollback: `docs/RELEASE_AND_ROLLBACK.md`.

## 8. Region
`var.region` has no default and Cloud SQL, Cloud Run, Artifact Registry and the bucket share it. Run `scripts/measure-gcp-region-latency.sh` from Douala first; no region is chosen here. Data-residency and Cameroonian health-data rules for the chosen region are the owner's legal decision.

## 9. How to validate (owner, in a safe project)
`terraform fmt -check -recursive infra/terraform`, `terraform init -backend=false`, `terraform validate`, then `terraform plan` with `-var` values supplied by the owner; review the plan line by line before any apply.
