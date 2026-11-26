#!/usr/bin/env bash
# One-shot fill of the platform MASTER CATALOGUE from the institutional reference data of the synthetic clinical seed, then auto-link of the listed
# tenants' existing catalogue items (high-confidence matches only; nothing linked twice; re-running creates nothing).
# Run on the server from deploy/compose of the LIVE checkout (/opt/medicabria/deploy/compose), AFTER the master catalogue migrations (V60680/V60681) are deployed:
#   SEED_IMAGE=<image built from this branch>  PLATFORM_TENANT=test-clinic-01  LINK_TENANTS=test-clinic-01  DRY_RUN=true  bash run-master-catalogue-seed.sh
# DRY_RUN=true (default) writes nothing and logs the counts; DRY_RUN=false applies. It never touches the running app container, its image or its
# configuration: a throw-away container of SEED_IMAGE on the compose network with the live .env and the runtime DB role (RLS applies), exits when done.
set -euo pipefail
: "${SEED_IMAGE:?set SEED_IMAGE}"; : "${PLATFORM_TENANT:?set PLATFORM_TENANT}"
LINK_TENANTS="${LINK_TENANTS:-}"
DRY_RUN="${DRY_RUN:-true}"
set -a; . ./.env >/dev/null 2>&1; set +a
NET="$(docker compose --env-file .env ps -q db | xargs docker inspect -f '{{range $k, $v := .NetworkSettings.Networks}}{{$k}} {{end}}' | awk '{print $1}')"
docker run --rm --name opes-master-catalogue-seed --network "$NET" --add-host "${OPES_DOMAIN}:host-gateway" \
  -e SPRING_PROFILES_ACTIVE=prod -e OPES_DB_URL -e OPES_DB_USER -e OPES_DB_PASSWORD -e OPES_JWT_ISSUER_URI -e OPES_KEYCLOAK_AUDIENCE -e OPES_SECURITY_MODE \
  -e OPES_SECURITY_STEP_UP_SECRET -e EXPORT_HMAC_MASTER_SECRET -e OPES_CORS_ALLOWED_ORIGINS -e OPES_IDENTITY_CLAIM_SOURCE -e OPES_JOBS_ENABLED=false \
  -e JAVA_TOOL_OPTIONS="-Xms128m -Xmx512m -XX:+UseSerialGC" \
  "$SEED_IMAGE" \
  --server.port=0 --opes.security.environment=test \
  --opes.seed.master-catalogue.enabled=true --opes.seed.master-catalogue.dry-run="$DRY_RUN" \
  --opes.seed.master-catalogue.platform-tenant-id="$PLATFORM_TENANT" --opes.seed.master-catalogue.link-tenant-ids="$LINK_TENANTS"
