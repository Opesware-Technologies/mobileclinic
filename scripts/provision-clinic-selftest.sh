#!/usr/bin/env bash
# Self-test of scripts/provision-clinic.sh against a LOCAL fake control plane (127.0.0.1, synthetic token, no network, no real system).
set -u
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP="$(mktemp -d)"; trap 'kill "${SRV:-0}" 2>/dev/null; rm -rf "$TMP"' EXIT
TOKEN="synthetic-operator-token-must-never-be-printed"
cat > "$TMP/fake.py" <<'PY'
import sys, json
from http.server import BaseHTTPRequestHandler, HTTPServer
MODE, TOKEN, LOG = sys.argv[1], sys.argv[2], sys.argv[3]
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, code, obj):
        b = json.dumps(obj).encode(); self.send_response(code); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def handle_any(self):
        n = int(self.headers.get("Content-Length") or 0); body = self.rfile.read(n).decode() if n else ""
        with open(LOG, "a") as f: f.write("%s %s key=%s\n" % (self.command, self.path, self.headers.get("Idempotency-Key")))
        if self.headers.get("Authorization") != "Bearer " + TOKEN: return self.send(401, {"title": "Unauthorized"})
        if self.command == "POST" and self.path.endswith("/tenants"): return self.send(409 if MODE == "exists" else 201, {"title": "CONFLICT", "detail": "tenant exists"} if MODE == "exists" else {"tenantId": "x"})
        if self.command == "POST" and self.path.endswith("/first-admin"): return self.send(409 if MODE in ("hasadmin", "exists") else 201, {"title": "CONFLICT", "detail": "the tenant already has an active administrator"})
        if self.command == "PUT" and "/api-flags/" in self.path: return self.send(500 if MODE == "flagfail" and self.path.endswith("/diagnostics") else 200, {"title": "ERR", "detail": "boom"})
        if self.command == "GET": return self.send(200, {})
        self.send(404, {})
    do_GET = do_POST = do_PUT = handle_any
srv = HTTPServer(("127.0.0.1", 0), H)
print(srv.server_port, flush=True)
srv.serve_forever()
PY
fail=0
ARGS=(--tenant ten_selftest --name "Selftest Clinic" --facility fac_selftest --code MIN-ST-1 --category "Integrated Health Centre (CSI)" --region Centre --district Mfoundi
      --address "1 Synthetic Road" --admin-email admin@example.invalid --admin-name "Synthetic Admin" --first-admin-subject uid-synthetic --reason "selftest")
check() { [ "$1" = 0 ] || { echo "SELFTEST FAIL: $2"; fail=1; }; }
# 1. dry run: exact ordered steps, no request, works with no environment at all
out="$(env -u OPES_BASE_URL -u OPES_OPERATOR_TOKEN "$ROOT/scripts/provision-clinic.sh" "${ARGS[@]}")"; code=$?
check "$([ $code = 0 ] && echo 0 || echo 1)" "dry run exit $code"
echo "$out" | grep -q "DRY RUN" ; check $? "dry run label"
order="$(echo "$out" | grep -E '^ *[0-9]+\. ' | sed -E 's/^ *[0-9]+\. +//' | tr '\n' '|')"
exp="POST /api/v1/platform/control-plane/tenants|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/patient_access|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/orders_medication|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/outpatient_clinical|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/diagnostics|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/inpatient_acute|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/revenue_cycle|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/hospital_operations|PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/governance|POST /api/v1/platform/control-plane/tenants/ten_selftest/first-admin|GET /api/v1/platform/control-plane/tenants/ten_selftest/api-flags|GET /api/v1/platform/control-plane/tenants/ten_selftest|"
norm() { echo "$1" | sed -E 's/ +/ /g'; }
[ "$(norm "$order")" = "$(norm "$exp")" ]; check $? "dry run step order: $order"
# 2. usage errors (exit 2): missing argument, platform_admin as a clinic module, bad tenant id, --apply without environment
"$ROOT/scripts/provision-clinic.sh" --tenant ten_x >/dev/null 2>&1; [ $? = 2 ]; check $? "missing args exit 2"
"$ROOT/scripts/provision-clinic.sh" "${ARGS[@]}" --modules patient_access,platform_admin >/dev/null 2>&1; [ $? = 2 ]; check $? "platform_admin module refused"
"$ROOT/scripts/provision-clinic.sh" "${ARGS[@]/ten_selftest/Bad Id}" >/dev/null 2>&1; [ $? = 2 ]; check $? "bad tenant id refused"
env -u OPES_BASE_URL -u OPES_OPERATOR_TOKEN "$ROOT/scripts/provision-clinic.sh" "${ARGS[@]}" --apply >/dev/null 2>&1; [ $? = 2 ]; check $? "--apply without environment exit 2"
# 3. apply against the fake control plane
run_case() { # run_case <mode> <expected exit> <token> [extra args...]
  mode="$1"; want="$2"; tok="$3"; shift 3
  : > "$TMP/log"; : > "$TMP/port"
  python3 "$TMP/fake.py" "$mode" "$TOKEN" "$TMP/log" > "$TMP/port" & SRV=$!
  for _ in $(seq 50); do [ -s "$TMP/port" ] && break; sleep 0.1; done
  out="$(OPES_BASE_URL="http://127.0.0.1:$(cat "$TMP/port")" OPES_OPERATOR_TOKEN="$tok" "$ROOT/scripts/provision-clinic.sh" "${ARGS[@]}" --apply "$@" 2>&1)"; code=$?
  kill $SRV 2>/dev/null; wait $SRV 2>/dev/null
  [ "$code" = "$want" ] || { echo "SELFTEST FAIL: mode=$mode exit=$code expected=$want"; fail=1; }
  echo "$out" | grep -q "$TOKEN" && { echo "SELFTEST FAIL: token printed (mode=$mode)"; fail=1; }
  echo "$out" | grep -q "$tok" && [ "$tok" != "wrong-token" ] && [ "$tok" = "$TOKEN" ] && { echo "SELFTEST FAIL: token printed"; fail=1; }
}
run_case ok 0 "$TOKEN"
grep -q "PUT /api/v1/platform/control-plane/tenants/ten_selftest/api-flags/governance key=provision-ten_selftest-governance" "$TMP/log"; check $? "idempotency keys sent"
[ "$(grep -c . "$TMP/log")" = 12 ]; check $? "12 requests on success"
run_case ok 1 "wrong-token"
[ "$(grep -c . "$TMP/log")" = 1 ]; check $? "stops at the first failed step (401)"
run_case flagfail 1 "$TOKEN"
! grep -q "first-admin" "$TMP/log"; check $? "no first admin after a failed flag step"
run_case exists 1 "$TOKEN"
run_case exists 0 "$TOKEN" --resume
if [ "$fail" = 0 ]; then echo "provision-clinic selftest: OK"; else exit 1; fi
