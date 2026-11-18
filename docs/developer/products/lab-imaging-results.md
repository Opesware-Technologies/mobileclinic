# Lab and imaging results

Product slug: `lab-imaging-results`. 63 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/diagnostics/authorised-signers` | listAuthorisedSigners |
| POST | `/api/v1/diagnostics/authorised-signers` | addAuthorisedSigner |
| POST | `/api/v1/diagnostics/authorised-signers/{id}/revoke` | revokeAuthorisedSigner |
| POST | `/api/v1/diagnostics/blood-bank/compatibility-evaluations` | evaluateBloodCompatibility |
| GET | `/api/v1/diagnostics/blood-bank/form-records` | listBloodBankFormRecords |
| POST | `/api/v1/diagnostics/blood-bank/form-records` | createBloodBankFormRecord |
| GET | `/api/v1/diagnostics/blood-bank/form-records/{id}` | getBloodBankFormRecord |
| PUT | `/api/v1/diagnostics/blood-bank/form-records/{id}` | updateBloodBankFormRecord |
| GET | `/api/v1/diagnostics/blood-bank/units` | listBloodUnits |
| POST | `/api/v1/diagnostics/blood-bank/units` | createBloodUnit |
| GET | `/api/v1/diagnostics/blood-bank/units/{id}` | getBloodUnit |
| PUT | `/api/v1/diagnostics/blood-bank/units/{id}` | updateBloodUnit |
| GET | `/api/v1/diagnostics/lab-orders` | listLabOrders |
| POST | `/api/v1/diagnostics/lab-orders` | orderLabTest |
| GET | `/api/v1/diagnostics/lab-orders/{id}` | getLabOrder |
| POST | `/api/v1/diagnostics/lab-orders/{id}/cancel` | cancelLabOrder |
| POST | `/api/v1/diagnostics/lab-orders/{id}/corrections` | correctLabResults |
| GET | `/api/v1/diagnostics/lab-orders/{id}/critical-escalations` | listCriticalEscalations |
| POST | `/api/v1/diagnostics/lab-orders/{id}/critical-escalations` | recordCriticalEscalation |
| POST | `/api/v1/diagnostics/lab-orders/{id}/release` | releaseLabResults |
| POST | `/api/v1/diagnostics/lab-orders/{id}/results` | recordLabResults |
| POST | `/api/v1/diagnostics/lab-orders/{id}/specimen` | updateLabSpecimen |
| GET | `/api/v1/diagnostics/lab-orders/{id}/versions` | listLabResultVersions |
| GET | `/api/v1/diagnostics/lab-orders/{id}/workflow` | getLabWorkflowState |
| GET | `/api/v1/diagnostics/lab-test-references` | listLabTestReferences |
| POST | `/api/v1/diagnostics/lab-test-references` | addLabTestReference |
| POST | `/api/v1/diagnostics/lab-test-references/{id}/retire` | retireLabTestReference |
| GET | `/api/v1/diagnostics/lab-workflow-settings` | getLabWorkflowSetting |
| PUT | `/api/v1/diagnostics/lab-workflow-settings` | setLabWorkflowSetting |
| POST | `/api/v1/diagnostics/migrations` | runDiagnosticsMigration |
| GET | `/api/v1/diagnostics/pathology-records` | listPathologyRecords |
| POST | `/api/v1/diagnostics/pathology-records` | createPathologyRecord |
| GET | `/api/v1/diagnostics/pathology-records/summary` | summarizePathologyRecord |
| GET | `/api/v1/diagnostics/pathology-records/{id}` | getPathologyRecord |
| PUT | `/api/v1/diagnostics/pathology-records/{id}` | updatePathologyRecord |
| POST | `/api/v1/diagnostics/pathology-records/{id}/advance` | advancePathologyRecord |
| GET | `/api/v1/diagnostics/procedure-records` | listProcedureRecords |
| POST | `/api/v1/diagnostics/procedure-records` | createProcedureRecord |
| GET | `/api/v1/diagnostics/procedure-records/summary` | summarizeProcedureRecord |
| GET | `/api/v1/diagnostics/procedure-records/{id}` | getProcedureRecord |
| PUT | `/api/v1/diagnostics/procedure-records/{id}` | updateProcedureRecord |
| POST | `/api/v1/diagnostics/procedure-records/{id}/advance` | advanceProcedureRecord |
| GET | `/api/v1/diagnostics/radiology-studies` | listRadiologyStudies |
| POST | `/api/v1/diagnostics/radiology-studies` | orderRadiologyStudy |
| GET | `/api/v1/diagnostics/radiology-studies/{id}` | getRadiologyStudy |
| POST | `/api/v1/diagnostics/radiology-studies/{id}/complete` | completeRadiologyStudy |
| POST | `/api/v1/diagnostics/radiology-studies/{id}/final-report` | signRadiologyFinalReport |
| GET | `/api/v1/diagnostics/radiology-studies/{id}/provenance` | getRadiologyProvenance |
| GET | `/api/v1/diagnostics/site-codes` | listSiteCodes |
| PUT | `/api/v1/diagnostics/site-codes/{facilityId}` | setSiteCode |
| GET | `/api/v1/diagnostics/standards/anatomic-pathology/assessments` | listSpecialtyPackAnatomicPathologyAssessments |
| POST | `/api/v1/diagnostics/standards/anatomic-pathology/assessments` | recordSpecialtyPackAnatomicPathologyAssessment |
| GET | `/api/v1/diagnostics/standards/anatomic-pathology/assessments/{id}` | getSpecialtyPackAnatomicPathologyAssessment |
| POST | `/api/v1/diagnostics/standards/anatomic-pathology/assessments/{id}/review` | reviewSpecialtyPackAnatomicPathologyAssessment |
| PUT | `/api/v1/diagnostics/standards/anatomic-pathology/checklists/{code}` | importSpecialtyPackAnatomicPathologyChecklist |
| PUT | `/api/v1/diagnostics/standards/anatomic-pathology/rule-config/{ruleCode}` | setSpecialtyPackAnatomicPathologyRuleConfig |
| GET | `/api/v1/diagnostics/standards/anatomic-pathology/standards` | listSpecialtyPackAnatomicPathologyStandards |
| GET | `/api/v1/diagnostics/standards/procedure-diagnostics/assessments` | listSpecialtyPackProcedureDiagnosticsAssessments |
| POST | `/api/v1/diagnostics/standards/procedure-diagnostics/assessments` | recordSpecialtyPackProcedureDiagnosticsAssessment |
| GET | `/api/v1/diagnostics/standards/procedure-diagnostics/assessments/{id}` | getSpecialtyPackProcedureDiagnosticsAssessment |
| POST | `/api/v1/diagnostics/standards/procedure-diagnostics/assessments/{id}/review` | reviewSpecialtyPackProcedureDiagnosticsAssessment |
| PUT | `/api/v1/diagnostics/standards/procedure-diagnostics/rule-config/{ruleCode}` | setSpecialtyPackProcedureDiagnosticsRuleConfig |
| GET | `/api/v1/diagnostics/standards/procedure-diagnostics/standards` | listSpecialtyPackProcedureDiagnosticsStandards |

### `GET /api/v1/diagnostics/authorised-signers`

Operation: `listAuthorisedSigners`  
Tag: diagnostics

People the clinic authorised to release lab results (lab_verifier) or sign final imaging reports (radiologist, responsible_doctor). Empty by default.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (lab_verifier, radiologist, responsible_doctor) |
| `activeOnly` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AuthorisedSignerList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/authorised-signers`

