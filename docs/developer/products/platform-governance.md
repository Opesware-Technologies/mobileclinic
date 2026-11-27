# Platform governance

Product slug: `platform-governance`. 173 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/budgeting-treasury-assets/catalogue-entries` | listBudgetingTreasuryAssetsCatalogueEntries |
| POST | `/api/v1/budgeting-treasury-assets/catalogue-entries` | createBudgetingTreasuryAssetsCatalogueEntry |
| GET | `/api/v1/budgeting-treasury-assets/records` | listBudgetingTreasuryAssetsRecords |
| POST | `/api/v1/budgeting-treasury-assets/records` | createBudgetingTreasuryAssetsRecord |
| GET | `/api/v1/budgeting-treasury-assets/records/{id}` | getBudgetingTreasuryAssetsRecord |
| PATCH | `/api/v1/budgeting-treasury-assets/records/{id}` | updateBudgetingTreasuryAssetsRecord |
| GET | `/api/v1/budgeting-treasury-assets/reports/counts` | getBudgetingTreasuryAssetsCounts |
| GET | `/api/v1/charity-donor-grants/catalogue-entries` | listCharityDonorGrantsCatalogueEntries |
| POST | `/api/v1/charity-donor-grants/catalogue-entries` | createCharityDonorGrantsCatalogueEntry |
| GET | `/api/v1/charity-donor-grants/records` | listCharityDonorGrantsRecords |
| POST | `/api/v1/charity-donor-grants/records` | createCharityDonorGrantsRecord |
| GET | `/api/v1/charity-donor-grants/records/{id}` | getCharityDonorGrantsRecord |
| PATCH | `/api/v1/charity-donor-grants/records/{id}` | updateCharityDonorGrantsRecord |
| GET | `/api/v1/charity-donor-grants/reports/counts` | getCharityDonorGrantsCounts |
| GET | `/api/v1/chart-tracking/charts` | listHimCharts |
| POST | `/api/v1/chart-tracking/charts` | registerHimChart |
| GET | `/api/v1/chart-tracking/charts/destruction-due` | listHimChartsDestructionDue |
| GET | `/api/v1/chart-tracking/charts/{id}` | getHimChart |
| POST | `/api/v1/chart-tracking/charts/{id}/check-in` | checkInHimChart |
| POST | `/api/v1/chart-tracking/charts/{id}/check-out` | checkOutHimChart |
| POST | `/api/v1/chart-tracking/charts/{id}/destruction` | destroyHimChart |
| GET | `/api/v1/chart-tracking/charts/{id}/movements` | listHimChartMovements |
| GET | `/api/v1/chart-tracking/retention-rules` | listHimRetentionRules |
| PUT | `/api/v1/chart-tracking/retention-rules/{recordClass}` | putHimRetentionRule |
| GET | `/api/v1/clinical-coding-cdi/catalogue-entries` | listClinicalCodingCdiCatalogueEntries |
| POST | `/api/v1/clinical-coding-cdi/catalogue-entries` | createClinicalCodingCdiCatalogueEntry |
| GET | `/api/v1/clinical-coding-cdi/records` | listClinicalCodingCdiRecords |
| POST | `/api/v1/clinical-coding-cdi/records` | createClinicalCodingCdiRecord |
| GET | `/api/v1/clinical-coding-cdi/records/{id}` | getClinicalCodingCdiRecord |
| PATCH | `/api/v1/clinical-coding-cdi/records/{id}` | updateClinicalCodingCdiRecord |
| GET | `/api/v1/clinical-coding-cdi/reports/counts` | getClinicalCodingCdiCounts |
| GET | `/api/v1/committees-policies/catalogue-entries` | listCommitteesPoliciesCatalogueEntries |
| POST | `/api/v1/committees-policies/catalogue-entries` | createCommitteesPoliciesCatalogueEntry |
| GET | `/api/v1/committees-policies/records` | listCommitteesPoliciesRecords |
| POST | `/api/v1/committees-policies/records` | createCommitteesPoliciesRecord |
| GET | `/api/v1/committees-policies/records/{id}` | getCommitteesPoliciesRecord |
| PATCH | `/api/v1/committees-policies/records/{id}` | updateCommitteesPoliciesRecord |
| GET | `/api/v1/committees-policies/reports/counts` | getCommitteesPoliciesCounts |
| GET | `/api/v1/data-master/catalogue-entries` | listDataMasterCatalogueEntries |
| POST | `/api/v1/data-master/catalogue-entries` | createDataMasterCatalogueEntry |
| GET | `/api/v1/data-master/records` | listDataMasterRecords |
| POST | `/api/v1/data-master/records` | createDataMasterRecord |
| GET | `/api/v1/data-master/records/{id}` | getDataMasterRecord |
| PATCH | `/api/v1/data-master/records/{id}` | updateDataMasterRecord |
| GET | `/api/v1/data-master/reports/counts` | getDataMasterCounts |
| GET | `/api/v1/document-services/catalogue-entries` | listDocumentServicesCatalogueEntries |
| POST | `/api/v1/document-services/catalogue-entries` | createDocumentServicesCatalogueEntry |
| GET | `/api/v1/document-services/records` | listDocumentServicesRecords |
| POST | `/api/v1/document-services/records` | createDocumentServicesRecord |
| GET | `/api/v1/document-services/records/{id}` | getDocumentServicesRecord |
| PATCH | `/api/v1/document-services/records/{id}` | updateDocumentServicesRecord |
| GET | `/api/v1/document-services/reports/counts` | getDocumentServicesCounts |
| GET | `/api/v1/document-verification/rendered-documents` | listRenderedDocuments |
| POST | `/api/v1/document-verification/rendered-documents` | issueRenderedDocument |
| GET | `/api/v1/document-verification/rendered-documents/{id}` | getRenderedDocument |
| POST | `/api/v1/document-verification/rendered-documents/{id}/revocation` | revokeRenderedDocument |
| POST | `/api/v1/document-verification/verifications` | verifyRenderedDocument |
| GET | `/api/v1/governance/access-reviews/attestations` | listAccessReviewAttestations |
| POST | `/api/v1/governance/access-reviews/attestations` | attestAccessReview |
| GET | `/api/v1/governance/access-reviews/report` | getAccessReviewReport |
| GET | `/api/v1/governance/actors/{actorId}/disclosures` | listActorChatDisclosures |
| GET | `/api/v1/governance/audit-log-entries` | listAuditLogEntries |
| POST | `/api/v1/governance/audit-log-entries/verifications` | verifyAuditLogChain |
| GET | `/api/v1/governance/audit-log-entries/{id}` | getAuditLogEntry |
| GET | `/api/v1/governance/audit/actors/{actorId}/activity` | getActorActivity |
| GET | `/api/v1/governance/audit/entities/{type}/{id}/activity` | getEntityActivity |
| GET | `/api/v1/governance/audit/settings` | getAuditSettings |
| PUT | `/api/v1/governance/audit/settings` | putAuditSettings |
| GET | `/api/v1/governance/change-requests` | listChangeRequests |
| POST | `/api/v1/governance/change-requests` | logChangeRequest |
| GET | `/api/v1/governance/change-requests/{id}` | getChangeRequest |
| POST | `/api/v1/governance/change-requests/{id}/transitions` | transitionChangeRequest |
| GET | `/api/v1/governance/disclosures` | listChatDisclosures |
| GET | `/api/v1/governance/document-branding` | getDocumentBranding |
| PUT | `/api/v1/governance/document-branding/{facilityId}` | putDocumentBranding |
| GET | `/api/v1/governance/document-templates` | listDocumentTemplates |
| POST | `/api/v1/governance/document-templates` | createDocumentTemplate |
| GET | `/api/v1/governance/document-templates/{id}` | getDocumentTemplate |
| PUT | `/api/v1/governance/document-templates/{id}` | updateDocumentTemplate |
| GET | `/api/v1/governance/document-templates/{id}/versions` | listDocumentTemplateVersions |
| GET | `/api/v1/governance/e-signatures` | listESignatures |
| POST | `/api/v1/governance/e-signatures` | signDocument |
| GET | `/api/v1/governance/e-signatures/chain-verification` | verifyESignatureChain |
| GET | `/api/v1/governance/e-signatures/{id}` | getESignature |
| GET | `/api/v1/governance/e-signatures/{id}/verification` | verifyESignature |
| GET | `/api/v1/governance/form-submissions/{id}` | getFormSubmission |
| GET | `/api/v1/governance/forms` | listForms |
| POST | `/api/v1/governance/forms` | createForm |
| GET | `/api/v1/governance/forms/{id}` | getForm |
| GET | `/api/v1/governance/forms/{id}/submissions` | listFormSubmissions |
| POST | `/api/v1/governance/forms/{id}/submissions` | submitForm |
| GET | `/api/v1/governance/forms/{id}/versions` | listFormVersions |
| POST | `/api/v1/governance/forms/{id}/versions` | reviseForm |
| GET | `/api/v1/governance/generated-documents` | listGeneratedDocuments |
| POST | `/api/v1/governance/generated-documents` | saveGeneratedDocument |
| GET | `/api/v1/governance/generated-documents/{id}` | getGeneratedDocument |
| POST | `/api/v1/governance/generated-documents/{id}/void` | voidGeneratedDocument |
| POST | `/api/v1/governance/migrations` | runGovernanceMigration |
| POST | `/api/v1/governance/migrations/audit-entries` | runAuditTrailMigration |
| POST | `/api/v1/governance/migrations/form-submissions` | runFormSubmissionMigration |
| GET | `/api/v1/governance/patients/{patientId}/disclosures` | listPatientChatDisclosures |
| GET | `/api/v1/governance/platform-audit-entries` | listPlatformAuditEntries |
| POST | `/api/v1/governance/platform-audit-entries/verifications` | verifyPlatformAuditChain |
| GET | `/api/v1/governance/platform-audit-entries/{id}` | getPlatformAuditEntry |
| GET | `/api/v1/governance/portal/patients/{patientId}/documents` | listMyPortalDocuments |
| POST | `/api/v1/governance/quality-capas/{capaId}/status` | updateQualityCapaStatus |
| GET | `/api/v1/governance/quality-incidents` | listQualityIncidents |
| POST | `/api/v1/governance/quality-incidents` | reportQualityIncident |
| GET | `/api/v1/governance/quality-incidents/{id}` | getQualityIncident |
| GET | `/api/v1/governance/quality-incidents/{id}/capas` | listQualityCapas |
| POST | `/api/v1/governance/quality-incidents/{id}/capas` | addQualityCapa |
| POST | `/api/v1/governance/quality-incidents/{id}/closure` | closeQualityIncident |
| POST | `/api/v1/governance/quality-incidents/{id}/investigation` | startQualityInvestigation |
| POST | `/api/v1/governance/quality-incidents/{id}/lessons` | shareQualityLessons |
| GET | `/api/v1/governance/quality-incidents/{id}/rca` | getQualityRca |
| PUT | `/api/v1/governance/quality-incidents/{id}/rca` | saveQualityRca |
| POST | `/api/v1/governance/quality-incidents/{id}/triage` | triageQualityIncident |
| GET | `/api/v1/governance/quality-severity-levels` | listQualitySeverityLevels |
| PUT | `/api/v1/governance/quality-severity-levels/{code}` | putQualitySeverityLevel |
| GET | `/api/v1/governance/terminology-concepts` | listTerminologyConcepts |
| POST | `/api/v1/governance/terminology-concepts` | addTerminologyConcept |
| GET | `/api/v1/governance/terminology-concepts/{id}` | getTerminologyConcept |
| POST | `/api/v1/governance/terminology-imports` | importTerminologyCodes |
| GET | `/api/v1/governance/terminology/code-systems` | listCodeSystems |
| POST | `/api/v1/governance/terminology/code-systems` | createCodeSystem |
| POST | `/api/v1/governance/terminology/code-systems/{id}/concepts` | addCatalogConcept |
| POST | `/api/v1/governance/terminology/code-systems/{id}/status` | setCodeSystemStatus |
| GET | `/api/v1/governance/terminology/concept-maps` | listConceptMaps |
| POST | `/api/v1/governance/terminology/concept-maps` | createConceptMap |
| GET | `/api/v1/governance/terminology/concept-maps/{id}/elements` | listConceptMapElements |
| POST | `/api/v1/governance/terminology/concept-maps/{id}/elements` | proposeConceptMapElement |
| POST | `/api/v1/governance/terminology/concept-maps/{id}/elements/{elementId}/decision` | decideConceptMapElement |
| GET | `/api/v1/governance/terminology/concepts/search` | searchCatalogConcepts |
| GET | `/api/v1/governance/workflow-rules` | listWorkflowRules |
| POST | `/api/v1/governance/workflow-rules` | registerWorkflowRule |
| GET | `/api/v1/governance/workflow-rules/{id}` | getWorkflowRule |
| POST | `/api/v1/governance/workflow-rules/{id}/toggle` | toggleWorkflowRule |
| GET | `/api/v1/health-information-mgmt/catalogue-entries` | listHealthInformationMgmtCatalogueEntries |
| POST | `/api/v1/health-information-mgmt/catalogue-entries` | createHealthInformationMgmtCatalogueEntry |
| GET | `/api/v1/health-information-mgmt/records` | listHealthInformationMgmtRecords |
| POST | `/api/v1/health-information-mgmt/records` | createHealthInformationMgmtRecord |
| GET | `/api/v1/health-information-mgmt/records/{id}` | getHealthInformationMgmtRecord |
| PATCH | `/api/v1/health-information-mgmt/records/{id}` | updateHealthInformationMgmtRecord |
| GET | `/api/v1/health-information-mgmt/reports/counts` | getHealthInformationMgmtCounts |
| GET | `/api/v1/master-data-items/items` | listMasterDataItem |
| POST | `/api/v1/master-data-items/items` | createMasterDataItem |
| GET | `/api/v1/master-data-items/items/{id}` | getMasterDataItem |
| POST | `/api/v1/master-data-items/items/{id}/approval` | approvalMasterDataItem |
| POST | `/api/v1/master-data-items/items/{id}/retirement` | retirementMasterDataItem |
| GET | `/api/v1/policy-control/policy-documents` | listPolicyDocuments |
| POST | `/api/v1/policy-control/policy-documents` | createPolicyDocument |
| GET | `/api/v1/policy-control/policy-documents/review-due` | listPolicyDocumentsReviewDue |
| GET | `/api/v1/policy-control/policy-documents/{id}` | getPolicyDocument |
| GET | `/api/v1/policy-control/policy-documents/{id}/acknowledgements` | listPolicyAcknowledgements |
| POST | `/api/v1/policy-control/policy-documents/{id}/acknowledgements` | acknowledgePolicyDocument |
| POST | `/api/v1/policy-control/policy-documents/{id}/publication` | publishPolicyDocument |
| POST | `/api/v1/policy-control/policy-documents/{id}/retirement` | retirePolicyDocument |
| POST | `/api/v1/policy-control/policy-documents/{id}/revision` | revisePolicyDocument |
| GET | `/api/v1/standards-pack/budgeting-treasury-assets/assessments` | listBudgetingTreasuryAssetsAssessments |
| POST | `/api/v1/standards-pack/budgeting-treasury-assets/assessments` | recordBudgetingTreasuryAssetsAssessment |
| GET | `/api/v1/standards-pack/budgeting-treasury-assets/assessments/{id}` | getBudgetingTreasuryAssetsAssessment |
| POST | `/api/v1/standards-pack/budgeting-treasury-assets/assessments/{id}/review` | reviewBudgetingTreasuryAssetsAssessment |
| GET | `/api/v1/standards-pack/budgeting-treasury-assets/standards` | listBudgetingTreasuryAssetsStandards |
| GET | `/api/v1/standards-pack/charity-donor-grants/assessments` | listCharityDonorGrantsAssessments |
| POST | `/api/v1/standards-pack/charity-donor-grants/assessments` | recordCharityDonorGrantsAssessment |
| GET | `/api/v1/standards-pack/charity-donor-grants/assessments/{id}` | getCharityDonorGrantsAssessment |
| POST | `/api/v1/standards-pack/charity-donor-grants/assessments/{id}/review` | reviewCharityDonorGrantsAssessment |
| GET | `/api/v1/standards-pack/charity-donor-grants/standards` | listCharityDonorGrantsStandards |
| GET | `/api/v1/standards-pack/clinical-coding-cdi/assessments` | listClinicalCodingCdiAssessments |
| POST | `/api/v1/standards-pack/clinical-coding-cdi/assessments` | recordClinicalCodingCdiAssessment |
| GET | `/api/v1/standards-pack/clinical-coding-cdi/assessments/{id}` | getClinicalCodingCdiAssessment |
| POST | `/api/v1/standards-pack/clinical-coding-cdi/assessments/{id}/review` | reviewClinicalCodingCdiAssessment |
| GET | `/api/v1/standards-pack/clinical-coding-cdi/standards` | listClinicalCodingCdiStandards |

### `GET /api/v1/budgeting-treasury-assets/catalogue-entries`

Operation: `listBudgetingTreasuryAssetsCatalogueEntries`  
Tag: budgeting_treasury_assets

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BudgetingTreasuryAssetsCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/budgeting-treasury-assets/catalogue-entries`

