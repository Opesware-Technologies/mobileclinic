#!/usr/bin/env bash
# Pre-flight check: fails (exit 1) when the configuration that WOULD ship contains an insecure default or lacks a required property.
# READ-ONLY: reads local files and environment variables only. It connects to nothing, writes nothing, never prints a secret value.
#
# Effective value of a property, highest precedence first (a simplification of Spring's order that is sufficient for these keys):
#   1. process environment variable in Spring relaxed form (opes.security.mode -> OPES_SECURITY_MODE)
#   2. --env-file FILE   (KEY=VALUE lines, the file you will hand to the container; keep it untracked)
#   3. config/application-<profile>.yml   (default profile: prod)
#   4. src/main/resources/application.yml (the shipped defaults: H2, ddl-auto update, H2 console on, permit-all)
# ${VAR:default} / ${VAR} placeholders inside the YAML are resolved against 1 and 2.
# A required ${VAR} placeholder that resolves to nothing counts as MISSING.
#
# Usage:  scripts/preflight-check.sh [--env-file FILE] [--profile prod] [--root DIR]
# Exit:   0 = no FAIL (warnings may remain), 1 = at least one FAIL, 2 = usage error.
set -u

ENV_FILE=""; PROFILE="prod"; ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
while [ $# -gt 0 ]; do
  case "$1" in
    --env-file) ENV_FILE="${2:-}"; shift 2 ;;
    --profile)  PROFILE="${2:-}"; shift 2 ;;
    --root)     ROOT="${2:-}"; shift 2 ;;
    -h|--help)  sed -n '2,16p' "$0"; exit 0 ;;
    *) echo "unknown argument: $1" >&2; exit 2 ;;
  esac
done
[ -n "$ENV_FILE" ] && [ ! -r "$ENV_FILE" ] && { echo "cannot read env file: $ENV_FILE" >&2; exit 2; }
[ -r "$ROOT/src/main/resources/application.yml" ] || { echo "cannot find src/main/resources/application.yml under $ROOT" >&2; exit 2; }

exec python3 -I - "$ROOT" "$PROFILE" "$ENV_FILE" <<'PY'
import os, re, sys

root, profile, env_file = sys.argv[1], sys.argv[2], sys.argv[3]

def load_yaml(path):
    """Minimal indentation-based YAML reader for scalar `key: value` trees (enough for application*.yml; no PyYAML needed)."""
    flat, stack = {}, []
    if not os.path.isfile(path):
        return flat
    for raw in open(path, encoding="utf-8"):
        line = re.sub(r"\s+#.*$", "", raw.rstrip("\n"))
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        indent = len(line) - len(line.lstrip(" "))
        key, _, val = line.strip().partition(":")
        while stack and stack[-1][0] >= indent:
            stack.pop()
        val = val.strip().strip('"').strip("'")
        if val == "":
            stack.append((indent, key))
        else:
            flat[".".join([k for _, k in stack] + [key])] = val
    return flat

def load_env_file(path):
    out = {}
    if path:
        for raw in open(path, encoding="utf-8"):
            s = raw.strip()
            if not s or s.startswith("#") or "=" not in s:
                continue
            k, _, v = s.partition("=")
            out[k.strip()] = v.strip().strip('"').strip("'")
    return out

base = load_yaml(os.path.join(root, "src/main/resources/application.yml"))
prof = load_yaml(os.path.join(root, "config", f"application-{profile}.yml"))
envf = load_env_file(env_file)
PLACEHOLDER = re.compile(r"^\$\{([A-Za-z0-9_.]+)(?::(.*))?\}$")

def relaxed(key):
    return re.sub(r"[.\-]", "_", key).upper()

def env_lookup(name):
    return os.environ.get(name) if os.environ.get(name) not in (None, "") else (envf.get(name) or None)

