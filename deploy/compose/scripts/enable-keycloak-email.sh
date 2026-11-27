#!/bin/sh
# Turn on Keycloak e-mail for realm opes: SMTP server from .env and the Medicabria e-mail theme (password reset, staff invitation,
# e-mail verification, security notices).
#
# Run from deploy/compose on the server, as root:
#   sh scripts/enable-keycloak-email.sh --dry-run                    # show what would change (names only), change nothing
#   sh scripts/enable-keycloak-email.sh                              # set smtpServer + emailTheme=medicabria on realm opes
#   sh scripts/enable-keycloak-email.sh --test-to you@example.com    # same, then send Keycloak's test e-mail to that address
#
# Idempotent: reads the realm first and changes only what differs. Re-running prints "kept ...".
# Secrets: SMTP_PASSWORD is read from .env by python3 and piped to kcadm inside the keycloak container (kcadm -f -): never printed,
#   never on a command line, never written to a file. Output is "set X" / "kept X" / "ok" / errors only.
# Keycloak: kcadm inside the keycloak container, logged in with the KC_BOOTSTRAP_ADMIN_* variables already in that container
#   (or a kcadm session you opened yourself, see RUNBOOK). The e-mail theme comes from the mounted config/keycloak/themes/medicabria.
# Needs on the host: docker compose v2, python3.
#
# Options:
#   --test-to ADDR     after configuring, send Keycloak's SMTP test e-mail (branded) to ADDR. Keycloak sends that test to the e-mail of the
#                      signed-in admin, so the script sets ADDR on that admin user for the test and restores the previous value right after.
#   --update-password  re-send SMTP_PASSWORD even when every other setting already matches (after rotating the mailbox password)
#   --dry-run          change nothing; print what would change (names only)
#   --env-file FILE    default .env
# .env: SMTP_HOST, SMTP_PORT, SMTP_USER, SMTP_PASSWORD (required); SMTP_FROM (default SMTP_USER), SMTP_FROM_NAME (default Medicabria).
#   Port 465 = implicit TLS (ssl=true), 587 = STARTTLS, anything else = plain (local tests only).
set -eu
umask 077

REALM=opes
THEME=medicabria
ENV_FILE=.env
DRY=0
TEST_TO=
UPDATE_PW=0
KCADM=/opt/keycloak/bin/kcadm.sh
KCCONF=/tmp/kcadm.config

usage() { sed -n '2,27p' "$0" | sed 's/^# \{0,1\}//'; }

while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run) DRY=1 ;;
    --update-password) UPDATE_PW=1 ;;
    --test-to) [ $# -ge 2 ] || { usage >&2; exit 2; }; TEST_TO=$2; shift ;;
    --env-file) [ $# -ge 2 ] || { usage >&2; exit 2; }; ENV_FILE=$2; shift ;;
    -h|--help) usage; exit 0 ;;
    *) printf 'unknown option: %s\n' "$1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

