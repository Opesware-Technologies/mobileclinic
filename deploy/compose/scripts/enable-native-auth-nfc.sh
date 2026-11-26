#!/bin/sh
# Enable (or roll back) native in-app sign-in (#342) and NFC patient health ID cards (#363) on the Docker Compose server.
#
# Run from deploy/compose on the server, as root:
#   sh scripts/enable-native-auth-nfc.sh --dry-run --native --nfc    # show what would change (names only)
#   sh scripts/enable-native-auth-nfc.sh                             # prepare only: secrets + Keycloak clients, app untouched
#   sh scripts/enable-native-auth-nfc.sh --native --nfc              # prepare, switch both features on, restart app, check health
#   sh scripts/enable-native-auth-nfc.sh --disable --native          # rollback: switch native sign-in off (or --nfc; neither = both)
#
# Idempotent: every step checks the current state first, so it can be re-run safely.
# Secrets: generated HERE with openssl rand, written to .env only when absent or empty, NEVER printed (only "generated X" / "kept X").
#   Existing values are never rotated: rotating OPES_NFC_TAG_KEY invalidates every written card, rotating OPES_NATIVE_TOTP_KEY makes
#   app-enrolled TOTP seeds unreadable. Client secrets reach Keycloak through a pipe (kcadm -f -), never on a command line.
# Keycloak: applies docs/deploy/keycloak-changes/feat-native-auth.md steps 1-4 with kcadm inside the keycloak container, logging in with
#   the KC_BOOTSTRAP_ADMIN_* variables already in that container (or reusing a kcadm session you opened yourself, see RUNBOOK).
#   Step 0 of that note (undo an older version) is NOT automated: the checks fail and point at it.
# Needs on the host: docker compose v2, openssl, python3 (JSON parsing, as scripts/preflight-check.sh), curl, base64.
#
# Options:
#   --native         switch OPES_NATIVE_AUTH_ENABLED (with --disable: switch it off)
#   --nfc            switch OPES_NFC_ENABLED      (with --disable: switch it off)
#   --disable        rollback: set the chosen flags (both when none is given) to false, restart app. Secrets and Keycloak clients stay.
#   --dry-run        change nothing; print what would change (names only)
#   --skip-keycloak  do not touch Keycloak (e.g. NFC only, or Keycloak already done by hand)
#   --env-file FILE  default .env
# Environment: HEALTH_TIMEOUT (seconds, default 300).
set -eu
umask 077

REALM=opes
ENV_FILE=.env
DRY=0
DISABLE=0
WANT_NATIVE=0
WANT_NFC=0
SKIP_KC=0
HEALTH_TIMEOUT=${HEALTH_TIMEOUT:-300}
KCADM=/opt/keycloak/bin/kcadm.sh
KCCONF=/tmp/kcadm.config
GRANT_FLOW=opes-native-direct-grant
CHECK_FLOW=opes-native-password-check
STAFF_SUB="opes-native-direct-grant staff-otp"
OTP_SUB="opes-native-direct-grant otp"
BROKER=medicabria-native-broker
VERIFY=medicabria-native-verify
BROKER_ROLES="research_officer clinician patient triage_nurse pharmacist cashier lab_technician radiographer hr_payroll accountant"
FORBIDDEN_SCOPE="saas_admin admin platform_admin fhir_partner offline_access"

usage() { sed -n '2,29p' "$0" | sed 's/^# \{0,1\}//'; }

while [ $# -gt 0 ]; do
  case "$1" in
    --native) WANT_NATIVE=1 ;;
    --nfc) WANT_NFC=1 ;;
    --disable) DISABLE=1 ;;
    --dry-run) DRY=1 ;;
    --skip-keycloak) SKIP_KC=1 ;;
    --env-file) [ $# -ge 2 ] || { usage >&2; exit 2; }; ENV_FILE=$2; shift ;;
    -h|--help) usage; exit 0 ;;
    *) printf 'unknown option: %s\n' "$1" >&2; usage >&2; exit 2 ;;
  esac
  shift
done

say() { printf '%s\n' "$*"; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }
FAILS=0
fail() { printf 'FAIL: %s\n' "$*" >&2; FAILS=$((FAILS + 1)); }
dc() { docker compose --env-file "$ENV_FILE" "$@"; }
py() {  # python3 JSON helper; keeps python's status, strips CR (python on Windows test hosts writes CRLF)
  _py_code=$1; shift
  _pyo=$(python3 -c "$_py_code" "$@") || return 1
  [ -n "$_pyo" ] || return 0
  printf '%s\n' "$_pyo" | tr -d '\r'
}

