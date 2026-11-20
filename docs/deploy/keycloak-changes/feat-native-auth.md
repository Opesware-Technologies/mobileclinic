# Keycloak changes for feat/native-auth (native in-app sign-in) — apply on the LIVE realm with kcadm

The realm import does not run on the live realm; these commands apply the same changes as `config/keycloak/opes-realm-export.json`.
Live realm `opes` today: clients opes-web, opes-api, opes-fhir-partner, medicabria-mobile; revokeRefreshToken=true, refreshTokenMaxReuse=0.
This branch does NOT change the realm-wide direct-grant flow, the browser flow, existing clients or the CONFIGURE_TOTP required action.
On the live box kcadm needs `--config /tmp/kcadm.config`, so every command below goes through the `kc` function. Login first:
`kcadm.sh config credentials --config /tmp/kcadm.config --server http://localhost:8080/auth --realm master --user "$KEYCLOAK_ADMIN_USER"` (password prompted).
Load the secrets without printing them: `set -a; . deploy/compose/.env; set +a` (OPES_NATIVE_BROKER_SECRET / OPES_NATIVE_VERIFY_SECRET generated there with
`openssl rand -base64 48`, two DIFFERENT values; OPES_NATIVE_TOTP_KEY with `openssl rand -base64 32`; `scripts/preflight-check.sh` rejects placeholders
and low-entropy values). Order: step 0 (only if an earlier version of this note was applied), Keycloak steps 1-4, check, then set
OPES_NATIVE_AUTH_ENABLED=true and restart the app. Secrets come from the backend environment; never paste them into tickets or git.

Security model after the PR #342 review:
- The broker secret alone can NOT mint a token: no token exchange, no impersonation permission, no saas_admin / admin scope mapping. Tokens come only
  from Keycloak's direct grant with the user's password, through the flow `opes-native-direct-grant` bound to `medicabria-native-broker` ONLY
  (`authenticationFlowBindingOverrides.direct_grant`): OTP REQUIRED for every user without the `patient` role, and for patients who configured one.
- The broker checks again before releasing anything (`NativeAuthService.admit`): it refuses (and logs out) a token with saas_admin / admin /
  platform_admin, or with ANY staff role when Keycloak did not verify an OTP in that grant. Staff without a Keycloak OTP get `second_factor_required`
  and enrol through the web sign-in (CONFIGURE_TOTP required action), never from the app with the password alone. Patients may self-enrol an app TOTP.
- Passkey SIGN-IN is switched off (`method_unavailable`): it needed impersonation. Passkey registration/listing/revocation still work.
- `/refresh` only rotates a broker session: refresh tokens of other clients or offline tokens are refused before Keycloak is called, and the rotated
  tokens must have the same subject and session id.

