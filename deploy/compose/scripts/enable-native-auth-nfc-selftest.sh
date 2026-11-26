#!/bin/sh
# Self-test of enable-native-auth-nfc.sh with NO server: a temp directory, a fake .env, and stub `docker` / `curl` on PATH.
# Proves: dry run changes nothing, secrets are generated once and kept (idempotent), .env stays chmod 600, flags flip and roll back,
# the app is restarted only when .env changed, a bad key blocks the flip, and no secret value appears in stdout/stderr or in any
# docker/curl command line. Keycloak is skipped here (--skip-keycloak); the kcadm part needs a real Keycloak (see the PR / RUNBOOK).
# Usage: sh deploy/compose/scripts/enable-native-auth-nfc-selftest.sh   (TEST_SH=dash to run the script under dash)
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
SCRIPT="$HERE/enable-native-auth-nfc.sh"
TEST_SH=${TEST_SH:-sh}
T=$(mktemp -d)
trap 'rm -rf "$T"' EXIT
mkdir -p "$T/bin" "$T/compose"
LOG="$T/argv.log"; OUT="$T/out.log"; : > "$LOG"; : > "$OUT"
export STUB_LOG="$LOG"

cat > "$T/bin/docker" <<'EOF'
#!/bin/sh
printf 'docker %s\n' "$*" >> "$STUB_LOG"
[ "$1" = compose ] || exit 0; shift
[ "$1" = --env-file ] && shift 2
case "$1" in
  ps) printf 'keycloak\napp\n' ;;
  up) echo "stub: compose up $*" ;;
  *) echo "stub docker: unexpected $*" >&2; exit 3 ;;
esac
EOF
cat > "$T/bin/curl" <<'EOF'
#!/bin/sh
printf 'curl %s\n' "$*" >> "$STUB_LOG"
for a in "$@"; do u=$a; done
case "$u" in
  */actuator/health/liveness) printf 200 ;;
  */api/v1/auth/native/start) if grep -qx 'OPES_NATIVE_AUTH_ENABLED=true' .env; then printf 400; else printf 404; fi ;;
  *) printf 000 ;;
esac
EOF
chmod +x "$T/bin/docker" "$T/bin/curl"
# python3 is only used by the Keycloak part (skipped here); stub it on minimal hosts so the tool check passes
command -v python3 >/dev/null 2>&1 || { printf '#!/bin/sh\nexit 1\n' > "$T/bin/python3"; chmod +x "$T/bin/python3"; }
PATH="$T/bin:$PATH"; export PATH

cp "$HERE/../docker-compose.yml" "$T/compose/docker-compose.yml"
printf 'OPES_DOMAIN=clinic.test\nOPES_NATIVE_BROKER_SECRET=\nOPES_NFC_ENABLED=false\nOPES_NATIVE_AUTH_ENABLED=false' > "$T/compose/.env"
chmod 644 "$T/compose/.env"

PASS=0
ok() { PASS=$((PASS + 1)); printf 'ok   %s\n' "$*"; }
no() { printf 'FAIL %s\n' "$*"; exit 1; }
run() {
  if (cd "$T/compose" && HEALTH_TIMEOUT=10 "$TEST_SH" "$SCRIPT" "$@") > "$T/last" 2>&1; then _rc=0; else _rc=$?; fi
  cat "$T/last" >> "$OUT"; return "$_rc"
}
sum() { cksum < "$T/compose/.env"; }
ups() { grep -c 'compose --env-file .env up -d app' "$LOG" || true; }
count() { grep -c "^$1=" "$T/compose/.env" || true; }

"$TEST_SH" -n "$SCRIPT" && ok "sh -n"

s0=$(sum)
run --dry-run --native --nfc --skip-keycloak || no "dry run exited non-zero"
[ "$(sum)" = "$s0" ] && ok "dry run leaves .env untouched" || no "dry run changed .env"
grep -q 'would generate OPES_NATIVE_BROKER_SECRET' "$T/last" && grep -q 'would set OPES_NFC_ENABLED=true' "$T/last" && ok "dry run lists the changes" || no "dry run output"
[ "$(ups)" = 0 ] && ok "dry run restarts nothing" || no "dry run called compose up"
ls "$T/compose" | grep -q '\.bak-' && no "dry run wrote a backup" || ok "dry run writes no backup"