say() { printf '%s\n' "$*"; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
dc() { docker compose --env-file "$ENV_FILE" "$@"; }
py() {  # python3 JSON helper; keeps python's status, strips CR (python on Windows test hosts writes CRLF)
  _py_code=$1; shift
  _pyo=$(python3 -c "$_py_code" "$@") || return 1
  [ -n "$_pyo" ] || return 0
  printf '%s\n' "$_pyo" | tr -d '\r'
}

[ -f docker-compose.yml ] || die "run this from deploy/compose (docker-compose.yml not found)"
[ -f "$ENV_FILE" ] || die "$ENV_FILE not found"
for _t in docker python3; do command -v "$_t" >/dev/null 2>&1 || die "$_t is required on the host"; done
[ "$(id -u)" = 0 ] || say "note: not running as root (expected on the server)"
if [ -n "$TEST_TO" ]; then
  printf '%s' "$TEST_TO" | grep -Eq '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$' || die "--test-to: not an e-mail address"
fi
[ "$DRY" = 1 ] && say "DRY RUN: nothing will be changed"

# ---------------------------------------------------------------- .env (values never reach stdout/stderr or a command line)
env_get() { sed -n "s/^$1=//p" "$ENV_FILE" | tail -n 1 | tr -d '\r' | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/"; }
_missing=
for _n in SMTP_HOST SMTP_PORT SMTP_USER SMTP_PASSWORD; do [ -n "$(env_get "$_n")" ] || _missing="$_missing $_n"; done
[ -z "$_missing" ] || die "missing in $ENV_FILE:$_missing"
printf '%s' "$(env_get SMTP_PORT)" | grep -Eq '^[0-9]{1,5}$' || die "SMTP_PORT is not a port number"

# Desired smtpServer, built by python from the .env file whose PATH is the only argument. With "secret" it adds the password
# (stdout goes straight into the kcadm pipe); without it, it prints the non-secret settings only.
PY_SMTP='import sys,json
f,mode=sys.argv[1],sys.argv[2]
env={}
for l in open(f,encoding="utf-8"):
    l=l.rstrip("\r\n")
    if "=" in l and not l.lstrip().startswith("#"):
        k,v=l.split("=",1)
        if len(v)>1 and v[0]==v[-1] and v[0] in "\"'"'"'": v=v[1:-1]
        env[k.strip()]=v
port=env["SMTP_PORT"].strip()
frm=env.get("SMTP_FROM") or env["SMTP_USER"]
d={"host":env["SMTP_HOST"].strip(),"port":port,"ssl":str(port=="465").lower(),"starttls":str(port=="587").lower(),"auth":"true",
   "user":env["SMTP_USER"].strip(),"from":frm.strip(),"fromDisplayName":env.get("SMTP_FROM_NAME") or "Medicabria",
   "replyTo":frm.strip(),"replyToDisplayName":env.get("SMTP_FROM_NAME") or "Medicabria"}
if mode=="secret":
    d["password"]=env["SMTP_PASSWORD"]
    print(json.dumps({"smtpServer":d}))
else:
    print(json.dumps(d))'
# Names of the settings that differ between the realm (stdin) and the desired map (argv[1]); "password" when none is stored.
PY_DIFF='import sys,json
cur=(json.load(sys.stdin).get("smtpServer") or {}); want=json.loads(sys.argv[1])
bad=[k for k,v in want.items() if str(cur.get(k,""))!=v]
if not cur.get("password"): bad.append("password")
print(" ".join(bad))'
PY_FIELD='import sys,json
d=json.load(sys.stdin)
for p in sys.argv[1].split("."):
    d=d.get(p) if isinstance(d,dict) else None
print("" if d is None else (str(d).lower() if isinstance(d,bool) else d))'
PY_SMTP_ONLY='import sys,json
print(json.dumps(json.load(sys.stdin).get("smtpServer") or {}))'
PY_EMAIL_BODY='import sys,json
print(json.dumps({"email":sys.argv[1]}))'
# realm, client and session id of the kcadm session (stdin: kcadm.config); prints nothing else from the token.
# Keycloak 26 admin-cli tokens carry no "sub", so the user is found through its session (sid) below.
PY_TOKEN_USER='import sys,json,base64
def tokens(o):
    if isinstance(o,dict):
        for k,v in o.items():
            if k=="token" and isinstance(v,str): yield v
            else: yield from tokens(v)
for t in tokens(json.load(sys.stdin)):
    p=t.split(".")[1]; c=json.loads(base64.urlsafe_b64decode(p+"="*(-len(p)%4)))
    print(c["iss"].rstrip("/").rsplit("/",1)[-1], c["azp"], c["sid"])
    break'
PY_SESSION_USER='import sys,json
for s in json.load(sys.stdin):
    if s.get("id")==sys.argv[1]: print(s.get("userId","")); break'
PY_FIRST_ID='import sys,json
d=json.load(sys.stdin)
print(d[0]["id"] if d else "")'

# ---------------------------------------------------------------- Keycloak helpers (same pattern as enable-native-auth-nfc.sh)
kc() {  # kcadm inside the container; drops the blank lines kcadm writes to stderr, keeps real errors and the exit status
  _kce=$(mktemp)
  if dc exec -T keycloak "$KCADM" "$@" --config "$KCCONF" 2>"$_kce"; then _kcrc=0; else _kcrc=$?; fi
  grep -v '^[[:space:]]*$' "$_kce" >&2 || true
  rm -f "$_kce"
  return "$_kcrc"
}
kc_login() {
  if kc get "realms/$REALM" --fields realm </dev/null >/dev/null 2>&1; then say "keycloak: reusing the existing kcadm session"; return 0; fi
  # The admin password stays inside the container: read from its own environment, handed to kcadm as KC_CLI_PASSWORD (not on a command line).
  # shellcheck disable=SC2016
  if dc exec -T keycloak /bin/bash -c 'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec '"$KCADM"' config credentials --config '"$KCCONF"' --server http://localhost:8080/auth --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"' </dev/null >/dev/null 2>&1 \
     && kc get "realms/$REALM" --fields realm </dev/null >/dev/null 2>&1; then
    say "keycloak: logged in with the bootstrap admin from the container environment"; return 0
  fi
  die "cannot log in to Keycloak with KC_BOOTSTRAP_ADMIN_* (bootstrap admin removed or its password changed?). Log in once yourself:
  docker compose --env-file $ENV_FILE exec keycloak $KCADM config credentials --config $KCCONF --server http://localhost:8080/auth --realm master --user <admin>
(password prompted), then re-run this script: it reuses that session."
}

# ---------------------------------------------------------------- main
say "== Keycloak e-mail (realm $REALM)"
dc ps --status running --services 2>/dev/null | grep -qx keycloak || die "the keycloak service is not running (docker compose ps)"
dc exec -T keycloak test -f "/opt/keycloak/themes/$THEME/email/theme.properties" </dev/null \
  || die "the keycloak container does not see themes/$THEME/email: git pull (the checkout must contain config/keycloak/themes/$THEME/email), then docker compose --env-file $ENV_FILE up -d keycloak"
kc_login

WANT=$(py "$PY_SMTP" "$ENV_FILE" public) || die "cannot read the SMTP_* settings from $ENV_FILE"
REALM_JSON=$(kc get "realms/$REALM" </dev/null) || die "cannot read realm $REALM"
DIFF=$(printf '%s' "$REALM_JSON" | py "$PY_DIFF" "$WANT")
[ "$UPDATE_PW" = 1 ] && case " $DIFF " in *" password "*) ;; *) DIFF="${DIFF:+$DIFF }password" ;; esac

