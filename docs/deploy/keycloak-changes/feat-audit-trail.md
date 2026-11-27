# Keycloak changes: feat/audit-trail

Two live-box steps. Neither is needed for the app to start: the new `auditor` role simply has no holder until step 1, and the sign-in
event import stays OFF until step 2 and its properties are set.

## Steps (live box: every kcadm call needs `--config /tmp/kcadm.config`)
```bash
KC="kcadm.sh"; CFG="--config /tmp/kcadm.config"
$KC config credentials $CFG --server "$KC_URL" --realm master --user "$KC_ADMIN" --password "$KC_ADMIN_PASSWORD"

# 1. Realm role `auditor` (read-only: audit activity timelines, disclosure reports, sensitive-read log, audit settings read).
#    The API recognises it (KeycloakJwtConverter.KNOWN_ROLES) and tenant admins may grant it (IdentityPolicy.DEFAULT_GRANTABLE).
$KC get roles/auditor $CFG -r opes >/dev/null 2>&1 || \
  $KC create roles $CFG -r opes -s name=auditor -s 'description=Read-only audit: activity history, disclosure reports, sensitive-read log'
$KC get roles/auditor $CFG -r opes   # verify
#    grant to a user (the tenant admin normally does this through the app's role assignment):
# $KC add-roles $CFG -r opes --uid <subjectId> --rolename auditor

# 2. Sign-in event import (optional; default OFF).
#    2a. Store login events and admin events (with representation, so a disable shows enabled=false). Keep the existing event types and add the error types.
$KC update events/config $CFG -r opes -s eventsEnabled=true -s adminEventsEnabled=true -s adminEventsDetailsEnabled=true \
  -s 'enabledEventTypes=["LOGIN","LOGIN_ERROR","REFRESH_TOKEN","REFRESH_TOKEN_ERROR","LOGOUT"]' -s eventsExpiration=2592000
#    check first: `$KC get events/config $CFG -r opes` and merge enabledEventTypes with what is already there instead of replacing it.
#    2b. Confidential service-account client that can ONLY read events (realm-management view-events; nothing else).
$KC create clients $CFG -r opes -s clientId=opes-audit-events -s enabled=true -s publicClientId=false -s publicClient=false \
  -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false -s implicitFlowEnabled=false
$KC add-roles $CFG -r opes --uusername service-account-opes-audit-events --cclientid realm-management --rolename view-events
CID=$($KC get clients $CFG -r opes -q clientId=opes-audit-events --fields id --format csv --noquotes)
$KC get clients/$CID/client-secret $CFG -r opes   # -> put the value in the API environment as OPES_AUDIT_KEYCLOAK_SECRET (never in git)
```

API properties (all default off/safe):
```
opes.audit.keycloak-import.enabled=true          # default false; also needs opes.jobs.enabled=true
opes.audit.keycloak-import.base-url=https://<keycloak host>
opes.audit.keycloak-import.realm=opes
opes.audit.keycloak-import.client-id=opes-audit-events
OPES_AUDIT_KEYCLOAK_SECRET=<from step 2b>
OPES_AUDIT_ANCHOR_KEY=<base64 of 32+ random bytes>   # opes.audit.anchor.key: daily HMAC chain-head anchor (unset = no anchor)
```
Mapping (verification required against the deployed Keycloak version): LOGIN_ERROR `user_temporarily_disabled` / `user_disabled` -> ACCOUNT_LOCKED;
other LOGIN_ERROR with a known user -> LOGIN_FAILED; REFRESH_TOKEN_ERROR whose reason mentions reuse -> TOKEN_REUSE_DETECTED; admin event UPDATE on a
user with `enabled:false` -> ACCOUNT_LOCKED. Events without a user id (unknown username) are not attributable to a tenant and are skipped.

Rollback: `$KC delete roles/auditor $CFG -r opes` (holders lose the role); `$KC delete clients/$CID $CFG -r opes`; set
`opes.audit.keycloak-import.enabled=false`. Event storage can stay on.