Operation: `createBudgetingTreasuryAssetsCatalogueEntry`  
Tag: budgeting_treasury_assets

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BudgetingTreasuryAssetsCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BudgetingTreasuryAssetsCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/budgeting-treasury-assets/records`

Operation: `listBudgetingTreasuryAssetsRecords`  
Tag: budgeting_treasury_assets

Blueprint module 56. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BudgetingTreasuryAssetsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/budgeting-treasury-assets/records`

Operation: `createBudgetingTreasuryAssetsRecord`  
Tag: budgeting_treasury_assets

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BudgetingTreasuryAssetsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BudgetingTreasuryAssetsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/budgeting-treasury-assets/records/{id}`

Operation: `getBudgetingTreasuryAssetsRecord`  
Tag: budgeting_treasury_assets

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BudgetingTreasuryAssetsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/budgeting-treasury-assets/records/{id}`

Operation: `updateBudgetingTreasuryAssetsRecord`  
Tag: budgeting_treasury_assets

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BudgetingTreasuryAssetsRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | BudgetingTreasuryAssetsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/budgeting-treasury-assets/reports/counts`

Operation: `getBudgetingTreasuryAssetsCounts`  
Tag: budgeting_treasury_assets

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | BudgetingTreasuryAssetsCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/charity-donor-grants/catalogue-entries`

