# Keycloak changes for feat/native-auth (native in-app sign-in) — apply on the LIVE realm with kcadm

The realm import does not run on the live realm; these commands apply the same changes as `config/keycloak/opes-realm-export.json`.
Live realm `opes` today: clients opes-web, opes-api, opes-fhir-partner, medicabria-mobile; revokeRefreshToken=true, refreshTokenMaxReuse=0
(unchanged by this branch: no required-action change, no change to existing clients or the browser flow). On the live box kcadm needs
`--config /tmp/kcadm.config`, so every command below goes through the `kc` function. Login first:
`kcadm.sh config credentials --config /tmp/kcadm.config --server http://localhost:8080/auth --realm master --user "$KEYCLOAK_ADMIN_USER"` (password prompted).
Load the secrets without printing them: `set -a; . deploy/compose/.env; set +a` (OPES_NATIVE_BROKER_SECRET / OPES_NATIVE_VERIFY_SECRET generated there with
`openssl rand -base64 48`). Order: apply Keycloak steps 1-4, then set OPES_NATIVE_AUTH_ENABLED=true and restart the app; step 5 only enables passkey sign-in.
Secrets come from the backend environment; never paste them into tickets or git.

```bash
kc() { kcadm.sh "$@" --config /tmp/kcadm.config; }
R=opes
# 1. Flows: realm direct grant = username, password, OTP when configured (with the amr reference); password-only check flow
kc create authentication/flows -r $R -s alias=opes-native-direct-grant -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker direct grant: username, password, then OTP when the user has one"
kc create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-username
kc create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-password
kc create authentication/flows/opes-native-direct-grant/executions/flow -r $R -s alias="opes-native-direct-grant otp" -s provider=registration-page-form -s type=basic-flow
kc create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=conditional-user-configured
kc create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=direct-grant-validate-otp
# set requirements: username/password REQUIRED, the "otp" sub-flow CONDITIONAL, both sub-flow executions REQUIRED
kc get authentication/flows/opes-native-direct-grant/executions -r $R   # note each execution id, then for each:
#   kc update authentication/flows/opes-native-direct-grant/executions -r $R -b '{"id":"<id>","requirement":"REQUIRED|CONDITIONAL"}'
# OTP amr reference (same values as opes-otp-amr) on the direct-grant-validate-otp execution:
#   kc create authentication/executions/<otp-execution-id>/config -r $R -b '{"alias":"opes-native-otp-amr","config":{"default.reference.value":"otp","default.reference.maxAge":"36000"}}'
kc update realms/$R -s directGrantFlow=opes-native-direct-grant

kc create authentication/flows -r $R -s alias=opes-native-password-check -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker password check only (client medicabria-native-verify)"
kc create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-username
kc create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-password
# set both to REQUIRED as above

# 2. Clients (confidential, server-side only)
kc create clients -r $R -f - <<'JSON'
{"clientId":"medicabria-native-broker","name":"Medicabria native sign-in broker (server-side only)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":true,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":["opes-tenant"],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"300","client.session.idle.timeout":"1800","client.session.max.lifespan":"36000","client_credentials.use_refresh_token":"false"}}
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
FLOW=$(kc get authentication/flows -r $R --fields id,alias | jq -r '.[]|select(.alias=="opes-native-password-check").id')
kc update clients/$VERIFY -r $R -s "authenticationFlowBindingOverrides.direct_grant=$FLOW"

# 3. Role scope of the broker = the medicabria-mobile scope mapping (all app roles; never fhir_partner, offline_access, platform_admin)
for role in saas_admin research_officer admin clinician patient triage_nurse pharmacist cashier lab_technician radiographer hr_payroll accountant; do
  kc create clients/$BROKER/scope-mappings/realm -r $R -b "[$(kc get roles/$role -r $R)]"
done

# 4. Service account: identifier lookup
kc add-roles -r $R --uusername service-account-medicabria-native-broker --cclientid realm-management --rolename view-users --rolename query-users

# 5. Passkey sign-in (token exchange with requested_subject): restart Keycloak with --features=token-exchange,admin-fine-grained-authz:v1,
#    then Users > Permissions ON > "impersonate" permission: add a client policy allowing ONLY medicabria-native-broker.
```

Verify: `kc get clients/$BROKER -r $R --fields clientId,publicClient,directAccessGrantsEnabled,serviceAccountsEnabled` and a broker
sign-in from staging (`POST /api/v1/auth/native/start` then `/password`).

Rollback: `OPES_NATIVE_AUTH_ENABLED=false` + app restart removes every native route (no data loss); optionally
`kc delete clients/$BROKER -r $R`, `kc delete clients/$VERIFY -r $R`, `kc update realms/$R -s directGrantFlow="direct grant"`.
Check after: `kc get clients/$BROKER -r $R --fields clientId,publicClient,directAccessGrantsEnabled,serviceAccountsEnabled,fullScopeAllowed`
(must be false,true,true,false), `kc get realms/$R --fields revokeRefreshToken,refreshTokenMaxReuse,directGrantFlow`.
