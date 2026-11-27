#!/bin/sh
# Self-test of enable-keycloak-email.sh with NO server: a temp directory, a fake .env, and a stub `docker` on PATH that plays
# `docker compose exec keycloak kcadm.sh` against a small JSON realm state (python3).
# Proves: dry run changes nothing, the first run sets smtpServer + emailTheme, a re-run changes nothing (idempotent), the password reaches
# Keycloak only through stdin, --update-password re-sends it, --test-to mails the admin and restores its e-mail, a failing test is reported,
# and no secret value appears in stdout/stderr or in any docker command line.
# Usage: sh deploy/compose/scripts/enable-keycloak-email-selftest.sh   (TEST_SH=dash to run the script under dash)
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
SCRIPT="$HERE/enable-keycloak-email.sh"
TEST_SH=${TEST_SH:-sh}
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin" "$T/compose"
LOG="$T/argv.log"; IN="$T/stdin.log"; OUT="$T/out.log"; : > "$LOG"; : > "$IN"; : > "$OUT"
STATE="$T/realm.json"
printf '{"emailTheme":"","smtpServer":{},"adminEmail":"admin@old.test","tests":0}' > "$STATE"
export STUB_LOG="$LOG" STUB_IN="$IN" STUB_STATE="$STATE"

cat > "$T/bin/kcstub.py" <<'EOF'
import json, os, sys
st = json.load(open(os.environ["STUB_STATE"]))
a = sys.argv[1:]
if "--config" in a: a = a[:a.index("--config")]
op, uri = a[0], a[1]
def save(): json.dump(st, open(os.environ["STUB_STATE"], "w"))
def body():
    b = sys.stdin.read()
    open(os.environ["STUB_IN"], "a").write(op + " " + uri + " " + b + "\n")
    return json.loads(b)
def masked(s):
    s = dict(s)
    if s.get("password"): s["password"] = "**********"
    return s
if op == "get" and uri == "realms/opes":
    out = {"realm": "opes", "emailTheme": st["emailTheme"], "smtpServer": masked(st["smtpServer"])}
    if "--fields" in a and a[a.index("--fields") + 1] == "realm": out = {"realm": "opes"}
    print(json.dumps(out))
elif op == "update" and uri == "realms/opes":
    if "-f" in a:
        b = body()
        if "smtpServer" in b:
            new = dict(b["smtpServer"])
            if new.get("password") == "**********": new["password"] = st["smtpServer"].get("password", "")
            st["smtpServer"] = new
    for i, x in enumerate(a):
        if x == "-s": k, v = a[i + 1].split("=", 1); st[k] = v
    save()
elif op == "get" and uri == "clients" and "clientId=admin-cli" in a:
    print(json.dumps([{"id": "c-1"}]))
elif op == "get" and uri == "clients/c-1/user-sessions":
    print(json.dumps([{"id": "s-0", "userId": "u-0"}, {"id": "s-1", "userId": "u-1"}]))
elif op == "get" and uri == "users/u-1":
    print(json.dumps({"email": st["adminEmail"]}))
elif op == "update" and uri == "users/u-1":
    st["adminEmail"] = body()["email"]; save()
elif op == "create" and uri == "realms/opes/testSMTPConnection":
    b = body()
    if os.environ.get("STUB_SMTP_FAIL") == "1":
        print("Failed to send email", file=sys.stderr); sys.exit(1)
    st["tests"] += 1; st["lastTestTo"] = st["adminEmail"]; st["lastTestPassword"] = b.get("password", ""); save()
else:
    print("stub kcadm: unexpected " + " ".join(a), file=sys.stderr); sys.exit(3)
EOF
cat > "$T/bin/docker" <<EOF
#!/bin/sh
printf 'docker %s\n' "\$*" >> "\$STUB_LOG"
[ "\$1" = compose ] || exit 0; shift
[ "\$1" = --env-file ] && shift 2
case "\$1" in
  ps) printf 'keycloak\napp\n'; exit 0 ;;
  exec) shift; [ "\$1" = -T ] && shift; shift ;;   # drop "exec -T keycloak"
  *) echo "stub docker: unexpected \$*" >&2; exit 3 ;;
esac
case "\$1" in
  test) exit 0 ;;
  cat) cat "$T/kcadm.config"; exit 0 ;;
  /bin/bash) exit 0 ;;
  /opt/keycloak/bin/kcadm.sh) shift; exec python3 "$T/bin/kcstub.py" "\$@" ;;
  *) echo "stub docker exec: unexpected \$*" >&2; exit 3 ;;
esac
EOF
chmod +x "$T/bin/docker"
# kcadm session file: a Keycloak 26 admin-cli access token has no "sub", only iss/azp/sid (the script maps sid -> user via the sessions)
python3 -c 'import base64,json
b=lambda o: base64.urlsafe_b64encode(json.dumps(o).encode()).decode().rstrip("=")
t=b({"alg":"RS256"})+"."+b({"iss":"http://localhost:8080/auth/realms/master","azp":"admin-cli","sid":"s-1","typ":"Bearer"})+".sig"
print(json.dumps({"serverUrl":"http://localhost:8080/auth","realm":"master","endpoints":{"http://localhost:8080/auth":{"master":{"clientId":"admin-cli","token":t}}}}))' > "$T/kcadm.config"
PATH="$T/bin:$PATH"; export PATH