Operation: `listCharityDonorGrantsCatalogueEntries`  
Tag: charity_donor_grants

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CharityDonorGrantsCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/charity-donor-grants/catalogue-entries`

Operation: `createCharityDonorGrantsCatalogueEntry`  
Tag: charity_donor_grants

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CharityDonorGrantsCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CharityDonorGrantsCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/charity-donor-grants/records`

Operation: `listCharityDonorGrantsRecords`  
Tag: charity_donor_grants

Blueprint module 57. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CharityDonorGrantsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/charity-donor-grants/records`

Operation: `createCharityDonorGrantsRecord`  
Tag: charity_donor_grants

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CharityDonorGrantsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CharityDonorGrantsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/charity-donor-grants/records/{id}`

Operation: `getCharityDonorGrantsRecord`  
Tag: charity_donor_grants

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CharityDonorGrantsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/charity-donor-grants/records/{id}`

Operation: `updateCharityDonorGrantsRecord`  
Tag: charity_donor_grants

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CharityDonorGrantsRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CharityDonorGrantsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/charity-donor-grants/reports/counts`

Operation: `getCharityDonorGrantsCounts`  
Tag: charity_donor_grants

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CharityDonorGrantsCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chart-tracking/charts`

Operation: `listHimCharts`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (filed, checked_out, destroyed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HimChartPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chart-tracking/charts`

Operation: `registerHimChart`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Registers a chart; the retention due date is closure + the configured years (refused when the class has no active rule).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HimChartRegisterRequest`

| Field | Type | Required |
|---|---|---|
| `closedOn` | string (date) | yes |
| `facilityId` | string | yes |
| `location` | string | yes |
| `patientId` | string | yes |
| `recordClass` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HimChart |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chart-tracking/charts/destruction-due`

Operation: `listHimChartsDestructionDue`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Filed charts past their retention due date (asOf default today, UTC); admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimChartList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chart-tracking/charts/{id}`

Operation: `getHimChart`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimChart |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chart-tracking/charts/{id}/check-in`

Operation: `checkInHimChart`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. checked_out -> filed at the stated location.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `HimCheckInRequest`

| Field | Type | Required |
|---|---|---|
| `location` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimChart |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chart-tracking/charts/{id}/check-out`

Operation: `checkOutHimChart`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. filed -> checked_out.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `HimCheckOutRequest`

| Field | Type | Required |
|---|---|---|
| `borrower` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimChart |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chart-tracking/charts/{id}/destruction`

Operation: `destroyHimChart`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Only after the retention due date; needs the authorising person and certificate reference.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `HimDestroyRequest`

| Field | Type | Required |
|---|---|---|
| `authorisedBy` | string | yes |
| `certificateRef` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Destroyed | HimChart |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chart-tracking/charts/{id}/movements`

Operation: `listHimChartMovements`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Insert-only movement log.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimMovementList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chart-tracking/retention-rules`

Operation: `listHimRetentionRules`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. The clinic's retention schedule (ships empty).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HimRetentionRuleList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/chart-tracking/retention-rules/{recordClass}`

Operation: `putHimRetentionRule`  
Tag: health_information_mgmt

Flag api.health_information_mgmt (default OFF => 404). Admin configures and destroys; admin, clinician and triage_nurse track charts (placeholder roles). Verification required against ISO 15489-1:2016. Create (no If-Match) or replace (If-Match = current version) a rule; versioned and audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `recordClass` | path | yes | string |
| `If-Match` | header | no | integer (int64) |

Request body: `HimRetentionRuleRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `authorityRef` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string | yes |
| `retentionYears` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | HimRetentionRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-coding-cdi/catalogue-entries`

Operation: `listClinicalCodingCdiCatalogueEntries`  
Tag: clinical_coding_cdi

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalCodingCdiCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-coding-cdi/catalogue-entries`

Operation: `createClinicalCodingCdiCatalogueEntry`  
Tag: clinical_coding_cdi

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalCodingCdiCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalCodingCdiCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-coding-cdi/records`

Operation: `listClinicalCodingCdiRecords`  
Tag: clinical_coding_cdi

Blueprint module 54. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalCodingCdiRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-coding-cdi/records`

Operation: `createClinicalCodingCdiRecord`  
Tag: clinical_coding_cdi

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalCodingCdiRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalCodingCdiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-coding-cdi/records/{id}`