[ -f docker-compose.yml ] || die "run this from deploy/compose (docker-compose.yml not found)"
[ -f "$ENV_FILE" ] || die "$ENV_FILE not found"
for _t in docker openssl python3 curl base64; do command -v "$_t" >/dev/null 2>&1 || die "$_t is required on the host"; done
[ "$(id -u)" = 0 ] || say "note: not running as root (expected on the server)"
[ "$DRY" = 1 ] && say "DRY RUN: nothing will be changed"

# ---------------------------------------------------------------- .env helpers (values never reach stdout/stderr)
# env_get prints a value: only ever used inside a pipe or a command substitution, never shown.
env_get() { sed -n "s/^$1=//p" "$ENV_FILE" | tail -n 1 | tr -d '\r' | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/"; }
has_value() { [ -n "$(env_get "$1")" ]; }
ENV_CHANGED=0
BACKED_UP=0
backup_env() {
  [ "$BACKED_UP" = 1 ] && return 0
  _bak="$ENV_FILE.bak-$(date +%Y%m%d%H%M%S)"
  cp -p "$ENV_FILE" "$_bak"; chmod 600 "$_bak"; BACKED_UP=1
  say "backup: $_bak (chmod 600)"
}
drop_lines() {  # remove every NAME= line (used before re-adding NAME)
  _tmp=$(mktemp "$ENV_FILE.tmp.XXXXXX")
  awk -v n="$1=" 'index($0, n) != 1' "$ENV_FILE" > "$_tmp"
  cat "$_tmp" > "$ENV_FILE"; rm -f "$_tmp"
}
ensure_nl() { if [ -s "$ENV_FILE" ] && [ "$(tail -c 1 "$ENV_FILE" | od -An -tx1 | tr -d ' \n')" != 0a ]; then printf '\n' >> "$ENV_FILE"; fi; }
gen_secret() {  # NAME BYTES
  if has_value "$1"; then say "kept $1"; return 0; fi
  if [ "$DRY" = 1 ]; then say "would generate $1 (openssl rand -base64 $2)"; return 0; fi
  backup_env; drop_lines "$1"; ensure_nl
  { printf '%s=' "$1"; openssl rand -base64 "$2" | tr -d '\n'; printf '\n'; } >> "$ENV_FILE"
  chmod 600 "$ENV_FILE"
  has_value "$1" || die "could not generate $1"
  ENV_CHANGED=1; say "generated $1"
}
set_flag() {  # NAME VALUE (non-secret)
  _cur=$(env_get "$1")
  if [ "$_cur" = "$2" ]; then say "kept $1=$2"; return 0; fi
  if [ "$DRY" = 1 ]; then say "would set $1=$2 (now: ${_cur:-unset})"; return 0; fi
  backup_env; drop_lines "$1"; ensure_nl
  printf '%s=%s\n' "$1" "$2" >> "$ENV_FILE"; chmod 600 "$ENV_FILE"
  ENV_CHANGED=1; say "set $1=$2"
}
vlen() { env_get "$1" | tr -d '\n' | wc -c | tr -d ' '; }
b64len() { env_get "$1" | base64 -d 2>/dev/null | wc -c | tr -d ' '; }

_perm=$(stat -c %a "$ENV_FILE" 2>/dev/null || echo unknown)
if [ "$_perm" != 600 ]; then
  if [ "$DRY" = 1 ]; then say "would chmod 600 $ENV_FILE (now $_perm)"; else chmod 600 "$ENV_FILE"; say "chmod 600 $ENV_FILE (was $_perm)"; fi
fi

# ---------------------------------------------------------------- Keycloak helpers
kc() {  # kcadm inside the container; drops the blank lines kcadm writes to stderr, keeps real errors and the exit status
  _kce=$(mktemp)
  if dc exec -T keycloak "$KCADM" "$@" --config "$KCCONF" 2>"$_kce"; then _kcrc=0; else _kcrc=$?; fi
  grep -v '^[[:space:]]*$' "$_kce" >&2 || true
  rm -f "$_kce"
  return "$_kcrc"
}
kcw() {  # DESCRIPTION kcadm-args...  (a change: skipped in dry run)
  _d=$1; shift
  if [ "$DRY" = 1 ]; then say "  would $_d"; return 0; fi
  kc "$@" >/dev/null
  say "  $_d"
}
urlenc() { printf '%s' "$1" | sed 's/ /%20/g'; }

PY_FIRST_ID='import sys,json
d=json.load(sys.stdin)
print(d[0]["id"] if d else "")'
PY_FLOW_ID='import sys,json
for f in json.load(sys.stdin):
    if f.get("alias")==sys.argv[1]:
        print(f["id"]); break'
PY_EXEC='import sys,json
k,v=sys.argv[1],sys.argv[2]
for e in json.load(sys.stdin):
    if e.get("level",0)==0 and e.get(k)==v and (k!="displayName" or e.get("authenticationFlow")):
        print(e.get("id",""), e.get("requirement",""), e.get("authenticationConfig") or "-"); break'
PY_SET_REQ='import sys,json
for e in json.load(sys.stdin):
    if e.get("id")==sys.argv[1]:
        e["requirement"]=sys.argv[2]; print(json.dumps(e)); break'
PY_NAMES='import sys,json
for r in json.load(sys.stdin): print(r.get("name",""))'
PY_FIELD='import sys,json
d=json.load(sys.stdin)
for p in sys.argv[1].split("."):
    d=d.get(p) if isinstance(d,dict) else None
print("" if d is None else (str(d).lower() if isinstance(d,bool) else d))'
PY_LIST='import sys,json
print(json.dumps([json.load(sys.stdin)]))'
PY_CFG_BODY='import sys,json
print(json.dumps({"alias":sys.argv[1],"config":dict(a.split("=",1) for a in sys.argv[2:])}))'
PY_CFG_CHECK='import sys,json
c=json.load(sys.stdin).get("config",{})
bad=[k for k,v in (a.split("=",1) for a in sys.argv[1:]) if c.get(k)!=v]
print(" ".join(bad) if bad else "ok")'
# compares the client secret held by Keycloak with the .env value; prints only same/differs
PY_SECRET_SAME='import sys,json
f,n=sys.argv[1],sys.argv[2]; v=None
for l in open(f,encoding="utf-8"):
    l=l.rstrip("\r\n")
    if l.startswith(n+"="): v=l[len(n)+1:]
if v and len(v)>1 and v[0]==v[-1] and v[0] in "\"'"'"'": v=v[1:-1]
print("same" if v and json.load(sys.stdin).get("value")==v else "differs")'
PY_SIG='import sys,json
for e in json.load(sys.stdin):
    p=("flow:"+e.get("displayName","")) if e.get("authenticationFlow") else e.get("providerId","")
    print(e.get("level",0), p, e.get("requirement",""))'
PY_CLIENT_CHECK='import sys,json
c=json.load(sys.stdin); sa,flow=sys.argv[1],sys.argv[2]
want={"publicClient":False,"standardFlowEnabled":False,"implicitFlowEnabled":False,"directAccessGrantsEnabled":True,"serviceAccountsEnabled":sa=="true","fullScopeAllowed":False}
bad=[k for k,v in want.items() if c.get(k)!=v]
if (c.get("authenticationFlowBindingOverrides") or {}).get("direct_grant")!=flow: bad.append("authenticationFlowBindingOverrides.direct_grant")
print(" ".join(bad) if bad else "ok")'

E_ID= ; E_REQ= ; E_CFG=
exec_find() {  # FLOW_ALIAS KEY VALUE -> E_ID E_REQ E_CFG (empty when absent)
  E_ID= ; E_REQ= ; E_CFG=
  _o=$(kc get "authentication/flows/$(urlenc "$1")/executions" -r "$REALM" </dev/null 2>/dev/null | py "$PY_EXEC" "$2" "$3") || _o=
  [ -n "$_o" ] || return 0
  # shellcheck disable=SC2086
  set -- $_o
  E_ID=$1; E_REQ=$2; E_CFG=$3
}
flow_id() { kc get authentication/flows -r "$REALM" </dev/null | py "$PY_FLOW_ID" "$1"; }
ensure_top_flow() {  # ALIAS DESCRIPTION
  if [ -n "$(flow_id "$1")" ]; then say "  kept flow $1"; return 0; fi
  kcw "create flow $1" create authentication/flows -r "$REALM" -s alias="$1" -s providerId=basic-flow -s topLevel=true -s builtIn=false -s description="$2" </dev/null
}
ensure_exec() {  # FLOW_ALIAS PROVIDER
  exec_find "$1" providerId "$2"
  if [ -n "$E_ID" ]; then return 0; fi
  kcw "add $2 to flow '$1'" create "authentication/flows/$(urlenc "$1")/executions/execution" -r "$REALM" -s provider="$2" </dev/null
}
ensure_subflow() {  # PARENT_ALIAS SUB_ALIAS
  exec_find "$1" displayName "$2"
  if [ -n "$E_ID" ]; then return 0; fi
  kcw "add sub-flow '$2'" create "authentication/flows/$(urlenc "$1")/executions/flow" -r "$REALM" -s alias="$2" -s provider=registration-page-form -s type=basic-flow </dev/null
}
ensure_req() {  # FLOW_ALIAS KEY VALUE REQUIREMENT
  exec_find "$1" "$2" "$3"
  [ -n "$E_ID" ] || return 0
  [ "$E_REQ" = "$4" ] && return 0
  # one docker exec at a time: read, edit the full execution (keeps its priority), then write
  _j=$(kc get "authentication/flows/$(urlenc "$1")/executions" -r "$REALM" </dev/null)
  _b=$(printf '%s' "$_j" | py "$PY_SET_REQ" "$E_ID" "$4")
  [ -n "$_b" ] || { fail "cannot read execution $3 in '$1'"; return 0; }
  printf '%s' "$_b" | kcw "set $3 in '$1' to $4" update "authentication/flows/$(urlenc "$1")/executions" -r "$REALM" -f -
}
ensure_cfg() {  # FLOW_ALIAS PROVIDER CONFIG_ALIAS key=value...
  _f=$1; _p=$2; _a=$3; shift 3
  exec_find "$_f" providerId "$_p"
  [ -n "$E_ID" ] || return 0
  if [ "$E_CFG" = "-" ]; then
    py "$PY_CFG_BODY" "$_a" "$@" | kcw "add config $_a to $_p in '$_f'" create "authentication/executions/$E_ID/config" -r "$REALM" -f -
    return 0
  fi
  _r=$(kc get "authentication/config/$E_CFG" -r "$REALM" </dev/null | py "$PY_CFG_CHECK" "$@")
  [ "$_r" = ok ] || fail "config of $_p in '$_f' differs from the expected values ($_r): fix it in the admin console"
}
client_uuid() { kc get clients -r "$REALM" -q clientId="$1" --fields id </dev/null | py "$PY_FIRST_ID"; }
ensure_client() {  # CLIENT_ID  (JSON representation on stdin)
  if [ -n "$(client_uuid "$1")" ]; then say "  kept client $1"; cat >/dev/null; return 0; fi
  kcw "create client $1" create clients -r "$REALM" -f -
}
ensure_secret() {  # CLIENT_ID ENV_NAME
  _id=$(client_uuid "$1")
  if [ -z "$_id" ]; then say "  would set the secret of $1 from $2"; return 0; fi
  if ! has_value "$2"; then say "  would set the secret of $1 from $2 (generated first)"; return 0; fi
  _s=$(kc get "clients/$_id/client-secret" -r "$REALM" </dev/null | py "$PY_SECRET_SAME" "$ENV_FILE" "$2")
  if [ "$_s" = same ]; then say "  kept secret of $1 (matches $2)"; return 0; fi
  env_get "$2" | awk '{ printf "{\"secret\":\"%s\"}", $0 }' \
    | kcw "set the secret of $1 from $2" update "clients/$_id" -r "$REALM" --merge -f -
  if [ "$DRY" = 0 ]; then
    _s=$(kc get "clients/$_id/client-secret" -r "$REALM" </dev/null | py "$PY_SECRET_SAME" "$ENV_FILE" "$2")
    [ "$_s" = same ] || fail "the secret of $1 does not match $2 after the update"
  fi
}
ensure_binding() {  # CLIENT_ID FLOW_ALIAS
  _id=$(client_uuid "$1"); _fid=$(flow_id "$2")
  if [ -z "$_id" ] || [ -z "$_fid" ]; then say "  would bind $2 as the direct grant flow of $1"; return 0; fi
  _cur=$(kc get "clients/$_id" -r "$REALM" </dev/null | py "$PY_FIELD" authenticationFlowBindingOverrides.direct_grant)
  [ "$_cur" = "$_fid" ] && { say "  kept binding $1 -> $2"; return 0; }
  kcw "bind $2 as the direct grant flow of $1" update "clients/$_id" -r "$REALM" -s "authenticationFlowBindingOverrides.direct_grant=$_fid" </dev/null
}

kc_login() {
  if kc get "realms/$REALM" --fields realm </dev/null >/dev/null 2>&1; then say "keycloak: reusing the existing kcadm session"; return 0; fi
  # The password stays inside the container: read from its own environment, handed to kcadm as KC_CLI_PASSWORD (not on a command line).
  # shellcheck disable=SC2016
  if dc exec -T keycloak /bin/bash -c 'KC_CLI_PASSWORD="$KC_BOOTSTRAP_ADMIN_PASSWORD" exec '"$KCADM"' config credentials --config '"$KCCONF"' --server http://localhost:8080/auth --realm master --user "$KC_BOOTSTRAP_ADMIN_USERNAME"' </dev/null >/dev/null 2>&1 \
     && kc get "realms/$REALM" --fields realm </dev/null >/dev/null 2>&1; then
    say "keycloak: logged in with the bootstrap admin from the container environment"; return 0
  fi
  die "cannot log in to Keycloak with KC_BOOTSTRAP_ADMIN_* (bootstrap admin removed or its password changed?). Log in once yourself:
  docker compose --env-file $ENV_FILE exec keycloak $KCADM config credentials --config $KCCONF --server http://localhost:8080/auth --realm master --user <admin>
(password prompted), then re-run this script: it reuses that session."
}

keycloak_section() {
  say "== Keycloak (realm $REALM)"
  dc ps --status running --services 2>/dev/null | grep -qx keycloak || die "the keycloak service is not running (docker compose ps)"
  kc_login
  _realm=$(kc get "realms/$REALM" --fields revokeRefreshToken,refreshTokenMaxReuse,directGrantFlow </dev/null)
  [ "$(printf '%s' "$_realm" | py "$PY_FIELD" directGrantFlow)" = "direct grant" ] \
    || fail "realm directGrantFlow is not 'direct grant': an older version of the native-auth note was applied; do step 0 of docs/deploy/keycloak-changes/feat-native-auth.md first"
  [ "$(printf '%s' "$_realm" | py "$PY_FIELD" revokeRefreshToken)" = true ] || fail "realm revokeRefreshToken must be true"
  [ "$(printf '%s' "$_realm" | py "$PY_FIELD" refreshTokenMaxReuse)" = 0 ] || fail "realm refreshTokenMaxReuse must be 0"

  say "- flows"
  ensure_top_flow "$GRANT_FLOW" "Native broker direct grant (bound to medicabria-native-broker only): username, password, OTP for every non-patient, OTP for patients who have one"
  if [ -z "$(flow_id "$GRANT_FLOW")" ]; then
    say "  would add its executions (username, password, sub-flows '$STAFF_SUB' and '$OTP_SUB'), requirements and configs"
  else
    ensure_exec "$GRANT_FLOW" direct-grant-validate-username
    ensure_exec "$GRANT_FLOW" direct-grant-validate-password
    ensure_subflow "$GRANT_FLOW" "$STAFF_SUB"
    ensure_exec "$STAFF_SUB" conditional-user-role
    ensure_exec "$STAFF_SUB" direct-grant-validate-otp
    ensure_subflow "$GRANT_FLOW" "$OTP_SUB"
    ensure_exec "$OTP_SUB" conditional-user-role
    ensure_exec "$OTP_SUB" conditional-user-configured
    ensure_exec "$OTP_SUB" direct-grant-validate-otp
    ensure_req "$GRANT_FLOW" providerId direct-grant-validate-username REQUIRED
    ensure_req "$GRANT_FLOW" providerId direct-grant-validate-password REQUIRED
    ensure_req "$GRANT_FLOW" displayName "$STAFF_SUB" CONDITIONAL
    ensure_req "$GRANT_FLOW" displayName "$OTP_SUB" CONDITIONAL
    for _p in conditional-user-role direct-grant-validate-otp; do ensure_req "$STAFF_SUB" providerId "$_p" REQUIRED; done
    for _p in conditional-user-role conditional-user-configured direct-grant-validate-otp; do ensure_req "$OTP_SUB" providerId "$_p" REQUIRED; done
    ensure_cfg "$STAFF_SUB" conditional-user-role opes-native-staff-role condUserRole=patient negate=true
    ensure_cfg "$OTP_SUB" conditional-user-role opes-native-patient-role-c condUserRole=patient negate=false
    ensure_cfg "$STAFF_SUB" direct-grant-validate-otp opes-native-otp-amr-1 default.reference.value=otp default.reference.maxAge=36000
    ensure_cfg "$OTP_SUB" direct-grant-validate-otp opes-native-otp-amr-2 default.reference.value=otp default.reference.maxAge=36000
  fi
  ensure_top_flow "$CHECK_FLOW" "Native broker password check only (client medicabria-native-verify)"
  if [ -n "$(flow_id "$CHECK_FLOW")" ]; then
    ensure_exec "$CHECK_FLOW" direct-grant-validate-username
    ensure_exec "$CHECK_FLOW" direct-grant-validate-password
    ensure_req "$CHECK_FLOW" providerId direct-grant-validate-username REQUIRED
    ensure_req "$CHECK_FLOW" providerId direct-grant-validate-password REQUIRED
  else
    say "  would add its executions (username, password: REQUIRED)"
  fi

  say "- clients"
  ensure_client "$BROKER" <<'JSON'
{"clientId":"medicabria-native-broker","name":"Medicabria native sign-in broker (server-side only)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":true,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":["opes-tenant"],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"300","client.session.idle.timeout":"1800","client.session.max.lifespan":"36000","client_credentials.use_refresh_token":"false",
 "oauth2.device.authorization.grant.enabled":"false"}}
JSON
  ensure_client "$VERIFY" <<'JSON'
{"clientId":"medicabria-native-verify","name":"Medicabria native sign-in password check (server-side only, no scopes)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":false,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":[],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"60","client.session.idle.timeout":"60","client.session.max.lifespan":"60"}}
JSON
  ensure_secret "$BROKER" OPES_NATIVE_BROKER_SECRET
  ensure_secret "$VERIFY" OPES_NATIVE_VERIFY_SECRET
  ensure_binding "$BROKER" "$GRANT_FLOW"
  ensure_binding "$VERIFY" "$CHECK_FLOW"

  _bid=$(client_uuid "$BROKER")
  say "- broker role scope and service account"
  if [ -z "$_bid" ]; then
    say "  would map realm roles to $BROKER: $BROKER_ROLES"
    say "  would grant service-account-$BROKER realm-management view-users, query-users"
  else
    _have=$(kc get "clients/$_bid/scope-mappings/realm" -r "$REALM" </dev/null | py "$PY_NAMES")
    for _r in $BROKER_ROLES; do
      printf '%s\n' "$_have" | grep -qx "$_r" && continue
      if ! _rj=$(kc get "roles/$_r" -r "$REALM" </dev/null 2>/dev/null); then fail "realm role $_r does not exist (not mapped to $BROKER)"; continue; fi
      printf '%s' "$_rj" | py "$PY_LIST" | kcw "map realm role $_r to $BROKER" create "clients/$_bid/scope-mappings/realm" -r "$REALM" -f -
    done
    _sa_roles=$(kc get-roles -r "$REALM" --uusername "service-account-$BROKER" --cclientid realm-management </dev/null | py "$PY_NAMES")
    if printf '%s\n' "$_sa_roles" | grep -qx view-users && printf '%s\n' "$_sa_roles" | grep -qx query-users; then
      say "  kept service-account-$BROKER realm-management view-users, query-users"
    else
      kcw "grant service-account-$BROKER realm-management view-users, query-users" add-roles -r "$REALM" --uusername "service-account-$BROKER" --cclientid realm-management --rolename view-users --rolename query-users </dev/null
    fi
  fi

  say "- checks"
  if [ -n "$_bid" ] || [ "$DRY" = 0 ]; then
    _bid=$(client_uuid "$BROKER"); _vid=$(client_uuid "$VERIFY")
    _r=$(kc get "clients/$_bid" -r "$REALM" </dev/null | py "$PY_CLIENT_CHECK" true "$(flow_id "$GRANT_FLOW")")
    [ "$_r" = ok ] && say "  ok $BROKER settings" || fail "$BROKER settings differ: $_r"
    if [ -n "$_vid" ]; then
      _r=$(kc get "clients/$_vid" -r "$REALM" </dev/null | py "$PY_CLIENT_CHECK" false "$(flow_id "$CHECK_FLOW")")
      [ "$_r" = ok ] && say "  ok $VERIFY settings" || fail "$VERIFY settings differ: $_r"
    fi
    _scope=$(kc get "clients/$_bid/scope-mappings/realm" -r "$REALM" </dev/null | py "$PY_NAMES")
    for _r in $FORBIDDEN_SCOPE; do
      printf '%s\n' "$_scope" | grep -qx "$_r" && fail "$BROKER has the realm role $_r in its scope (step 0 of the native-auth note)"
    done
    _sa=$(kc get-roles -r "$REALM" --uusername "service-account-$BROKER" --cclientid realm-management </dev/null | py "$PY_NAMES")
    for _r in $_sa; do
      case "$_r" in view-users|query-users) ;; *) fail "service-account-$BROKER holds realm-management $_r (only view-users, query-users allowed; step 0)";; esac
    done
  fi
  _fid=$(flow_id "$GRANT_FLOW")
  if [ -n "$_fid" ]; then
    _sig=$(kc get "authentication/flows/$GRANT_FLOW/executions" -r "$REALM" </dev/null | py "$PY_SIG")
    _want="0 direct-grant-validate-username REQUIRED