Operation: `addAuthorisedSigner`  
Tag: diagnostics

Admin only (role before body). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AuthorisedSignerRequest`

| Field | Type | Required |
|---|---|---|
| `actorId` | string | yes |
| `displayName` | string | yes |
| `kind` | string (lab_verifier, radiologist, responsible_doctor) | yes |
| `licenceNumber` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | AuthorisedSigner |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/authorised-signers/{id}/revoke`

Operation: `revokeAuthorisedSigner`  
Tag: diagnostics

Admin only (role before body). The row is kept; earlier signatures stay valid.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | AuthorisedSigner |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/blood-bank/compatibility-evaluations`

Operation: `evaluateBloodCompatibility`  
Tag: diagnostics

Flag api.blood_bank. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate blood_compatibility (default OFF, 403 FEATURE_NOT_ENABLED). Standard: AABB Technical Manual 21st ed. 2023; AABB Standards for Blood Banks and Transfusion Services 33rd ed. 2022. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required. The decision is recorded by staff as a form record of kind crossmatch_decision.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | BloodCompatibilityEvaluation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/blood-bank/form-records`

Operation: `listBloodBankFormRecords`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: clinician. Module 17 (blueprint 2.13). CLINICAL-RISK: no compatibility or cross-match rule is computed; the slip stores the result recorded by staff. patientId optional (donor forms). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (donor_health_screening, donor_deferral_notice, group_crossmatch_slip, cold_chain_issue_voucher, transfusion_reaction_investigation, unit_discard_log, crossmatch_decision) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/blood-bank/form-records`

Operation: `createBloodBankFormRecord`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: clinician. Module 17 (blueprint 2.13). CLINICAL-RISK: no compatibility or cross-match rule is computed; the slip stores the result recorded by staff. patientId optional (donor forms).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BloodBankFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (donor_health_screening, donor_deferral_notice, group_crossmatch_slip, cold_chain_issue_voucher, transfusion_reaction_investigation, unit_discard_log, crossmatch_decision) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/blood-bank/form-records/{id}`