Operation: `getClinicalCodingCdiRecord`  
Tag: clinical_coding_cdi

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalCodingCdiRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/clinical-coding-cdi/records/{id}`

Operation: `updateClinicalCodingCdiRecord`  
Tag: clinical_coding_cdi

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalCodingCdiRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalCodingCdiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-coding-cdi/reports/counts`

Operation: `getClinicalCodingCdiCounts`  
Tag: clinical_coding_cdi

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicalCodingCdiCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/committees-policies/catalogue-entries`

Operation: `listCommitteesPoliciesCatalogueEntries`  
Tag: committees_policies

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CommitteesPoliciesCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/committees-policies/catalogue-entries`

Operation: `createCommitteesPoliciesCatalogueEntry`  
Tag: committees_policies

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CommitteesPoliciesCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CommitteesPoliciesCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/committees-policies/records`

Operation: `listCommitteesPoliciesRecords`  
Tag: committees_policies

Blueprint module 77. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (committee_minutes, policy_sop_approval) |
| `status` | query | no | string (recorded, draft, review, approved, published) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CommitteesPoliciesRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/committees-policies/records`

Operation: `createCommitteesPoliciesRecord`  
Tag: committees_policies

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CommitteesPoliciesRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (committee_minutes, policy_sop_approval) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CommitteesPoliciesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/committees-policies/records/{id}`

Operation: `getCommitteesPoliciesRecord`  
Tag: committees_policies

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CommitteesPoliciesRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/committees-policies/records/{id}`

Operation: `updateCommitteesPoliciesRecord`  
Tag: committees_policies

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CommitteesPoliciesRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded, draft, review, approved, published) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CommitteesPoliciesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/committees-policies/reports/counts`

Operation: `getCommitteesPoliciesCounts`  
Tag: committees_policies

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CommitteesPoliciesCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/data-master/catalogue-entries`

Operation: `listDataMasterCatalogueEntries`  
Tag: data_master

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DataMasterCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/data-master/catalogue-entries`

Operation: `createDataMasterCatalogueEntry`  
Tag: data_master

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DataMasterCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DataMasterCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/data-master/records`

Operation: `listDataMasterRecords`  
Tag: data_master

Blueprint module 83. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DataMasterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/data-master/records`

Operation: `createDataMasterRecord`  
Tag: data_master

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DataMasterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DataMasterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/data-master/records/{id}`

Operation: `getDataMasterRecord`  
Tag: data_master

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DataMasterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/data-master/records/{id}`

Operation: `updateDataMasterRecord`  
Tag: data_master

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DataMasterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DataMasterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/data-master/reports/counts`

Operation: `getDataMasterCounts`  
Tag: data_master

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | DataMasterCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-services/catalogue-entries`

Operation: `listDocumentServicesCatalogueEntries`  
Tag: document_services

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DocumentServicesCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/document-services/catalogue-entries`

Operation: `createDocumentServicesCatalogueEntry`  
Tag: document_services

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DocumentServicesCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DocumentServicesCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-services/records`

Operation: `listDocumentServicesRecords`  
Tag: document_services

Blueprint module 93. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DocumentServicesRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/document-services/records`

Operation: `createDocumentServicesRecord`  
Tag: document_services

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DocumentServicesRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DocumentServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-services/records/{id}`

Operation: `getDocumentServicesRecord`  
Tag: document_services

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DocumentServicesRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/document-services/records/{id}`

Operation: `updateDocumentServicesRecord`  
Tag: document_services

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DocumentServicesRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DocumentServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-services/reports/counts`

Operation: `getDocumentServicesCounts`  
Tag: document_services

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | DocumentServicesCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-verification/rendered-documents`

Operation: `listRenderedDocuments`  
Tag: document_services

Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | IssuedDocumentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/document-verification/rendered-documents`

Operation: `issueRenderedDocument`  
Tag: document_services

Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. Renders the clinic's template with the values (a missing value is a 400) and issues a verification code.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `IssuedDocumentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `kind` | string | yes |
| `templateRef` | string | yes |
| `templateText` | string | yes |
| `values` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | IssuedDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/document-verification/rendered-documents/{id}`

Operation: `getRenderedDocument`  
Tag: document_services

Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | IssuedDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/document-verification/rendered-documents/{id}/revocation`

Operation: `revokeRenderedDocument`  
Tag: document_services

Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. Revokes; never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `IssuedDocumentRevokeRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | IssuedDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/document-verification/verifications`

Operation: `verifyRenderedDocument`  
Tag: document_services

Flag api.document_services (default OFF => 404). Admin and clinician issue, admin revokes, every staff desk verifies (placeholder roles). Verification required against NIST FIPS 180-4 / ISO/IEC 18004:2015. Checks a code (and optionally the content digest) in the caller's tenant; every attempt is logged; the text is never returned.

Request body: `DocumentVerificationRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `contentSha256` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | DocumentVerification |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/access-reviews/attestations`

Operation: `listAccessReviewAttestations`  
Tag: access_review

Standard: ISO/IEC 27001:2022 Annex A control 5.18 (access rights) and ISO/IEC 27002:2022 5.18. Admin only. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AccessReviewAttestationPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/access-reviews/attestations`

Operation: `attestAccessReview`  
Tag: access_review

Standard: ISO/IEC 27001:2022 Annex A control 5.18 (access rights) and ISO/IEC 27002:2022 5.18. Admin only. Reviewer attestation freezing the SHA-256 of the report seen; 409 when assignments changed since. Append-only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AccessReviewAttestationRequest`

| Field | Type | Required |
|---|---|---|
| `comment` | string or null | no |
| `decision` | string (approved, changes_required) | yes |
| `reportHash` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Attested | AccessReviewAttestation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/access-reviews/report`

Operation: `getAccessReviewReport`  
Tag: access_review

Standard: ISO/IEC 27001:2022 Annex A control 5.18 (access rights) and ISO/IEC 27002:2022 5.18. Admin only. Read-only: who holds which role and which permissions it grants (current state of the append-only assignment history). format=csv exports RFC 4180 CSV (formula-injection safe) as text/csv.

| Parameter | In | Required | Type |
|---|---|---|---|
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/actors/{actorId}/disclosures`

Operation: `listActorChatDisclosures`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. Health Chat disclosure log: whose data was shared with whom, when, why, and whether the purpose was resolved. Caller's facilities only. Actor = discloser or recipient.