cp "$HERE/../docker-compose.yml" "$T/compose/docker-compose.yml"
PW="Sm7p-s3cret-$(date +%s)-value"
printf 'OPES_DOMAIN=clinic.test\nSMTP_HOST=smtp.hostinger.com\nSMTP_PORT=465\nSMTP_USER=medicabria@opeshealthsystems.com\nSMTP_PASSWORD="%s"\n' "$PW" > "$T/compose/.env"
chmod 600 "$T/compose/.env"

PASS=0
ok() { PASS=$((PASS + 1)); printf 'ok   %s\n' "$*"; }
no() { printf 'FAIL %s\n' "$*"; cat "$T/last"; exit 1; }
run() {
  if (cd "$T/compose" && "$TEST_SH" "$SCRIPT" "$@") > "$T/last" 2>&1; then _rc=0; else _rc=$?; fi
  cat "$T/last" >> "$OUT"; return "$_rc"
}
field() { python3 -c 'import json,sys; d=json.load(open(sys.argv[1]))
for p in sys.argv[2].split("."): d=d.get(p) if isinstance(d,dict) else None
print("" if d is None else d)' "$STATE" "$1" | tr -d '\r'; }
updates() { grep -c 'kcadm.sh update' "$LOG" || true; }

"$TEST_SH" -n "$SCRIPT" && ok "sh -n"

run --dry-run || no "dry run exited non-zero"
[ "$(updates)" = 0 ] && [ -z "$(field emailTheme)" ] && ok "dry run changes nothing" || no "dry run changed the realm"
grep -q 'would set smtpServer: host port ssl starttls auth user from fromDisplayName replyTo replyToDisplayName password' "$T/last" \
  && grep -q 'would set emailTheme=medicabria' "$T/last" && ok "dry run lists the changes" || no "dry run output"

run || no "first run exited non-zero"
[ "$(field smtpServer.host)" = smtp.hostinger.com ] && [ "$(field smtpServer.port)" = 465 ] && [ "$(field smtpServer.ssl)" = true ] \
  && [ "$(field smtpServer.starttls)" = false ] && [ "$(field smtpServer.auth)" = true ] && [ "$(field smtpServer.from)" = medicabria@opeshealthsystems.com ] \
  && [ "$(field smtpServer.fromDisplayName)" = Medicabria ] && ok "smtpServer set (465 = ssl, auth, from)" || no "smtpServer values"
[ "$(field smtpServer.password)" = "$PW" ] && ok "password delivered (quotes from .env stripped)" || no "password not delivered"
grep -qF -- "$PW" "$IN" && ok "password travelled on stdin" || no "password not on stdin"
[ "$(field emailTheme)" = medicabria ] && grep -qx 'set emailTheme=medicabria' "$T/last" && grep -q '^ok realm opes' "$T/last" && ok "emailTheme set, verified" || no "emailTheme"

u=$(updates)
run || no "second run"
[ "$(updates)" = "$u" ] && grep -q '^kept smtpServer' "$T/last" && grep -qx 'kept emailTheme=medicabria' "$T/last" && ok "re-run: kept, no update (idempotent)" || no "re-run changed something"

run --update-password || no "--update-password"
[ "$(updates)" = $((u + 1)) ] && grep -q '^set smtpServer: password' "$T/last" && ok "--update-password re-sends only the password" || no "--update-password"

sed 's/^SMTP_PORT=.*/SMTP_PORT=587/' "$T/compose/.env" > "$T/e" && cat "$T/e" > "$T/compose/.env"
run || no "port change"
[ "$(field smtpServer.ssl)" = false ] && [ "$(field smtpServer.starttls)" = true ] && grep -q '^set smtpServer: port ssl starttls' "$T/last" && ok "port 587 -> STARTTLS, only changed fields reported" || no "port 587"

run --test-to ops@example.org || no "--test-to"
[ "$(field tests)" = 1 ] && [ "$(field lastTestTo)" = ops@example.org ] && ok "test e-mail sent to the --test-to address" || no "test e-mail"
[ "$(field lastTestPassword)" = "**********" ] && ok "test body carries the masked password only" || no "test body password"
[ "$(field adminEmail)" = admin@old.test ] && grep -q 'restored the admin' "$T/last" && ok "admin e-mail restored" || no "admin e-mail not restored"

if STUB_SMTP_FAIL=1 run --test-to ops@example.org; then no "failed test reported success"; fi
grep -q 'could not send the test e-mail' "$T/last" && [ "$(field adminEmail)" = admin@old.test ] && ok "failed test: error, admin e-mail restored" || no "failed test handling"

if run --test-to 'x"; rm -rf /'; then no "bad --test-to accepted"; fi
grep -q 'not an e-mail address' "$T/last" && ok "--test-to rejects a non-address" || no "--test-to validation"

sed '/^SMTP_PASSWORD=/d' "$T/compose/.env" > "$T/e" && cat "$T/e" > "$T/compose/.env"
if run; then no "missing SMTP_PASSWORD accepted"; fi
grep -q 'missing in .env: SMTP_PASSWORD' "$T/last" && ok "missing SMTP_PASSWORD: refused by name" || no "missing password message"

# secrecy: the password never appears in output or in a docker command line
if grep -qF -- "$PW" "$OUT" "$LOG"; then no "secret leaked into output or argv"; fi
ok "no secret value in stdout/stderr or docker argv"
printf '%s checks passed\n' "$PASS"