run --skip-keycloak || no "prepare exited non-zero"
for n in OPES_NATIVE_BROKER_SECRET OPES_NATIVE_VERIFY_SECRET OPES_NATIVE_TOTP_KEY OPES_NFC_TAG_KEY; do
  grep -qx "generated $n" "$T/last" || no "not generated: $n"
  [ "$(count "$n")" = 1 ] || no "$n must appear exactly once"
done
ok "4 secrets generated, one line each (empty placeholder replaced)"
: > "$T/probe"; chmod 600 "$T/probe"
if [ "$(stat -c %a "$T/probe" 2>/dev/null)" = 600 ]; then
  [ "$(stat -c %a "$T/compose/.env")" = 600 ] && ok ".env chmod 600 (was 644)" || no ".env permissions"
else
  printf 'skip .env chmod 600 (this filesystem ignores chmod)
'
fi
grep -qx 'OPES_NFC_ENABLED=false' "$T/compose/.env" && [ "$(ups)" = 0 ] && ok "prepare does not flip flags or restart" || no "prepare flipped/restarted"
tk=$(sed -n 's/^OPES_NATIVE_TOTP_KEY=//p' "$T/compose/.env" | base64 -d | wc -c | tr -d ' ')
[ "$tk" = 32 ] && ok "TOTP key decodes to 32 bytes" || no "TOTP key length $tk"

s1=$(sum); nb=$(ls "$T/compose" | grep -c '\.bak-' || true)
run --skip-keycloak || no "second prepare"
[ "$(sum)" = "$s1" ] && ok "second run: .env byte-identical (idempotent)" || no "second run changed .env"
[ "$(grep -c '^kept OPES_' "$T/last")" = 4 ] && ok "second run: kept x4" || no "second run output"
[ "$(ls "$T/compose" | grep -c '\.bak-' || true)" = "$nb" ] && ok "second run: no new backup" || no "second run backed up"

run --native --nfc --skip-keycloak || no "enable exited non-zero"
grep -qx 'OPES_NATIVE_AUTH_ENABLED=true' "$T/compose/.env" && grep -qx 'OPES_NFC_ENABLED=true' "$T/compose/.env" && ok "flags on" || no "flags not on"
[ "$(ups)" = 1 ] && ok "app restarted once" || no "restart count $(ups)"
grep -q 'native sign-in routes answer' "$T/last" && ok "native route probe" || no "probe"
run --native --nfc --skip-keycloak || no "enable rerun"
[ "$(ups)" = 1 ] && ok "rerun: no restart when nothing changed" || no "rerun restarted"

run --disable --nfc || no "disable nfc"
grep -qx 'OPES_NFC_ENABLED=false' "$T/compose/.env" && grep -qx 'OPES_NATIVE_AUTH_ENABLED=true' "$T/compose/.env" && ok "--disable --nfc only switches NFC off" || no "disable nfc"
run --disable || no "disable all"
grep -qx 'OPES_NATIVE_AUTH_ENABLED=false' "$T/compose/.env" && grep -q 'native sign-in routes gone' "$T/last" && ok "--disable switches native off, route 404" || no "disable all"
[ "$(count OPES_NFC_TAG_KEY)" = 1 ] && ok "rollback keeps the secrets" || no "rollback lost a secret"

# a bad pre-existing key blocks the flip
sed 's/^OPES_NATIVE_TOTP_KEY=.*/OPES_NATIVE_TOTP_KEY=c2hvcnQ=/' "$T/compose/.env" > "$T/e" && cat "$T/e" > "$T/compose/.env"
if run --native --skip-keycloak; then no "bad TOTP key accepted"; fi
grep -qx 'OPES_NATIVE_AUTH_ENABLED=false' "$T/compose/.env" && grep -q 'OPES_NATIVE_TOTP_KEY must be base64 of exactly 32 bytes' "$T/last" && ok "bad TOTP key: refused, flag unchanged" || no "bad key handling"

# secrecy: no secret value anywhere in output or in a command line
leak=0
for n in OPES_NATIVE_BROKER_SECRET OPES_NATIVE_VERIFY_SECRET OPES_NATIVE_TOTP_KEY OPES_NFC_TAG_KEY; do
  for f in "$T"/compose/.env "$T"/compose/.env.bak-*; do
    v=$(sed -n "s/^$n=//p" "$f" | tail -n 1)
    [ -n "$v" ] || continue
    if grep -qF -- "$v" "$OUT" "$LOG"; then leak=1; printf 'LEAK %s\n' "$n"; fi
  done
done
[ "$leak" = 0 ] && ok "no secret value in stdout/stderr or docker/curl argv" || no "secret leaked"
printf '%s checks passed\n' "$PASS"
