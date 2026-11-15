# AWS option (step-by-step, no IaC applied)

Nothing here has been run. Costs are NOT stated; use the AWS Pricing Calculator. Pick a region by the owner's data-residency decision (see `docs/DEPLOYMENT_OPTIONS.md`).

Target: ECS Fargate (or App Runner) running the repo `Dockerfile` image, RDS for PostgreSQL 16, Application Load Balancer or App Runner TLS, Secrets Manager.

1. ECR: create a private repository; build and push the image (`docker build -t <acct>.dkr.ecr.<region>.amazonaws.com/opes-api:<sha> .`).
2. Network: VPC with private subnets for tasks and RDS; RDS security group allows 5432 only from the task security group.
3. RDS PostgreSQL 16: private, encrypted (KMS), automated backups with a retention period you choose (this also gives point-in-time recovery), Multi-AZ optional (cost driver), deletion protection on. Create the owner role; run Flyway from a one-off ECS task or a bastion with the 15 per-module locations (see `deploy/compose/docker-compose.yml` migrate service); then `GRANT opes_app TO <runtime login role>`.
4. Secrets Manager: `OPES_DB_PASSWORD`, `OPES_SECURITY_STEP_UP_SECRET`, `EXPORT_HMAC_MASTER_SECRET`; plain env: `SPRING_PROFILES_ACTIVE=prod`, `OPES_DB_URL`, `OPES_DB_USER`, `OPES_JWT_ISSUER_URI`, `OPES_SECURITY_MODE`, `OPES_FIREBASE_PROJECT_ID`, `OPES_CORS_ALLOWED_ORIGINS`, `OPES_TRUSTED_PROXY_HOPS=1`.
5. ECS task definition: port 8080, health check `GET /actuator/health/liveness`, desired count 1 for a pilot; ALB with ACM certificate on 443 -> 8080.
6. SPA: build with `VITE_DEMO_SEED=false` and host on S3 + CloudFront (or the compose `web` image). 
7. Run `scripts/preflight-check.sh --env-file <file>` before the first start.

Cost drivers (verify with the calculator, these are estimates of WHAT costs, not amounts): Fargate vCPU/memory hours, RDS instance class and storage, ALB hourly + LCUs, NAT gateway (often the surprise), data transfer, CloudWatch logs, Secrets Manager secrets.
