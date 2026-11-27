# Keycloak changes: feat/workspaces

New realm role `pharmacy_assistant` (owner decision D6). It is already in config/keycloak/opes-realm-export.json (realm role + the
`medicabria-mobile` scope mapping) for fresh imports; a LIVE realm needs the steps below. Backend: KeycloakJwtConverter.KNOWN_ROLES,
IdentityPolicy (grantable by a tenant admin), user_memberships login_roles CHECK (V60707), src/test/resources/authz/expected-roles.json.

What the role can do in this phase: GET /api/v1/platform/workspace (and the open-by-design kernel reads). No clinical or stock endpoint grants it
yet; per-endpoint grants (POS, stock read, counter dispensing under supervision, never controlled drugs or verification) are a separate owner decision.

## Steps (live box: every kcadm call needs `--config /tmp/kcadm.config`)
```bash
KC="kcadm.sh"; CFG="--config /tmp/kcadm.config"
$KC config credentials $CFG --server "$KC_URL" --realm master --user "$KC_ADMIN" --password "$KC_ADMIN_PASSWORD"

# 1. Realm role (idempotent)
$KC get roles/pharmacy_assistant $CFG -r opes >/dev/null 2>&1 || \
  $KC create roles $CFG -r opes -s name=pharmacy_assistant \
    -s "description=OPES application role 'pharmacy_assistant' (D6): counter sales and stock under a pharmacist's supervision; no clinical verification"

# 2. Let the mobile client's tokens carry it (scope mapping, like the other staff roles)
CID=$($KC get clients $CFG -r opes -q clientId=medicabria-mobile --fields id --format csv --noquotes)
$KC create clients/$CID/scope-mappings/realm $CFG -r opes -b '[{"name":"pharmacy_assistant"}]'
# (if the web client also uses explicit scope mappings, repeat for opes-web)

# 3. Verify
$KC get roles/pharmacy_assistant $CFG -r opes
$KC get clients/$CID/scope-mappings/realm $CFG -r opes | jq -r '.[].name' | grep pharmacy_assistant

# 4. Grant to a user (when the clinic's admin creates one; membership-sourced claims also need login_roles to include it)
$KC add-roles $CFG -r opes --uusername <username> --rolename pharmacy_assistant
```
Rollback: remove the role from users, delete the scope mapping, then `$KC delete roles/pharmacy_assistant $CFG -r opes`.