def resolve(val):
    if val is None:
        return None
    m = PLACEHOLDER.match(val)
    if not m:
        return val
    got = env_lookup(m.group(1))
    if got:
        return got
    return m.group(2) if m.group(2) not in (None, "") else None   # "${X}" or "${X:}" with X unset -> MISSING

def get(key):
    """(value or None, source)"""
    e = env_lookup(relaxed(key))
    if e:
        return e, "env " + relaxed(key)
    for src, d in ((f"config/application-{profile}.yml", prof), ("src/main/resources/application.yml", base)):
        if key in d:
            return resolve(d[key]), src
    return None, "unset"

fails, warns, oks = [], [], []

def fail(msg): fails.append(msg)
def warn(msg): warns.append(msg)
def ok(msg): oks.append(msg)

def truthy(v): return str(v).lower() == "true"

def require_eq(key, expected, why):
    v, src = get(key)
    if v is not None and v.lower() == expected.lower():
        ok(f"{key} = {expected} ({src})")
    else:
        shown = "<missing>" if v is None else v
        fail(f"{key} must be {expected}, effective '{shown}' from {src}: {why}")

def require_not_true(key, why):
    v, src = get(key)
    if v is not None and truthy(v):
        fail(f"{key} must not be true (from {src}): {why}")
    else:
        ok(f"{key} not enabled")

def require_set(key, why, secret=True, bad_values=()):
    v, src = get(key)
    if v is None or v.strip() == "":
        fail(f"{key} is required but missing/empty: {why}")
    elif v in bad_values or (secret and re.search(r"(?i)change.?me|placeholder|example|todo|local-synthetic", v)):
        fail(f"{key} still holds a placeholder/default value (from {src}): {why}")
    else:
        ok(f"{key} set ({src}){'' if secret else ' = ' + v}")
    return v

# --- 1. authentication ---------------------------------------------------------------------------------------------------------------
require_eq("opes.security.mode", "keycloak", "any other mode is permit-all (docs/SECURITY_REVIEW.md finding 1)")
v, src = get("opes.security.header-auth-enabled")
if v is not None and truthy(v):
    fail(f"opes.security.header-auth-enabled must not be true (from {src}): header authentication is for demo/test only")
else:
    ok("header authentication not enabled")
v, src = get("opes.security.environment")
if v is not None and v.lower() in ("demo", "test", "local"):
    fail(f"opes.security.environment must be a non-demo value such as 'production' or 'staging', effective '{v}' from {src}")
else:
    ok(f"opes.security.environment = {v or 'production (code default)'}")
iss = require_set("spring.security.oauth2.resourceserver.jwt.issuer-uri", "the resource server cannot validate tokens without the Keycloak issuer", secret=False)
if iss and not iss.lower().startswith("https://"):
    fail("spring.security.oauth2.resourceserver.jwt.issuer-uri must be https")
require_set("opes.security.step-up-secret", "step-up MFA signing secret (value only via secret manager)")
require_set("opes.platform.hmac-master-secret", "export HMAC master secret; the shipped fallback literal must never run in production",
            bad_values=("OPES-SERVER-KMS-SECRET-2026",))
v, src = get("opes.platform.strict-firebase-auth")
if v is None or not truthy(v):
    warn(f"opes.platform.strict-firebase-auth is not true (effective '{v}' from {src}): legacy research endpoints accept the weaker legacy auth")

# --- 2. database / schema ------------------------------------------------------------------------------------------------------------
v, src = get("spring.datasource.url")
if v is None or not v.startswith("jdbc:postgresql:"):
    fail(f"spring.datasource.url must be a jdbc:postgresql: URL, effective '{'<missing>' if v is None else v.split('?')[0]}' from {src} (the default is in-memory H2)")
else:
    ok("datasource is PostgreSQL")