| Parameter | In | Required | Type |
|---|---|---|---|
| `actorId` | path | yes | string |
| `patientId` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `purpose` | query | no | string |
| `status` | query | no | string (open, resolved, not_needed) |
| `format` | query | no | string (json, csv) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (JSON) or CSV export (audited EXPORT_DATA) | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit-log-entries`

Operation: `listAuditLogEntries`  
Tag: governance

Append-only trail, newest first; admin only (placeholder). Read-only: entries are written by the services, never over HTTP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `action` | query | no | string (LOGIN, LOGOUT, CREATE_PATIENT, UPDATE_PATIENT, DELETE_PATIENT, GENERATE_DOCUMENT, CREATE_ENCOUNTER, CREATE_TRIAGE, EXPORT_DATA, IMPORT_DATA, UPDATE_SYSTEM_CONFIG, RESTOCK_INVENTORY, DISPENSE_INVENTORY, VERIFY_INSURANCE, ENROLL_INSURANCE, BOOK_RESOURCE, CREATE_SHIFT, CREATE_LAB_ORDER, UPDATE_LAB_ORDER, DELETE_LAB_ORDER, CREATE_INVOICE, RECORD_PAYMENT, UPDATE_FACILITY, CREATE_STAFF, UPDATE_STAFF, DELETE_STAFF, UPDATE_TARIFF, UPDATE_RBAC, CREATE_TENANT, UPDATE_TENANT, DELETE_TENANT, IMPERSONATE_TENANT, ISSUE_PRISE_EN_CHARGE, CREATE_PAYER_CONVENTION, OPEN_CASHIER_SHIFT, CLOSE_CASHIER_SHIFT, GENERATE_PAYSLIP, DECLARE_CNPS_DIPE, CREATE_FORM_VERSION, SUBMIT_VERSIONED_FORM, UPDATE_WORKFLOW_RULE, ADD_TERMINOLOGY_CONCEPT, DISPATCH_NOTIFICATION_TEMPLATE, CREATE_CHANGE_REQUEST, RETRY_SYNC_OPERATION, DISCARD_SYNC_OPERATION, SUBMIT_PAYSLIP, APPROVE_PAYSLIP, REJECT_PAYSLIP, PAY_PAYSLIP, FACILITY_PROVISIONED, CONFIG_UPDATED, ADMIN_LOGIN, SUBSCRIPTION_CHANGE, STATUS_TOGGLED, CLINICAL_ACCESS, SCHEMA_MIGRATION, DISPENSATION_AUDIT) |
| `status` | query | no | string (success, failure) |
| `actorId` | query | no | string |
| `entityId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AuditEntryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/audit-log-entries/verifications`

Operation: `verifyAuditLogChain`  
Tag: governance

Read-only despite POST (no state is written, no Idempotency-Key needed): recomputes every hash link of the chain; admin only (placeholder). Tenant chain needs access to every facility.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | AuditChainVerification |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit-log-entries/{id}`

Operation: `getAuditLogEntry`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AuditEntry |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit/actors/{actorId}/activity`

Operation: `getActorActivity`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. Everything one actor did or viewed (audit trail + sensitive-read log), newest first, caller's facilities only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `actorId` | path | yes | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `action` | query | no | string |
| `source` | query | no | string (all, audit, read) |
| `format` | query | no | string (json, csv) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (JSON) or CSV export | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit/entities/{type}/{id}/activity`

Operation: `getEntityActivity`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. One entity's timeline merging the hash-chained audit trail and the sensitive-read log, newest first. type patient also matches reads of the patient's records. Caller's facilities only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `type` | path | yes | string |
| `id` | path | yes | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `action` | query | no | string |
| `source` | query | no | string (all, audit, read) |
| `format` | query | no | string (json, csv) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (JSON) or CSV export | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit/settings`

Operation: `getAuditSettings`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. ETag = version.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | AuditSettings |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/governance/audit/settings`

Operation: `putAuditSettings`  
Tag: governance

Roles: admin. If-Match. Audited (before/after).

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `AuditSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `patientAccessLogVisible` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | AuditSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/change-requests`

Operation: `listChangeRequests`  
Tag: governance

Admin or platform staff.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, pending_approval, approved_deployed, rolled_back) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChangeRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/change-requests`

Operation: `logChangeRequest`  
Tag: governance

Admin only. Starts as draft or pending_approval; deployedAt is set only on approval (TypeScript stamped it at creation).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChangeRequestRequest`

| Field | Type | Required |
|---|---|---|
| `additiveOnlyVerified` | boolean | no |
| `backupSnapshotId` | string or null | no |
| `featureFlagKey` | string or null | no |
| `modulesAffected` | array of integer | no |
| `pilotTenantId` | string or null | no |
| `rollbackPlan` | string | yes |
| `submit` | boolean | no |
| `title` | string | yes |
| `waveOrPhase` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Logged | ChangeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/change-requests/{id}`

Operation: `getChangeRequest`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChangeRequest |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/change-requests/{id}/transitions`

Operation: `transitionChangeRequest`  
Tag: governance

draft -> pending_approval -> approved_deployed (the approver must differ from the requester and additive-only must be verified) -> rolled_back. No other move.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ChangeRequestTransition`

| Field | Type | Required |
|---|---|---|
| `status` | string (pending_approval, approved_deployed, rolled_back) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | ChangeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/disclosures`

Operation: `listChatDisclosures`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. Health Chat disclosure log: whose data was shared with whom, when, why, and whether the purpose was resolved. Caller's facilities only. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `practitionerId` | query | no | string |
| `patientId` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `purpose` | query | no | string |
| `status` | query | no | string (open, resolved, not_needed) |
| `format` | query | no | string (json, csv) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (JSON) or CSV export (audited EXPORT_DATA) | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/document-branding`

Operation: `getDocumentBranding`  
Tag: governance

Effective letterhead: facility row over organisation row ('*') over the tenant / facility record names. Any staff role.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DocumentBranding |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/governance/document-branding/{facilityId}`

Operation: `putDocumentBranding`  
Tag: governance

Admin only. facilityId '*' is the organisation default. If-Match: 0 creates, otherwise the current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `DocumentBrandingRequest`

| Field | Type | Required |
|---|---|---|
| `address` | string or null | no |
| `email` | string or null | no |
| `facilityName` | string or null | no |
| `logoDataUrl` | string or null | no |
| `organisationName` | string or null | no |
| `phone` | string or null | no |
| `registrationId` | string or null | no |
| `taxId` | string or null | no |
| `watermarkText` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | DocumentBranding |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/document-templates`

Operation: `listDocumentTemplates`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DocumentTemplatePage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/document-templates`

Operation: `createDocumentTemplate`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `DocumentTemplate`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DocumentTemplate |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/document-templates/{id}`

Operation: `getDocumentTemplate`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DocumentTemplate |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/governance/document-templates/{id}`

Operation: `updateDocumentTemplate`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `DocumentTemplate`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DocumentTemplate |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/document-templates/{id}/versions`

Operation: `listDocumentTemplateVersions`  
Tag: governance

Immutable version history of a document template, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | object |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/e-signatures`

Operation: `listESignatures`  
Tag: e_signature

Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. Append-only; newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `documentRef` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ESignaturePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/e-signatures`

Operation: `signDocument`  
Tag: e_signature

Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. Appends a signature record to the tenant hash chain. There is no update or delete.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ESignatureRequest`

| Field | Type | Required |
|---|---|---|
| `consentElectronic` | boolean | yes |
| `documentHash` | string | yes |
| `documentRef` | string | yes |
| `documentType` | string | yes |
| `intentText` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Signed | ESignature |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/e-signatures/chain-verification`

Operation: `verifyESignatureChain`  
Tag: e_signature

Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. Recomputes the whole hash chain.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ESignatureChainVerification |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/e-signatures/{id}`

Operation: `getESignature`  
Tag: e_signature

Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ESignature |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/e-signatures/{id}/verification`

Operation: `verifyESignature`  
Tag: e_signature

Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution), UETA s.2(8), s.5, s.9; eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4. Admin or clinician. Recomputes the record hash, checks the chain link and optionally that a presented document hash equals the signed one.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `documentHash` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ESignatureVerification |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/form-submissions/{id}`

Operation: `getFormSubmission`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FormSubmission |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms`

Operation: `listForms`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, published, archived) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms`

Operation: `createForm`  
Tag: governance

Admin only. Publishes version 1.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FormRequest`

| Field | Type | Required |
|---|---|---|
| `blueprintSection` | string | yes |
| `changelogNote` | string or null | no |
| `fields` | array of FormField | yes |
| `formCode` | string | yes |
| `moduleNumber` | integer | yes |
| `titleEn` | string | yes |
| `titleFr` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Published | Form |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}`

Operation: `getForm`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Current version | Form |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}/submissions`

Operation: `listFormSubmissions`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FormSubmissionPage |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms/{id}/submissions`

