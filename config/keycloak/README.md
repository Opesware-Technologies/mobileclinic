# Keycloak realm import (opes)

`opes-realm-export.json` is imported once by `keycloak start --import-realm` (see `deploy/compose/RUNBOOK.md`).

The file must contain only fields Keycloak knows. An unknown top-level field (such as the former `_notes`) makes the import fail with
`Unrecognized field "_notes" (class org.keycloak.representations.idm.RealmRepresentation)` and the server does not start. Keep notes here.

## Notes (moved from the former `_notes` field)

D1510 (owner baseline item 38). Placeholders only: no users, no secrets, no emails. `${OPES_DOMAIN}` is substituted from the container
environment at import. MFA (TOTP) is required at login for every user who does NOT hold the realm role `patient` (flow `opes-browser`).
Users are created by onboarding (`docs/GO_LIVE_RUNBOOK.md` section 6); the `platform_admin` role is intentionally NOT in this realm
(blocker I6). Realm roles must equal `KeycloakJwtConverter.KNOWN_ROLES` minus `platform_admin` (`KeycloakRealmImportTest`).

## User profile (tenant attributes)

The `components` block sets the realm user profile's `unmanagedAttributePolicy` to `ADMIN_EDIT`. Keycloak 26 otherwise silently drops
user attributes that the profile does not declare, so `tenant_id` and `allowed_facility_ids` would never reach the token and the API
would refuse every user. `ADMIN_EDIT` lets administrators set them; users can neither see nor change them. On a realm imported before
this change, apply it by hand: `kcadm.sh get users/profile -r opes`, add `"unmanagedAttributePolicy":"ADMIN_EDIT"`, `kcadm.sh update users/profile -r opes -f -`.
Set attributes with a full JSON body (`kcadm.sh update users/<id> -r opes -f -`); the `-s attributes.x=[...]` shorthand did not persist them.

## `profile` client scope (mobile sign-in)

The mobile app requests `scope=openid profile`. The realm defines its own client scopes, so Keycloak's built-in `profile` scope does not exist unless declared; without it every mobile sign-in fails with `Invalid scopes: openid profile`. The export declares `profile` (name, username, given/family name) and allows it as an OPTIONAL scope on `medicabria-mobile` only. On an existing realm, create it with kcadm (`create client-scopes`, then `update clients/<id>/optional-client-scopes/<scopeId>`; on the old-CPU Keycloak image add `--config /tmp/kcadm.config`).