0 direct-grant-validate-password REQUIRED
0 flow:$STAFF_SUB CONDITIONAL
1 conditional-user-role REQUIRED
1 direct-grant-validate-otp REQUIRED
0 flow:$OTP_SUB CONDITIONAL
1 conditional-user-role REQUIRED
1 conditional-user-configured REQUIRED
1 direct-grant-validate-otp REQUIRED"
    if [ "$_sig" = "$_want" ]; then say "  ok flow $GRANT_FLOW structure"
    elif [ "$DRY" = 1 ]; then say "  flow $GRANT_FLOW is incomplete now (the steps above would complete it)"
    else fail "flow $GRANT_FLOW structure differs from the expected order/requirements; inspect it in the admin console"; fi
  fi
}

# ---------------------------------------------------------------- app restart and checks
DOMAIN=$(env_get OPES_DOMAIN)
https_code() {  # PATH [curl args...]: HTTP status via Caddy on this host (no hairpin NAT)
  _path=$1; shift
  curl -sS -o /dev/null -w '%{http_code}' --max-time 10 --resolve "$DOMAIN:443:127.0.0.1" "$@" "https://$DOMAIN$_path" 2>/dev/null || true
}
restart_and_check() {
  if [ "$DRY" = 1 ]; then say "would run: docker compose --env-file $ENV_FILE up -d app, then wait for /actuator/health/liveness"; return 0; fi
  [ -n "$DOMAIN" ] || die "OPES_DOMAIN is not set in $ENV_FILE"
  say "== restarting app"
  dc up -d app
  _waited=0
  until [ "$(https_code /actuator/health/liveness)" = 200 ]; do
    [ "$_waited" -ge "$HEALTH_TIMEOUT" ] && die "app not live after ${HEALTH_TIMEOUT}s. Inspect: docker compose --env-file $ENV_FILE logs --tail 100 app. Roll back: sh scripts/enable-native-auth-nfc.sh --disable (or restore the .env backup above)"
    sleep 5; _waited=$((_waited + 5))
  done
  say "app live (/actuator/health/liveness 200 after ~${_waited}s)"
}
probe_native() {  # EXPECT on|off
  [ "$DRY" = 1 ] && return 0
  _c=$(https_code /api/v1/auth/native/start -X POST -H 'Content-Type: application/json' --data '{}')
  case "$1:$_c" in
    on:400|on:429) say "native sign-in routes answer (POST /api/v1/auth/native/start -> $_c)" ;;
    on:*) fail "native sign-in routes not live (POST /api/v1/auth/native/start -> $_c; 404 means the flag did not apply or the app image predates #342: docker compose --env-file $ENV_FILE up -d --build app)" ;;
    off:404) say "native sign-in routes gone (404)" ;;
    off:*) fail "native sign-in routes still answer $_c after disabling" ;;
  esac
}

