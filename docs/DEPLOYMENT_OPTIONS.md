# Deployment options for the pilot (comparison)

Status: preparation only; nothing deployed. No prices are quoted on purpose: provider prices change and depend on region and size, so use each provider's calculator. The owner decides.

| | Single VPS (Docker Compose) | AWS (ECS Fargate/App Runner + RDS) | Google Cloud (Cloud Run + Cloud SQL) |
|---|---|---|---|
| Files | `deploy/compose/` | `deploy/aws/README.md` | `deploy/gcp/README.md`, existing `infra/terraform` |
| Main cost drivers | one monthly server plan; storage and off-site backup copy | Fargate hours, RDS class/storage/Multi-AZ, load balancer, NAT gateway, data transfer | Cloud SQL instance/storage/HA, Cloud Run CPU/memory and min instances, load balancer, egress |
| Cost predictability | highest (flat plan) | medium; several metered items | medium; several metered items |
| Database backups / PITR | pg_dump nightly, 30-day retention, same host unless copied off; NO point-in-time recovery (RPO up to 24 h) | RDS automated backups with PITR within the retention window you configure | Cloud SQL automated backups + PITR when enabled |
| Availability | single host, single point of failure; restore from dump after a failure | Multi-AZ optional | HA optional; Cloud Run restarts instances |
| Patching / ops effort | you patch OS, Docker, Postgres minor versions, monitor disk, test restores | provider patches DB and platform; you manage IAM, networking, task definitions | provider patches DB and platform; you manage IAM, networking, Cloud Run config |
| TLS | Caddy, automatic Let's Encrypt | ACM + ALB (or App Runner) | managed certificate |
| Fit for a pilot | good if the owner accepts the DR limits and does the ops | good if AWS skills exist | good: repo already has a Cloud Run CD workflow (manual-only) and terraform draft |

## Data residency (health data)
Patient data is health data: before real data goes in, the owner must decide in which country it may be stored and confirm it against the applicable law and clinic agreements (needs legal advice; not decided in this repo). Check the region of every component: database, backups (a VPS copy shipped to another country counts), logs, the SPA host, and Firebase/Firestore if used for identity (`OPES_SECURITY_MODE=firebase` sends authentication traffic to Google). See `scripts/measure-gcp-region-latency.sh` for latency per region and `docs/GO_LIVE_RUNBOOK.md`.

## Honest notes
- VPS is cheapest and simplest but you own security patching, disk-full risk and disaster recovery; the compose backup lives on the same disk until you copy it off. 
- Managed options reduce database ops and give PITR, at the price of more moving parts and a bill that varies with usage.
- Identity is separate from hosting: Keycloak (not included in the compose stack) or Firebase must be chosen first (`docs/IDENTITY_BRIDGE_DECISION.md`). The compose file assumes an external issuer.
- The Dockerfile has not been built in an environment with a Docker daemon by this preparation (see the PR description); build it once in CI or locally first.
