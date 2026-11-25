#!/usr/bin/env bash
# One-shot load of the SYNTHETIC clinical dataset into a TEST server's demo tenant (deploy/compose/RUNBOOK.md, "Synthetic clinical dataset").
# Run on the server from deploy/compose of the LIVE checkout (/opt/medicabria/deploy/compose) with:
#   SEED_IMAGE=<image built from the seeder branch>  TENANT=test-clinic-01  FACILITY=fac-main  bash run-clinical-seed.sh
# It never touches the running app container, its image or its configuration: it starts a throw-away container of SEED_IMAGE on the
# compose network with the live .env, the runtime DB role (RLS applies), web server on a random unpublished port (the security config needs the servlet context), and exits when the seeder is done.
set -euo pipefail
: "${SEED_IMAGE:?set SEED_IMAGE}"; : "${TENANT:?set TENANT}"; : "${FACILITY:?set FACILITY}"
PATIENTS="${PATIENTS:-120}"
set -a; . ./.env >/dev/null 2>&1; set +a
NET="$(docker compose --env-file .env ps -q db | xargs docker inspect -f '{{range $k, $v := .NetworkSettings.Networks}}{{$k}} {{end}}' | awk '{print $1}')"
# the seeder refuses a tenant that is not flagged demo: flag exactly this tenant (owner role; synthetic test tenant only)
docker compose --env-file .env exec -T db psql -U "$OPES_DB_OWNER_USER" -d "$OPES_DB_NAME" -v ON_ERROR_STOP=1 -c "update platform.tenants set is_demo = true where tenant_id = '${TENANT}'"
docker run --rm --name opes-clinical-seed --network "$NET" --add-host "${OPES_DOMAIN}:host-gateway" \
  -e SPRING_PROFILES_ACTIVE=prod -e OPES_DB_URL -e OPES_DB_USER -e OPES_DB_PASSWORD -e OPES_JWT_ISSUER_URI -e OPES_KEYCLOAK_AUDIENCE -e OPES_SECURITY_MODE \
  -e OPES_SECURITY_STEP_UP_SECRET -e EXPORT_HMAC_MASTER_SECRET -e OPES_CORS_ALLOWED_ORIGINS -e OPES_IDENTITY_CLAIM_SOURCE -e OPES_JOBS_ENABLED=false \
  -e JAVA_TOOL_OPTIONS="-Xms128m -Xmx512m -XX:+UseSerialGC" \
  "$SEED_IMAGE" \
  --server.port=0 --opes.security.environment=test \
  --opes.seed.clinical.enabled=true --opes.seed.clinical.allow-prod-profile=true --opes.seed.clinical.run-on-startup=true \
  --opes.seed.clinical.tenant-id="$TENANT" --opes.seed.clinical.facility-id="$FACILITY" --opes.seed.clinical.patients="$PATIENTS" \
  --opes.seed.clinical.enable-gates=triage_scoring,news2_scoring