# ---------------------------------------------------------------- main
if [ "$DISABLE" = 1 ]; then
  [ "$WANT_NATIVE" = 0 ] && [ "$WANT_NFC" = 0 ] && { WANT_NATIVE=1; WANT_NFC=1; }
  say "== rollback (.env flags)"
  [ "$WANT_NATIVE" = 1 ] && set_flag OPES_NATIVE_AUTH_ENABLED false
  [ "$WANT_NFC" = 1 ] && set_flag OPES_NFC_ENABLED false
  if [ "$ENV_CHANGED" = 1 ] || [ "$DRY" = 1 ]; then restart_and_check; else say "flags already off: no restart"; fi
  [ "$WANT_NATIVE" = 1 ] && probe_native off
  say "kept: secrets in $ENV_FILE and the Keycloak clients (inert while the flag is off; delete them by hand only if native sign-in is abandoned)"
  [ "$FAILS" = 0 ] || exit 1
  say "done"
  exit 0
fi

say "== secrets ($ENV_FILE, values never printed)"
gen_secret OPES_NATIVE_BROKER_SECRET 48
gen_secret OPES_NATIVE_VERIFY_SECRET 48
gen_secret OPES_NATIVE_TOTP_KEY 32
gen_secret OPES_NFC_TAG_KEY 48

