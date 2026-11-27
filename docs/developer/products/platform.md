# Platform

Product slug: `platform`. 195 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/auth/native/otp/enroll` | getMyNativeTotpEnrollment |
| POST | `/api/v1/auth/native/otp/enroll` | confirmMyNativeTotpEnrollment |
| GET | `/api/v1/auth/native/passkeys` | listMyPasskeys |
| POST | `/api/v1/auth/native/passkeys/register/options` | createMyPasskeyRegistrationOptions |
| POST | `/api/v1/auth/native/passkeys/register/verify` | registerMyPasskey |
| POST | `/api/v1/auth/native/passkeys/{id}/revoke` | revokeMyPasskey |
| GET | `/api/v1/orders-medication/cds-rules` | listCdsRules |
| POST | `/api/v1/orders-medication/cds-rules` | createCdsRule |
| POST | `/api/v1/orders-medication/cds-rules/evaluations` | evaluateCdsCriticalValue |
| GET | `/api/v1/orders-medication/cds-rules/{id}` | getCdsRule |
| PUT | `/api/v1/orders-medication/cds-rules/{id}` | updateCdsRule |
| POST | `/api/v1/orders-medication/cds-rules/{id}/activation` | activateCdsRule |
| POST | `/api/v1/orders-medication/cds-rules/{id}/retirement` | retireCdsRule |
| POST | `/api/v1/orders-medication/dosing/paediatric-doses` | calculatePaediatricDose |
| GET | `/api/v1/orders-medication/dosing/regimen-map` | listRegimenMap |
| PUT | `/api/v1/orders-medication/dosing/regimen-map/{drugId}` | setRegimenMapEntry |
| POST | `/api/v1/orders-medication/dosing/suggestions` | suggestDosing |
| GET | `/api/v1/orders-medication/medication-reconciliations` | listMedicationReconciliations |
| POST | `/api/v1/orders-medication/medication-reconciliations` | createMedicationReconciliation |
| GET | `/api/v1/orders-medication/medication-reconciliations/{id}` | getMedicationReconciliation |
| PUT | `/api/v1/orders-medication/medication-reconciliations/{id}` | updateMedicationReconciliation |
| POST | `/api/v1/orders-medication/medication-reconciliations/{id}/completion` | completeMedicationReconciliation |
| GET | `/api/v1/orders-medication/order-sets` | listOrderSets |
| POST | `/api/v1/orders-medication/order-sets` | createOrderSet |
| GET | `/api/v1/orders-medication/order-sets/{id}` | getOrderSet |
| PUT | `/api/v1/orders-medication/order-sets/{id}` | updateOrderSet |
| POST | `/api/v1/orders-medication/order-sets/{id}/activation` | activateOrderSet |
| POST | `/api/v1/orders-medication/order-sets/{id}/retirement` | retireOrderSet |
| GET | `/api/v1/orders-medication/ordering-settings` | listOrderingSettings |
| PUT | `/api/v1/orders-medication/ordering-settings/{key}` | putOrderingSetting |
| GET | `/api/v1/orders-medication/prescription-orders` | listPrescriptionOrders |
| POST | `/api/v1/orders-medication/prescription-orders` | createPrescriptionOrder |
| POST | `/api/v1/orders-medication/prescription-orders/external` | createExternalPrescriptionOrder |
| GET | `/api/v1/orders-medication/prescription-orders/{id}` | getPrescriptionOrder |
| PUT | `/api/v1/orders-medication/prescription-orders/{id}` | amendPrescriptionOrder |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/cancellation` | cancelPrescriptionOrder |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/confirmed-dispensings` | dispensePrescriptionOrderConfirmed |
| GET | `/api/v1/orders-medication/prescription-orders/{id}/dispense-review` | getPrescriptionDispenseReview |
| GET | `/api/v1/orders-medication/prescription-orders/{id}/dispensings` | listPrescriptionDispensings |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/dispensings` | dispensePrescriptionOrder |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/dispensings/{dispensingId}/void` | voidPrescriptionDispensing |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/rejection` | rejectPrescriptionOrder |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/returns` | returnPrescriptionDispensing |
| POST | `/api/v1/orders-medication/prescription-orders/{id}/verification` | verifyPrescriptionOrder |
| POST | `/api/v1/orders-medication/product-identifiers` | registerProductIdentifier |
| GET | `/api/v1/orders-medication/product-identifiers/barcodes/{code}` | getProductByBarcode |
| GET | `/api/v1/orders-medication/refill-requests` | listRefillRequests |
| POST | `/api/v1/orders-medication/refill-requests` | createRefillRequest |
| GET | `/api/v1/orders-medication/refill-requests/{id}` | getRefillRequest |
| POST | `/api/v1/orders-medication/refill-requests/{id}/approval` | approveRefillRequest |
| POST | `/api/v1/orders-medication/refill-requests/{id}/denial` | denyRefillRequest |
| GET | `/api/v1/orders-medication/verbal-orders` | listVerbalOrders |
| POST | `/api/v1/orders-medication/verbal-orders` | recordVerbalOrder |
| GET | `/api/v1/orders-medication/verbal-orders/{id}` | getVerbalOrder |
| POST | `/api/v1/orders-medication/verbal-orders/{id}/cosignature` | cosignVerbalOrder |
| POST | `/api/v1/orders-medication/verbal-orders/{id}/rejection` | rejectVerbalOrder |
| GET | `/api/v1/platform/api-clients` | listApiClients |
| POST | `/api/v1/platform/api-clients` | createApiClient |
| GET | `/api/v1/platform/api-clients/{id}/keys` | listApiKeys |
| POST | `/api/v1/platform/api-clients/{id}/keys` | issueApiKey |
| POST | `/api/v1/platform/api-clients/{id}/revoke` | revokeApiClient |
| GET | `/api/v1/platform/api-flags` | getApiFlags |
| POST | `/api/v1/platform/api-keys/{id}/revoke` | revokeApiKey |
| POST | `/api/v1/platform/api-keys/{id}/rotate` | rotateApiKey |
| GET | `/api/v1/platform/api-usage` | getApiUsage |
| GET | `/api/v1/platform/article-feedback/comments` | listArticleComments |
| POST | `/api/v1/platform/article-feedback/comments/{id}/approve` | approveArticleComment |
| POST | `/api/v1/platform/article-feedback/comments/{id}/reject` | rejectArticleComment |
| GET | `/api/v1/platform/billing-standing` | getBillingStanding |
| GET | `/api/v1/platform/break-glass-sessions` | listBreakGlassSessions |
| POST | `/api/v1/platform/break-glass-sessions` | startBreakGlassSession |
| GET | `/api/v1/platform/break-glass-settings` | getBreakGlassSettings |
| PUT | `/api/v1/platform/break-glass-settings` | setBreakGlassSettings |
| GET | `/api/v1/platform/clinical-gates` | listClinicalGates |
| PUT | `/api/v1/platform/clinical-gates` | setClinicalGate |
| GET | `/api/v1/platform/clinical-gates/history` | listClinicalGateHistory |
| GET | `/api/v1/platform/control-plane/changes` | listCpChanges |
| GET | `/api/v1/platform/control-plane/changes/{id}` | getCpChange |
| POST | `/api/v1/platform/control-plane/changes/{id}/approve` | approveCpChange |
| POST | `/api/v1/platform/control-plane/changes/{id}/reject` | rejectCpChange |
| POST | `/api/v1/platform/control-plane/impersonations/{id}/end` | endCpImpersonation |
| POST | `/api/v1/platform/control-plane/master-catalogue/import` | importMasterCatalogue |
| GET | `/api/v1/platform/control-plane/master-catalogue/items` | listMasterItems |
| POST | `/api/v1/platform/control-plane/master-catalogue/items` | createMasterItem |
| PUT | `/api/v1/platform/control-plane/master-catalogue/items/{id}` | updateMasterItem |
| GET | `/api/v1/platform/control-plane/master-catalogue/items/{id}/history` | listMasterItemHistory |
| POST | `/api/v1/platform/control-plane/master-catalogue/items/{id}/merge` | mergeMasterItem |
| GET | `/api/v1/platform/control-plane/master-catalogue/proposals` | listMasterProposals |
| POST | `/api/v1/platform/control-plane/master-catalogue/proposals/{id}/decision` | decideMasterProposal |
| GET | `/api/v1/platform/control-plane/master-records` | getCpMasterRecordCounts |
| GET | `/api/v1/platform/control-plane/metrics` | getCpMetrics |
| GET | `/api/v1/platform/control-plane/plans` | listCpPlans |
| PUT | `/api/v1/platform/control-plane/plans/{id}/entitlements` | setCpPlanEntitlements |
| PUT | `/api/v1/platform/control-plane/plans/{id}/price` | setCpPlanPrice |
| GET | `/api/v1/platform/control-plane/price-catalogue` | getCpPriceCatalogue |
| GET | `/api/v1/platform/control-plane/price-catalogue/export` | exportCpPriceList |
| GET | `/api/v1/platform/control-plane/price-catalogue/history` | getCpPriceHistory |
| POST | `/api/v1/platform/control-plane/price-catalogue/import` | importCpPriceList |
| POST | `/api/v1/platform/control-plane/price-catalogue/items` | addCpPrice |
| GET | `/api/v1/platform/control-plane/price-readiness` | getCpPriceReadiness |
| GET | `/api/v1/platform/control-plane/pricing-settings` | getCpPricingSettings |
| PUT | `/api/v1/platform/control-plane/pricing-settings` | setCpPricingSettings |
| GET | `/api/v1/platform/control-plane/statutory-parameters` | listCpStatutoryParameters |
| POST | `/api/v1/platform/control-plane/statutory-parameters` | addCpStatutoryParameterSet |
| GET | `/api/v1/platform/control-plane/subscription-payments` | listCpSubscriptionPayments |
| GET | `/api/v1/platform/control-plane/tenants` | listCpTenants |
| POST | `/api/v1/platform/control-plane/tenants` | provisionCpTenant |
| GET | `/api/v1/platform/control-plane/tenants/{id}` | getCpTenant |
| GET | `/api/v1/platform/control-plane/tenants/{id}/api-flags` | getCpTenantFlags |
| PUT | `/api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` | setCpTenantFlag |
| DELETE | `/api/v1/platform/control-plane/tenants/{id}/api-flags/{module}` | clearCpTenantFlag |
| PUT | `/api/v1/platform/control-plane/tenants/{id}/billing-overdue` | setTenantBillingOverdue |
| GET | `/api/v1/platform/control-plane/tenants/{id}/billing-terms` | getTenantBillingTerms |
| PUT | `/api/v1/platform/control-plane/tenants/{id}/billing-terms` | setTenantBillingTerms |
| GET | `/api/v1/platform/control-plane/tenants/{id}/contract-terms` | listCpContractTerms |
| POST | `/api/v1/platform/control-plane/tenants/{id}/contract-terms` | proposeCpContractTerms |
| POST | `/api/v1/platform/control-plane/tenants/{id}/first-admin` | createCpFirstAdmin |
| GET | `/api/v1/platform/control-plane/tenants/{id}/health` | getCpTenantHealth |
| POST | `/api/v1/platform/control-plane/tenants/{id}/impersonations` | startCpImpersonation |
| GET | `/api/v1/platform/control-plane/tenants/{id}/invoice-preview` | previewCpInvoice |
| GET | `/api/v1/platform/control-plane/tenants/{id}/items` | listCpTenantItems |
| POST | `/api/v1/platform/control-plane/tenants/{id}/items` | addCpTenantItem |
| GET | `/api/v1/platform/control-plane/tenants/{id}/price-overrides` | listCpTenantPriceOverrides |
| POST | `/api/v1/platform/control-plane/tenants/{id}/price-overrides` | addCpTenantPriceOverride |
| PUT | `/api/v1/platform/control-plane/tenants/{id}/subscription` | changeCpSubscription |
| GET | `/api/v1/platform/control-plane/tenants/{id}/subscription-payments` | listCpTenantSubscriptionPayments |
| POST | `/api/v1/platform/control-plane/tenants/{id}/subscription-payments` | recordCpSubscriptionPayment |
| GET | `/api/v1/platform/control-plane/tenants/{id}/usage` | getCpTenantUsage |
| GET | `/api/v1/platform/control-plane/trial-campaigns` | listCpTrialCampaigns |
| POST | `/api/v1/platform/control-plane/trial-campaigns` | proposeCpTrialCampaign |
| GET | `/api/v1/platform/facilities/{id}/services` | getFacilityServices |
| PUT | `/api/v1/platform/facilities/{id}/services` | setFacilityServices |
| GET | `/api/v1/platform/identity/me` | getIdentityMe |
| POST | `/api/v1/platform/identity/token-exchange` | exchangeIdentityToken |
| GET | `/api/v1/platform/my-subscription` | getMySubscription |
| GET | `/api/v1/platform/roles` | listRoles |
| GET | `/api/v1/platform/roles/assignment-history` | listRoleAssignmentHistory |
| GET | `/api/v1/platform/roles/assignments` | getRoleAssignments |
| POST | `/api/v1/platform/roles/assignments/grant` | grantRole |
| POST | `/api/v1/platform/roles/assignments/revoke` | revokeRole |
| GET | `/api/v1/platform/roles/permission-history` | listRolePermissionHistory |
| PUT | `/api/v1/platform/roles/{roleKey}/permissions/{code}` | setRolePermission |
| GET | `/api/v1/platform/rule-policies` | listRulePolicyFamilies |
| GET | `/api/v1/platform/rule-policies/{family}` | getRulePolicy |
| GET | `/api/v1/platform/rule-policies/{family}/versions` | listRulePolicyVersions |
| POST | `/api/v1/platform/rule-policies/{family}/versions` | proposeRulePolicyVersion |
| POST | `/api/v1/platform/rule-policies/{family}/versions/{id}/approve` | approveRulePolicyVersion |
| POST | `/api/v1/platform/rule-policies/{family}/versions/{id}/reject` | rejectRulePolicyVersion |
| GET | `/api/v1/platform/sensitive-categories` | listSensitiveCategories |
| PUT | `/api/v1/platform/sensitive-categories` | setSensitiveCategory |
| GET | `/api/v1/platform/sensitive-reads` | listSensitiveReads |
| GET | `/api/v1/platform/sync-recovery/operations` | listSyncRejectedOperations |
| GET | `/api/v1/platform/sync-recovery/operations/{id}` | getSyncRejectedOperation |
| POST | `/api/v1/platform/sync-recovery/operations/{id}/discard` | discardSyncRejectedOperation |
| POST | `/api/v1/platform/sync-recovery/operations/{id}/retry` | retrySyncRejectedOperation |
| GET | `/api/v1/platform/sync-review` | listSyncReviewItems |
| GET | `/api/v1/platform/sync-review/health` | getSyncReviewHealth |
| GET | `/api/v1/platform/sync-review/{reviewId}` | getSyncReviewItem |
| POST | `/api/v1/platform/sync-review/{reviewId}/resolution` | resolveSyncReviewItem |
| GET | `/api/v1/platform/sync/devices` | listSyncDevices |
| GET | `/api/v1/platform/sync/devices/{deviceId}/operations` | listSyncDeviceOperations |
| GET | `/api/v1/platform/user-memberships` | listUserMemberships |
| POST | `/api/v1/platform/user-memberships` | createUserMembership |
| GET | `/api/v1/platform/user-memberships/{subjectId}` | getUserMembership |
| GET | `/api/v1/platform/user-memberships/{subjectId}/claims` | getUserClaims |
| POST | `/api/v1/platform/user-memberships/{subjectId}/claims-publication` | publishUserClaims |
| PUT | `/api/v1/platform/user-memberships/{subjectId}/facilities` | setUserMembershipFacilities |
| GET | `/api/v1/platform/user-memberships/{subjectId}/history` | listUserMembershipHistory |
| GET | `/api/v1/platform/user-memberships/{subjectId}/login-roles` | getMembershipLoginRoles |
| PUT | `/api/v1/platform/user-memberships/{subjectId}/login-roles` | setMembershipLoginRoles |
| POST | `/api/v1/platform/user-memberships/{subjectId}/reactivation` | reactivateUserMembership |
| POST | `/api/v1/platform/user-memberships/{subjectId}/suspension` | suspendUserMembership |
| GET | `/api/v1/platform/w3-gates` | listW3Gates |
| PUT | `/api/v1/platform/w3-gates` | setW3Gate |
| GET | `/api/v1/platform/w3-gates/history` | listW3GateHistory |
| GET | `/api/v1/platform/webhooks/deliveries` | listWebhookDeliveries |
| GET | `/api/v1/platform/webhooks/deliveries/{id}` | getWebhookDelivery |
| POST | `/api/v1/platform/webhooks/deliveries/{id}/redeliver` | redeliverWebhook |
| GET | `/api/v1/platform/webhooks/event-types` | listWebhookEventTypes |
| GET | `/api/v1/platform/webhooks/subscriptions` | listWebhookSubscriptions |
| POST | `/api/v1/platform/webhooks/subscriptions` | createWebhookSubscription |
| GET | `/api/v1/platform/webhooks/subscriptions/{id}` | getWebhookSubscription |
| PUT | `/api/v1/platform/webhooks/subscriptions/{id}` | updateWebhookSubscription |
| POST | `/api/v1/platform/webhooks/subscriptions/{id}/rotate-secret` | rotateWebhookSecret |
| GET | `/api/v1/platform/website-inquiries` | listWebsiteInquiries |
| POST | `/api/v1/platform/website-inquiries/{id}/handled` | markWebsiteInquiryHandled |
| GET | `/api/v1/platform/workspace` | getMyWorkspace |
| GET | `/api/v1/research-ctms/export-jobs` | listCategoryExportJobs |
| POST | `/api/v1/research-ctms/export-jobs` | submitCategoryExportJob |
| GET | `/api/v1/research-ctms/export-jobs/privacy-config` | getExportPrivacyConfig |
| PUT | `/api/v1/research-ctms/export-jobs/privacy-config` | setExportPrivacyConfig |
| GET | `/api/v1/research-ctms/export-jobs/{id}` | getCategoryExportJob |
| POST | `/api/v1/research-ctms/export-jobs/{id}/cancellation` | cancelCategoryExportJob |
| GET | `/api/v1/research-ctms/export-jobs/{id}/download` | downloadCategoryExport |
| POST | `/api/v1/research-ctms/export-jobs/{id}/download-links` | issueCategoryExportDownloadLink |

### `GET /api/v1/auth/native/otp/enroll`

Operation: `getMyNativeTotpEnrollment`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. Whether an authenticator app is enrolled; when not, a fresh pending secret (5 minutes, kept in memory only).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Status | NativeTotpStatus |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/auth/native/otp/enroll`