Operation: `getBloodBankFormRecord`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/blood-bank/form-records/{id}`

Operation: `updateBloodBankFormRecord`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/blood-bank/units`

Operation: `listBloodUnits`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: admin|clinician. Module 17 blood unit (bag) register, records only: reference = unit number, unique per tenant (409 on duplicate); facilityId required. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (blood_unit) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/blood-bank/units`

Operation: `createBloodUnit`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: admin|clinician. Module 17 blood unit (bag) register, records only: reference = unit number, unique per tenant (409 on duplicate); facilityId required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BloodUnitRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (blood_unit) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/blood-bank/units/{id}`

Operation: `getBloodUnit`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: admin|clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/blood-bank/units/{id}`

Operation: `updateBloodUnit`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: admin|clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders`

Operation: `listLabOrders`  
Tag: diagnostics

Also the lab_technician (D760); a lab technician cannot order or cancel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (pending, in_progress, completed, cancelled) |
| `urgency` | query | no | string (routine, urgent, stat_emergency) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LabOrderPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders`

Operation: `orderLabTest`  
Tag: diagnostics

CLINICAL-RISK. Clinician only. Assigns the accession number atomically. With the tenant gate lab_release_workflow ON the accession number is ACC-{SITE}-{YYYY}-{NNNNNN} from the facility's site code (422 NOT_CONFIGURED until the code is set); numbers issued earlier stay ACC-YYYY-NNN and are marked legacy.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LabOrderRequest`

| Field | Type | Required |
|---|---|---|
| `clinicalIndication` | string or null | no |
| `patientId` | string | yes |
| `requestedBy` | string or null | no |
| `specimenStatus` | string or null (pending_collection, collected, received, processing, completed, rejected) | no |
| `specimenType` | string (blood, serum, urine, sputum, swab, stool, csf) | yes |
| `testCategory` | string (hematology, parasitology, biochemistry, microbiology, serology, urinalysis) | yes |
| `testName` | string | yes |
| `urgency` | string (routine, urgent, stat_emergency) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ordered | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders/{id}`

Operation: `getLabOrder`  
Tag: diagnostics

Also the lab_technician (D760); a lab technician cannot order or cancel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabOrder |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/cancel`

Operation: `cancelLabOrder`  
Tag: diagnostics

Open orders only; the reason has its own field.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LabCancelRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/corrections`

Operation: `correctLabResults`  
Tag: diagnostics

CLINICAL-RISK. A new signed version (correction = the complete corrected results, addendum = a signed comment) of a RELEASED order, with a mandatory reason; earlier versions are kept. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `LabCorrectionRequest`

| Field | Type | Required |
|---|---|---|
| `interpretation` | string or null | no |
| `kind` | string (correction, addendum) | no |
| `reason` | string | yes |
| `results` | array of LabResult | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Order showing the current values | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders/{id}/critical-escalations`

Operation: `listCriticalEscalations`  
Tag: diagnostics

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CriticalEscalationList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/critical-escalations`

Operation: `recordCriticalEscalation`  
Tag: diagnostics

CLINICAL-RISK. Records who was called, how, when and whether the read-back was confirmed. Only an order with a critical result can be escalated. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CriticalEscalationRequest`

| Field | Type | Required |
|---|---|---|
| `calledAt` | string (date-time) | yes |
| `calledPersonName` | string | yes |
| `calledPersonRole` | string | yes |
| `method` | string (telephone, in_person, secure_message) | yes |
| `note` | string or null | no |
| `readBackConfirmed` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | CriticalEscalation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/release`

Operation: `releaseLabResults`  
Tag: diagnostics

CLINICAL-RISK. lab_technician or clinician who is also an active authorised lab verifier; unless the clinic switched separation off, not the person who entered the results. Completes the order and writes signed result version 1. Idempotent; If-Match is the order version. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Released | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/results`

