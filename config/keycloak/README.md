# Keycloak realm import (opes)

`opes-realm-export.json` is imported once by `keycloak start --import-realm` (see `deploy/compose/RUNBOOK.md`).

The file must contain only fields Keycloak knows. An unknown top-level field (such as the former `_notes`) makes the import fail with
`Unrecognized field "_notes" (class org.keycloak.representations.idm.RealmRepresentation)` and the server does not start. Keep notes here.

## Notes (moved from the former `_notes` field)

D1510 (owner baseline item 38). Placeholders only: no users, no secrets, no emails. `${OPES_DOMAIN}` is substituted from the container
environment at import. MFA (TOTP) is required at login for every user who does NOT hold the realm role `patient` (flow `opes-browser`).
Users are created by onboarding (`docs/GO_LIVE_RUNBOOK.md` section 6); the `platform_admin` role is intentionally NOT in this realm
(blocker I6). Realm roles must equal `KeycloakJwtConverter.KNOWN_ROLES` minus `platform_admin` (`KeycloakRealmImportTest`).

## E-mail (`emailTheme`, `smtpServer`)

`emailTheme=medicabria` uses `themes/medicabria/email` (branded HTML + text templates for every Keycloak 26 base e-mail, English and French).
`smtpServer` holds the non-secret settings (Hostinger SMTP, port 465 SSL, sender `medicabria@opeshealthsystems.com`) WITHOUT a password:
`deploy/compose/scripts/enable-keycloak-email.sh` sets the password from `SMTP_PASSWORD` in `.env` (and applies both settings to an already
imported realm). `KeycloakRealmImportTest` refuses a `"password"` key in this file.

## User profile (tenant attributes)

The `components` block sets the realm user profile's `unmanagedAttributePolicy` to `ADMIN_EDIT`. Keycloak 26 otherwise silently drops
user attributes that the profile does not declare, so `tenant_id` and `allowed_facility_ids` would never reach the token and the API
would refuse every user. `ADMIN_EDIT` lets administrators set them; users can neither see nor change them. On a realm imported before
this change, apply it by hand: `kcadm.sh get users/profile -r opes`, add `"unmanagedAttributePolicy":"ADMIN_EDIT"`, `kcadm.sh update users/profile -r opes -f -`.
Set attributes with a full JSON body (`kcadm.sh update users/<id> -r opes -f -`); the `-s attributes.x=[...]` shorthand did not persist them.

## Native in-app sign-in (clients `medicabria-native-broker`, `medicabria-native-verify`)

The mobile app signs users in without a browser (owner requirement). The app never calls the token endpoint with a password (OAuth 2.1: no
password grant for public clients; `medicabria-mobile` keeps `directAccessGrantsEnabled=false`). It calls the backend broker
(`/api/v1/auth/native/*`, contract `docs/NATIVE_AUTH.md`), which uses two CONFIDENTIAL clients that exist only on the server:

- `medicabria-native-broker`: direct grant with flow `opes-native-direct-grant` bound to THIS client only (the realm `directGrantFlow` is not
  changed): username, password, then OTP REQUIRED for every user without the `patient` role and for patients with an OTP credential (`opes-otp-amr`
  reference). Service account for identifier lookup only (no impersonation, no token exchange). Default scope `opes-tenant` (audience `opes-api`,
  tenant claims); role scope = the app roles WITHOUT `saas_admin` / `admin`; same session lifetimes. Refresh tokens rotate and are refreshed
  through the broker (same session only). The secret alone cannot obtain a token for anyone.
- `medicabria-native-verify`: direct grant with flow `opes-native-password-check` (username + password ONLY), no scopes, no roles, 60 s lifetimes.
  The broker uses it only to check a password before asking a Keycloak OTP, and logs that session out at once.

Owner steps after import (secrets are never in this file; `KeycloakRealmImportTest` refuses `"secret"`):

1. Secrets: `kcadm.sh update clients/<broker-id> -r opes -s secret="$OPES_NATIVE_BROKER_SECRET"` and the same for `medicabria-native-verify`
   with `$OPES_NATIVE_VERIFY_SECRET` (or regenerate them in the console and put the values in the backend environment).
2. Flow bindings (bindings take flow ids, so they cannot be imported by alias):
   `GRANT_FLOW=$(kcadm.sh get authentication/flows -r opes --fields id,alias | jq -r '.[]|select(.alias=="opes-native-direct-grant").id')`,
   `CHECK_FLOW=$(kcadm.sh get authentication/flows -r opes --fields id,alias | jq -r '.[]|select(.alias=="opes-native-password-check").id')`,
   then `kcadm.sh update clients/<broker-id> -r opes -s "authenticationFlowBindingOverrides.direct_grant=$GRANT_FLOW"` and
   `kcadm.sh update clients/<verify-id> -r opes -s "authenticationFlowBindingOverrides.direct_grant=$CHECK_FLOW"`. Until the broker binding exists the
   broker still refuses staff tokens without a Keycloak OTP and any saas_admin / admin token.
3. Service account roles of the broker: `kcadm.sh add-roles -r opes --uusername service-account-medicabria-native-broker --cclientid realm-management
   --rolename view-users --rolename query-users` (identifier lookup by email / attribute `phoneNumber` / attribute `staffId`).
4. No impersonation and no token exchange: passkey SIGN-IN is switched off (`/passkey/verify` answers 403 `method_unavailable` after verifying
   the assertion); do NOT enable `token-exchange` / `admin-fine-grained-authz` or an `impersonate` permission for the broker.
5. Users: attributes `phoneNumber` (E.164, e.g. `+2376XXXXXXXX`) and `staffId` (`PREFIX-000123`, written by the staff-ID feature) are
   unmanaged `ADMIN_EDIT` attributes like `tenant_id`.

Backend environment: `OPES_NATIVE_AUTH_ENABLED=true` (`opes.native-auth.enabled`), `opes.native-auth.keycloak.base-url` (e.g. `https://auth.medicabria.com`),
`OPES_NATIVE_BROKER_SECRET`, `OPES_NATIVE_VERIFY_SECRET`, `OPES_NATIVE_TOTP_KEY` (base64 of 32 random bytes: `openssl rand -base64 32`),
`opes.native-auth.webauthn.rp-id` (default `medicabria.com`), `opes.native-auth.webauthn.android-apk-key-hashes` (base64url SHA-256 of each
release signing certificate). Known gap: tokens from the app-TOTP or passkey paths carry no `amr=otp` (Keycloak did not run the OTP step), so
routes that demand step-up MFA from the token still need the step-up flow.

## `profile` client scope (mobile sign-in)

The mobile app requests `scope=openid profile`. The realm defines its own client scopes, so Keycloak's built-in `profile` scope does not exist unless declared; without it every mobile sign-in fails with `Invalid scopes: openid profile`. The export declares `profile` (name, username, given/family name) and allows it as an OPTIONAL scope on `medicabria-mobile` only. On an existing realm, create it with kcadm (`create client-scopes`, then `update clients/<id>/optional-client-scopes/<scopeId>`; on the old-CPU Keycloak image add `--config /tmp/kcadm.config`).