Operation: `submitForm`  
Tag: governance

CLINICAL-RISK. Clinician or admin. Values are validated against the form and sealed with a SHA-256 hash; submissions are never edited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FormSubmissionRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |
| `values` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sealed | FormSubmission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}/versions`

Operation: `listFormVersions`  
Tag: governance

Every version, oldest first; versions are immutable. The cursor is the last version number seen.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Versions | FormVersionList |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms/{id}/versions`

Operation: `reviseForm`  
Tag: governance

Admin only. Releases the next version (the form code is fixed); earlier submissions stay locked to their version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `FormRequest`

| Field | Type | Required |
|---|---|---|
| `blueprintSection` | string | yes |
| `changelogNote` | string or null | no |
| `fields` | array of FormField | yes |
| `formCode` | string | yes |
| `moduleNumber` | integer | yes |
| `titleEn` | string | yes |
| `titleFr` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Released | Form |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/generated-documents`

Operation: `listGeneratedDocuments`  
Tag: governance

Newest first; voided documents only with includeVoided=true.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `includeVoided` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | GeneratedDocumentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/generated-documents`

Operation: `saveGeneratedDocument`  
Tag: governance

Audited as GENERATE_DOCUMENT. Patient name and facility come from the patient record.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GeneratedDocumentRequest`

| Field | Type | Required |
|---|---|---|
| `clinicianName` | string | yes |
| `contentData` | object | yes |
| `facilityId` | string or null | no |
| `facilityName` | string | yes |
| `issuedDate` | string | yes |
| `minSanteId` | string or null | no |
| `nationalHealthId` | string or null | no |
| `patientId` | string or null | no |
| `templateType` | string (medical_certificate, lab_referral, immunization_record, counter_referral, epidemic_notification, birth_notification, death_certificate, surgical_consent, admission_form, discharge_summary, prescription_official, anc_followup_detailed, lab_results_report, radiology_report, treatment_sheet, consultation_form, inventory_requisition, staff_schedule_official, invoice, payment_receipt, credit_note, refund_note, salary_payslip, payroll_summary, insurance_claim, referral_letter, sick_leave_certificate, consent_form) | yes |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Saved | GeneratedDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/generated-documents/{id}`

Operation: `getGeneratedDocument`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | GeneratedDocument |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/generated-documents/{id}/void`

Operation: `voidGeneratedDocument`  
Tag: governance

The TypeScript delete, as a void (D593): the document is kept with voidedAt/voidedBy/voidReason for retention. 409 if already voided or stale.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `GeneratedDocumentVoidRequest`

| Field | Type | Required |
|---|---|---|
| `expectedVersion` | integer (int64) | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Voided | GeneratedDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/migrations`

Operation: `runGovernanceMigration`  
Tag: governance

Admin only. All form versions kept under legacy numbers; a legacy 'approved_deployed' change request is imported as draft with a warning.

Request body: `GovernanceMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/migrations/audit-entries`

Operation: `runAuditTrailMigration`  
Tag: governance

Admin only; flag api.governance. Each chain is appended in legacy timestamp order (stable by id) through the server's chain-append path: the server computes sequence and SHA-256 hashes; legacy time, actor (legacy:<id> + display name), ip and id are kept and hashed. Existing legacy ids are skipped. Unknown action/status values are rejected. globalAuditLogs: only entries whose facilityId is the importing facility, and only for a caller who also holds saas_admin; other entries are rejected ('platform-wide audit entries have no tenant home'). Rejection reasons never echo details text.

Request body: `AuditMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/migrations/form-submissions`

Operation: `runFormSubmissionMigration`  
Tag: governance

Admin only; flag api.governance. Idempotent (existing ids skipped, never overwritten). Each submission's seal is re-computed with the server algorithm; a record whose legacy verificationHash differs is rejected ('seal mismatch') and never re-sealed. The locked form version must exist; patients resolve through patient_access only.

Request body: `FormSubmissionMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/patients/{patientId}/disclosures`

Operation: `listPatientChatDisclosures`  
Tag: governance

Roles: admin, auditor (checked first). Flag api.governance. Health Chat disclosure log: whose data was shared with whom, when, why, and whether the purpose was resolved. Caller's facilities only. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `practitionerId` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `purpose` | query | no | string |
| `status` | query | no | string (open, resolved, not_needed) |
| `format` | query | no | string (json, csv) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (JSON) or CSV export (audited EXPORT_DATA) | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/platform-audit-entries`

Operation: `listPlatformAuditEntries`  
Tag: governance

Append-only trail, newest first; saas_admin only (placeholder). Read-only: entries are written by the services, never over HTTP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `action` | query | no | string (LOGIN, LOGOUT, CREATE_PATIENT, UPDATE_PATIENT, DELETE_PATIENT, GENERATE_DOCUMENT, CREATE_ENCOUNTER, CREATE_TRIAGE, EXPORT_DATA, IMPORT_DATA, UPDATE_SYSTEM_CONFIG, RESTOCK_INVENTORY, DISPENSE_INVENTORY, VERIFY_INSURANCE, ENROLL_INSURANCE, BOOK_RESOURCE, CREATE_SHIFT, CREATE_LAB_ORDER, UPDATE_LAB_ORDER, DELETE_LAB_ORDER, CREATE_INVOICE, RECORD_PAYMENT, UPDATE_FACILITY, CREATE_STAFF, UPDATE_STAFF, DELETE_STAFF, UPDATE_TARIFF, UPDATE_RBAC, CREATE_TENANT, UPDATE_TENANT, DELETE_TENANT, IMPERSONATE_TENANT, ISSUE_PRISE_EN_CHARGE, CREATE_PAYER_CONVENTION, OPEN_CASHIER_SHIFT, CLOSE_CASHIER_SHIFT, GENERATE_PAYSLIP, DECLARE_CNPS_DIPE, CREATE_FORM_VERSION, SUBMIT_VERSIONED_FORM, UPDATE_WORKFLOW_RULE, ADD_TERMINOLOGY_CONCEPT, DISPATCH_NOTIFICATION_TEMPLATE, CREATE_CHANGE_REQUEST, RETRY_SYNC_OPERATION, DISCARD_SYNC_OPERATION, SUBMIT_PAYSLIP, APPROVE_PAYSLIP, REJECT_PAYSLIP, PAY_PAYSLIP, FACILITY_PROVISIONED, CONFIG_UPDATED, ADMIN_LOGIN, SUBSCRIPTION_CHANGE, STATUS_TOGGLED, CLINICAL_ACCESS, SCHEMA_MIGRATION, DISPENSATION_AUDIT) |
| `status` | query | no | string (success, failure) |
| `actorId` | query | no | string |
| `entityId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AuditEntryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/platform-audit-entries/verifications`

Operation: `verifyPlatformAuditChain`  
Tag: governance

Read-only despite POST (no state is written, no Idempotency-Key needed): recomputes every hash link of the chain; saas_admin only (placeholder). Tenant chain needs access to every facility.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | AuditChainVerification |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/platform-audit-entries/{id}`

Operation: `getPlatformAuditEntry`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AuditEntry |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/portal/patients/{patientId}/documents`

Operation: `listMyPortalDocuments`  
Tag: governance

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Non-voided generated documents with their verification code. Flag api.governance.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalDocumentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-capas/{capaId}/status`

Operation: `updateQualityCapaStatus`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). open -> in_progress -> done; cancel allowed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `capaId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `QualityCapaStatusRequest`

| Field | Type | Required |
|---|---|---|
| `completionNote` | string or null | no |
| `status` | string (open, in_progress, done, cancelled) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualityCapa |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/quality-incidents`