Operation: `recordLabResults`  
Tag: diagnostics

CLINICAL-RISK. Completes the order; results are insert-only. A critical flag raises diagnostics.lab_result.critical. With the tenant gate lab_release_workflow ON this is result ENTRY only (lab_technician or clinician, once): the order stays in progress until a separate verifier releases it, and a value beyond a clinic-configured critical limit is flagged critical. Also the lab_technician (D760); a lab technician cannot order or cancel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LabResultsRequest`

| Field | Type | Required |
|---|---|---|
| `interpretation` | string or null | no |
| `performedBy` | string or null | no |
| `results` | array of LabResult | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Recorded | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-orders/{id}/specimen`

Operation: `updateLabSpecimen`  
Tag: diagnostics

collected/received stamp their time the first time only; completed or cancelled orders are final. Also the lab_technician (D760); a lab technician cannot order or cancel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LabSpecimenRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `specimenStatus` | string (pending_collection, collected, received, processing, completed, rejected) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LabOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders/{id}/versions`

Operation: `listLabResultVersions`  
Tag: diagnostics

Every signed result version, oldest first. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabResultVersionList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders/{id}/workflow`

Operation: `getLabWorkflowState`  
Tag: diagnostics

Release state, signed version count, critical result and whether a direct escalation was acknowledged. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabWorkflowState |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-test-references`

Operation: `listLabTestReferences`  
Tag: diagnostics

Per-test reference intervals, units, methods, age/sex applicability and critical limits. Clinic data; EMPTY by default.

| Parameter | In | Required | Type |
|---|---|---|---|
| `testName` | query | no | string |
| `activeOnly` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabTestReferenceList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-test-references`

Operation: `addLabTestReference`  
Tag: diagnostics

Admin only (role before body). CLINICAL-RISK: the clinic's own approved values; none is built in. A result beyond an applicable critical limit is flagged critical.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LabTestReferenceRequest`

| Field | Type | Required |
|---|---|---|
| `ageMaxYears` | integer or null | no |
| `ageMinYears` | integer or null | no |
| `criticalHigh` | number or null | no |
| `criticalLow` | number or null | no |
| `high` | number or null | no |
| `low` | number or null | no |
| `method` | string or null | no |
| `parameter` | string | yes |
| `sex` | string (any, female, male) | no |
| `testName` | string | yes |
| `unit` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | LabTestReference |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/lab-test-references/{id}/retire`

Operation: `retireLabTestReference`  
Tag: diagnostics

Admin only (role before body). Values never change; the replacement is a new reference.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ReasonRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Retired | LabTestReference |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-workflow-settings`

Operation: `getLabWorkflowSetting`  
Tag: diagnostics

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabWorkflowSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/lab-workflow-settings`

Operation: `setLabWorkflowSetting`  
Tag: diagnostics

Admin only (role before body). If-Match 0 creates it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |

Request body: `LabWorkflowSettingRequest`

| Field | Type | Required |
|---|---|---|
| `requireSeparateVerifier` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | LabWorkflowSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/migrations`

Operation: `runDiagnosticsMigration`  
Tag: diagnostics

Admin only; flag api.diagnostics. Idempotent (existing ids skipped, never overwritten). Legacy accession and study numbers, status and timestamps are kept; a completed order must carry results, completion time and verifier or it is rejected; the numbering counters are raised past the imported numbers. CLINICAL-RISK: a completed legacy radiology study has no completion time, so completedAt = orderedAt is used and reported as a warning.

Request body: `DiagnosticsMigrationRequest`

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

### `GET /api/v1/diagnostics/pathology-records`

Operation: `listPathologyRecords`  
Tag: anatomic_pathology

Flag api.anatomic_pathology (default OFF => 404). Read admin|clinician; write and sign clinician. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (block_slide_archive_log, frozen_section_report, grossing_worksheet, histopathology_cytology_biopsy_requisition, microscopic_pathology_report) |
| `stage` | query | no | string (specimen_received, grossing, blocks_and_slides, microscopy, report_signed, archived) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PathologyRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/pathology-records`

Operation: `createPathologyRecord`  
Tag: anatomic_pathology

Flag api.anatomic_pathology (default OFF => 404). Read admin|clinician; write and sign clinician. Emits an outbox event (ids, form type and stage only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PathologyRecordCreateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (block_slide_archive_log, frozen_section_report, grossing_worksheet, histopathology_cytology_biopsy_requisition, microscopic_pathology_report) | yes |
| `formVersion` | string or null | no |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PathologyRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/pathology-records/summary`

