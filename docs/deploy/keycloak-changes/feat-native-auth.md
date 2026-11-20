# Keycloak changes for feat/native-auth (native in-app sign-in) — apply on the LIVE realm with kcadm

The realm import does not run on the live realm; these commands apply the same changes as `config/keycloak/opes-realm-export.json`.
Run from a host with `kcadm.sh`, logged in as a realm admin (`kcadm.sh config credentials --server https://<auth-host> --realm master --user <admin>`).
Secrets come from the backend environment; never paste them into tickets or git.

```bash
R=opes
# 1. Flows: realm direct grant = username, password, OTP when configured (with the amr reference); password-only check flow
kcadm.sh create authentication/flows -r $R -s alias=opes-native-direct-grant -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker direct grant: username, password, then OTP when the user has one"
kcadm.sh create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-username
kcadm.sh create authentication/flows/opes-native-direct-grant/executions/execution -r $R -s provider=direct-grant-validate-password
kcadm.sh create authentication/flows/opes-native-direct-grant/executions/flow -r $R -s alias="opes-native-direct-grant otp" -s provider=registration-page-form -s type=basic-flow
kcadm.sh create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=conditional-user-configured
kcadm.sh create "authentication/flows/opes-native-direct-grant%20otp/executions/execution" -r $R -s provider=direct-grant-validate-otp
# set requirements: username/password REQUIRED, the "otp" sub-flow CONDITIONAL, both sub-flow executions REQUIRED
kcadm.sh get authentication/flows/opes-native-direct-grant/executions -r $R   # note each execution id, then for each:
#   kcadm.sh update authentication/flows/opes-native-direct-grant/executions -r $R -b '{"id":"<id>","requirement":"REQUIRED|CONDITIONAL"}'
# OTP amr reference (same values as opes-otp-amr) on the direct-grant-validate-otp execution:
#   kcadm.sh create authentication/executions/<otp-execution-id>/config -r $R -b '{"alias":"opes-native-otp-amr","config":{"default.reference.value":"otp","default.reference.maxAge":"36000"}}'
kcadm.sh update realms/$R -s directGrantFlow=opes-native-direct-grant

kcadm.sh create authentication/flows -r $R -s alias=opes-native-password-check -s providerId=basic-flow -s topLevel=true -s builtIn=false \
  -s description="Native broker password check only (client medicabria-native-verify)"
kcadm.sh create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-username
kcadm.sh create authentication/flows/opes-native-password-check/executions/execution -r $R -s provider=direct-grant-validate-password
# set both to REQUIRED as above

# 2. Clients (confidential, server-side only)
kcadm.sh create clients -r $R -f - <<'JSON'
{"clientId":"medicabria-native-broker","name":"Medicabria native sign-in broker (server-side only)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":true,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":["opes-tenant"],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"300","client.session.idle.timeout":"1800","client.session.max.lifespan":"36000","client_credentials.use_refresh_token":"false"}}
JSON
kcadm.sh create clients -r $R -f - <<'JSON'
{"clientId":"medicabria-native-verify","name":"Medicabria native sign-in password check (server-side only, no scopes)","publicClient":false,"clientAuthenticatorType":"client-secret",
 "standardFlowEnabled":false,"implicitFlowEnabled":false,"directAccessGrantsEnabled":true,"serviceAccountsEnabled":false,"fullScopeAllowed":false,
 "redirectUris":[],"webOrigins":[],"defaultClientScopes":[],"optionalClientScopes":[],
 "attributes":{"access.token.lifespan":"60","client.session.idle.timeout":"60","client.session.max.lifespan":"60"}}
JSON
BROKER=$(kcadm.sh get clients -r $R -q clientId=medicabria-native-broker --fields id | jq -r '.[0].id')
VERIFY=$(kcadm.sh get clients -r $R -q clientId=medicabria-native-verify --fields id | jq -r '.[0].id')
kcadm.sh update clients/$BROKER -r $R -s secret="$OPES_NATIVE_BROKER_SECRET"
kcadm.sh update clients/$VERIFY -r $R -s secret="$OPES_NATIVE_VERIFY_SECRET"
FLOW=$(kcadm.sh get authentication/flows -r $R --fields id,alias | jq -r '.[]|select(.alias=="opes-native-password-check").id')
kcadm.sh update clients/$VERIFY -r $R -s "authenticationFlowBindingOverrides.direct_grant=$FLOW"

# 3. Role scope of the broker = the medicabria-mobile scope mapping (all app roles; never fhir_partner, offline_access, platform_admin)
for role in saas_admin research_officer admin clinician patient triage_nurse pharmacist cashier lab_technician radiographer hr_payroll accountant; do
  kcadm.sh add-roles -r $R --cid $BROKER --rolename $role --target-client-scope 2>/dev/null || \
  kcadm.sh create clients/$BROKER/scope-mappings/realm -r $R -b "[$(kcadm.sh get roles/$role -r $R)]"
done

# 4. Service account: identifier lookup
kcadm.sh add-roles -r $R --uusername service-account-medicabria-native-broker --cclientid realm-management --rolename view-users --rolename query-users

# 5. Passkey sign-in (token exchange with requested_subject): restart Keycloak with --features=token-exchange,admin-fine-grained-authz:v1,
#    then Users > Permissions ON > "impersonate" permission: add a client policy allowing ONLY medicabria-native-broker.
```

Verify: `kcadm.sh get clients/$BROKER -r $R --fields clientId,publicClient,directAccessGrantsEnabled,serviceAccountsEnabled` and a broker
sign-in from staging (`POST /api/v1/auth/native/start` then `/password`).
