# Google Cloud option (step-by-step, no IaC applied)

Nothing here has been run. Costs are NOT stated; use the Google Cloud Pricing Calculator. The repo already has `infra/terraform` (write-only, never validated: review before any use) and `.github/workflows/cd-cloud-run.yml` (manual-only, requires typing DEPLOY; keep it that way).

Target: Cloud Run (repo `Dockerfile` image) + Cloud SQL for PostgreSQL 16 + Secret Manager. Choose the region by the owner's data-residency decision (`scripts/measure-gcp-region-latency.sh` exists for latency).

1. Artifact Registry: create a Docker repo; build and push the image.
2. Cloud SQL PostgreSQL 16: private IP (or the Cloud SQL connector), automated backups + point-in-time recovery enabled, deletion protection on; HA is optional (cost driver). Create the owner role; run Flyway with the 15 per-module locations through the Cloud SQL Auth Proxy; then `GRANT opes_app TO <runtime login role>`. Managed Postgres withholds SUPERUSER: see `docs/GO_LIVE_RUNBOOK.md` section 3.3.
3. Secret Manager: `OPES_DB_PASSWORD`, `OPES_SECURITY_STEP_UP_SECRET`, `EXPORT_HMAC_MASTER_SECRET`; mount as env on the service. Plain env as in `deploy/aws/README.md` step 4.
4. Cloud Run service: port 8080, `--min-instances` 0 or 1 (1 avoids cold starts of the JVM but costs always-on), `OPES_TRUSTED_PROXY_HOPS=1`, Cloud SQL connection attached, startup/liveness probe `/actuator/health/liveness`, memory sized for the JVM (check).
5. Custom domain via Cloud Run domain mapping or a load balancer (managed certificate). SPA: Firebase Hosting or the compose `web` image, built with `VITE_DEMO_SEED=false`.
6. Run `scripts/preflight-check.sh --env-file <file>` first.

Cost drivers (verify): Cloud SQL instance + storage + backups, Cloud Run CPU/memory/requests and min instances, load balancer if used, egress, Secret Manager, logging.