Operation: `listQualityIncidents`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (reported, triaged, investigating, actions, closed) |
| `type` | query | no | string (adverse_event, near_miss, medication_error, other) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | QualityIncidentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents`

Operation: `reportQualityIncident`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Anonymous reports store no reporter.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `QualityReportRequest`

| Field | Type | Required |
|---|---|---|
| `anonymous` | boolean | no |
| `description` | string | yes |
| `facilityId` | string | yes |
| `location` | string or null | no |
| `occurredAt` | string (date-time) | yes |
| `patientId` | string or null | no |
| `type` | string (adverse_event, near_miss, medication_error, other) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/quality-incidents/{id}`

Operation: `getQualityIncident`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/quality-incidents/{id}/capas`

Operation: `listQualityCapas`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualityCapaList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents/{id}/capas`

Operation: `addQualityCapa`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Moves investigating -> actions.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `QualityCapaRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string | yes |
| `dueDate` | string (date) | yes |
| `kind` | string (corrective, preventive) | yes |
| `ownerId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | QualityCapa |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents/{id}/closure`

Operation: `closeQualityIncident`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Needs every action finished, and an RCA when the level requires it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `QualityCloseRequest`

| Field | Type | Required |
|---|---|---|
| `closureSummary` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Closed | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents/{id}/investigation`

Operation: `startQualityInvestigation`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). triaged -> investigating.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents/{id}/lessons`

Operation: `shareQualityLessons`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). After closure, once.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `QualityLessonsRequest`

| Field | Type | Required |
|---|---|---|
| `lessons` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Shared | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/quality-incidents/{id}/rca`

Operation: `getQualityRca`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualityRca |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/governance/quality-incidents/{id}/rca`

Operation: `saveQualityRca`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). While investigating or in actions.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `QualityRcaRequest`

| Field | Type | Required |
|---|---|---|
| `findings` | string | yes |
| `method` | string or null | no |
| `rootCauses` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | QualityRca |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/quality-incidents/{id}/triage`

Operation: `triageQualityIncident`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Needs a configured, active severity level.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `QualityTriageRequest`

| Field | Type | Required |
|---|---|---|
| `severityCode` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Triaged | QualityIncident |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/quality-severity-levels`

Operation: `listQualitySeverityLevels`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). The clinic's configured severity scale (ships empty).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QualitySeverityLevelList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/governance/quality-severity-levels/{code}`

Operation: `putQualitySeverityLevel`  
Tag: governance

Flag api.quality_incidents (default OFF => 404). Report: any staff desk; everything else admin only (placeholders). Create (no If-Match) or replace (If-Match = current version) a level; versioned and audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |
| `If-Match` | header | no | integer (int64) |

Request body: `QualitySeverityLevelRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `labelEn` | string | yes |
| `labelFr` | string | yes |
| `rank` | integer | yes |
| `requiresRca` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | QualitySeverityLevel |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology-concepts`

Operation: `listTerminologyConcepts`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `domain` | query | no | string (diagnosis, laboratory, medication, procedure) |
| `system` | query | no | string (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC, CENAME-EML) |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TerminologyConceptPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology-concepts`

Operation: `addTerminologyConcept`  
Tag: governance

Admin only. A code is unique within its system.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TerminologyConceptRequest`

| Field | Type | Required |
|---|---|---|
| `displayEn` | string | yes |
| `displayFr` | string | yes |
| `domain` | string (diagnosis, laboratory, medication, procedure) | yes |
| `mappings` | array of TerminologyMapping | no |
| `minsanteCategory` | string | yes |
| `primaryCode` | string | yes |
| `primarySystem` | string (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC, CENAME-EML) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | TerminologyConcept |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology-concepts/{id}`

Operation: `getTerminologyConcept`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TerminologyConcept |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology-imports`

Operation: `importTerminologyCodes`  
Tag: governance

Admin only; flag api.governance. Generic importer for an owner-supplied code-system file (ICD-10, LOINC, ATC...). Existing codes are skipped, invalid rows are reported by row number, dryRun writes nothing.

Request body: `TerminologyImportRequest`

| Field | Type | Required |
|---|---|---|
| `codeColumn` | string | yes |
| `codeSystem` | string (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC, CENAME-EML) | yes |
| `csv` | string | yes |
| `delimiter` | string | no |
| `displayEnColumn` | string | yes |
| `displayFrColumn` | string or null | no |
| `displayFrFallsBackToEn` | boolean | no |
| `domain` | string (diagnosis, laboratory, medication, procedure) | yes |
| `dryRun` | boolean | no |
| `minsanteCategory` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Import result | TerminologyImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology/code-systems`

Operation: `listCodeSystems`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CodeSystemList |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/code-systems`

Operation: `createCodeSystem`  
Tag: governance

Admin only. Registers a code system (name, uri, version) as draft; no licensed content is shipped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CodeSystemRequest`

| Field | Type | Required |
|---|---|---|
| `name` | string | yes |
| `uri` | string | yes |
| `version` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CodeSystem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/code-systems/{id}/concepts`

Operation: `addCatalogConcept`  
Tag: governance

Admin only. Adds a tenant-supplied concept.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CatalogConceptRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `display` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | CatalogConcept |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/code-systems/{id}/status`

Operation: `setCodeSystemStatus`  
Tag: governance

Admin only. draft to active to retired; If-Match carries rowVersion.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CodeSystemStatusRequest`

| Field | Type | Required |
|---|---|---|
| `status` | string (active, retired) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CodeSystem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology/concept-maps`

Operation: `listConceptMaps`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | ConceptMapList |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/concept-maps`

Operation: `createConceptMap`  
Tag: governance

Admin only. Creates the next version of a named map.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ConceptMapRequest`

| Field | Type | Required |
|---|---|---|
| `name` | string | yes |
| `sourceSystemId` | string | yes |
| `targetSystemId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ConceptMap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology/concept-maps/{id}/elements`

Operation: `listConceptMapElements`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | ConceptMapElementList |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/concept-maps/{id}/elements`

Operation: `proposeConceptMapElement`  
Tag: governance

Maker: proposes source to target as a draft.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ConceptMapElementRequest`

| Field | Type | Required |
|---|---|---|
| `sourceCode` | string | yes |
| `targetCode` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Proposed | ConceptMapElement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology/concept-maps/{id}/elements/{elementId}/decision`

Operation: `decideConceptMapElement`  
Tag: governance

Checker (not the maker): approve or reject; a rejection needs a note. Decided rows are final.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `elementId` | path | yes | string |

Request body: `ConceptMapDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `approve` | boolean | yes |
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided | ConceptMapElement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology/concepts/search`

Operation: `searchCatalogConcepts`  
Tag: governance

Case-insensitive prefix search on code or display, tenant-scoped; at most 50 results.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | yes | string |
| `systemId` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Items | CatalogConceptList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/workflow-rules`

Operation: `listWorkflowRules`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `enabled` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WorkflowRulePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/workflow-rules`

Operation: `registerWorkflowRule`  
Tag: governance

Admin only. Registry entry: no engine evaluates the condition or runs the action.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `WorkflowRuleRequest`

| Field | Type | Required |
|---|---|---|
| `actionTarget` | string | yes |
| `actionType` | string | yes |
| `conditionExpression` | string | yes |
| `isEnabled` | boolean | no |
| `moduleNumber` | integer | yes |
| `nameEn` | string | yes |
| `nameFr` | string | yes |
| `ruleCode` | string | yes |
| `triggerEvent` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | WorkflowRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/workflow-rules/{id}`

Operation: `getWorkflowRule`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WorkflowRule |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/workflow-rules/{id}/toggle`