Operation: `summarizePathologyRecord`  
Tag: anatomic_pathology

Flag api.anatomic_pathology (default OFF => 404). Read admin|clinician; write and sign clinician. Counts by form type and stage (no derived figures).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | PathologyRecordSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/pathology-records/{id}`

Operation: `getPathologyRecord`  
Tag: anatomic_pathology

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PathologyRecordRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/pathology-records/{id}`

Operation: `updatePathologyRecord`  
Tag: anatomic_pathology

Flag api.anatomic_pathology (default OFF => 404). Read admin|clinician; write and sign clinician. Replaces answers and notes; refused (409) once signed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PathologyRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PathologyRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/pathology-records/{id}/advance`

Operation: `advancePathologyRecord`  
Tag: anatomic_pathology

Flag api.anatomic_pathology (default OFF => 404). Read admin|clinician; write and sign clinician. Exactly one step forward along: specimen_received -> grossing -> blocks_and_slides -> microscopy -> report_signed -> archived. Entering the sign stage stamps the verified actor and time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `PathologyRecordAdvanceRequest`

| Field | Type | Required |
|---|---|---|
| `signatories` | array of PathologyRecordSignatory | no |
| `toStage` | string (specimen_received, grossing, blocks_and_slides, microscopy, report_signed, archived) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Advanced | PathologyRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/procedure-records`

Operation: `listProcedureRecords`  
Tag: procedure_diagnostics

