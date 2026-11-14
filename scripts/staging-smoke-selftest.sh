#!/usr/bin/env bash
# Self-test of scripts/staging-smoke.sh against a LOCAL fake HTTP server (127.0.0.1, synthetic token, no network, no writes).
set -u
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP="$(mktemp -d)"; trap 'kill "${SRV:-0}" 2>/dev/null; rm -rf "$TMP"' EXIT
TOKEN="synthetic-token-must-never-be-printed"
cat > "$TMP/fake.py" <<'PY'
import sys, json
from http.server import BaseHTTPRequestHandler, HTTPServer
MODE, TOKEN = sys.argv[1], sys.argv[2]
class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, code, obj):
        b = json.dumps(obj).encode(); self.send_response(code); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        authed = self.headers.get("Authorization") == "Bearer " + TOKEN
        if self.path == "/actuator/health/liveness": return self.send(200, {"status": "UP"})
        if self.path == "/actuator/health/readiness": return self.send(503 if MODE == "down" else 200, {"status": "DOWN" if MODE == "down" else "UP"})
        if self.path.startswith("/api/v1/platform/"):
            return self.send(200, {"ok": True}) if authed else self.send(401, {"title": "Unauthorized"})
        self.send(404, {})
    def do_POST(self): self.send(405, {})
    do_PUT = do_DELETE = do_PATCH = do_POST
srv = HTTPServer(("127.0.0.1", 0), H)
print(srv.server_port, flush=True)
srv.serve_forever()
PY
fail=0
run_case() { # run_case <mode> <expected exit> <token>
  python3 "$TMP/fake.py" "$1" "$TOKEN" > "$TMP/port" & SRV=$!
  for _ in $(seq 50); do [ -s "$TMP/port" ] && break; sleep 0.1; done
  out="$(OPES_BASE_URL="http://127.0.0.1:$(cat "$TMP/port")" OPES_BEARER_TOKEN="$3" "$ROOT/scripts/staging-smoke.sh")"; code=$?
  kill $SRV 2>/dev/null; wait $SRV 2>/dev/null; : > "$TMP/port"
  if [ "$code" != "$2" ]; then echo "SELFTEST FAIL: mode=$1 exit=$code expected=$2"; fail=1; fi
  if echo "$out" | grep -q "$TOKEN"; then echo "SELFTEST FAIL: token printed"; fail=1; fi
  if [ "$2" = 0 ]; then echo "$out" | grep -q "RESULT: PASS" || { echo "SELFTEST FAIL: no PASS"; fail=1; }; fi
  if [ "$2" = 1 ]; then echo "$out" | grep -q "RESULT: FAIL" || { echo "SELFTEST FAIL: no FAIL"; fail=1; }; fi
}
run_case ok 0 "$TOKEN"
run_case down 1 "$TOKEN"
run_case ok 1 "wrong-token"
OPES_BASE_URL= OPES_BEARER_TOKEN= "$ROOT/scripts/staging-smoke.sh" >/dev/null 2>&1; [ $? = 2 ] || { echo "SELFTEST FAIL: usage exit"; fail=1; }
if [ "$fail" = 0 ]; then echo "staging-smoke selftest: OK"; else exit 1; fi
