#!/usr/bin/env bash
# Provision ONE clinic through the platform control plane (docs/CLINIC_PROVISIONING.md, D331).
# DRY RUN BY DEFAULT: prints the exact ordered steps and makes no request. Add --apply to execute them.
#
#   scripts/provision-clinic.sh --tenant ten_clinic_x --name "Clinic X" --facility fac_clinic_x --code MIN-123 \
#       --category "Integrated Health Centre (CSI)" --region Centre --district Mfoundi --address "1 Road" \
#       --admin-email admin@example.invalid --admin-name "A. Admin" --first-admin-subject <identity-provider uid> \
#       --reason "onboarding ticket 42" [--plan standard-clinic-tier] [--status trial] [--modules a,b,c] [--apply] [--resume]
#
# Environment (read only from here, never from arguments, never printed, handed to curl on stdin):
#   OPES_BASE_URL         https://<host>              (required with --apply)
#   OPES_OPERATOR_TOKEN   bearer token of a platform_admin  (required with --apply)
# Exit: 0 all steps done (or dry run printed), 1 a step failed (later steps are NOT attempted), 2 usage error.
# --resume treats "already exists" (HTTP 409) of the tenant and of the first admin as done, so an interrupted run can be repeated.
set -u
TENANT=""; NAME=""; FACILITY=""; FNAME="Main site"; CODE=""; CATEGORY=""; REGION=""; DISTRICT=""; ADDRESS=""; AEMAIL=""; ANAME=""; SUBJECT=""; REASON=""
PLAN="standard-clinic-tier"; STATUS="trial"; BEDS=0; APPLY=0; RESUME=0
# Runbook section 7 order (docs/GO_LIVE_RUNBOOK.md). api.platform_admin is never a clinic flag; flags that are OFF at launch are not in the default list.
MODULES="patient_access,orders_medication,outpatient_clinical,diagnostics,inpatient_acute,revenue_cycle,hospital_operations,governance"
usage() { sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//' >&2; exit 2; }
while [ $# -gt 0 ]; do
  case "$1" in
    --tenant) TENANT="${2:-}"; shift 2;; --name) NAME="${2:-}"; shift 2;; --facility) FACILITY="${2:-}"; shift 2;; --facility-name) FNAME="${2:-}"; shift 2;;
    --code) CODE="${2:-}"; shift 2;; --category) CATEGORY="${2:-}"; shift 2;; --region) REGION="${2:-}"; shift 2;; --district) DISTRICT="${2:-}"; shift 2;;
    --address) ADDRESS="${2:-}"; shift 2;; --admin-email) AEMAIL="${2:-}"; shift 2;; --admin-name) ANAME="${2:-}"; shift 2;;
    --first-admin-subject) SUBJECT="${2:-}"; shift 2;; --reason) REASON="${2:-}"; shift 2;; --plan) PLAN="${2:-}"; shift 2;; --status) STATUS="${2:-}"; shift 2;;
    --beds) BEDS="${2:-}"; shift 2;; --modules) MODULES="${2:-}"; shift 2;; --apply) APPLY=1; shift;; --resume) RESUME=1; shift;; -h|--help) usage;;
    *) echo "unknown argument: $1" >&2; usage;;
  esac
done
bad() { echo "error: $1" >&2; exit 2; }
for v in TENANT NAME FACILITY CODE CATEGORY REGION DISTRICT ADDRESS AEMAIL ANAME SUBJECT REASON; do [ -n "${!v}" ] || bad "missing --$(echo "$v" | tr 'A-Z_' 'a-z-' | sed 's/^aemail$/admin-email/;s/^aname$/admin-name/;s/^subject$/first-admin-subject/')"; done
printf '%s' "$TENANT" | grep -Eq '^[a-z0-9][a-z0-9_-]{2,62}$' || bad "--tenant must be 3-63 chars of a-z, 0-9, _ or -"
printf '%s' "$FACILITY" | grep -Eq '^[a-z0-9][a-z0-9_-]{2,62}$' || bad "--facility must be 3-63 chars of a-z, 0-9, _ or -"
printf '%s' "$BEDS" | grep -Eq '^[0-9]+$' || bad "--beds must be a whole number"
IFS=',' read -r -a MODS <<< "$MODULES"
for m in "${MODS[@]}"; do
  printf '%s' "$m" | grep -Eq '^[a-z_]+$' || bad "invalid module name: $m"
  [ "$m" != "platform_admin" ] || bad "api.platform_admin is the operator's flag and is never switched on for a clinic"
done
BASE="${OPES_BASE_URL:-}"; TOKEN="${OPES_OPERATOR_TOKEN:-}"; BASE="${BASE%/}"
if [ "$APPLY" = 1 ]; then
  [ -n "$BASE" ] && [ -n "$TOKEN" ] || { echo "--apply needs OPES_BASE_URL and OPES_OPERATOR_TOKEN in the environment" >&2; exit 2; }
  case "$BASE" in https://*|http://127.0.0.1*|http://localhost*) ;; *) bad "OPES_BASE_URL must be https:// (plain http only for localhost)";; esac