Flag api.procedure_diagnostics (default OFF => 404). Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (bowel_preparation_instructions_consent, cardiac_catheterisation_report, ecg_holter_interpretation, echocardiogram_stress_test_report, endoscope_reprocessing_log, endoscopy_colonoscopy_procedure_sedation_record, liver_biopsy_paracentesis_procedure_note, spirometry_pft_report) |
| `stage` | query | no | string (ordered, test_on_device, data_imported, interpreted, report_signed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ProcedureRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/procedure-records`

Operation: `createProcedureRecord`  
Tag: procedure_diagnostics

Flag api.procedure_diagnostics (default OFF => 404). Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient. Emits an outbox event (ids, form type and stage only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ProcedureRecordCreateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (bowel_preparation_instructions_consent, cardiac_catheterisation_report, ecg_holter_interpretation, echocardiogram_stress_test_report, endoscope_reprocessing_log, endoscopy_colonoscopy_procedure_sedation_record, liver_biopsy_paracentesis_procedure_note, spirometry_pft_report) | yes |
| `formVersion` | string or null | no |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ProcedureRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/procedure-records/summary`

Operation: `summarizeProcedureRecord`  
Tag: procedure_diagnostics

Flag api.procedure_diagnostics (default OFF => 404). Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient. Counts by form type and stage (no derived figures).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ProcedureRecordSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/procedure-records/{id}`

Operation: `getProcedureRecord`  
Tag: procedure_diagnostics

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ProcedureRecordRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/procedure-records/{id}`

Operation: `updateProcedureRecord`  
Tag: procedure_diagnostics

Flag api.procedure_diagnostics (default OFF => 404). Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient. Replaces answers and notes; refused (409) once signed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ProcedureRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ProcedureRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/procedure-records/{id}/advance`

Operation: `advanceProcedureRecord`  
Tag: procedure_diagnostics

Flag api.procedure_diagnostics (default OFF => 404). Read admin|clinician; write and sign clinician. endoscope_reprocessing_log may be recorded without a patient. Exactly one step forward along: ordered -> test_on_device -> data_imported -> interpreted -> report_signed. Entering the sign stage stamps the verified actor and time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ProcedureRecordAdvanceRequest`

| Field | Type | Required |
|---|---|---|
| `signatories` | array of ProcedureRecordSignatory | no |
| `toStage` | string (ordered, test_on_device, data_imported, interpreted, report_signed) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Advanced | ProcedureRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/radiology-studies`

Operation: `listRadiologyStudies`  
Tag: diagnostics

Also the radiographer (D760); a radiographer cannot order.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (ordered, performed, interpreted, completed, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RadiologyStudyPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/radiology-studies`

Operation: `orderRadiologyStudy`  
Tag: diagnostics

 With the tenant gate radiology_signed_reports ON the study number is RAD-{SITE}-{YYYY}-{NNNNNN} (422 NOT_CONFIGURED until the site code is set).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RadiologyRequest`

| Field | Type | Required |
|---|---|---|
| `bodyPart` | string | yes |
| `patientId` | string | yes |
| `studyType` | string (xray, ultrasound, ct, mri) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ordered | RadiologyStudy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/radiology-studies/{id}`

Operation: `getRadiologyStudy`  
Tag: diagnostics

Also the radiographer (D760); a radiographer cannot order.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RadiologyStudy |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/radiology-studies/{id}/complete`

Operation: `completeRadiologyStudy`  
Tag: diagnostics

CLINICAL-RISK. Records findings and interpretation. With the tenant gate radiology_signed_reports ON this is refused (400): use final-report. Also the radiographer (D760); a radiographer cannot order.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RadiologyCompleteRequest`

| Field | Type | Required |
|---|---|---|
| `findings` | string | yes |
| `interpretation` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Completed | RadiologyStudy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/radiology-studies/{id}/final-report`

Operation: `signRadiologyFinalReport`  
Tag: diagnostics

CLINICAL-RISK. A clinician who is also an active authorised radiologist or responsible doctor signs the final report (findings and interpretation). Idempotent; If-Match is the study version. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `RadiologyFinalReportRequest`

| Field | Type | Required |
|---|---|---|
| `findings` | string | yes |
| `interpretation` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Signed | RadiologyStudy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/radiology-studies/{id}/provenance`

Operation: `getRadiologyProvenance`  
Tag: diagnostics

Source (native or legacy-import), original legacy source and signature of a study.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RadiologyProvenance |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/site-codes`

Operation: `listSiteCodes`  
Tag: diagnostics

Site codes set so far; empty by default (no code is invented).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SiteCodeList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/site-codes/{facilityId}`

Operation: `setSiteCode`  
Tag: diagnostics

Admin only; the role is checked before the body. Sets the facility's site code ONCE (a number already issued keeps its code); the same value again is accepted, a different one is 409.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |

Request body: `SiteCodeRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Site code | SiteCode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/anatomic-pathology/assessments`

Operation: `listSpecialtyPackAnatomicPathologyAssessments`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SpecialtyPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/standards/anatomic-pathology/assessments`

Operation: `recordSpecialtyPackAnatomicPathologyAssessment`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SpecialtyPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/anatomic-pathology/assessments/{id}`

Operation: `getSpecialtyPackAnatomicPathologyAssessment`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/standards/anatomic-pathology/assessments/{id}/review`

Operation: `reviewSpecialtyPackAnatomicPathologyAssessment`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SpecialtyPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/standards/anatomic-pathology/checklists/{code}`

Operation: `importSpecialtyPackAnatomicPathologyChecklist`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin only. Imports (or replaces) a CAP cancer protocol checklist definition the clinic is licensed to use; If-Match is the current version, 0 when new. Synoptic reports (rule cap_synoptic) record the checklist code and protocol version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SpecialtyPackChecklistDefinition`

| Field | Type | Required |
|---|---|---|
| `protocol` | string | yes |
| `sections` | array of object | yes |
| `version` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Imported | SpecialtyPackChecklist |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/standards/anatomic-pathology/rule-config/{ruleCode}`

Operation: `setSpecialtyPackAnatomicPathologyRuleConfig`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SpecialtyPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | SpecialtyPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/anatomic-pathology/standards`

Operation: `listSpecialtyPackAnatomicPathologyStandards`  
Tag: anatomic_pathology

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SpecialtyPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/procedure-diagnostics/assessments`

Operation: `listSpecialtyPackProcedureDiagnosticsAssessments`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SpecialtyPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/standards/procedure-diagnostics/assessments`

Operation: `recordSpecialtyPackProcedureDiagnosticsAssessment`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SpecialtyPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/procedure-diagnostics/assessments/{id}`

Operation: `getSpecialtyPackProcedureDiagnosticsAssessment`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/diagnostics/standards/procedure-diagnostics/assessments/{id}/review`

Operation: `reviewSpecialtyPackProcedureDiagnosticsAssessment`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SpecialtyPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | SpecialtyPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/diagnostics/standards/procedure-diagnostics/rule-config/{ruleCode}`

Operation: `setSpecialtyPackProcedureDiagnosticsRuleConfig`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `SpecialtyPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | SpecialtyPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/standards/procedure-diagnostics/standards`

Operation: `listSpecialtyPackProcedureDiagnosticsStandards`  
Tag: procedure_diagnostics

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the clinic are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SpecialtyPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
