# Keycloak realm import (opes)

`opes-realm-export.json` is imported once by `keycloak start --import-realm` (see `deploy/compose/RUNBOOK.md`).

The file must contain only fields Keycloak knows. An unknown top-level field (such as the former `_notes`) makes the import fail with
`Unrecognized field "_notes" (class org.keycloak.representations.idm.RealmRepresentation)` and the server does not start. Keep notes here.

## Notes (moved from the former `_notes` field)

D1510 (owner baseline item 38). Placeholders only: no users, no secrets, no emails. `${OPES_DOMAIN}` is substituted from the container
environment at import. MFA (TOTP) is required at login for every user who does NOT hold the realm role `patient` (flow `opes-browser`).
Users are created by onboarding (`docs/GO_LIVE_RUNBOOK.md` section 6); the `platform_admin` role is intentionally NOT in this realm
(blocker I6). Realm roles must equal `KeycloakJwtConverter.KNOWN_ROLES` minus `platform_admin` (`KeycloakRealmImportTest`).