if [ -z "$DIFF" ]; then
  say "kept smtpServer (host, port, TLS, user, from match; a password is stored. After rotating SMTP_PASSWORD re-run with --update-password)"
elif [ "$DRY" = 1 ]; then
  say "would set smtpServer: $DIFF (password from SMTP_PASSWORD, piped)"
else
  # the only place the password travels: python stdout -> docker exec stdin -> kcadm -f -
  py "$PY_SMTP" "$ENV_FILE" secret | kc update "realms/$REALM" -f - >/dev/null || die "could not update smtpServer of realm $REALM"
  say "set smtpServer: $DIFF (password from SMTP_PASSWORD)"
fi

if [ "$(printf '%s' "$REALM_JSON" | py "$PY_FIELD" emailTheme)" = "$THEME" ]; then
  say "kept emailTheme=$THEME"
elif [ "$DRY" = 1 ]; then
  say "would set emailTheme=$THEME"
else
  kc update "realms/$REALM" -s "emailTheme=$THEME" </dev/null >/dev/null || die "could not set emailTheme"
  say "set emailTheme=$THEME"
fi

if [ "$DRY" = 0 ]; then
  REALM_JSON=$(kc get "realms/$REALM" </dev/null)
  _left=$(printf '%s' "$REALM_JSON" | py "$PY_DIFF" "$WANT")
  [ -z "$_left" ] || die "smtpServer still differs after the update: $_left"
  [ "$(printf '%s' "$REALM_JSON" | py "$PY_FIELD" emailTheme)" = "$THEME" ] || die "emailTheme is not $THEME after the update"
  say "ok realm $REALM: smtpServer and emailTheme=$THEME"
fi

[ -n "$TEST_TO" ] || { say "done"; exit 0; }

# ---------------------------------------------------------------- test e-mail
say "== test e-mail"
if [ "$DRY" = 1 ]; then say "would send Keycloak's test e-mail to $TEST_TO"; say "done"; exit 0; fi
# Keycloak's test endpoint mails the signed-in admin: find that user (master realm), give it the test address, test, restore.
# The kcadm session file (inside the container) holds the admin's access token: python reads only its realm, client and session id claims.
_who=$(dc exec -T keycloak cat "$KCCONF" </dev/null | py "$PY_TOKEN_USER" 2>/dev/null) || _who=
# shellcheck disable=SC2086
set -- $_who
[ $# = 3 ] || die "cannot identify the signed-in admin from the kcadm session"
_urealm=$1; _sid=$3
_cid=$(kc get clients -r "$_urealm" -q clientId="$2" --fields id </dev/null | py "$PY_FIRST_ID") || _cid=
[ -n "$_cid" ] || die "cannot identify the signed-in admin (client $2 not found in realm $_urealm)"
_uid=$(kc get "clients/$_cid/user-sessions" -r "$_urealm" </dev/null | py "$PY_SESSION_USER" "$_sid") || _uid=
[ -n "$_uid" ] || die "cannot identify the signed-in admin (session not found)"
_uj=$(kc get "users/$_uid" -r "$_urealm" </dev/null) || die "cannot read the signed-in admin user in realm $_urealm"
_old=$(printf '%s' "$_uj" | py "$PY_FIELD" email)
restore_email() {
  [ "$_old" = "$TEST_TO" ] && return 0
  py "$PY_EMAIL_BODY" "$_old" | kc update "users/$_uid" -r "$_urealm" -f - >/dev/null \
    && say "restored the admin's own e-mail" || printf 'WARNING: could not restore the e-mail of the admin user; set it back in the admin console (master realm)\n' >&2
}
if [ "$_old" != "$TEST_TO" ]; then
  py "$PY_EMAIL_BODY" "$TEST_TO" | kc update "users/$_uid" -r "$_urealm" -f - >/dev/null || die "could not set the test address on the admin user"
fi
# body = the stored smtpServer, password masked as Keycloak returns it: Keycloak substitutes the stored password
if kc get "realms/$REALM" </dev/null | py "$PY_SMTP_ONLY" | kc create "realms/$REALM/testSMTPConnection" -f - >/dev/null; then
  restore_email
  say "ok test e-mail sent to $TEST_TO (subject \"Medicabria e-mail test\"); check the inbox and the spam folder"
  say "done"
else
  restore_email
  die "Keycloak could not send the test e-mail: check SMTP_* in $ENV_FILE and: docker compose --env-file $ENV_FILE logs --tail 50 keycloak | grep -i -A3 mail"
fi