require_set("spring.datasource.username", "database login role (a non-owner member of opes_app)", secret=False)
require_set("spring.datasource.password", "database password (secret manager only)")
require_eq("spring.jpa.hibernate.ddl-auto", "none", "Hibernate must never alter the Flyway-managed schema (SECURITY_REVIEW finding 11)")
require_not_true("spring.h2.console.enabled", "the H2 console must not ship (SECURITY_REVIEW finding 3)")
v, src = get("spring.flyway.enabled")
if v is not None and truthy(v):
    warn("spring.flyway.enabled is true: the runtime login role would need DDL rights. The runbook migrates with a separate OWNER role and keeps this false.")
else:
    ok("app does not run Flyway itself (spring.flyway.enabled false/unset; migrate with the owner role)")

# --- 3. API switches and background work ---------------------------------------------------------------------------------------------
require_eq("opes.api.v1.enabled", "true", "without it no module controller exists")
require_eq("opes.legacy.enabled", "false", "the legacy H2-era domain controllers (/api/v1/domain-*, CORS *) must be disabled in production (BLOCKERS E2E-1, D233)")
v, src = get("opes.sandbox.seed.enabled")
if v is not None and truthy(v):
    fail(f"opes.sandbox.seed.enabled must not be true (from {src}): synthetic sandbox data never belongs in production")
else:
    ok("sandbox seeding off")
jobs, _ = get("opes.jobs.enabled")
if jobs is not None and truthy(jobs):
    warn("opes.jobs.enabled is true: only valid once a Pub/Sub publisher bean exists and stock lots are loaded (SECURITY_REVIEW recommendation 4)")
wj, _ = get("opes.jobs.webhooks.enabled")
wk, _ = get("opes.webhooks.secret-key")
if wj is not None and truthy(wj):
    if not wk:
        fail("opes.jobs.webhooks.enabled is true but opes.webhooks.secret-key is missing")
    require_set("opes.webhooks.worker.tenant-ids", "the webhook worker needs an explicit tenant list")
elif not wk:
    warn("opes.webhooks.secret-key is not set: webhook creation answers 503 (acceptable while api.webhooks stays OFF)")
ak, _ = get("opes.api-keys.enabled")
if ak is not None and truthy(ak):
    warn("opes.api-keys.enabled is true: partner keys need the consent check and partner audit first (docs/LAUNCH_BLOCKERS.md)")
sy, _ = get("opes.sync.enabled")
if sy is not None and truthy(sy):
    warn("opes.sync.enabled is true: docs/SYNC_PROTOCOL.md is still AWAITING APPROVAL")

# --- 4. exposure of diagnostics and error text ---------------------------------------------------------------------------------------
v, src = get("management.endpoint.health.show-details")
if v is None or v.lower() == "always":
    fail(f"management.endpoint.health.show-details must be never or when-authorized, effective '{v}' from {src} (health/** is anonymous in keycloak mode)")
else:
    ok(f"health show-details = {v}")
v, src = get("management.endpoints.web.exposure.include")
if v is None or re.search(r"(^|,)\s*(\*|metrics|prometheus|env|beans|heapdump|threaddump)\s*(,|$)", v):
    warn(f"management.endpoints.web.exposure.include = '{v}' ({src}): metrics/prometheus need authentication and a scrape plan; prefer health,info")
v, src = get("server.error.include-message")
if v is None or v.lower() == "always":
    warn(f"server.error.include-message = '{v}' ({src}): framework error text reaches clients (SECURITY_REVIEW finding 4); use never")
v, src = get("springdoc.swagger-ui.enabled")
if v is None or truthy(v):
    warn("springdoc swagger-ui is enabled (default): disable it in production unless the owner wants a public contract page")

print("OPES preflight (profile '%s', env-file %s)" % (profile, env_file or "none"))
for m in oks:   print("  ok    ", m)
for m in warns: print("  WARN  ", m)
for m in fails: print("  FAIL  ", m)
print("result: %d FAIL, %d WARN, %d ok" % (len(fails), len(warns), len(oks)))
sys.exit(1 if fails else 0)
PY
