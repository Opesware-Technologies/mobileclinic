# Keycloak changes: feat/rbac-tightening

New realm role `ward_nurse` (owner-approved): ward nursing (eMAR, NEWS2, progress notes, handover, inpatient work). It does NOT give the triage
queue, ED check-in or OPD scheduling: those stay with `triage_nurse`. Existing `triage_nurse` users keep everything they have; nobody is moved.
It is already in config/keycloak/opes-realm-export.json (realm role + the `medicabria-mobile` scope mapping) for fresh imports; a LIVE realm needs the
steps below. Backend: KeycloakJwtConverter.KNOWN_ROLES, FirebaseJwtConverter, IdentityPolicy (grantable by a tenant admin), RoleCatalogueDefaults.JWT_ROLES,
user_memberships login_roles CHECK (V60713), src/test/resources/authz/expected-roles.json.

No other Keycloak change: the pharmacy_assistant grants, the admin break-glass, the cashier messaging removal and the clinician billing removal are
server-side role sets only.

## Steps (live box: every kcadm call needs `--config /tmp/kcadm.config`)
```bash
KC="kcadm.sh"; CFG="--config /tmp/kcadm.config"
$KC config credentials $CFG --server "$KC_URL" --realm master --user "$KC_ADMIN" --password "$KC_ADMIN_PASSWORD"

# 1. Realm role (idempotent)
$KC get roles/ward_nurse $CFG -r opes >/dev/null 2>&1 || \
  $KC create roles $CFG -r opes -s name=ward_nurse \
    -s "description=OPES application role 'ward_nurse': ward nursing (eMAR, NEWS2, progress notes, handover, inpatient); not the triage queue"

# 2. Let the mobile client's tokens carry it (scope mapping, like the other staff roles)
CID=$($KC get clients $CFG -r opes -q clientId=medicabria-mobile --fields id --format csv --noquotes)
$KC create clients/$CID/scope-mappings/realm $CFG -r opes -b '[{"name":"ward_nurse"}]'
# (if the web client also uses explicit scope mappings, repeat for opes-web)

# 3. Verify
$KC get roles/ward_nurse $CFG -r opes
$KC get clients/$CID/scope-mappings/realm $CFG -r opes | jq -r '.[].name' | grep ward_nurse

# 4. Grant to a user (when the clinic's admin creates one; membership-sourced claims also need login_roles to include it)
$KC add-roles $CFG -r opes --uusername <username> --rolename ward_nurse
```
Do NOT remove `triage_nurse` from any user as part of this change: a ward nurse who also does triage keeps both roles.

Rollback: remove the role from users, delete the scope mapping, then `$KC delete roles/ward_nurse $CFG -r opes`.
