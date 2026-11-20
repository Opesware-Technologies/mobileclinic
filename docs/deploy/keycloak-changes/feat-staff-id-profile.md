# Keycloak changes: feat/staff-id-profile

No change to config/keycloak/opes-realm-export.json. The native-auth broker reads the user attribute `staffId`.

## Must the declarative user profile declare it? YES (Keycloak 26)
In Keycloak 26 the declarative user profile is always on. With "Unmanaged attributes" DISABLED (the default), an attribute that is not declared
in the user profile is silently dropped/rejected on update, so `staffId` must be declared (admin-view/admin-edit only, users cannot change it).
(Alternative, not recommended: enable unmanaged attributes with `ADMIN_EDIT` — keep it declared instead.)

## Steps (live box: every kcadm call needs `--config /tmp/kcadm.config`)
```bash
KC="kcadm.sh"; CFG="--config /tmp/kcadm.config"
$KC config credentials $CFG --server "$KC_URL" --realm master --user "$KC_ADMIN" --password "$KC_ADMIN_PASSWORD"

# 1. Declare the attribute in the realm user profile (idempotent: skip if already present)
$KC get users/profile $CFG -r opes > /tmp/up.json
jq 'if any(.attributes[]; .name=="staffId") then . else .attributes += [{
      "name": "staffId",
      "displayName": "Staff ID",
      "validations": { "pattern": { "pattern": "^[A-Z]{2,6}-[0-9]{6,12}$", "error-message": "invalid staff ID" } },
      "permissions": { "view": ["admin"], "edit": ["admin"] },
      "multivalued": false
    }] end' /tmp/up.json > /tmp/up.new.json
$KC update users/profile $CFG -r opes -f /tmp/up.new.json
$KC get users/profile $CFG -r opes | jq '.attributes[] | select(.name=="staffId")'   # verify

# 2. Per staff user, after HR links the login (outbox event workforce.staff_login.linked carries subjectId + staffId).
#    Use a full-representation update so other attributes are kept:
$KC get users/<subjectId> $CFG -r opes > /tmp/u.json
jq '.attributes.staffId = ["PHARM-000123"]' /tmp/u.json > /tmp/u.new.json
$KC update users/<subjectId> $CFG -r opes -f /tmp/u.new.json
```
Rollback: remove the attribute from the user profile JSON and `update users/profile` again (values on users are then dropped as unmanaged).
