#!/usr/bin/env bash
# READ-ONLY staging smoke check (docs/DEPLOY_DAY_CHECKLIST.md, docs/RELEASE_AND_ROLLBACK.md).
# Usage:  OPES_BASE_URL=https://<host> OPES_BEARER_TOKEN=<token> scripts/staging-smoke.sh
# Only GET requests are made. The token is read from the environment, handed to curl on stdin (never on a command line,
# never echoed) and never printed. Exit 0 = all PASS, 1 = at least one FAIL, 2 = usage error.
set -u
BASE="${OPES_BASE_URL:-}"
TOKEN="${OPES_BEARER_TOKEN:-}"
if [ -z "$BASE" ] || [ -z "$TOKEN" ]; then
  echo "usage: OPES_BASE_URL=<https://host> OPES_BEARER_TOKEN=<token> $0   (both are read from the environment)" >&2
  exit 2
fi
BASE="${BASE%/}"
fails=0
BODY="$(mktemp)"; trap 'rm -f "$BODY"' EXIT

# get <path> <auth: yes|no>  -> prints the HTTP status (000 on connection failure); body in $BODY. GET only.
get() {
  if [ "$2" = "yes" ]; then
    printf 'header = "Authorization: Bearer %s"\n' "$TOKEN" | curl -sS -o "$BODY" -w '%{http_code}' -X GET --max-time 15 -K - "$BASE$1" 2>/dev/null || echo 000
  else
    curl -sS -o "$BODY" -w '%{http_code}' -X GET --max-time 15 "$BASE$1" 2>/dev/null || echo 000
  fi
}
check() { # check <name> <ok:0|1> <detail>
  if [ "$2" = 0 ]; then echo "PASS  $1"; else echo "FAIL  $1  ($3)"; fails=$((fails + 1)); fi
}

s=$(get /actuator/health/liveness no);  { [ "$s" = 200 ] && grep -q '"UP"' "$BODY"; }; check "liveness UP" $? "HTTP $s"
s=$(get /actuator/health/readiness no); { [ "$s" = 200 ] && grep -q '"UP"' "$BODY"; }; check "readiness UP" $? "HTTP $s"
s=$(get /api/v1/platform/api-flags no); [ "$s" = 401 ]; check "api-flags without token is refused (401)" $? "HTTP $s"
s=$(get /api/v1/platform/identity/me yes); [ "$s" = 200 ]; check "authenticated GET identity/me" $? "HTTP $s"
s=$(get /api/v1/platform/api-flags yes); [ "$s" = 200 ]; check "authenticated GET api-flags" $? "HTTP $s"

if [ "$fails" = 0 ]; then echo "RESULT: PASS"; exit 0; fi
echo "RESULT: FAIL ($fails check(s))"; exit 1
