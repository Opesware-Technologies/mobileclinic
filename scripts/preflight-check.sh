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
# Self-test of this script (synthetic values only): scripts/preflight-selftest.sh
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

def low_entropy(v):
    """True for values that are clearly not random: few distinct characters or < 3.5 bits/character (openssl rand output has ~5.5-6)."""
    import math
    from collections import Counter
    v = v.strip()
    if not v:
        return True
    c = Counter(v)
    h = -sum(n / len(v) * math.log2(n / len(v)) for n in c.values())
    return len(c) < 16 or h < 3.5

NATIVE_PLACEHOLDERS = ("e2e-broker-placeholder", "e2e-verify-placeholder", "e2e-totp-placeholder")

# --- 1. authentication ---------------------------------------------------------------------------------------------------------------
mode, msrc = get("opes.security.mode")
if mode in ("keycloak", "firebase"):
    ok(f"opes.security.mode = {mode} ({msrc})")
else:
    fail(f"opes.security.mode must be keycloak or firebase, effective '{'<missing>' if mode is None else mode}' from {msrc}: any other mode is permit-all (docs/SECURITY_REVIEW.md finding 1)")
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
# Native in-app sign-in broker (feat/native-auth): the confidential Keycloak client secret lives only on the server (generated with openssl there).
nb = require_set("OPES_NATIVE_BROKER_SECRET", "secret of the confidential Keycloak client medicabria-native-broker (openssl rand -base64 48 on the server; never in the app or git)",
                 bad_values=NATIVE_PLACEHOLDERS)
if nb and nb.strip() and len(nb.strip()) < 32:
    fail("OPES_NATIVE_BROKER_SECRET is too short (32+ characters expected)")
elif nb and nb.strip() and low_entropy(nb):
    fail("OPES_NATIVE_BROKER_SECRET looks low-entropy (generate it with openssl rand -base64 48)")
nae, _ = get("opes.native-auth.enabled")
if nae is not None and truthy(nae):
    # same placeholder deny-list as the broker secret, plus length and entropy checks (security review of PR #342, finding 9)
    nv = require_set("OPES_NATIVE_VERIFY_SECRET", "secret of the confidential Keycloak client medicabria-native-verify (password check only)", bad_values=NATIVE_PLACEHOLDERS)
    if nv and nv.strip() and len(nv.strip()) < 32:
        fail("OPES_NATIVE_VERIFY_SECRET is too short (32+ characters expected)")
    elif nv and nv.strip() and low_entropy(nv):
        fail("OPES_NATIVE_VERIFY_SECRET looks low-entropy (generate it with openssl rand -base64 48)")
    if nv and nb and nv.strip() == nb.strip():
        fail("OPES_NATIVE_VERIFY_SECRET must differ from OPES_NATIVE_BROKER_SECRET")
    nk = require_set("OPES_NATIVE_TOTP_KEY", "AES-256 key of app-enrolled TOTP seeds (openssl rand -base64 32)", bad_values=NATIVE_PLACEHOLDERS)
    try:
        import base64
        raw = base64.b64decode(nk.strip(), validate=True) if nk else b""
        if nk and len(raw) != 32:
            fail("OPES_NATIVE_TOTP_KEY must be base64 of exactly 32 bytes")
        elif nk and len(set(raw)) < 16:
            fail("OPES_NATIVE_TOTP_KEY looks low-entropy (fewer than 16 distinct bytes; generate it with openssl rand -base64 32)")
    except Exception:
        fail("OPES_NATIVE_TOTP_KEY must be base64 of exactly 32 bytes")
    require_set("opes.native-auth.keycloak.base-url", "Keycloak base URL the broker calls server-side (e.g. http://keycloak:8080/auth)", secret=False)
# --- 1b. identity bridge and "permit-all can never be reached" (docs/IDENTITY_THREAT_MODEL.md M32, M33) -----------------------------------------
# (i) the overlay itself must pin a verified-bearer mode as a literal: then the only way to another mode is an explicit override, which
#     check 1 above catches here and ProductionSecurityGuard catches again at startup.
raw_mode = prof.get("opes.security.mode")
if raw_mode not in ("keycloak", "firebase"):
    fail(f"config/application-{profile}.yml must pin opes.security.mode: keycloak (or firebase) as a literal (found '{raw_mode}'); a placeholder or a missing line lets permit-all in")
else:
    ok(f"config/application-{profile}.yml pins opes.security.mode literally")