if [ "$SKIP_KC" = 0 ] && { [ "$WANT_NATIVE" = 1 ] || [ "$WANT_NFC" = 0 ]; }; then
  keycloak_section
else
  say "== Keycloak skipped"
  [ "$WANT_NATIVE" = 1 ] && say "WARNING: --native with --skip-keycloak: the Keycloak clients/flows must already match docs/deploy/keycloak-changes/feat-native-auth.md"
fi

say "== value checks"
if [ "$DRY" = 0 ] || has_value OPES_NATIVE_BROKER_SECRET; then
  [ "$(vlen OPES_NATIVE_BROKER_SECRET)" -ge 32 ] || fail "OPES_NATIVE_BROKER_SECRET shorter than 32 characters"
fi
if [ "$DRY" = 0 ] || has_value OPES_NATIVE_VERIFY_SECRET; then
  [ "$(vlen OPES_NATIVE_VERIFY_SECRET)" -ge 32 ] || fail "OPES_NATIVE_VERIFY_SECRET shorter than 32 characters"
  [ "$(env_get OPES_NATIVE_VERIFY_SECRET)" != "$(env_get OPES_NATIVE_BROKER_SECRET)" ] || fail "OPES_NATIVE_VERIFY_SECRET must differ from OPES_NATIVE_BROKER_SECRET"