Operation: `confirmMyNativeTotpEnrollment`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. Confirms the pending secret with a current code; the secret is stored encrypted. 409 when already enrolled. Audited (UPDATE_RBAC).

Request body: `NativeTotpConfirm`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `enrollmentId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Enrolled | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/auth/native/passkeys`

Operation: `listMyPasskeys`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. Active passkeys, newest first.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Passkeys | NativePasskeyList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/auth/native/passkeys/register/options`

Operation: `createMyPasskeyRegistrationOptions`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. WebAuthn creation options (discoverable credential, user verification required, attestation none); 422 at the per-user limit.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Options | NativePasskeyRegistrationOptions |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/auth/native/passkeys/register/verify`

Operation: `registerMyPasskey`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. Verifies the attestation (webauthn4j; RP ID and app origins from configuration) and stores the public key. registrationId is single use. Audited (UPDATE_RBAC).

Request body: `NativePasskeyRegistration`

| Field | Type | Required |
|---|---|---|
| `credential` | object | yes |
| `name` | string | yes |
| `registrationId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | NativePasskey |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/auth/native/passkeys/{id}/revoke`

Operation: `revokeMyPasskey`  
Tag: platform

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; the caller's OWN sign-in factors only (actor from the token). Requires opes.native-auth.enabled. Soft revocation; If-Match = passkey version (412). Audited (UPDATE_RBAC).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/cds-rules`

Operation: `listCdsRules`  
Tag: orders_medication