# (ii) the startup guard exists, is wired into the filter chain, and covers this profile.
guard = os.path.join(root, "src/main/java/com/opeshealth/platform/infrastructure/security/ProductionSecurityGuard.java")
chain = os.path.join(root, "src/main/java/com/opeshealth/platform/infrastructure/security/SecurityConfig.java")
if os.path.isfile(guard) and os.path.isfile(chain):
    g, c = open(guard, encoding="utf-8").read(), open(chain, encoding="utf-8").read()
    m = re.search(r"STRICT_PROFILES\s*=\s*Set\.of\(([^)]*)\)", g)
    strict = set(re.findall(r'"([^"]+)"', m.group(1))) if m else set()
    if not m or "!p.jwt()" not in g:
        fail("ProductionSecurityGuard no longer refuses permit-all under production profiles")
    elif "ProductionSecurityGuard.check(props, env.getActiveProfiles())" not in c:
        fail("SecurityConfig no longer calls ProductionSecurityGuard.check(props, env.getActiveProfiles()) before building the chain")
    elif profile.lower() not in strict:
        fail(f"profile '{profile}' is not covered by the startup guard (covered: {', '.join(sorted(strict))}); permit-all could start under it")
    else:
        ok(f"startup guard refuses permit-all under profile '{profile}'")
    legacy_branch = c.split("if (!props.jwt())", 1)[-1].split("}", 1)[0] if "if (!props.jwt())" in c else ""
    if c.count("anyRequest().permitAll()") != 1 or "anyRequest().permitAll()" not in legacy_branch or c.count("permitAll()") != 19 \
            or c.count("requestMatchers(PROVIDER_CALLBACKS).permitAll()") != 2 or 'PROVIDER_CALLBACKS = "/api/v1/provider-callbacks/**"' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_DOCUMENT_VERIFY).permitAll()") != 2 \
            or 'PUBLIC_DOCUMENT_VERIFY = "/api/v1/public/documents/verify/*"' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ACHIEVEMENT_VERIFY).permitAll()") != 2 \
            or 'PUBLIC_ACHIEVEMENT_VERIFY = "/api/v1/public/achievements/verify/*"' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_ARTICLE_FEEDBACK).permitAll()") != 2 \
            or 'PUBLIC_ARTICLE_FEEDBACK = "/api/v1/public/articles/*/feedback"' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_ARTICLE_FEEDBACK_WRITES).permitAll()") != 2 \
            or 'PUBLIC_ARTICLE_FEEDBACK_WRITES = {"/api/v1/public/articles/*/ratings", "/api/v1/public/articles/*/comments"}' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_WEBSITE_INTAKE).permitAll()") != 2 \
            or 'PUBLIC_WEBSITE_INTAKE = {"/api/v1/public/contact-inquiries", "/api/v1/public/signup-requests"}' not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.GET, PUBLIC_MOBILE_APP_CONFIG).permitAll()") != 2 \
            or "PUBLIC_MOBILE_APP_CONFIG = com.opeshealth.platform.api.MobileAppConfigController.PATH" not in c \
            or c.count("requestMatchers(org.springframework.http.HttpMethod.POST, PUBLIC_NATIVE_AUTH).permitAll()") != 1 \
            or 'PUBLIC_NATIVE_AUTH = com.opeshealth.platform.api.NativeAuthController.PUBLIC_PATHS' not in c \
            or 'PATH = "/api/v1/platform/app-config/mobile"' not in open(os.path.join(root, "src/main/java/com/opeshealth/platform/api/MobileAppConfigController.java"), encoding="utf-8").read():
        fail("SecurityConfig: the permitAll() rules changed (expected exactly: the legacy non-keycloak branch, health x2, the option-B token-exchange route, provider-callbacks x2 (signature-verified webhooks), GET public document verification x2 (no PHI, rate limited), GET public achievement-card verification x2 (snapshot counts only, rate limited), GET public article feedback x2 (/api/v1/public/articles/*/feedback) and POST article rating/comment x2 (/api/v1/public/articles/*/ratings|comments; platform-global, validated, honeypot, rate limited, comments moderated), POST public website forms x2 (/api/v1/public/contact-inquiries, /api/v1/public/signup-requests; stored for operators, validated, honeypot, rate limited), GET mobile app config x2 at /api/v1/platform/app-config/mobile (versions and maintenance notice only), POST native sign-in broker x1 (keycloak chain; NativeAuthController.PUBLIC_PATHS)); review before deploying")
    else:
        ok("SecurityConfig: anyRequest().permitAll() exists only inside the non-keycloak branch")
    # Native in-app sign-in (POST, keycloak chain only): every public route pinned with its justification; a new one fails here until reviewed.
    native_expected = {
        "/start": "identifier -> flow id; same answer for every identifier (anti-enumeration), per-address + per-identifier rate limit",
        "/password": "password step of a flow; generic 401, progressive delay, lockout after 5 failures (realm failureFactor 5)",
        "/otp": "second-factor step of a flow; 5 attempts per flow, counts towards the same lockout",
        "/token": "one-time code + PKCE verifier -> tokens; single use, 60 s",
        "/refresh": "rotating refresh token through the confidential broker (the app holds no client secret)",
        "/logout": "ends the session of the presented refresh token; always 204",
        "/passkey/options": "WebAuthn challenge for a discoverable passkey; no account data",
        "/passkey/verify": "signed WebAuthn assertion -> one-time code; single-use challenge, counter check",
    }
    nac = os.path.join(root, "src/main/java/com/opeshealth/platform/api/NativeAuthController.java")
    src = open(nac, encoding="utf-8").read() if os.path.isfile(nac) else ""
    pm = re.search(r"PUBLIC_PATHS\s*=\s*\{([^}]*)\}", src)
    found = set(re.findall(r'BASE \+ "([^"]+)"', pm.group(1))) if pm else set()
    if 'BASE = "/api/v1/auth/native"' not in src or found != set(native_expected):
        fail("NativeAuthController.PUBLIC_PATHS changed (expected exactly POST /api/v1/auth/native" + ", ".join(sorted(native_expected)) + "); review before deploying")
    else:
        ok("native sign-in public routes pinned: " + "; ".join(f"{k} ({v})" for k, v in sorted(native_expected.items())))
