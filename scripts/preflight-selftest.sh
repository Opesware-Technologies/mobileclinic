#!/usr/bin/env bash
# Self-test of scripts/preflight-check.sh: proves that the insecure configurations FAIL and the complete ones pass.
# Synthetic values only (no real project, host or secret); reads and writes nothing outside a temporary directory; connects to nothing.
set -u
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP="$(mktemp -d)"; trap 'rm -rf "$TMP"' EXIT
pass=0; bad=0

base_env() {
  cat <<'ENV'
OPES_DB_URL=jdbc:postgresql://db.internal.invalid:5432/opes
OPES_DB_USER=opes_runtime
OPES_DB_PASSWORD=synthetic-db-password-not-real
OPES_JWT_ISSUER_URI=https://idp.internal.invalid/realms/opes
OPES_KEYCLOAK_AUDIENCE=opes-api
OPES_SECURITY_STEP_UP_SECRET=synthetic-step-up-secret-0123456789abcdef
EXPORT_HMAC_MASTER_SECRET=synthetic-hmac-secret-0123456789abcdef
OPES_NATIVE_BROKER_SECRET=synthetic-native-broker-secret-0123456789abcdef
ENV
}

# expect <exit code> <name> <extra env lines...>   (runs with a clean environment so the caller's variables cannot leak in)
expect() {
  local want="$1" name="$2"; shift 2
  local f="$TMP/$name.env"
  base_env > "$f"
  for line in "$@"; do
    key="${line%%=*}"
    grep -v "^${key}=" "$f" > "$f.tmp"; mv "$f.tmp" "$f"
    [ "${line#*=}" != "__UNSET__" ] && echo "$line" >> "$f"
  done
  env -i PATH="$PATH" bash "$ROOT/scripts/preflight-check.sh" --env-file "$f" --root "$ROOT" > "$TMP/$name.out" 2>&1
  local got=$?
  if [ "$got" = "$want" ]; then pass=$((pass+1)); echo "  ok    $name (exit $got)"
  else bad=$((bad+1)); echo "  FAIL  $name: expected exit $want, got $got"; sed 's/^/        /' "$TMP/$name.out" | grep -E 'FAIL|result' ; fi
}