```bash
kc() { kcadm.sh "$@" --config /tmp/kcadm.config; }
R=opes

# 0. ONLY if the previous version of this note was applied: undo the realm-wide flow, the admin scope mappings and impersonation
kc update realms/$R -s 'directGrantFlow=direct grant'
BROKER=$(kc get clients -r $R -q clientId=medicabria-native-broker --fields id | jq -r '.[0].id')
for role in saas_admin admin; do
  kc delete clients/$BROKER/scope-mappings/realm -r $R -b "[$(kc get roles/$role -r $R)]" || true
done
#   Users > Permissions: remove medicabria-native-broker from the "impersonate" permission policy (or turn Users permissions OFF if nothing
#   else uses them), and restart Keycloak WITHOUT --features=token-exchange,admin-fine-grained-authz:v1 if they were added only for this branch.
kc get users/$(kc get users -r $R -q username=service-account-medicabria-native-broker --fields id | jq -r '.[0].id')/role-mappings -r $R
#   ^ must show only realm-management view-users and query-users (plus default roles); remove anything else, especially "impersonation".
#   Delete the old flows before step 1 recreates them: kc delete authentication/flows/<id> -r $R for opes-native-direct-grant (it owns its sub-flows).

# 1. Flows (bound to their clients in step 2; the realm directGrantFlow stays "direct grant")
kc create authentication/flows -r $R -s alias=opes-native-direct-grant -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker direct grant (bound to medicabria-native-broker only): username, password, OTP for every non-patient, OTP for patients who have one"
kc create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-username
kc create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-password
kc create authentication/flows/opes-native-direct-grant/executions/flow -r $R -s alias="opes-native-direct-grant staff-otp" -s provider=registration-page-form -s type=basic-flow
kc create "authentication/flows/opes-native-direct-grant%20staff-otp/executions/execution" -r $R -s provider=conditional-user-role
kc create "authentication/flows/opes-native-direct-grant%20staff-otp/executions/execution" -r $R -s provider=direct-grant-validate-otp
kc create authentication/flows/opes-native-direct-grant/executions/flow -r $R -s alias="opes-native-direct-grant otp" -s provider=registration-page-form -s type=basic-flow
kc create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=conditional-user-role
kc create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=conditional-user-configured
kc create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=direct-grant-validate-otp
kc get authentication/flows/opes-native-direct-grant/executions -r $R   # note each execution id (level/index), then for each:
#   kc update authentication/flows/opes-native-direct-grant/executions -r $R -b '{"id":"<id>","requirement":"REQUIRED|CONDITIONAL"}'
#   username, password: REQUIRED; both sub-flows: CONDITIONAL; every execution inside the sub-flows: REQUIRED.
# conditions (same values as the browser flow's opes-mfa-unless-patient: condUserRole=patient, negate=true):
#   kc create authentication/executions/<staff-otp conditional-user-role id>/config -r $R -b '{"alias":"opes-native-staff-role","config":{"condUserRole":"patient","negate":"true"}}'
#   kc create authentication/executions/<otp conditional-user-role id>/config -r $R -b '{"alias":"opes-native-patient-role-c","config":{"condUserRole":"patient","negate":"false"}}'
# OTP amr reference (same values as opes-otp-amr) on BOTH direct-grant-validate-otp executions:
#   kc create authentication/executions/<otp-execution-id>/config -r $R -b '{"alias":"opes-native-otp-amr-1","config":{"default.reference.value":"otp","default.reference.maxAge":"36000"}}'
#   (use -2 for the second one; config aliases must be unique)

kc create authentication/flows -r $R -s alias=opes-native-password-check -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker password check only (client medicabria-native-verify)"
kc create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-username
kc create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-password
# set both to REQUIRED as above

# 2. Clients (confidential, server-side only) and their flow bindings
kc create clients -r $R -f - <<'JSON'
{"clientId":"medicabria-native-broker","name":"Medicabria native sign-in broker (server-side only)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":true,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":["opes-tenant"],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"300","client.session.idle.timeout":"1800","client.session.max.lifespan":"36000","client_credentials.use_refresh_token":"false",
 "oauth2.device.authorization.grant.enabled":"false"}}
JSON
kc create clients -r $R -f - <<'JSON'
{"clientId":"medicabria-native-verify","name":"Medicabria native sign-in password check (server-side only, no scopes)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":false,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":[],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"60","client.session.idle.timeout":"60","client.session.max.lifespan":"60"}}
JSON
BROKER=$(kc get clients -r $R -q clientId=medicabria-native-broker --fields id | jq -r '.[0].id')
VERIFY=$(kc get clients -r $R -q clientId=medicabria-native-verify --fields id | jq -r '.[0].id')
kc update clients/$BROKER -r $R -s secret="$OPES_NATIVE_BROKER_SECRET"
kc update clients/$VERIFY -r $R -s secret="$OPES_NATIVE_VERIFY_SECRET"
GRANT_FLOW=$(kc get authentication/flows -r $R --fields id,alias | jq -r '.[]|select(.alias=="opes-native-direct-grant").id')
CHECK_FLOW=$(kc get authentication/flows -r $R --fields id,alias | jq -r '.[]|select(.alias=="opes-native-password-check").id')
kc update clients/$BROKER -r $R -s "authenticationFlowBindingOverrides.direct_grant=$GRANT_FLOW"
kc update clients/$VERIFY -r $R -s "authenticationFlowBindingOverrides.direct_grant=$CHECK_FLOW"

# 3. Role scope of the broker: app roles WITHOUT saas_admin and admin (never fhir_partner, offline_access, platform_admin)
for role in research_officer clinician patient triage_nurse pharmacist cashier lab_technician radiographer hr_payroll accountant; do
  kc create clients/$BROKER/scope-mappings/realm -r $R -b "[$(kc get roles/$role -r $R)]"
done

# 4. Service account: identifier lookup ONLY (no impersonation, no manage-users, no token exchange)
kc add-roles -r $R --uusername service-account-medicabria-native-broker --cclientid realm-management --rolename view-users --rolename query-users
```

Check (all must hold before enabling the flag):
- `kc get clients/$BROKER -r $R --fields clientId,publicClient,directAccessGrantsEnabled,serviceAccountsEnabled,fullScopeAllowed,authenticationFlowBindingOverrides`
  → false, true, true, false, `{"direct_grant":"<GRANT_FLOW>"}`; same for `$VERIFY` with `<CHECK_FLOW>`.
- `kc get clients/$BROKER/scope-mappings/realm -r $R | jq -r '.[].name'` → no saas_admin, admin, platform_admin, fhir_partner, offline_access.
- `kc get realms/$R --fields revokeRefreshToken,refreshTokenMaxReuse,directGrantFlow` → true, 0, `direct grant`.
- Keycloak started without `token-exchange` / `admin-fine-grained-authz` features (unless something else needs them), and no impersonation
  permission names medicabria-native-broker.
- From staging: a patient signs in (`POST /api/v1/auth/native/start`, then `/password`); a staff user without OTP gets 403 `second_factor_required`;
  a staff user with OTP gets `otp` then a code; a saas_admin/admin account gets 403 `not_permitted`.

Rollback: `OPES_NATIVE_AUTH_ENABLED=false` + app restart removes every native route (no data loss); optionally
`kc delete clients/$BROKER -r $R`, `kc delete clients/$VERIFY -r $R` (the realm direct-grant flow was never changed).