else:
    warn("Java sources not found under --root: the startup-guard check was skipped (run preflight from a source checkout)")
# (iii) the identity bridge is completely configured for the chosen mode.
cs, cssrc = get("opes.security.identity.claim-source")
cs = cs or "token"
if cs not in ("token", "membership"):
    fail(f"opes.security.identity.claim-source must be token or membership, effective '{cs}' from {cssrc} (the application refuses to start)")
so, sosrc = get("opes.security.identity.suspended-user-offline-sync")
if (so or "accept") not in ("accept", "refuse"):
    fail(f"opes.security.identity.suspended-user-offline-sync must be accept or refuse, effective '{so}' from {sosrc} (the application refuses to start)")
xe, _ = get("opes.security.identity.exchange.enabled")
exchange = xe is not None and truthy(xe)
if mode == "firebase":
    pid = require_set("opes.security.firebase-project-id", "the Firebase project id pins issuer and audience of accepted tokens", secret=False)
    if pid and not re.fullmatch(r"[a-z0-9][a-z0-9-]{4,62}", pid):
        fail("opes.security.firebase-project-id is not a valid project id")
    ju, jsrc = get("opes.security.firebase-jwks-uri")
    if ju and not ju.startswith("https://www.googleapis.com/"):
        fail(f"opes.security.firebase-jwks-uri must be on https://www.googleapis.com/ (from {jsrc})")
    sk, _ = get("opes.security.identity.clock-skew-seconds")
    if sk and (not sk.isdigit() or int(sk) > 300):
        fail("opes.security.identity.clock-skew-seconds must be between 0 and 300")
    if exchange:
        xs = require_set("opes.security.identity.exchange.signing-secret", "backend token signing secret (secret manager only)")
        if xs and len(xs.encode("utf-8")) < 32:
            fail("opes.security.identity.exchange.signing-secret must be at least 32 bytes")
        ok("identity bridge: token exchange (option B), membership read on every request")
    elif cs == "membership":
        ok("identity bridge: Firebase ID token + membership read on every request (immediate suspension, no custom claims needed)")
    else:
        warn("firebase mode with claim-source token: tenant, facilities and roles come from Firebase custom claims, which nothing publishes yet (the ClaimsPublisher "
             "adapter needs live credentials, D232) and a suspended user keeps access until the token expires (up to 1 h); "
             "set opes.security.identity.claim-source=membership to read the membership on every request (D237)")
    if exchange or cs == "membership":
        warn("membership-enforced bridge: every staff member needs a row in platform.user_memberships with login roles before sign-in works (first admin by owner SQL, "
             "runbook 6b); never proven against a real identity provider (docs/IDENTITY_THREAT_MODEL.md R8)")
elif exchange:
    fail("opes.security.identity.exchange.enabled needs opes.security.mode=firebase (the application refuses to start)")