Operation: `toggleWorkflowRule`  
Tag: governance

Admin only. Flips isEnabled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Toggled | WorkflowRule |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/health-information-mgmt/catalogue-entries`

Operation: `listHealthInformationMgmtCatalogueEntries`  
Tag: health_information_mgmt

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HealthInformationMgmtCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/health-information-mgmt/catalogue-entries`

Operation: `createHealthInformationMgmtCatalogueEntry`  
Tag: health_information_mgmt

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HealthInformationMgmtCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HealthInformationMgmtCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/health-information-mgmt/records`

Operation: `listHealthInformationMgmtRecords`  
Tag: health_information_mgmt

Blueprint module 79. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (record_request_chart_tracer, record_amendment_request, completeness_audit, retention_destruction_certificate) |
| `status` | query | no | string (requested, tracked_out, tracked_in, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HealthInformationMgmtRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/health-information-mgmt/records`

Operation: `createHealthInformationMgmtRecord`  
Tag: health_information_mgmt

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HealthInformationMgmtRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (record_request_chart_tracer, record_amendment_request, completeness_audit, retention_destruction_certificate) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HealthInformationMgmtRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/health-information-mgmt/records/{id}`

Operation: `getHealthInformationMgmtRecord`  
Tag: health_information_mgmt

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HealthInformationMgmtRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/health-information-mgmt/records/{id}`

Operation: `updateHealthInformationMgmtRecord`  
Tag: health_information_mgmt

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HealthInformationMgmtRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (requested, tracked_out, tracked_in, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HealthInformationMgmtRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/health-information-mgmt/reports/counts`

Operation: `getHealthInformationMgmtCounts`  
Tag: health_information_mgmt

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | HealthInformationMgmtCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/master-data-items/items`

Operation: `listMasterDataItem`  
Tag: data_master

Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, approved, retired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MasterDataItemPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/master-data-items/items`

Operation: `createMasterDataItem`  
Tag: data_master

Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). Creates a record in state draft.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MasterDataItemCreateRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `domain` | string | yes |
| `nameEn` | string | yes |
| `nameFr` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MasterDataItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/master-data-items/items/{id}`

Operation: `getMasterDataItem`  
Tag: data_master

Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MasterDataItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/master-data-items/items/{id}/approval`

Operation: `approvalMasterDataItem`  
Tag: data_master

Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). draft -> approved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `MasterDataItemApprovalRequest`

| Field | Type | Required |
|---|---|---|
| `approvalNote` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MasterDataItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/master-data-items/items/{id}/retirement`

Operation: `retirementMasterDataItem`  
Tag: data_master

Flag api.data_master (default OFF => 404). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md). Verification required against ISO 8000-110:2021 (master data quality, exchange of characteristic data) and DAMA-DMBOK 2 (data stewardship). approved -> retired.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `MasterDataItemRetirementRequest`

| Field | Type | Required |
|---|---|---|
| `retirementReason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MasterDataItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/policy-control/policy-documents`

Operation: `listPolicyDocuments`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, published, retired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PolicyDocumentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/policy-control/policy-documents`

Operation: `createPolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. Creates a draft (version 1).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PolicyDocumentRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `ownerId` | string | yes |
| `reviewIntervalDays` | integer | yes |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PolicyDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/policy-control/policy-documents/review-due`

Operation: `listPolicyDocumentsReviewDue`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. Published documents whose next review date is on or before asOf (default today, UTC).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PolicyDocumentList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/policy-control/policy-documents/{id}`

Operation: `getPolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PolicyDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/policy-control/policy-documents/{id}/acknowledgements`

Operation: `listPolicyAcknowledgements`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. Receipts for a version (default the current one); admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `docVersion` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PolicyAcknowledgementList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/policy-control/policy-documents/{id}/acknowledgements`

Operation: `acknowledgePolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. The caller acknowledges the current published version; repeating is harmless.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Acknowledged | PolicyReadReceipt |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/policy-control/policy-documents/{id}/publication`

Operation: `publishPolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. draft -> published; next review date = publication date + the owner's interval.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Published | PolicyDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/policy-control/policy-documents/{id}/retirement`

Operation: `retirePolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. Retires a document; never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Retired | PolicyDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/policy-control/policy-documents/{id}/revision`

Operation: `revisePolicyDocument`  
Tag: committees_policies

Flag api.committees_policies (default OFF => 404). Admin controls documents; every staff desk reads and acknowledges (placeholder roles). Verification required against ISO 9001:2015 7.5 / ISO 15189:2022 8.3. published -> draft with version + 1; staff must acknowledge the new version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PolicyDocumentRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `ownerId` | string | yes |
| `reviewIntervalDays` | integer | yes |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revised | PolicyDocument |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/budgeting-treasury-assets/assessments`

Operation: `listBudgetingTreasuryAssetsAssessments`  
Tag: budgeting_treasury_assets

Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BudgetingTreasuryAssetsAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/budgeting-treasury-assets/assessments`

Operation: `recordBudgetingTreasuryAssetsAssessment`  
Tag: budgeting_treasury_assets

Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BudgetingTreasuryAssetsAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BudgetingTreasuryAssetsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/budgeting-treasury-assets/assessments/{id}`

Operation: `getBudgetingTreasuryAssetsAssessment`  
Tag: budgeting_treasury_assets

Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BudgetingTreasuryAssetsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/budgeting-treasury-assets/assessments/{id}/review`

Operation: `reviewBudgetingTreasuryAssetsAssessment`  
Tag: budgeting_treasury_assets

Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `BudgetingTreasuryAssetsReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | BudgetingTreasuryAssetsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/budgeting-treasury-assets/standards`

Operation: `listBudgetingTreasuryAssetsStandards`  
Tag: budgeting_treasury_assets

Flag api.budgeting_treasury_assets (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BudgetingTreasuryAssetsStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/charity-donor-grants/assessments`

Operation: `listCharityDonorGrantsAssessments`  
Tag: charity_donor_grants

Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CharityDonorGrantsAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/charity-donor-grants/assessments`

Operation: `recordCharityDonorGrantsAssessment`  
Tag: charity_donor_grants

Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CharityDonorGrantsAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CharityDonorGrantsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/charity-donor-grants/assessments/{id}`

Operation: `getCharityDonorGrantsAssessment`  
Tag: charity_donor_grants

Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CharityDonorGrantsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/charity-donor-grants/assessments/{id}/review`

Operation: `reviewCharityDonorGrantsAssessment`  
Tag: charity_donor_grants

Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `CharityDonorGrantsReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | CharityDonorGrantsAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/charity-donor-grants/standards`

Operation: `listCharityDonorGrantsStandards`  
Tag: charity_donor_grants

Flag api.charity_donor_grants (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CharityDonorGrantsStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-coding-cdi/assessments`

Operation: `listClinicalCodingCdiAssessments`  
Tag: clinical_coding_cdi

Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalCodingCdiAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/clinical-coding-cdi/assessments`

Operation: `recordClinicalCodingCdiAssessment`  
Tag: clinical_coding_cdi

Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalCodingCdiAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalCodingCdiAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-coding-cdi/assessments/{id}`

Operation: `getClinicalCodingCdiAssessment`  
Tag: clinical_coding_cdi

Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalCodingCdiAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/clinical-coding-cdi/assessments/{id}/review`

Operation: `reviewClinicalCodingCdiAssessment`  
Tag: clinical_coding_cdi

Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ClinicalCodingCdiReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | ClinicalCodingCdiAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/clinical-coding-cdi/standards`

Operation: `listClinicalCodingCdiStandards`  
Tag: clinical_coding_cdi

Flag api.clinical_coding_cdi (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalCodingCdiStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