Clinic-authored decision-support rules (empty until the clinic writes one). Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (drug_drug, drug_allergy, drug_condition, critical_value, preventive_reminder) |
| `status` | query | no | string (draft, active, retired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CdsRulePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/cds-rules`

Operation: `createCdsRule`  
Tag: orders_medication

CLINICAL-RISK. Admin only. Created as draft; the platform defines no rule or threshold. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CdsRuleRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `kind` | string (drug_drug, drug_allergy, drug_condition, critical_value, preventive_reminder) | yes |
| `message` | string or null | no |
| `name` | string | yes |
| `params` | object | no |
| `severity` | string (info, warning, critical) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CdsRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/cds-rules/evaluations`

Operation: `evaluateCdsCriticalValue`  
Tag: orders_medication

Admin or clinician. Compares a value with the clinic's OWN active critical-value bounds (strictly below low or above high). Writes nothing. configured=false means no rule exists: it never implies the value is safe.

Request body: `CdsEvaluationRequest`

| Field | Type | Required |
|---|---|---|
| `analyte` | string | yes |
| `facilityId` | string | yes |
| `value` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Evaluation | CdsEvaluation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/cds-rules/{id}`

Operation: `getCdsRule`  
Tag: orders_medication

Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CdsRule |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/cds-rules/{id}`

Operation: `updateCdsRule`  
Tag: orders_medication

Admin only. Keeps the earlier version; the rule returns to draft.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `CdsRuleUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `message` | string or null | no |
| `name` | string | yes |
| `params` | object | no |
| `severity` | string (info, warning, critical) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CdsRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/cds-rules/{id}/activation`

Operation: `activateCdsRule`  
Tag: orders_medication

Admin only. draft -> active. A critical_value rule with an UNSET analyte or both bounds UNSET is refused (422).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CdsRule |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/cds-rules/{id}/retirement`

Operation: `retireCdsRule`  
Tag: orders_medication

Admin only. Retires the rule.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CdsRule |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/dosing/paediatric-doses`

Operation: `calculatePaediatricDose`  
Tag: orders_medication

CLINICAL-RISK (BR-009). Weight x mg/kg arithmetic only, no limits. Refused with FEATURE_NOT_ENABLED while paediatric_auto_dose is OFF. Admin or clinician.

Request body: `PaediatricDoseRequest`

| Field | Type | Required |
|---|---|---|
| `concentrationMgPerMl` | number or null | no |
| `mgPerKg` | number | yes |
| `weightKg` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dose | PaediatricDose |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/dosing/regimen-map`

Operation: `listRegimenMap`  
Tag: orders_medication

The clinic's drug identifier to regimen mapping; empty by default (UNSET). Admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegimenMapPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/dosing/regimen-map/{drugId}`

Operation: `setRegimenMapEntry`  
Tag: orders_medication

Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `drugId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `RegimenMapRequest`

| Field | Type | Required |
|---|---|---|
| `regimen` | string (ARTEMETHER_LUMEFANTRINE, PARACETAMOL, AMOXICILLIN, ORS, METFORMIN, AMLODIPINE, SALBUTAMOL, GENERIC) | yes |
| `signoffReference` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Mapping | RegimenMapEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/dosing/suggestions`

Operation: `suggestDosing`  
Tag: orders_medication

CLINICAL-RISK (BR-008). Refused with FEATURE_NOT_ENABLED while dosing_suggestions is OFF (also paediatric_auto_dose for patients under 12 years or under 40 kg). 422 NOT_CONFIGURED when the clinic has not mapped this drug identifier (empty by default). Admin or clinician. Decision support only; guard is NOT_CONFIGURED.

Request body: `DosingSuggestionRequest`

| Field | Type | Required |
|---|---|---|
| `ageYears` | integer | yes |
| `contraindicatedChild` | string | yes |
| `drugId` | string | yes |
| `form` | string | yes |
| `freqTds` | string | yes |
| `unit` | string | yes |
| `weightKg` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Suggestion | DosingSuggestion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-reconciliations`

Operation: `listMedicationReconciliations`  
Tag: orders_medication

Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `state` | query | no | string (draft, completed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicationReconciliationPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-reconciliations`

Operation: `createMedicationReconciliation`  
Tag: orders_medication

Clinician only. The clinician decides every line; the platform suggests nothing. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicationReconciliationRequest`

| Field | Type | Required |
|---|---|---|
| `context` | string (outpatient, admission, transfer, discharge) | yes |
| `encounterId` | string or null | no |
| `facilityId` | string | yes |
| `lines` | array of ReconciliationLineInput | no |
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicationReconciliation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-reconciliations/{id}`

Operation: `getMedicationReconciliation`  
Tag: orders_medication

Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MedicationReconciliation |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/medication-reconciliations/{id}`

Operation: `updateMedicationReconciliation`  
Tag: orders_medication

Clinician only, draft only; replaces the lines.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `MedicationReconciliationLines`

| Field | Type | Required |
|---|---|---|
| `lines` | array of ReconciliationLineInput | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MedicationReconciliation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-reconciliations/{id}/completion`

Operation: `completeMedicationReconciliation`  
Tag: orders_medication

Clinician only. Needs at least one line and no unreviewed line.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Completed | MedicationReconciliation |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/order-sets`

Operation: `listOrderSets`  
Tag: orders_medication

Clinic-authored order sets (empty until the clinic writes one). Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, active, retired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OrderSetPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/order-sets`

Operation: `createOrderSet`  
Tag: orders_medication

Admin only. Created as draft. The platform ships no order-set content. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OrderSetRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `facilityId` | string | yes |
| `items` | array of OrderSetItem | no |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OrderSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/order-sets/{id}`

Operation: `getOrderSet`  
Tag: orders_medication

Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OrderSet |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/order-sets/{id}`

Operation: `updateOrderSet`  
Tag: orders_medication

Admin only. Keeps the earlier content as a revision; the set returns to draft.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OrderSetRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `facilityId` | string | yes |
| `items` | array of OrderSetItem | no |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | OrderSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/order-sets/{id}/activation`

Operation: `activateOrderSet`  
Tag: orders_medication

Admin only. draft -> active; an empty set is refused (422).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OrderSet |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/order-sets/{id}/retirement`

Operation: `retireOrderSet`  
Tag: orders_medication

Admin only. Retires the set.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OrderSet |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/ordering-settings`

Operation: `listOrderingSettings`  
Tag: orders_medication

Only the settings the clinic has set; a setting with no row is UNSET.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | OrderingSettingList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/ordering-settings/{key}`

Operation: `putOrderingSetting`  
Tag: orders_medication

Admin only. If-Match is the current version, 0 while UNSET. Versioned and audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `key` | path | yes | string (verbal_order_cosign_hours, refill_request_expiry_days) |
| `If-Match` | header | yes | integer (int64) |

Request body: `OrderingSettingRequest`

| Field | Type | Required |
|---|---|---|
| `value` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Set | OrderingSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescription-orders`

Operation: `listPrescriptionOrders`  
Tag: orders_medication

Facility-scoped, newest first. Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `encounterId` | query | no | string |
| `state` | query | no | string (ordered, pharmacist_verified, partially_dispensed, dispensed, cancelled, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PrescriptionOrderPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders`

Operation: `createPrescriptionOrder`  
Tag: orders_medication

CLINICAL-RISK. Only a licensed prescriber (clinician). Linked to the consultation; the licence number and signature reference are stored. Nothing is deducted from stock. No dose, allergy or interaction check runs (PrescribingGuard is NOT_CONFIGURED). Controlled-drug rules are a placeholder only. Idempotent; a replay re-checks the facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionOrderRequest`

| Field | Type | Required |
|---|---|---|
| `encounterId` | string | yes |
| `lines` | array of PrescriptionOrderLineRequest | yes |
| `prescriberLicenceNumber` | string | yes |
| `signatureRef` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ordered | PrescriptionOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/external`

Operation: `createExternalPrescriptionOrder`  
Tag: orders_medication

CLINICAL-RISK. Pharmacist or admin. Enters a prescription written OUTSIDE the facility (paper prescription; a standalone pharmacy has no prescribers): prescriber as written, a registered patient or a walk-in, the lines. Creates an order with origin external (no consultation) in state ordered; it then goes through the normal pharmacist verification (dispense review, overrides) and dispensing. The pharmacist who entered it may verify it. A walk-in order posts no invoice line when dispensed. Idempotent; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionExternalRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `lines` | array of PrescriptionOrderLineRequest | yes |
| `patientId` | string or null | no |
| `prescriberFacility` | string or null | no |
| `prescriberLicenceNumber` | string or null | no |
| `prescriberName` | string | yes |
| `prescriptionDate` | string (date) | yes |
| `walkInName` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ordered | PrescriptionOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescription-orders/{id}`

Operation: `getPrescriptionOrder`  
Tag: orders_medication

Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PrescriptionOrder |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/prescription-orders/{id}`

Operation: `amendPrescriptionOrder`  
Tag: orders_medication

Only the licensed prescriber, only while the order is ordered or returned (rejected); the earlier version of the lines is kept. Goes back to ordered.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PrescriptionOrderAmendRequest`

| Field | Type | Required |
|---|---|---|
| `lines` | array of PrescriptionOrderLineRequest | yes |
| `prescriberLicenceNumber` | string | yes |
| `signatureRef` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Amended | PrescriptionOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/cancellation`

Operation: `cancelPrescriptionOrder`  
Tag: orders_medication

Only the licensed prescriber, with a reason, and only before anything was supplied.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PrescriptionOrderReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | PrescriptionOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/confirmed-dispensings`

Operation: `dispensePrescriptionOrderConfirmed`  
Tag: orders_medication

C-14 CLINICAL-RISK. Only a pharmacist. As dispensePrescriptionOrder, from the confirm sheet: each line needs the scanned product barcode (checked against the clinic's barcode register) or the reason the scan was skipped; an optional non-FEFO lot needs a reason (blocked lots refused). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionConfirmedDispenseRequest`

| Field | Type | Required |
|---|---|---|
| `items` | array of object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dispensed | PrescriptionDispenseOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescription-orders/{id}/dispense-review`

Operation: `getPrescriptionDispenseReview`  
Tag: orders_medication

C-14. Pharmacist, admin or clinician. Patient banner (age, allergies as recorded), all active medications, medication-safety alerts from the clinic dataset with severity and whether an override reason is required, what was NOT checked, FEFO lot suggestion, tariff price and registered barcodes per line, dispensings still inside the undo window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Review | PrescriptionDispenseReview |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescription-orders/{id}/dispensings`

Operation: `listPrescriptionDispensings`  
Tag: orders_medication

Dispensing and return records of one order, oldest first. Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PrescriptionDispensingPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/dispensings`

Operation: `dispensePrescriptionOrder`  
Tag: orders_medication

CLINICAL-RISK. Only a pharmacist, only for a pharmacist-verified or partially dispensed order. Partial dispensing is supported: each item deducts ONLY the quantity actually supplied (never below zero; a shortfall is recorded) and posts ONE invoice line for exactly that quantity, keyed by the dispensing (cannot be billed twice). Idempotent; a replay re-checks the facility and supplies nothing again.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionDispenseRequest`

| Field | Type | Required |
|---|---|---|
| `items` | array of object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dispensed | PrescriptionDispenseOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/dispensings/{dispensingId}/void`

Operation: `voidPrescriptionDispensing`  
Tag: orders_medication

C-14. Only a pharmacist, with a reason, within the clinic's undo window (opes.pharmacy.void-window-minutes, default 10). In ONE transaction: stock goes back to the very lots it came from, the invoice line is reversed (refused when the invoice can no longer change: use a credit note), a void record points at the dispensing, the order state is recomputed. Audited, idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `dispensingId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionOrderReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Undone | PrescriptionDispenseOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/rejection`

Operation: `rejectPrescriptionOrder`  
Tag: orders_medication

Only a pharmacist, with a reason. ordered -> rejected: the order returns to the prescriber.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PrescriptionOrderReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | PrescriptionOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/returns`

Operation: `returnPrescriptionDispensing`  
Tag: orders_medication

Only a pharmacist, with a reason per item. The ONLY way dispensed stock is reversed: an append-only return movement on the stock ledger plus a return record, audited. Billing is not reversed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `PrescriptionReturnRequest`

| Field | Type | Required |
|---|---|---|
| `items` | array of object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Returned | PrescriptionDispenseOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescription-orders/{id}/verification`

Operation: `verifyPrescriptionOrder`  
Tag: orders_medication

Only a pharmacist. ordered -> pharmacist_verified. Dispensing through the prescription workflow requires this state. C-14: optional body {overrides:[{alertKey, reason}]}: every medication-safety alert of the dispense review that needs a reason must have one (422 OVERRIDE_REQUIRED); each override is stored and audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `object`

| Field | Type | Required |
|---|---|---|
| `overrides` | array of object | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Verified | PrescriptionOrder |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/product-identifiers`

Operation: `registerProductIdentifier`  
Tag: orders_medication

C-14. Admin or pharmacist. Links a product barcode or a drug code (ATC / SNOMED CT) to a stock item, entered by the clinic (nothing seeded). Idempotent; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ProductIdentifierRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `itemName` | string | yes |
| `kind` | string (barcode, atc, snomed) | yes |
| `value` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | ProductIdentifier |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/product-identifiers/barcodes/{code}`

Operation: `getProductByBarcode`  
Tag: orders_medication

C-14. Admin, clinician, triage_nurse or pharmacist. The product a scanned barcode names, within the caller's facilities.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Product | ProductIdentifier |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/refill-requests`

Operation: `listRefillRequests`  
Tag: orders_medication

The refill / renewal worklist. Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `state` | query | no | string (requested, approved, denied) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RefillRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/refill-requests`

Operation: `createRefillRequest`  
Tag: orders_medication

Admin or clinician. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RefillRequestBody`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `kind` | string (refill, renewal) | yes |
| `medicationName` | string | yes |
| `note` | string or null | no |
| `patientId` | string | yes |
| `prescriptionOrderId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Requested | RefillRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/refill-requests/{id}`

Operation: `getRefillRequest`  
Tag: orders_medication

Admin, clinician, pharmacist or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RefillRequest |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/refill-requests/{id}/approval`

Operation: `approveRefillRequest`  
Tag: orders_medication

Clinician only. Creates no prescription and moves no stock.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved | RefillRequest |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/refill-requests/{id}/denial`

Operation: `denyRefillRequest`  
Tag: orders_medication

Clinician only, with a reason.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OrderingReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Denied | RefillRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/verbal-orders`

Operation: `listVerbalOrders`  
Tag: orders_medication

Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `state` | query | no | string (recorded, cosigned, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | VerbalOrderPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/verbal-orders`

Operation: `recordVerbalOrder`  
Tag: orders_medication

CLINICAL-RISK. Clinician only. Needs readBack = true and a prescriber other than the recorder. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VerbalOrderRequest`

| Field | Type | Required |
|---|---|---|
| `channel` | string (verbal, telephone) | yes |
| `encounterId` | string or null | no |
| `facilityId` | string | yes |
| `orderText` | string | yes |
| `patientId` | string | yes |
| `prescriberId` | string | yes |
| `readBack` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | VerbalOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/verbal-orders/{id}`

Operation: `getVerbalOrder`  
Tag: orders_medication

Admin, clinician or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VerbalOrder |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/verbal-orders/{id}/cosignature`

Operation: `cosignVerbalOrder`  
Tag: orders_medication

Clinician only, and only the prescriber named on the order (never the recorder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Co-signed | VerbalOrder |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/verbal-orders/{id}/rejection`

Operation: `rejectVerbalOrder`  
Tag: orders_medication

Clinician only, only the named prescriber, with a reason.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OrderingReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | VerbalOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-clients`

Operation: `listApiClients`  
Tag: platform

Tenant admin only (own tenant).

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiClientPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients`

Operation: `createApiClient`  
Tag: platform

Tenant admin only. A facility-limited admin can only list its own facilities.

Request body: `ApiClientRequest`

| Field | Type | Required |
|---|---|---|
| `facilityIds` | array of string | no |
| `name` | string | yes |
| `rateLimitPerMinute` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ApiClient |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-clients/{id}/keys`

Operation: `listApiKeys`  
Tag: platform

Never returns a secret.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiKeyPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients/{id}/keys`

Operation: `issueApiKey`  
Tag: platform

The full key is in this response only (shown once).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ApiKeyRequest`

| Field | Type | Required |
|---|---|---|
| `scopes` | array of ApiKeyScope | yes |
| `ttlDays` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | ApiKeyIssued |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients/{id}/revoke`

Operation: `revokeApiClient`  
Tag: platform

Revokes the client and every key it has; idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | ApiClient |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-flags`

Operation: `getApiFlags`  
Tag: platform

Read-only; the tenant comes from the verified token. A module whose flag is off answers 404 on its own endpoints.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Flags | ApiFlags |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-keys/{id}/revoke`

Operation: `revokeApiKey`  
Tag: platform

Immediate and final; idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | ApiKeyView |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-keys/{id}/rotate`

Operation: `rotateApiKey`  
Tag: platform

Issues a successor with the same scopes; the old key stops working after overlapDays (never extended).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ApiKeyRotateRequest`

| Field | Type | Required |
|---|---|---|
| `overlapDays` | integer or null | no |
| `ttlDays` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Rotated | ApiKeyIssued |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-usage`

Operation: `getApiUsage`  
Tag: platform

The caller's own tenant, aggregated per day, key and product (UTC days, at most 92 days). Counts only: no payloads or personal data.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `product` | query | no | string (analytics-ai, billing-claims, billing-payments, clinical-records, e-prescribing-pharmacy, hr-payroll, inpatient-ward-management, lab-imaging-results, patient-health-id, patient-messaging, platform-governance, public-health-surveillance, resource-scheduling, specialty-programs) |
| `keyId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiUsagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/article-feedback/comments`

Operation: `listArticleComments`  
Tag: platform

saas_admin or platform_admin only; role checked first. Reader comments of the public articles, newest first; status defaults to PENDING (the moderation queue).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (PENDING, APPROVED, REJECTED) |
| `slug` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Comments | ArticleCommentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/article-feedback/comments/{id}/approve`

Operation: `approveArticleComment`  
Tag: platform

saas_admin or platform_admin only; role checked first. Publishes a PENDING (or previously rejected) comment on its article page. 409 when already approved. Audited APPROVE_ARTICLE_COMMENT.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved | ArticleComment |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/article-feedback/comments/{id}/reject`

Operation: `rejectArticleComment`  
Tag: platform

saas_admin or platform_admin only; role checked first. Keeps a comment off the page (also takes an approved one down); never deleted. 409 when already rejected. Audited REJECT_ARTICLE_COMMENT.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | ArticleComment |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/billing-standing`

Operation: `getBillingStanding`  
Tag: platform

Roles: admin, saas_admin, clinician. The caller's own organisation's platform billing standing (for a banner).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Standing | BillingStanding |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/break-glass-sessions`

Operation: `listBreakGlassSessions`  
Tag: platform

Roles: admin. Every break-glass session of the tenant, newest first (oversight). Append-only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BreakGlassSessionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/break-glass-sessions`

Operation: `startBreakGlassSession`  
Tag: platform

Roles: admin. Opens a short break-glass session for ONE patient (default 60 minutes, verification required - set per facility). While it is active the clinical endpoints (encounters and notes, eMAR, lab and imaging results, the patient's clinical record, clinical messaging content) accept this admin for that patient only; every such read is written to the sensitive-read log. Audited BREAK_GLASS_ACCESS; the facility's other admins are alerted (staff notification access.break_glass_opened). Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BreakGlassSessionRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |
| `purposeCode` | string | yes |
| `purposeText` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Session opened | BreakGlassSession |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/break-glass-settings`

Operation: `getBreakGlassSettings`  
Tag: platform

Roles: admin. Session length and purpose codes (built-in generic placeholders until the tenant saves its own; verification required - set per facility).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | BreakGlassSettings |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/break-glass-settings`

Operation: `setBreakGlassSettings`  
Tag: platform

Roles: admin. Changes the session length and/or replaces the purpose codes (codes left out are kept disabled). If-Match (0 = never saved), Idempotency-Key. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `BreakGlassSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `purposes` | array of BreakGlassPurpose | no |
| `sessionMinutes` | integer | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | BreakGlassSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/clinical-gates`

Operation: `listClinicalGates`  
Tag: platform

The five per-tenant clinical logic gates (BR-001, BR-002, BR-003, BR-008, BR-009); every gate is OFF until signed. For the UI. Admin, platform_admin, saas_admin or clinician.

| Response | Meaning | Schema |
|---|---|---|
| 200 | All five gates | ClinicalGateList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/clinical-gates`

Operation: `setClinicalGate`  
Tag: platform

Admin or platform_admin only (role checked before the body). Turning a gate ON needs a sign-off reference and a policy version (free text). Audited (who, when, from/to, reference) and appended to the history. Idempotent on the Idempotency-Key; optimistic concurrency on If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalGateChangeRequest`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | yes |
| `gate` | string (triage_scoring, decision_support_alerts, news2_scoring, dosing_suggestions, paediatric_auto_dose) | yes |
| `policyVersion` | string or null | no |
| `signoffReference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Gate state | ClinicalGate |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/clinical-gates/history`

Operation: `listClinicalGateHistory`  
Tag: platform

Append-only history of gate changes, newest first. Admin or platform_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalGateChangePage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/changes`

Operation: `listCpChanges`  
Tag: platform

platform_admin only; role checked before the body. The maker-checker inbox: proposed, approved and rejected commercial changes (catalogue prices, overrides, plan fees, trial campaigns, contract terms), newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, approved, rejected) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Changes | array of CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/changes/{id}`

Operation: `getCpChange`  
Tag: platform

platform_admin only; role checked before the body. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Change | CpChange |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/changes/{id}/approve`

Operation: `approveCpChange`  
Tag: platform

platform_admin only; role checked before the body. A DIFFERENT platform_admin than the proposer (409 SEPARATION_OF_DUTIES otherwise; the database refuses it too). Applies the change in the same transaction (the cp_apply_* functions refuse to write without such a draft); a plan fee is band-checked again (422). 409 when already decided or the version exists. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved and applied | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/changes/{id}/reject`

Operation: `rejectCpChange`  
Tag: platform

platform_admin only; role checked before the body. Not the proposer (409 SEPARATION_OF_DUTIES). A reason is required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/impersonations/{id}/end`

Operation: `endCpImpersonation`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Idempotent; only the administrator who started it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ended |  |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/master-catalogue/import`

Operation: `importMasterCatalogue`  
Tag: platform

platform_admin only; role checked before the body. CSV or .xlsx. dryRun (default true) counts and reasons; apply is all or nothing. A row matching an existing identity adds its new names as synonyms (never a duplicate).

Request body: `MasterImportRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string or null | no |
| `dryRun` | boolean | no |
| `xlsxBase64` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | MasterImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/master-catalogue/items`

Operation: `listMasterItems`  
Tag: platform

platform_admin only; role checked before the body. The master catalogue, filtered by type/status/text.

| Parameter | In | Required | Type |
|---|---|---|---|
| `type` | query | no | string (drug, lab_test, imaging, service) |
| `status` | query | no | string (active, deprecated, merged) |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | MasterItemPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/master-catalogue/items`

Operation: `createMasterItem`  
Tag: platform

platform_admin only; role checked before the body. Adds an entry. 409 when the normalised identity (name | strength | form) already exists: add a synonym there instead. Versioned and audited.

Request body: `MasterItemRequest`

| Field | Type | Required |
|---|---|---|
| `atcCode` | string or null | no |
| `bodyPart` | string or null | no |
| `category` | string or null | no |
| `form` | string or null | no |
| `loincCode` | string or null | no |
| `modality` | string or null | no |
| `name` | string | yes |
| `referenceRange` | string or null | no |
| `route` | string or null | no |
| `specimen` | string or null | no |
| `status` | string (active, deprecated) | no |
| `strength` | string or null | no |
| `synonyms` | array of string | no |
| `type` | string (drug, lab_test, imaging, service) | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MasterItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/master-catalogue/items/{id}`

Operation: `updateMasterItem`  
Tag: platform

platform_admin only; role checked before the body. Edits an entry or deprecates it (optimistic version). Never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MasterItemRequest`

| Field | Type | Required |
|---|---|---|
| `atcCode` | string or null | no |
| `bodyPart` | string or null | no |
| `category` | string or null | no |
| `form` | string or null | no |
| `loincCode` | string or null | no |
| `modality` | string or null | no |
| `name` | string | yes |
| `referenceRange` | string or null | no |
| `route` | string or null | no |
| `specimen` | string or null | no |
| `status` | string (active, deprecated) | no |
| `strength` | string or null | no |
| `synonyms` | array of string | no |
| `type` | string (drug, lab_test, imaging, service) | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MasterItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/master-catalogue/items/{id}/history`

Operation: `listMasterItemHistory`  
Tag: platform

platform_admin only; role checked before the body. Every version of one entry, oldest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Versions | MasterHistoryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/master-catalogue/items/{id}/merge`

Operation: `mergeMasterItem`  
Tag: platform

platform_admin only; role checked before the body. Folds a duplicate entry into another (its names become synonyms; facility links follow merged-into).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MasterMergeRequest`

| Field | Type | Required |
|---|---|---|
| `intoId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Surviving entry | MasterItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/master-catalogue/proposals`

Operation: `listMasterProposals`  
Tag: platform

platform_admin only; role checked before the body. Facility proposals of unmatched items, every tenant.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, accepted, merged, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Proposals | MasterProposalPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/master-catalogue/proposals/{id}/decision`

Operation: `decideMasterProposal`  
Tag: platform

platform_admin only; role checked before the body. accept (creates the entry, or reuses an identical one), merge (into masterItemId; the name becomes a synonym) or reject (note required). The facility's item is linked on its next read.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MasterDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `action` | string (accept, merge, reject) | yes |
| `item` | object | no |
| `masterItemId` | string or null | no |
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided | MasterProposal |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/master-records`

Operation: `getCpMasterRecordCounts`  
Tag: platform

platform_admin only. Cross-tenant observatory (TypeScript getOmniscientMasterRecords) reduced to AGGREGATE COUNTS per tenant, facility and record kind through a dedicated read-only SECURITY DEFINER function; never rows, never PHI. Every call, including a refused one (403, status FAILURE), is written to the platform audit chain (CLINICAL_ACCESS). Demo tenants are excluded and small cells are suppressed; 422 until opes.control-plane.master-records.min-cell-size is configured. facilityId requires tenantId.

| Parameter | In | Required | Type |
|---|---|---|---|
| `tenantId` | query | no | string |
| `facilityId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CpMasterRecords |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/metrics`

Operation: `getCpMetrics`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. 

| Response | Meaning | Schema |
|---|---|---|
| 200 | Metrics | CpMetrics |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/plans`

Operation: `listCpPlans`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. 

| Response | Meaning | Schema |
|---|---|---|
| 200 | Plans | array of CpPlan |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/plans/{id}/entitlements`

Operation: `setCpPlanEntitlements`  
Tag: platform

platform_admin only. Sets a plan's limits (beds, active staff users, facilities) and included api.<module> flags; audited (CONFIG_UPDATED). Limits are enforced only when set; modules are applied at provisioning.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpPlanEntitlementRequest`

| Field | Type | Required |
|---|---|---|
| `apiModules` | array of string (patient_access, outpatient_clinical, orders_medication, diagnostics, inpatient_acute, specialties, public_health, patient_engagement, revenue_cycle, hospital_operations, workforce, governance, research_ctms, analytics_ai, platform_admin, keys, webhooks, data_master, clinical_media, health_information_mgmt, long_term_care, school_health, correctional_health, committees_policies, patient_relations, infection_control, medico_legal_roi, document_services, vigilance, analytics_bi, biomedical_equipment, inventory_procurement, linen_laundry, housekeeping, cssd, budgeting_treasury_assets, charity_donor_grants, clinical_coding_cdi, contact_centre, chw_mobile, immunisation_cold_chain, dermatology_wound_care, sports_pain_integrative, occupational_health, fertility_ivf, forensic_medico_legal, transplant_management, clinical_nutrition, home_health_palliative, dietary_food_services, anatomic_pathology, procedure_diagnostics, consent, clinician_inbox, ent, ophthalmology, dental, oncology, rehabilitation, neurology, cardiology, nephrology, behavioural_health, blood_bank, emergency, theatre, neonatal, quality_incidents, clinical_comms, ctms_studies, ai_services, e_signature, access_review, emar, referrals, credit_notes, claims_register, export_jobs) | no |
| `maxActiveStaffUsers` | integer or null | no |
| `maxBeds` | integer or null | no |
| `maxFacilities` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CpPlan |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/plans/{id}/price`

Operation: `setCpPlanPrice`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. PROPOSES the plan price (whole XAF) as a draft (maker-checker, D1100): a DIFFERENT platform_admin approves it at /changes/{id}/approve; the plan stays UNCONFIGURED (or keeps its fee) until then. Band is checked at proposal and again at approval; audited as CONFIG_UPDATED.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpPlanPriceRequest`

| Field | Type | Required |
|---|---|---|
| `monthlyFeeXaf` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/price-catalogue`

Operation: `getCpPriceCatalogue`  
Tag: platform

platform_admin only; role checked before the body. The platform price catalogue as it stands on asOf (default today), one entry per item. Empty until the owner enters prices; nothing is defaulted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (plan, module, addon, storage, data, api_metering, support, licence, research_licence, messaging, discount, tax) |
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Catalogue | CpCatalogue |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/price-catalogue/export`

Operation: `exportCpPriceList`  
Tag: platform

platform_admin only; role checked before the body. Every catalogue version and per-tenant override as CSV in the import format. Audited.

| Response | Meaning | Schema |
|---|---|---|
| 200 | CSV | string |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/price-catalogue/history`

Operation: `getCpPriceHistory`  
Tag: platform

platform_admin only; role checked before the body. Every stored version of one catalogue item, oldest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | yes | string (plan, module, addon, storage, data, api_metering, support, licence, research_licence, messaging, discount, tax) |
| `code` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Versions | array of CpPriceVersion |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/price-catalogue/import`

Operation: `importCpPriceList`  
Tag: platform

platform_admin only; role checked before the body. Dry run (dryRun=true: per-row reasons, nothing written) or apply (all or nothing, idempotent, every created version audited).

Request body: `CpPriceCsvRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string | yes |
| `dryRun` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | CpPriceImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/price-catalogue/items`

Operation: `addCpPrice`  
Tag: platform

platform_admin only; role checked before the body. PROPOSES ONE new price version (maker-checker, D1100: a different platform_admin approves it; insert-only, a change is a later effectiveFrom). Audited (CONFIG_UPDATED). 409 when the item already has a version with that date.

Request body: `CpPriceRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `amount` | integer (int64) | yes |
| `code` | string | yes |
| `currency` | string | yes |
| `effectiveFrom` | string (date) | yes |
| `kind` | string (plan, module, addon, storage, data, api_metering, support, licence, research_licence, messaging, discount, tax) | yes |
| `note` | string or null | no |
| `unit` | string (per_month, per_year, once, per_unit, per_1000, percent_bp) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/price-readiness`

Operation: `getCpPriceReadiness`  
Tag: platform

platform_admin only; role checked before the body. Platform items used or metered by a live tenant that have no usable price (UNPRICED).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Readiness | CpPriceReadiness |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/pricing-settings`

Operation: `getCpPricingSettings`  
Tag: platform

platform_admin only. Price band, cycle discounts and trial length (all UNCONFIGURED until a platform admin sets them; W5 D1076).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | CpPricingView |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/pricing-settings`

Operation: `setCpPricingSettings`  
Tag: platform

platform_admin only. Changes the band, discounts or trial length; audited (CONFIG_UPDATED).

Request body: `CpPricingRequest`

| Field | Type | Required |
|---|---|---|
| `annualDiscountPct` | integer or null | no |
| `maxMonthlyFeeXaf` | integer or null (int64) | no |
| `minMonthlyFeeXaf` | integer or null (int64) | no |
| `quarterlyDiscountPct` | integer or null | no |
| `trialMonths` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CpPricingView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/statutory-parameters`

Operation: `listCpStatutoryParameters`  
Tag: platform

platform_admin only. Versioned statutory parameter sets (law as data), newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Sets | array of CpStatutorySet |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/statutory-parameters`

Operation: `addCpStatutoryParameterSet`  
Tag: platform

platform_admin only. Adds a NEW set (insert-only; a correction is a later effective date). Role checked before the body. Audited (CONFIG_UPDATED).

Request body: `CpStatutorySetRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `effectiveFrom` | string (date) | yes |
| `params` | object | yes |
| `sourceNote` | string | yes |
| `status` | string (unconfirmed, confirmed) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | CpStatutorySet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/subscription-payments`

Operation: `listCpSubscriptionPayments`  
Tag: platform

platform_admin only; role checked before the body. Every clinic's subscription payment records, newest first, bounded (D1450).

| Parameter | In | Required | Type |
|---|---|---|---|
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Payments | array of CpSubscriptionPayment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants`

Operation: `listCpTenants`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Cross-tenant registry.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CpTenantPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants`

Operation: `provisionCpTenant`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Creates tenant, first facility, profile and subscription in one transaction; audited (FACILITY_PROVISIONED).

Request body: `CpProvisionRequest`

| Field | Type | Required |
|---|---|---|
| `activeModules` | array of string | no |
| `address` | string | yes |
| `adminEmail` | string | yes |
| `adminName` | string | yes |
| `bedCapacity` | integer | yes |
| `billingCycle` | string or null (monthly, quarterly, annual, None) | no |
| `category` | string (National Referral, Regional Hospital, District Hospital, Sub-Divisional (CMA), Integrated Health Centre (CSI), Mobile Outreach Fleet, Faith-Based Mission, Clinic, Pharmacy, Laboratory, Imaging Centre, Diagnostic Centre) | yes |
| `demo` | boolean | no |
| `directorEmail` | string or null | no |
| `directorName` | string or null | no |
| `directorPhone` | string or null | no |
| `displayName` | string | yes |
| `district` | string | yes |
| `facilityId` | string | no |
| `facilityLevel` | string or null | no |
| `facilityName` | string or null | no |
| `facilityType` | string or null (hospital, health_centre, clinic, pharmacy, laboratory, imaging_centre, diagnostic_centre, None) | no |
| `legalEntity` | string or null | no |
| `minsanteCode` | string | yes |
| `monthlyFeeXaf` | integer or null (int64) | no |
| `planId` | string | yes |
| `region` | string | yes |
| `services` | array or null | no |
| `status` | string or null (active, trial, pending, None) | no |
| `tenantId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Provisioned | CpTenant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}`

Operation: `getCpTenant`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CpTenant |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/api-flags`

Operation: `getCpTenantFlags`  
Tag: platform

platform_admin only. Reads the api.<module> switches of ONE tenant (fixed module list).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Flags | CpTenantFlags |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}`

Operation: `setCpTenantFlag`  
Tag: platform

platform_admin only. Sets api.<module> on or off for the tenant. Only the fixed module list. Audited in the platform chain (CONFIG_UPDATED: actor, tenant, flag, old and new value) in the same transaction.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `module` | path | yes | string (patient_access, outpatient_clinical, orders_medication, diagnostics, inpatient_acute, specialties, public_health, patient_engagement, revenue_cycle, hospital_operations, workforce, governance, research_ctms, analytics_ai, platform_admin, keys, webhooks, data_master, clinical_media, health_information_mgmt, long_term_care, school_health, correctional_health, committees_policies, patient_relations, infection_control, medico_legal_roi, document_services, vigilance, analytics_bi, biomedical_equipment, inventory_procurement, linen_laundry, housekeeping, cssd, budgeting_treasury_assets, charity_donor_grants, clinical_coding_cdi, contact_centre, chw_mobile, immunisation_cold_chain, dermatology_wound_care, sports_pain_integrative, occupational_health, fertility_ivf, forensic_medico_legal, transplant_management, clinical_nutrition, home_health_palliative, dietary_food_services, anatomic_pathology, procedure_diagnostics, consent, clinician_inbox, ent, ophthalmology, dental, oncology, rehabilitation, neurology, cardiology, nephrology, behavioural_health, blood_bank, emergency, theatre, neonatal, device_interop, quality_incidents, clinical_comms, ctms_studies, ai_services, e_signature, access_review, emar, referrals, credit_notes, claims_register, export_jobs) |
| `Idempotency-Key` | header | yes | string |

Request body: `CpFlagRequest`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Set | CpFlagResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/platform/control-plane/tenants/{id}/api-flags/{module}`

Operation: `clearCpTenantFlag`  
Tag: platform

platform_admin only. Clears the flag (row removed, back to default OFF). Audited like a set.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `module` | path | yes | string (patient_access, outpatient_clinical, orders_medication, diagnostics, inpatient_acute, specialties, public_health, patient_engagement, revenue_cycle, hospital_operations, workforce, governance, research_ctms, analytics_ai, platform_admin, keys, webhooks, data_master, clinical_media, health_information_mgmt, long_term_care, school_health, correctional_health, committees_policies, patient_relations, infection_control, medico_legal_roi, document_services, vigilance, analytics_bi, biomedical_equipment, inventory_procurement, linen_laundry, housekeeping, cssd, budgeting_treasury_assets, charity_donor_grants, clinical_coding_cdi, contact_centre, chw_mobile, immunisation_cold_chain, dermatology_wound_care, sports_pain_integrative, occupational_health, fertility_ivf, forensic_medico_legal, transplant_management, clinical_nutrition, home_health_palliative, dietary_food_services, anatomic_pathology, procedure_diagnostics, consent, clinician_inbox, ent, ophthalmology, dental, oncology, rehabilitation, neurology, cardiology, nephrology, behavioural_health, blood_bank, emergency, theatre, neonatal, device_interop, quality_incidents, clinical_comms, ctms_studies, ai_services, e_signature, access_review, emar, referrals, credit_notes, claims_register, export_jobs) |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cleared | CpFlagResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/tenants/{id}/billing-overdue`

Operation: `setTenantBillingOverdue`  
Tag: platform

Role: platform_admin. Marks (or clears with null) the date from which the tenant's platform invoice is overdue; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BillingOverdueRequest`

| Field | Type | Required |
|---|---|---|
| `overdueSince` | string or null (date-time) | no |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | BillingTerms |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/billing-terms`

Operation: `getTenantBillingTerms`  
Tag: platform

Role: platform_admin. The tenant's contract billing terms and its computed standing.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Terms | BillingTerms |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/tenants/{id}/billing-terms`

Operation: `setTenantBillingTerms`  
Tag: platform

Role: platform_admin (checked before the body). Sets grace days and the action after grace for ONE signed contract; audited with a written reason and kept in an append-only history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `BillingTermsRequest`

| Field | Type | Required |
|---|---|---|
| `afterGraceAction` | string or null (notify_only, read_only) | no |
| `contractReference` | string or null | no |
| `graceDays` | integer or null | no |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | BillingTerms |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/contract-terms`

Operation: `listCpContractTerms`  
Tag: platform

platform_admin only; role checked before the body. Approved contract-term versions of ONE tenant (billing cycle, grace period, what follows it). Empty = UNCONFIGURED.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Terms | array of CpContractTerms |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/contract-terms`

Operation: `proposeCpContractTerms`  
Tag: platform

platform_admin only; role checked before the body. PROPOSES one version of a clinic's contract terms (insert-only); a different platform_admin approves. Emergency care is never blocked by any value.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpContractTermsRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `billingCycle` | string or null (monthly, quarterly, annual) | no |
| `effectiveFrom` | string (date) | yes |
| `gracePeriodDays` | integer or null | no |
| `note` | string or null | no |
| `postGraceAction` | string or null (notify_only, restrict_new_registrations, suspend_non_emergency) | no |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/first-admin`

Operation: `createCpFirstAdmin`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Creates the FIRST administrator membership (login role admin) of a tenant, audited (CONFIG_UPDATED); 409 when the tenant already has an active admin or the identity is already provisioned. Role is checked before the body (D330). Facilities default to '*' (the whole tenant).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpFirstAdminRequest`

| Field | Type | Required |
|---|---|---|
| `displayName` | string or null | no |
| `facilityIds` | array of string | no |
| `reason` | string | yes |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CpFirstAdmin |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/health`

Operation: `getCpTenantHealth`  
Tag: platform

platform_admin only. Last sync push, outbox backlog and the last scheduled audit-chain verification per chain. Ids, counts and times only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Health | CpTenantHealth |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/impersonations`

Operation: `startCpImpersonation`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Reason required, time-boxed. Writes the platform audit chain (CLINICAL_ACCESS) and the target tenant's own chain (IMPERSONATE_TENANT) before returning; the grant is not yet honoured by the request filter (owner decision).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpImpersonationRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |
| `ttlMinutes` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Started | CpImpersonationGrant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/invoice-preview`

Operation: `previewCpInvoice`  
Tag: platform

platform_admin only. Read-only preview of one billing period for the tenant's current fee; optional what-if cycle. Nothing is stored or invoiced.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cycle` | query | no | string (monthly, quarterly, annual) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Preview | CpInvoicePreview |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/items`

Operation: `listCpTenantItems`  
Tag: platform

platform_admin only; role checked before the body. Items assigned to ONE tenant (add-ons, support tier, storage, messaging, discounts ...), every version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | array of CpItemUse |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/items`

Operation: `addCpTenantItem`  
Tag: platform

platform_admin only; role checked before the body. Assigns an item to a tenant from a date (insert-only; quantity 0 ends it). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpItemRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `effectiveFrom` | string (date) | yes |
| `kind` | string (module, addon, storage, data, support, licence, research_licence, messaging, discount) | yes |
| `note` | string or null | no |
| `quantity` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | CpItemUse |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/price-overrides`

Operation: `listCpTenantPriceOverrides`  
Tag: platform

platform_admin only; role checked before the body. Every override version of ONE tenant.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Overrides | array of CpPriceVersion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/price-overrides`

Operation: `addCpTenantPriceOverride`  
Tag: platform

platform_admin only; role checked before the body. PROPOSES a custom price for ONE tenant (maker-checker, D1100); once a different platform_admin approves it, it beats the catalogue from its effective date. Needs a note (the reason). Insert-only; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpPriceRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `amount` | integer (int64) | yes |
| `code` | string | yes |
| `currency` | string | yes |
| `effectiveFrom` | string (date) | yes |
| `kind` | string (plan, module, addon, storage, data, api_metering, support, licence, research_licence, messaging, discount, tax) | yes |
| `note` | string or null | no |
| `unit` | string (per_month, per_year, once, per_unit, per_1000, percent_bp) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/control-plane/tenants/{id}/subscription`

Operation: `changeCpSubscription`  
Tag: platform

platform_admin only (placeholder role); MFA step-up needed to impersonate. Status change audited as STATUS_TOGGLED, plan/fee/cycle as SUBSCRIPTION_CHANGE. Replaces the TypeScript hard delete with the final 'deprovisioned' status.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CpSubscriptionRequest`

| Field | Type | Required |
|---|---|---|
| `billingCycle` | string or null (monthly, quarterly, annual, None) | no |
| `monthlyFeeXaf` | integer or null (int64) | no |
| `planId` | string or null | no |
| `reason` | string or null | no |
| `status` | string or null (active, suspended, pending, trial, past_due, deprovisioned, None) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CpTenant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/subscription-payments`

Operation: `listCpTenantSubscriptionPayments`  
Tag: platform

platform_admin only; role checked before the body. One clinic's subscription payment records, newest first (D1450).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Payments | array of CpSubscriptionPayment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/tenants/{id}/subscription-payments`

Operation: `recordCpSubscriptionPayment`  
Tag: platform

platform_admin only; role checked before the body. Records what a clinic paid (insert-only; the amount is payer data, never a price). Same Idempotency-Key returns the original; the same key with a different body is 409. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CpSubscriptionPaymentRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `currency` | string | yes |
| `planName` | string | yes |
| `provider` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | CpSubscriptionPayment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/tenants/{id}/usage`

Operation: `getCpTenantUsage`  
Tag: platform

platform_admin only. Counts per month per module of ONE tenant from existing metering (API calls, domain events); inclusive months, at most 24; default the current month. No PHI.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `from` | query | no | string |
| `to` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Usage | CpTenantUsage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/control-plane/trial-campaigns`

Operation: `listCpTrialCampaigns`  
Tag: platform

platform_admin only; role checked before the body. Approved trial-campaign versions (free-trial eligibility, dates, duration, credit, conversion terms). Empty until configured: nothing is seeded.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Campaigns | array of CpTrialCampaign |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/control-plane/trial-campaigns`

Operation: `proposeCpTrialCampaign`  
Tag: platform

platform_admin only; role checked before the body. PROPOSES one campaign version (insert-only; a later effectiveFrom changes it, active=false retires it); a different platform_admin approves. Nothing is defaulted.

Request body: `CpTrialCampaignRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `conversionTerms` | string or null | no |
| `creditXaf` | integer or null (int64) | no |
| `durationDays` | integer or null | no |
| `effectiveFrom` | string (date) | yes |
| `eligibility` | string or null | no |
| `endsOn` | string or null (date) | no |
| `label` | string or null | no |
| `note` | string or null | no |
| `startsOn` | string or null (date) | no |
| `tenantId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft | CpChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/facilities/{id}/services`

Operation: `getFacilityServices`  
Tag: platform

admin only. The facility's type, enabled services, the type's defaults and every available service. ETag = version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Services | FacilityServices |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/facilities/{id}/services`

Operation: `setFacilityServices`  
Tag: platform

admin only. Enables/disables optional services (and may set the type). Turning a service off HIDES it; nothing is deleted. If-Match (current version) and Idempotency-Key required. Audited (UPDATE_FACILITY); outbox platform.facility.services_changed (ids only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FacilityServicesRequest`

| Field | Type | Required |
|---|---|---|
| `facilityType` | string or null (hospital, health_centre, clinic, pharmacy, laboratory, imaging_centre, diagnostic_centre, None) | no |
| `reason` | string or null | no |
| `services` | array of string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | FacilityServices |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/identity/me`

Operation: `getIdentityMe`  
Tag: platform

The caller as the server sees it (tenant, server facility ids, roles, permissions). Any authenticated caller.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Caller identity | IdentityMe |
| 401 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/identity/token-exchange`

Operation: `exchangeIdentityToken`  
Tag: platform

Option B only (opes.security.identity.exchange.enabled=true in firebase mode; 404 otherwise). Swaps a verified upstream ID token for a short-lived backend bearer. The subject must hold an active membership.

Request body: `TokenExchangeRequest`

| Field | Type | Required |
|---|---|---|
| `subjectToken` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Backend token | TokenExchangeResponse |
| 401 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/my-subscription`

Operation: `getMySubscription`  
Tag: platform

Tenant admin only (own tenant). Read only; values are exactly what the platform admin configured. Billing standing is a separate endpoint (GET /api/v1/platform/billing-standing).

| Response | Meaning | Schema |
|---|---|---|
| 200 | The subscription | MySubscription |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles`

Operation: `listRoles`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Roles with permissions | RoleList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/assignment-history`

Operation: `listRoleAssignmentHistory`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | query | no | string |
| `roleKey` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | RoleAssignmentEventList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/assignments`

Operation: `getRoleAssignments`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/roles/assignments/grant`

Operation: `grantRole`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Idempotent; appends an event only when the state changes. Never deletes.

Request body: `RoleAssignmentChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `roleKey` | string | yes |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles of the subject | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/roles/assignments/revoke`

Operation: `revokeRole`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Idempotent; appends an event only when the state changes. Never deletes.

Request body: `RoleAssignmentChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `roleKey` | string | yes |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles of the subject | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/permission-history`

Operation: `listRolePermissionHistory`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `roleKey` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | RolePermissionEventList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/roles/{roleKey}/permissions/{code}`

Operation: `setRolePermission`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Appends a permission-history event. Optional If-Match = the role's etag (from listRoles / the previous ETag); 412 when the role changed since. Role is checked before the body.

| Parameter | In | Required | Type |
|---|---|---|---|
| `roleKey` | path | yes | string |
| `code` | path | yes | string |
| `If-Match` | header | no | string |

Request body: `RolePermissionChange`

| Field | Type | Required |
|---|---|---|
| `allowed` | boolean | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated role | RoleView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/rule-policies`

Operation: `listRulePolicyFamilies`  
Tag: platform

Every configurable rule family with the version in force. Admin, platform_admin, saas_admin or clinician.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Families | RulePolicyFamilyList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/rule-policies/{family}`

Operation: `getRulePolicy`  
Tag: platform

The parameters in force for this tenant and the legacy-ported default (version 0, 'legacy-ported, owner-provisional'). Admin, platform_admin, saas_admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `family` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Policy | RulePolicy |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/rule-policies/{family}/versions`

Operation: `listRulePolicyVersions`  
Tag: platform

Every version ever proposed, newest first (insert-only: approved, rejected and superseded versions are all kept). Same roles as the read.

| Parameter | In | Required | Type |
|---|---|---|---|
| `family` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RulePolicyVersionPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/rule-policies/{family}/versions`

Operation: `proposeRulePolicyVersion`  
Tag: platform

Admin or platform_admin only (role checked before the path or body). Proposes the full parameter set as a DRAFT; nothing changes until a DIFFERENT admin approves. Idempotent on the Idempotency-Key; If-Match = latest version number. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `family` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `RulePolicyProposeRequest`

| Field | Type | Required |
|---|---|---|
| `effectiveFrom` | string or null (date-time) | no |
| `label` | string | yes |
| `params` | object | yes |
| `signoffReference` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Draft version | RulePolicyVersion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/rule-policies/{family}/versions/{id}/approve`

Operation: `approveRulePolicyVersion`  
Tag: platform

Approves a draft. Admin or platform_admin; the proposer cannot decide their own proposal (409). A decided version is final. It applies from the later of its effective time and now.

| Parameter | In | Required | Type |
|---|---|---|---|
| `family` | path | yes | string |
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `RulePolicyDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided version | RulePolicyVersion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/rule-policies/{family}/versions/{id}/reject`

Operation: `rejectRulePolicyVersion`  
Tag: platform

Rejects a draft. Admin or platform_admin; the proposer cannot decide their own proposal (409). A decided version is final. A reason (note) is required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `family` | path | yes | string |
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `RulePolicyDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided version | RulePolicyVersion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sensitive-categories`

Operation: `listSensitiveCategories`  
Tag: platform

Roles: admin, platform_admin. Record kinds this tenant marks sensitive, beyond the built-in HIV and pregnancy kinds (data; none seeded).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Categories | SensitiveCategoryList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/sensitive-categories`

Operation: `setSensitiveCategory`  
Tag: platform

Roles: admin, platform_admin. Adds, changes or switches off one record kind. Audited. Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SensitiveCategoryRequest`

| Field | Type | Required |
|---|---|---|
| `category` | string | yes |
| `enabled` | boolean | yes |
| `recordKind` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | SensitiveCategory |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sensitive-reads`

Operation: `listSensitiveReads`  
Tag: platform

Roles: admin, platform_admin, auditor. Who viewed which sensitive record and when, newest first (ids only, no clinical content). Append-only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `category` | query | no | string |
| `actorId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SensitiveReadPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync-recovery/operations`

Operation: `listSyncRejectedOperations`  
Tag: platform

Tenant admin only (role is checked before the headers or body); facility-scoped. No automatic retry exists. Oldest first; limit is 1-200; cursor = last rejectedId of the previous page.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, retried, discarded) |
| `entity` | query | no | string |
| `deviceId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of rejected operations | SyncRejectedOpPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync-recovery/operations/{id}`

Operation: `getSyncRejectedOperation`  
Tag: platform

Tenant admin only (role is checked before the headers or body); facility-scoped. No automatic retry exists. Returns an ETag for If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected operation | SyncRejectedOp |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/sync-recovery/operations/{id}/discard`

Operation: `discardSyncRejectedOperation`  
Tag: platform

Tenant admin only (role is checked before the headers or body); facility-scoped. No automatic retry exists. Marks the operation discarded; nothing is re-submitted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `SyncRecoveryHandleRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Handled operation | SyncRejectedOp |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 428 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/sync-recovery/operations/{id}/retry`

Operation: `retrySyncRejectedOperation`  
Tag: platform

Tenant admin only (role is checked before the headers or body); facility-scoped. No automatic retry exists. Re-submits the stored change ONCE through the normal sync path (operation id retry:<id>, original base version); the outcome is stored on the row. A refused retry is not queued again.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `SyncRecoveryHandleRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Handled operation | SyncRejectedOp |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 428 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync-review`

Operation: `listSyncReviewItems`  
Tag: platform

Tenant admin only; facility-scoped (items of facilities the caller may not access are invisible). Oldest first; cursor = last reviewId of the previous page.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, resolved) |
| `entity` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of review items | SyncReviewPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync-review/health`

Operation: `getSyncReviewHealth`  
Tag: platform

Tenant admin only; facility-scoped (items of facilities the caller may not access are invisible). Counts only items the caller may see.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Sync review health | SyncReviewHealth |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync-review/{reviewId}`

Operation: `getSyncReviewItem`  
Tag: platform

Tenant admin only; facility-scoped (items of facilities the caller may not access are invisible).

| Parameter | In | Required | Type |
|---|---|---|---|
| `reviewId` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Review item | SyncReviewItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/sync-review/{reviewId}/resolution`

Operation: `resolveSyncReviewItem`  
Tag: platform

Tenant admin only; facility-scoped (items of facilities the caller may not access are invisible). Resolves once and appends a resolution record. accept_server / reject write nothing to business data; reapply_client pushes the parked change again through the normal sync path against the current server version (the module handler validates it). Repeating the same decision returns the existing resolution; a different one is 409.

| Parameter | In | Required | Type |
|---|---|---|---|
| `reviewId` | path | yes | string (uuid) |
| `If-Match` | header | no | string |
| `Idempotency-Key` | header | no | string |

Request body: `SyncReviewResolveRequest`

| Field | Type | Required |
|---|---|---|
| `decision` | string (accept_server, reapply_client, reject) | yes |
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Resolved item | SyncReviewItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync/devices`

Operation: `listSyncDevices`  
Tag: platform

Tenant admin only; devices that sent X-Device-Id on push, facility-scoped. Ordered by deviceId; limit 1-200; cursor = last deviceId.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of devices | SyncDevicePage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/sync/devices/{deviceId}/operations`

Operation: `listSyncDeviceOperations`  
Tag: platform

Tenant admin only; operations one device pushed, oldest first; limit 1-200; cursor = last opId.

| Parameter | In | Required | Type |
|---|---|---|---|
| `deviceId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of operations | SyncDeviceOperationPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/user-memberships`

Operation: `listUserMemberships`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Memberships of this tenant | UserMembershipList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/user-memberships`

Operation: `createUserMembership`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. One identity belongs to ONE tenant: provisioning an identity that already exists elsewhere is a 409.

Request body: `UserMembershipCreate`

| Field | Type | Required |
|---|---|---|
| `displayName` | string or null | no |
| `facilityIds` | array of string | no |
| `reason` | string or null | no |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | UserMembership |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/user-memberships/{subjectId}`

Operation: `getUserMembership`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Membership | UserMembership |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/user-memberships/{subjectId}/claims`

Operation: `getUserClaims`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. The claim set derived from the membership and the active role assignments.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Claim set | UserClaimSet |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/user-memberships/{subjectId}/claims-publication`

Operation: `publishUserClaims`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. Hands the claim set to the identity-provider port. The default adapter publishes nothing and reports published=false.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

Request body: `UserMembershipReason`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | UserClaimsPublication |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/user-memberships/{subjectId}/facilities`

Operation: `setUserMembershipFacilities`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. Optimistic version check.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

Request body: `UserMembershipFacilitiesChange`

| Field | Type | Required |
|---|---|---|
| `facilityIds` | array of string | yes |
| `reason` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated membership | UserMembership |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/user-memberships/{subjectId}/history`

Operation: `listUserMembershipHistory`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | UserMembershipEventList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/user-memberships/{subjectId}/login-roles`

Operation: `getMembershipLoginRoles`  
Tag: platform

Tenant admin only (default deny). An admin cannot change its own login roles, grant a role outside the grantable list, or touch a user whose facility scope exceeds its own. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Login roles | MembershipLoginRoles |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/user-memberships/{subjectId}/login-roles`

Operation: `setMembershipLoginRoles`  
Tag: platform

Tenant admin only (default deny). An admin cannot change its own login roles, grant a role outside the grantable list, or touch a user whose facility scope exceeds its own. Used when tenant, facilities and roles are read from the membership on every request (opes.security.identity.claim-source=membership): takes effect on the user's next request. Appends a membership history event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

Request body: `MembershipLoginRolesChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |
| `roles` | array of string | yes |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MembershipLoginRoles |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/user-memberships/{subjectId}/reactivation`

Operation: `reactivateUserMembership`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. Reactivates a suspended identity. Optimistic version check.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

Request body: `UserMembershipStatusChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated membership | UserMembership |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/user-memberships/{subjectId}/suspension`

Operation: `suspendUserMembership`  
Tag: platform

Tenant admin only (default deny). A caller can only assign facilities it can itself access. Never deletes; every change is an append-only event. Suspends the identity (claims become empty and disabled). You cannot suspend yourself. Optimistic version check.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

Request body: `UserMembershipStatusChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated membership | UserMembership |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/w3-gates`

Operation: `listW3Gates`  
Tag: platform

The four per-tenant record-control gates (laboratory release, signed radiology reports, inpatient bed controls, consultation record controls); every gate is OFF until signed. Admin, platform_admin, saas_admin or clinician.

| Response | Meaning | Schema |
|---|---|---|
| 200 | All four gates | W3GateList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/w3-gates`

Operation: `setW3Gate`  
Tag: platform

Admin or platform_admin only (role checked before the body). Turning a gate ON needs a sign-off reference and a policy version (free text). Audited and appended to the history. Idempotent on the Idempotency-Key; optimistic concurrency on If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `W3GateChangeRequest`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | yes |
| `gate` | string (lab_release_workflow, radiology_signed_reports, inpatient_bed_controls, consultation_record_controls) | yes |
| `policyVersion` | string or null | no |
| `signoffReference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Gate state | W3Gate |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/w3-gates/history`

Operation: `listW3GateHistory`  
Tag: platform

Append-only history of gate changes, newest first. Admin or platform_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | W3GateChangePage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/deliveries`

Operation: `listWebhookDeliveries`  
Tag: platform

Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subscriptionId` | query | no | string |
| `status` | query | no | string (pending, delivered, retrying, dead) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WebhookDeliveryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/deliveries/{id}`

Operation: `getWebhookDelivery`  
Tag: platform

Includes the append-only attempt log.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WebhookDeliveryDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/deliveries/{id}/redeliver`

Operation: `redeliverWebhook`  
Tag: platform

Requeues a dead or delivered delivery for a fresh retry cycle (409 when already queued).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Queued | WebhookDelivery |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/event-types`

Operation: `listWebhookEventTypes`  
Tag: platform

The subscribable event types (the event catalogue).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Event types | WebhookEventTypes |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/subscriptions`

Operation: `listWebhookSubscriptions`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WebhookSubscriptionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/subscriptions`

Operation: `createWebhookSubscription`  
Tag: platform

Admin only (placeholder). Deliveries are POSTed as JSON with headers Opes-Signature (t=<unix>,v1=<hex HMAC-SHA256(secret, t + '.' + body)>), Opes-Event-Id, Opes-Event-Type, Opes-Delivery-Id. Bodies carry the event envelope and the aggregate id only (no clinical or personal values). At-least-once: dedupe on Opes-Event-Id.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `WebhookSubscriptionRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `eventTypes` | array of string | yes |
| `status` | string (active, paused, disabled) | no |
| `url` | string (uri) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created; the secret is returned once | WebhookSubscriptionCreated |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/subscriptions/{id}`

Operation: `getWebhookSubscription`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WebhookSubscription |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/webhooks/subscriptions/{id}`

Operation: `updateWebhookSubscription`  
Tag: platform

Replaces url, eventTypes, description and status. There is no hard delete: set status to disabled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `WebhookSubscriptionRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `eventTypes` | array of string | yes |
| `status` | string (active, paused, disabled) | no |
| `url` | string (uri) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | WebhookSubscription |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/subscriptions/{id}/rotate-secret`

Operation: `rotateWebhookSecret`  
Tag: platform

The old secret stops signing immediately; the new one is returned once.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | New secret | WebhookSubscriptionCreated |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/website-inquiries`

Operation: `listWebsiteInquiries`  
Tag: platform

saas_admin or platform_admin only; role checked first. Submissions of the public website forms (contact, cloud SaaS, on-premise proposal, custom-build scoping, facility sign-up), newest first; status defaults to NEW.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (NEW, HANDLED) |
| `kind` | query | no | string (general_contact, cloud_saas, on_premise_perpetual, custom_enterprise, signup_request) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Submissions | WebsiteInquiryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/website-inquiries/{id}/handled`

Operation: `markWebsiteInquiryHandled`  
Tag: platform

saas_admin or platform_admin only; role checked first. Marks a submission handled (never deleted). 409 when already handled. Audited HANDLE_WEBSITE_INQUIRY.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Handled | WebsiteInquiry |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/workspace`

Operation: `getMyWorkspace`  
Tag: platform

Every staff login role (saas_admin, research_officer, admin, clinician, triage_nurse, pharmacist, pharmacy_assistant, cashier, lab_technician, radiographer, hr_payroll, accountant). The caller's workspace at a facility they may access: common services + the facility's enabled services, intersected with the caller's roles (screens, tabs, queues, home sections in order, quick actions). Hides only, never blocks: module flags and RBAC remain the enforcement of every endpoint. ETag; If-None-Match answers 304. No feature flag (kernel).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | yes | string |
| `If-None-Match` | header | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Workspace | Workspace |
| 304 | Not modified |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs`

Operation: `listCategoryExportJobs`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. Own jobs; admin and saas_admin see every job of facilities they can access. No payload.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CategoryExportJobPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/export-jobs`

Operation: `submitCategoryExportJob`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. Queues an asynchronous de-identified export (202). Refused with 409 PRIVACY_CONFIG_UNSET until the clinic sets its k-anonymity and small-cell thresholds, 409 STUDY_SALT_MISSING without a study salt, and 409 SOURCE_NOT_MODELLED / PRODUCER_NOT_WIRED for a category with no Java data source. Identified (raw PHI) export is not offered. Audited EXPORT_DATA.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CategoryExportJobRequest`

| Field | Type | Required |
|---|---|---|
| `domain` | string (all_combined, clinical_encounters, patients_cohort, pharmacy_dispensations) | yes |
| `exportCategory` | string (clinical_medicine_research, ai_machine_learning_training, drug_betterment_pharmacology, epidemiological_surveillance, health_economics_supply_chain) | yes |
| `facilityIds` | array of string | yes |
| `format` | string (json, csv, fhir) | no |
| `intendedUse` | string | yes |
| `irbProtocol` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Queued | CategoryExportJob |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs/privacy-config`

Operation: `getExportPrivacyConfig`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. 404 PRIVACY_CONFIG_UNSET while unset.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ExportPrivacyConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/export-jobs/privacy-config`

Operation: `setExportPrivacyConfig`  
Tag: export_jobs

Admin or saas_admin. Sets the clinic k-anonymity and small-cell thresholds (no defaults). Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | no | string |

Request body: `ExportPrivacyConfigRequest`

| Field | Type | Required |
|---|---|---|
| `kThreshold` | integer | yes |
| `maxRows` | integer or null | no |
| `smallCellThreshold` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | ExportPrivacyConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs/{id}`

Operation: `getCategoryExportJob`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. Status and privacy report; never the payload.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CategoryExportJob |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/export-jobs/{id}/cancellation`

Operation: `cancelCategoryExportJob`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. queued or running -> cancelled (requester, admin or saas_admin). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | CategoryExportJob |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs/{id}/download`

Operation: `downloadCategoryExport`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. Requester only, with a valid unexpired reference. Returns the de-identified payload as an attachment. Audited EXPORT_DATA.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `ref` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | The payload | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 410 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/export-jobs/{id}/download-links`

Operation: `issueCategoryExportDownloadLink`  
Tag: export_jobs

Roles: saas_admin, admin, clinician or research_officer (RESEARCH_DEID_EXPORT); more than one facility needs saas_admin or research_officer and an active licensing agreement for every facility. Requester only, succeeded jobs only. Issues a short-lived signed reference (EXPORT_HMAC_MASTER_SECRET; refused with 409 while it is unset or the shipped placeholder). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Reference | ExportDownloadLink |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 410 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