if mode == "keycloak":
    aud = require_set("opes.security.keycloak-audience", "the API client id the realm audience mapper puts in aud (OPES_KEYCLOAK_AUDIENCE); without it a token minted for another client of the realm would be accepted (D1510)", secret=False)
    if aud and not re.fullmatch(r"[A-Za-z0-9._-]{1,64}", aud):
        fail("opes.security.keycloak-audience is not a plausible client id")
    if iss and not re.search(r"/realms/[^/]+$", iss):
        fail("spring.security.oauth2.resourceserver.jwt.issuer-uri must end in /realms/<realm> without a trailing slash (it must equal the token iss exactly)")
    if iss and "localhost" in iss.lower():
        fail("spring.security.oauth2.resourceserver.jwt.issuer-uri must not point at localhost in production")
    ok("keycloak mode: issuer, audience and claim source (" + cs + ") configured; mfaVerified needs the realm's amr mapper (config/keycloak/opes-realm-export.json)")
bl, blsrc = get("opes.security.identity.blocked-tenant-statuses")
if bl and "deprovisioned" not in [x.strip() for x in bl.split(",")]:
    fail(f"opes.security.identity.blocked-tenant-statuses must include deprovisioned (from {blsrc})")
pt, _ = get("opes.security.identity.platform-admin-tenant-id")
if pt:
    ok("platform_admin is restricted to the configured platform tenant (D245)")
elif mode == "keycloak" and cs == "token":
    warn("opes.security.identity.platform-admin-tenant-id is not set: a Keycloak token of ANY tenant may carry the realm role platform_admin (D200); name the platform operator's tenant to restrict it (D245)")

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
# NFC patient health ID tags: the HMAC key is only required when the feature is enabled.
nf, _ = get("opes.nfc.enabled")
if nf is not None and truthy(nf):
    nk = require_set("opes.nfc.tag-key", "NFC health ID tag tokens are signed with OPES_NFC_TAG_KEY (32+ random bytes, per deployment)")
    if nk and len(nk.encode("utf-8")) < 32:
        fail("opes.nfc.tag-key (OPES_NFC_TAG_KEY) must be at least 32 bytes")
    nu, _ = get("opes.nfc.uri-base")
    if nu and not nu.lower().startswith("https://"):
        fail("opes.nfc.uri-base must be https")
else:
    ok("NFC health ID tags not enabled (OPES_NFC_TAG_KEY not required)")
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

# --- 5. launch hardening (D310-D319) -------------------------------------------------------------------------------------------------
require_eq("opes.security.auth-rate-limit.enabled", "true", "failed authentications must be throttled per client address and per credential (D312)")
for key, hi in (("opes.security.auth-rate-limit.max-failures-per-ip", 1000), ("opes.security.auth-rate-limit.max-failures-per-credential", 100)):
    v, src = get(key)
    if v is not None and (not v.isdigit() or not 1 <= int(v) <= hi):
        fail(f"{key} must be a number between 1 and {hi} (from {src}); the code default is used when it is unset")
require_eq("opes.security.headers.hsts-enabled", "true", "Strict-Transport-Security must be sent in production (D313)")
co, cosrc = get("opes.cors.allowed-origins")
if co and re.search(r"\*", co):
    fail(f"opes.cors.allowed-origins must list exact origins, never a wildcard (from {cosrc}); the application refuses to start (D311)")
elif co:
    ok("opes.cors.allowed-origins = " + co)
else:
    ok("opes.cors.allowed-origins empty: same-origin only (set OPES_CORS_ALLOWED_ORIGINS when the SPA is served from another origin)")
mb, mbsrc = get("opes.http.max-body-bytes")
if mb is not None and (not mb.isdigit() or int(mb) > 16 * 1024 * 1024):
    fail(f"opes.http.max-body-bytes must be at most 16777216 (from {mbsrc}) (D314)")
v, src = get("spring.jackson.factory.constraints.read.max-nesting-depth")
if v is None or not v.isdigit() or int(v) > 100:
    fail(f"spring.jackson.factory.constraints.read.max-nesting-depth must be set to at most 100, effective '{v}' from {src} (D314)")
th, _ = get("opes.security.auth-rate-limit.trusted-proxy-hops")
if th in (None, "0"):
    warn("opes.security.auth-rate-limit.trusted-proxy-hops is 0: behind Cloud Run or an HTTPS load balancer every caller shares the proxy's address, so the per-address throttle "
         "would lock everyone together; set OPES_TRUSTED_PROXY_HOPS to the number of proxies that append to X-Forwarded-For (normally 1)")

print("OPES preflight (profile '%s', env-file %s)" % (profile, env_file or "none"))
for m in oks:   print("  ok    ", m)
for m in warns: print("  WARN  ", m)
for m in fails: print("  FAIL  ", m)
print("result: %d FAIL, %d WARN, %d ok" % (len(fails), len(warns), len(oks)))
sys.exit(1 if fails else 0)
PY