echo "preflight self-test"
expect 0 keycloak-complete
expect 1 permit-all-by-override            OPES_SECURITY_MODE=disabled
expect 1 permit-all-by-typo                OPES_SECURITY_MODE=Keycloak-off
expect 1 header-auth                       OPES_SECURITY_HEADER_AUTH_ENABLED=true
expect 1 demo-environment                  OPES_SECURITY_ENVIRONMENT=demo
expect 1 missing-issuer                    OPES_JWT_ISSUER_URI=__UNSET__
expect 1 native-broker-secret-missing     OPES_NATIVE_BROKER_SECRET=__UNSET__
expect 1 native-broker-secret-placeholder OPES_NATIVE_BROKER_SECRET=change-me-placeholder-0123456789abcdef
expect 1 native-broker-secret-short       OPES_NATIVE_BROKER_SECRET=synthetic-short
expect 1 native-enabled-incomplete        OPES_NATIVE_AUTH_ENABLED=true
expect 0 native-enabled-complete          OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=synthetic-native-verify-secret-0123456789abcdef OPES_NATIVE_TOTP_KEY=sRGtt3JOX8gd7SdY6A/BcNWQmaUNrF2ecXvZAQ/25a4= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-broker-secret-low-entropy OPES_NATIVE_BROKER_SECRET=abababababababababababababababababababab
expect 1 native-verify-placeholder        OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=change-me-placeholder-0123456789abcdef OPES_NATIVE_TOTP_KEY=sRGtt3JOX8gd7SdY6A/BcNWQmaUNrF2ecXvZAQ/25a4= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-verify-e2e-placeholder    OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=e2e-verify-placeholder OPES_NATIVE_TOTP_KEY=sRGtt3JOX8gd7SdY6A/BcNWQmaUNrF2ecXvZAQ/25a4= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-verify-low-entropy        OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa OPES_NATIVE_TOTP_KEY=sRGtt3JOX8gd7SdY6A/BcNWQmaUNrF2ecXvZAQ/25a4= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-verify-equals-broker      OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=synthetic-native-broker-secret-0123456789abcdef OPES_NATIVE_TOTP_KEY=sRGtt3JOX8gd7SdY6A/BcNWQmaUNrF2ecXvZAQ/25a4= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-totp-key-zero             OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=synthetic-native-verify-secret-0123456789abcdef OPES_NATIVE_TOTP_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA= OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 native-totp-key-placeholder      OPES_NATIVE_AUTH_ENABLED=true OPES_NATIVE_VERIFY_SECRET=synthetic-native-verify-secret-0123456789abcdef OPES_NATIVE_TOTP_KEY=e2e-totp-placeholder OPES_NATIVE_AUTH_KEYCLOAK_BASE_URL=http://keycloak:8080/auth
expect 1 missing-audience                  OPES_KEYCLOAK_AUDIENCE=__UNSET__
expect 1 issuer-without-realm-path         OPES_JWT_ISSUER_URI=https://idp.internal.invalid/auth
expect 1 issuer-trailing-slash             OPES_JWT_ISSUER_URI=https://idp.internal.invalid/realms/opes/
expect 1 issuer-localhost                  OPES_JWT_ISSUER_URI=https://localhost/realms/opes
expect 1 unknown-claim-source              OPES_IDENTITY_CLAIM_SOURCE=header
expect 0 keycloak-membership               OPES_IDENTITY_CLAIM_SOURCE=membership
expect 1 keycloak-with-exchange            OPES_IDENTITY_EXCHANGE_ENABLED=true OPES_IDENTITY_EXCHANGE_SECRET=synthetic-exchange-secret-0123456789abcdef
expect 1 firebase-without-project          OPES_SECURITY_MODE=firebase
expect 1 firebase-bad-project-id           OPES_SECURITY_MODE=firebase "OPES_FIREBASE_PROJECT_ID=Not A Project"
expect 0 firebase-claims-complete          OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project
expect 0 firebase-membership-complete      OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_CLAIM_SOURCE=membership
expect 1 firebase-foreign-jwks             OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_CLAIM_SOURCE=membership OPES_SECURITY_FIREBASE_JWKS_URI=https://keys.attacker.invalid/jwks.json
expect 1 firebase-skew-too-large           OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_CLAIM_SOURCE=membership OPES_SECURITY_IDENTITY_CLOCK_SKEW_SECONDS=3600
expect 1 exchange-without-secret           OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_EXCHANGE_ENABLED=true
expect 1 exchange-weak-secret              OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_EXCHANGE_ENABLED=true OPES_IDENTITY_EXCHANGE_SECRET=short
expect 0 exchange-complete                 OPES_SECURITY_MODE=firebase OPES_FIREBASE_PROJECT_ID=synthetic-test-project OPES_IDENTITY_EXCHANGE_ENABLED=true OPES_IDENTITY_EXCHANGE_SECRET=synthetic-exchange-secret-0123456789abcdef
expect 1 suspended-sync-typo                OPES_IDENTITY_SUSPENDED_OFFLINE_SYNC=always
expect 0 suspended-sync-refuse              OPES_IDENTITY_SUSPENDED_OFFLINE_SYNC=refuse
expect 1 deprovisioned-unblocked           OPES_SECURITY_IDENTITY_BLOCKED_TENANT_STATUSES=suspended
expect 1 auth-rate-limit-off               OPES_SECURITY_AUTH_RATE_LIMIT_ENABLED=false
expect 1 hsts-off                          OPES_SECURITY_HEADERS_HSTS_ENABLED=false
expect 1 cors-wildcard                     "OPES_CORS_ALLOWED_ORIGINS=*"
expect 0 cors-exact-origin                 OPES_CORS_ALLOWED_ORIGINS=https://app.example.org
expect 1 nfc-enabled-without-key          OPES_NFC_ENABLED=true
expect 1 nfc-enabled-placeholder-key      OPES_NFC_ENABLED=true OPES_NFC_TAG_KEY=changeme-placeholder-0123456789abcdef
expect 1 nfc-enabled-short-key            OPES_NFC_ENABLED=true OPES_NFC_TAG_KEY=short-synthetic-key
expect 0 nfc-enabled-complete             OPES_NFC_ENABLED=true OPES_NFC_TAG_KEY=synthetic-nfc-tag-key-0123456789abcdef
expect 0 nfc-disabled-no-key              OPES_NFC_ENABLED=false
expect 1 body-limit-too-large             OPES_HTTP_MAX_BODY_BYTES=999999999

# The shipped default profile (no overlay) must fail: it is the permit-all demo configuration.
env -i PATH="$PATH" bash "$ROOT/scripts/preflight-check.sh" --profile does-not-exist --root "$ROOT" > "$TMP/default.out" 2>&1
if [ $? = 1 ] && grep -q "opes.security.mode must be keycloak or firebase" "$TMP/default.out"; then pass=$((pass+1)); echo "  ok    shipped-defaults-fail"
else bad=$((bad+1)); echo "  FAIL  shipped-defaults-fail"; fi

# Every Flyway module folder must be covered by the compose migrate steps and the backup rehearsal (scripts/check-migrate-locations.sh).
if bash "$ROOT/scripts/check-migrate-locations.sh" > "$TMP/migrate-locations.out" 2>&1; then pass=$((pass+1)); echo "  ok    migrate-locations-cover-every-folder"
else bad=$((bad+1)); echo "  FAIL  migrate-locations-cover-every-folder"; cat "$TMP/migrate-locations.out"; fi

echo "result: $pass passed, $bad failed"
[ "$bad" = 0 ]