fi
if [ "$DRY" = 0 ] || has_value OPES_NATIVE_TOTP_KEY; then
  [ "$(b64len OPES_NATIVE_TOTP_KEY)" = 32 ] || fail "OPES_NATIVE_TOTP_KEY must be base64 of exactly 32 bytes"
fi
if [ "$DRY" = 0 ] || has_value OPES_NFC_TAG_KEY; then
  [ "$(vlen OPES_NFC_TAG_KEY)" -ge 32 ] || fail "OPES_NFC_TAG_KEY shorter than 32 bytes"
fi
_kid=$(env_get OPES_NFC_KEY_ID)
if [ -n "$_kid" ]; then printf '%s' "$_kid" | grep -Eq '^[a-z0-9]{1,16}$' || fail "OPES_NFC_KEY_ID must match [a-z0-9]{1,16}"; fi
_uri=$(env_get OPES_NFC_URI_BASE)
if [ -n "$_uri" ]; then case "$_uri" in https://*) ;; *) fail "OPES_NFC_URI_BASE must be https";; esac; fi
grep -q 'OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL:' docker-compose.yml || fail "docker-compose.yml does not set OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL for app"
[ "$FAILS" = 0 ] || die "$FAILS check(s) failed: no feature flag changed"
say "ok"

if [ "$WANT_NATIVE" = 0 ] && [ "$WANT_NFC" = 0 ]; then
  say "prepared. Switch on with --native and/or --nfc (app not restarted)."
  exit 0
fi
say "== feature flags"
[ "$WANT_NATIVE" = 1 ] && set_flag OPES_NATIVE_AUTH_ENABLED true
[ "$WANT_NFC" = 1 ] && set_flag OPES_NFC_ENABLED true
if [ "$ENV_CHANGED" = 1 ] || [ "$DRY" = 1 ]; then restart_and_check; else say "nothing changed in $ENV_FILE: no restart"; fi
[ "$WANT_NATIVE" = 1 ] && probe_native on
[ "$FAILS" = 0 ] || exit 1
[ "$WANT_NFC" = 1 ] && say "NFC: cards also need the per-clinic flag api.mobile_practitioner (platform flag admin)."
say "done"