fi
CP="/api/v1/platform/control-plane"
json() { python3 -I -c '
import json, sys
a = sys.argv[1:]
kind = a[0]
if kind == "provision":
    t, n, f, fn, code, cat, reg, dis, adr, ae, an, beds, plan, st = a[1:]
    print(json.dumps({"tenantId": t, "displayName": n, "demo": False, "facilityId": f, "facilityName": fn, "legalEntity": n, "minsanteCode": code, "category": cat,
        "region": reg, "district": dis, "address": adr, "adminEmail": ae, "adminName": an, "bedCapacity": int(beds), "activeModules": [], "planId": plan, "status": st}))
elif kind == "admin":
    print(json.dumps({"subjectId": a[1], "displayName": a[2], "reason": a[3]}))
' "$@"; }

STEPS_N=0; STEP_METHOD=(); STEP_PATH=(); STEP_BODY=(); STEP_KEY=(); STEP_NOTE=()
add() { STEP_METHOD+=("$1"); STEP_PATH+=("$2"); STEP_BODY+=("$3"); STEP_KEY+=("$4"); STEP_NOTE+=("$5"); STEPS_N=$((STEPS_N + 1)); }
add POST "$CP/tenants" "$(json provision "$TENANT" "$NAME" "$FACILITY" "$FNAME" "$CODE" "$CATEGORY" "$REGION" "$DISTRICT" "$ADDRESS" "$AEMAIL" "$ANAME" "$BEDS" "$PLAN" "$STATUS")" "" "tenant + first facility + subscription ($PLAN, $STATUS); flags start OFF except the plan's modules"
for m in "${MODS[@]}"; do add PUT "$CP/tenants/$TENANT/api-flags/$m" '{"enabled":true}' "provision-$TENANT-$m" "switch api.$m ON (runbook section 7 order)"; done
add POST "$CP/tenants/$TENANT/first-admin" "$(json admin "$SUBJECT" "$ANAME" "$REASON")" "" "first administrator membership (login role admin); refused if the tenant already has an active admin"
add GET "$CP/tenants/$TENANT/api-flags" "" "" "verify: the flags as stored"
add GET "$CP/tenants/$TENANT" "" "" "verify: the tenant registry entry"

echo "Clinic provisioning plan for tenant '$TENANT' ($([ "$APPLY" = 1 ] && echo APPLY || echo "DRY RUN: no request is made; add --apply to execute"))"
for i in $(seq 0 $((STEPS_N - 1))); do
  printf '%2d. %-4s %s\n' $((i + 1)) "${STEP_METHOD[$i]}" "${STEP_PATH[$i]}"
  printf '      %s%s\n' "${STEP_NOTE[$i]}" "${STEP_KEY[$i]:+  [Idempotency-Key: ${STEP_KEY[$i]}]}"
  [ -z "${STEP_BODY[$i]}" ] || printf '      body: %s\n' "${STEP_BODY[$i]}"
done
if [ "$APPLY" != 1 ]; then
  echo "Not done by this script (docs/CLINIC_PROVISIONING.md): the identity-provider account itself, the clinic-number prefix, staff memberships, tariffs, data import, sign-off."
  exit 0
fi

BODY="$(mktemp)"; trap 'rm -f "$BODY"' EXIT
call() { # call <method> <path> <body> <idempotency key> -> prints the HTTP status (000 on connection failure)
  local args=(-sS -o "$BODY" -w '%{http_code}' -X "$1" --max-time 30 -H 'Accept: application/json' -K - )
  [ -z "$3" ] || args+=(-H 'Content-Type: application/json' --data-binary "$3")
  [ -z "$4" ] || args+=(-H "Idempotency-Key: $4")
  printf 'header = "Authorization: Bearer %s"\n' "$TOKEN" | curl "${args[@]}" "$BASE$2" 2>/dev/null || echo 000
}
fails=0
for i in $(seq 0 $((STEPS_N - 1))); do
  s="$(call "${STEP_METHOD[$i]}" "${STEP_PATH[$i]}" "${STEP_BODY[$i]}" "${STEP_KEY[$i]}")"
  ok=0
  case "${STEP_METHOD[$i]}:$s" in POST:201|PUT:200|GET:200) ok=1;; esac
  if [ "$ok" = 0 ] && [ "$RESUME" = 1 ] && [ "$s" = 409 ] && [ "${STEP_METHOD[$i]}" = POST ]; then echo "SKIP  step $((i + 1)) already done (HTTP 409, --resume)"; continue; fi
  if [ "$ok" = 1 ]; then echo "PASS  step $((i + 1)) ${STEP_METHOD[$i]} ${STEP_PATH[$i]}  (HTTP $s)"
  else
    echo "FAIL  step $((i + 1)) ${STEP_METHOD[$i]} ${STEP_PATH[$i]}  (HTTP $s) $(python3 -I -c 'import json,sys
try: d=json.load(open(sys.argv[1])); print(str(d.get("title",""))+": "+str(d.get("detail",""))[:200])
except Exception: print("")' "$BODY")"
    fails=1; break
  fi
done
if [ "$fails" = 0 ]; then echo "RESULT: PASS (all $STEPS_N steps)"; exit 0; fi
echo "RESULT: FAIL (later steps were not attempted; fix the cause and re-run with --resume)"; exit 1
