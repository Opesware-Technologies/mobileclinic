# Clinical records

Product slug: `clinical-records`. 52 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/clinical-media/catalogue-entries` | listClinicalMediaCatalogueEntries |
| POST | `/api/v1/clinical-media/catalogue-entries` | createClinicalMediaCatalogueEntry |
| GET | `/api/v1/clinical-media/records` | listClinicalMediaRecords |
| POST | `/api/v1/clinical-media/records` | createClinicalMediaRecord |
| GET | `/api/v1/clinical-media/records/{id}` | getClinicalMediaRecord |
| PATCH | `/api/v1/clinical-media/records/{id}` | updateClinicalMediaRecord |
| GET | `/api/v1/clinical-media/reports/counts` | getClinicalMediaCounts |
| POST | `/api/v1/hospital-operations/administrations` | recordAdministration |
| POST | `/api/v1/hospital-operations/admission-requests` | requestAdmission |
| POST | `/api/v1/hospital-operations/check-ins` | checkInPatient |
| GET | `/api/v1/hospital-operations/queues/{queue}` | listWorkQueue |
| GET | `/api/v1/hospital-operations/worklist-items/{id}` | getWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/complete` | completeWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/dispense` | dispenseWorkItem |
| GET | `/api/v1/long-term-care/catalogue-entries` | listLongTermCareCatalogueEntries |
| POST | `/api/v1/long-term-care/catalogue-entries` | createLongTermCareCatalogueEntry |
| GET | `/api/v1/long-term-care/records` | listLongTermCareRecords |
| POST | `/api/v1/long-term-care/records` | createLongTermCareRecord |
| GET | `/api/v1/long-term-care/records/{id}` | getLongTermCareRecord |
| PATCH | `/api/v1/long-term-care/records/{id}` | updateLongTermCareRecord |
| GET | `/api/v1/long-term-care/reports/counts` | getLongTermCareCounts |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks` | listClinicianInboxTasks |
| POST | `/api/v1/outpatient-clinical/clinician-inbox-tasks` | createClinicianInboxTask |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks/summary` | summarizeClinicianInboxTasks |
| GET | `/api/v1/outpatient-clinical/clinician-inbox-tasks/{id}` | getClinicianInboxTask |
| POST | `/api/v1/outpatient-clinical/clinician-inbox-tasks/{id}/sign` | signClinicianInboxTask |
| POST | `/api/v1/outpatient-clinical/decision-support/alerts` | evaluateClinicalAlerts |
| GET | `/api/v1/outpatient-clinical/emergency/form-records` | listEmergencyFormRecords |
| POST | `/api/v1/outpatient-clinical/emergency/form-records` | createEmergencyFormRecord |
| GET | `/api/v1/outpatient-clinical/emergency/form-records/{id}` | getEmergencyFormRecord |
| PUT | `/api/v1/outpatient-clinical/emergency/form-records/{id}` | updateEmergencyFormRecord |
| GET | `/api/v1/outpatient-clinical/emergency/visits` | listEmergencyVisits |
| POST | `/api/v1/outpatient-clinical/emergency/visits` | createEmergencyVisit |
| GET | `/api/v1/outpatient-clinical/emergency/visits/{id}` | getEmergencyVisit |
| PUT | `/api/v1/outpatient-clinical/emergency/visits/{id}` | updateEmergencyVisit |
| POST | `/api/v1/outpatient-clinical/emergency/visits/{id}/transition` | transitionEmergencyVisit |
| GET | `/api/v1/outpatient-clinical/encounters` | listPatientEncounters |
| POST | `/api/v1/outpatient-clinical/encounters` | recordEncounter |
| GET | `/api/v1/outpatient-clinical/encounters/{id}` | getEncounter |
| GET | `/api/v1/outpatient-clinical/follow-ups` | listFollowUps |
| POST | `/api/v1/outpatient-clinical/follow-ups/bulk` | bulkAssignFollowUps |
| GET | `/api/v1/outpatient-clinical/follow-ups/{id}` | getFollowUp |
| POST | `/api/v1/outpatient-clinical/follow-ups/{id}/escalate-to-consult` | escalateFollowUpToConsult |
| POST | `/api/v1/outpatient-clinical/follow-ups/{id}/status` | updateFollowUpStatus |
| POST | `/api/v1/outpatient-clinical/migrations` | runOutpatientMigration |
| POST | `/api/v1/outpatient-clinical/migrations/remote-consults` | runRemoteConsultMigration |
| GET | `/api/v1/outpatient-clinical/preconsults` | listWaitingPreconsults |
| POST | `/api/v1/outpatient-clinical/preconsults` | recordTriage |
| GET | `/api/v1/outpatient-clinical/remote-consults` | listRemoteConsults |
| POST | `/api/v1/outpatient-clinical/remote-consults` | createRemoteConsult |
| GET | `/api/v1/outpatient-clinical/remote-consults/{id}` | getRemoteConsult |
| POST | `/api/v1/outpatient-clinical/remote-consults/{id}/status` | updateRemoteConsultStatus |

### `GET /api/v1/clinical-media/catalogue-entries`

Operation: `listClinicalMediaCatalogueEntries`  
Tag: clinical_media

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalMediaCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-media/catalogue-entries`

Operation: `createClinicalMediaCatalogueEntry`  
Tag: clinical_media

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalMediaCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalMediaCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/records`

Operation: `listClinicalMediaRecords`  
Tag: clinical_media

Blueprint module 100. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (capture_log, access_disclosure_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalMediaRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/clinical-media/records`

Operation: `createClinicalMediaRecord`  
Tag: clinical_media

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicalMediaRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (capture_log, access_disclosure_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalMediaRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/records/{id}`

Operation: `getClinicalMediaRecord`  
Tag: clinical_media

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalMediaRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/clinical-media/records/{id}`

Operation: `updateClinicalMediaRecord`  
Tag: clinical_media

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ClinicalMediaRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalMediaRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/clinical-media/reports/counts`

Operation: `getClinicalMediaCounts`  
Tag: clinical_media

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicalMediaCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/administrations`

Operation: `recordAdministration`  
Tag: hospital_operations

CLINICAL-RISK (billing). A treatment/procedure/service/medication given is charged automatically on the open invoice at the clinic tariff (no tariff => flagged unpriced line). Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdministrationRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `itemRef` | string | yes |
| `kind` | string (treatment, procedure, service, medication) | yes |
| `patientId` | string | yes |
| `quantity` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | Administration |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/admission-requests`

Operation: `requestAdmission`  
Tag: hospital_operations

The doctor's admission order: appears in the admission queue until the patient is admitted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdmissionRequestRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |
| `provisionalDiagnosis` | string | yes |
| `wardCategory` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/check-ins`

Operation: `checkInPatient`  
Tag: hospital_operations

A returning patient joins the triage queue (first registration does it automatically).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CheckInRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/queues/{queue}`

Operation: `listWorkQueue`  
Tag: hospital_operations

Role worklist, oldest first, facility scoped, cursor paginated. Default status open. Fed automatically by the clinic workflow events.

| Parameter | In | Required | Type |
|---|---|---|---|
| `queue` | path | yes | string (triage, doctor, pharmacy, lab, imaging, admission, cashier) |
| `status` | query | no | string (open, done, cancelled) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WorkItemPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/worklist-items/{id}`

Operation: `getWorkItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WorkItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/worklist-items/{id}/complete`

Operation: `completeWorkItem`  
Tag: hospital_operations

Admin or clinician. Pharmacy items are completed by dispensing.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Done | WorkItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/worklist-items/{id}/dispense`

Operation: `dispenseWorkItem`  
Tag: hospital_operations

CLINICAL-RISK (stock + billing). Deducts min(on hand, quantity) from the lot (movement record), records a shortfall for the rest, charges the dispensed quantity at the clinic tariff and completes the item, in one transaction. Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dispensed | DispenseResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/catalogue-entries`

Operation: `listLongTermCareCatalogueEntries`  
Tag: long_term_care

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LongTermCareCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/long-term-care/catalogue-entries`

Operation: `createLongTermCareCatalogueEntry`  
Tag: long_term_care

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LongTermCareCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LongTermCareCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/records`

Operation: `listLongTermCareRecords`  
Tag: long_term_care

Blueprint module 96. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (resident_admission_assessment, resident_care_plan_review, adl_chart, family_visit_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LongTermCareRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/long-term-care/records`

Operation: `createLongTermCareRecord`  
Tag: long_term_care

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LongTermCareRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (resident_admission_assessment, resident_care_plan_review, adl_chart, family_visit_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LongTermCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/records/{id}`

Operation: `getLongTermCareRecord`  
Tag: long_term_care

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LongTermCareRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/long-term-care/records/{id}`

Operation: `updateLongTermCareRecord`  
Tag: long_term_care

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LongTermCareRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LongTermCareRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/long-term-care/reports/counts`

Operation: `getLongTermCareCounts`  
Tag: long_term_care

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | LongTermCareCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks`

Operation: `listClinicianInboxTasks`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `assignedClinician` | query | no | string |
| `status` | query | no | string (pending, signed, escalated) |
| `taskType` | query | no | string (result_sign_off, resident_cosign, verbal_order, shift_handoff) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicianInboxTaskPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinician-inbox-tasks`

Operation: `createClinicianInboxTask`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Always created pending. Which events create tasks automatically is an owner decision (none do yet).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClinicianInboxTaskCreateRequest`

| Field | Type | Required |
|---|---|---|
| `assignedClinician` | string | yes |
| `patientId` | string | yes |
| `priority` | string (critical, high, routine) | yes |
| `summaryEn` | string | yes |
| `summaryFr` | string | yes |
| `taskCode` | string or null | no |
| `taskType` | string (result_sign_off, resident_cosign, verbal_order, shift_handoff) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicianInboxTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks/summary`

Operation: `summarizeClinicianInboxTasks`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Counts by task type and status.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ClinicianInboxSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/clinician-inbox-tasks/{id}`

Operation: `getClinicianInboxTask`  
Tag: clinician_inbox

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicianInboxTask |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinician-inbox-tasks/{id}/sign`

Operation: `signClinicianInboxTask`  
Tag: clinician_inbox

Flag api.clinician_inbox (default OFF => 404). Read and create admin|clinician; sign clinician (placeholders). Pending or escalated -> signed; signedBy = the verified actor, signedAt = now. 409 when already signed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Signed | ClinicianInboxTask |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/decision-support/alerts`

Operation: `evaluateClinicalAlerts`  
Tag: outpatient_clinical

CLINICAL-RISK. Stateless; nothing is stored.

Request body: `AlertRequest`

| Field | Type | Required |
|---|---|---|
| `age` | integer or null | no |
| `vitals` | Vitals | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Alerts raised by the vitals | AlertList |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/emergency/form-records`

Operation: `listEmergencyFormRecords`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 (blueprint 2.4, ED parts). Triage acuity stays in module 5 (preconsults); pre-hospital ePCR is module 67. Answers stored as entered. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (trauma_resuscitation_flow_sheet, sepsis_screening, code_blue_cpr_record, rapid_response_call, restraint_seclusion_log, elopement_risk_incident, mci_triage_tag, ambulance_handover) |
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

### `POST /api/v1/outpatient-clinical/emergency/form-records`

Operation: `createEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 (blueprint 2.4, ED parts). Triage acuity stays in module 5 (preconsults); pre-hospital ePCR is module 67. Answers stored as entered.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (trauma_resuscitation_flow_sheet, sepsis_screening, code_blue_cpr_record, rapid_response_call, restraint_seclusion_log, elopement_risk_incident, mci_triage_tag, ambulance_handover) | yes |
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

### `GET /api/v1/outpatient-clinical/emergency/form-records/{id}`

Operation: `getEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/emergency/form-records/{id}`

Operation: `updateEmergencyFormRecord`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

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

### `GET /api/v1/outpatient-clinical/emergency/visits`

Operation: `listEmergencyVisits`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 ED visit (13.2): created in state arrival; audited CREATE_ENCOUNTER. Disposition records its time (outcomeAt, default now). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (emergency_visit) |
| `patientId` | query | no | string |
| `status` | query | no | string (arrival, triage, bay, treatment, disposition) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/emergency/visits`

Operation: `createEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Module 20 ED visit (13.2): created in state arrival; audited CREATE_ENCOUNTER. Disposition records its time (outcomeAt, default now).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyVisitRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (emergency_visit) | yes |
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

### `GET /api/v1/outpatient-clinical/emergency/visits/{id}`

Operation: `getEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/outpatient-clinical/emergency/visits/{id}`

Operation: `updateEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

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

### `POST /api/v1/outpatient-clinical/emergency/visits/{id}/transition`

Operation: `transitionEmergencyVisit`  
Tag: outpatient_clinical

Flag api.emergency (default OFF => 404). Read: admin|clinician; write: clinician. Forward only, to the next state of: arrival -> triage -> bay -> treatment -> disposition. Final state requires outcome (discharge, admit, theatre, transfer, death) and records its time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string or null | no |
| `outcomeAt` | string or null (date-time) | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters`

Operation: `listPatientEncounters`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | EncounterPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/encounters`

Operation: `recordEncounter`  
Tag: outpatient_clinical

CLINICAL-RISK. One transaction: encounter + prescriptions + lab tests, optional follow-up, closes the patient's waiting visits, publishes encounter.recorded (stock deduction is done by orders_medication).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EncounterRequest`

| Field | Type | Required |
|---|---|---|
| `chiefComplaint` | string | yes |
| `clinicianName` | string | yes |
| `clinicianRole` | string (doctor, nurse) | yes |
| `encounterNotes` | string or null | no |
| `examinationNotes` | string | yes |
| `followUpDate` | string or null (date) | no |
| `followUpReason` | string or null | no |
| `followUpRequired` | boolean | yes |
| `labTests` | array of LabTest | no |
| `patientId` | string | yes |
| `preconsultId` | string or null | no |
| `prescriptions` | array of PrescribedItem | no |
| `primaryDiagnosis` | string | yes |
| `secondaryDiagnosis` | string or null | no |
| `vitals` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | EncounterRecorded |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/encounters/{id}`

Operation: `getEncounter`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Encounter |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/follow-ups`

Operation: `listFollowUps`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, contacted, resolved, requires_visit) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FollowUpPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/bulk`

Operation: `bulkAssignFollowUps`  
Tag: outpatient_clinical

One pending follow-up per known patient; unknown ids are skipped; max 500.

Request body: `FollowUpBulkRequest`

| Field | Type | Required |
|---|---|---|
| `assignedStaff` | string | yes |
| `dueDate` | string (date) | yes |
| `groupName` | string or null | no |
| `note` | string or null | no |
| `patientIds` | array of string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Created follow-ups | FollowUpBulkResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/follow-ups/{id}`

Operation: `getFollowUp`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FollowUp |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/{id}/escalate-to-consult`

Operation: `escalateFollowUpToConsult`  
Tag: outpatient_clinical

Queues a video consult (urgent when the follow-up requires a visit, otherwise routine) and marks the follow-up contacted, in one transaction.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FollowUpEscalateRequest`

| Field | Type | Required |
|---|---|---|
| `consultantName` | string | yes |
| `meetingUrl` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Escalated | FollowUpEscalation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/follow-ups/{id}/status`

Operation: `updateFollowUpStatus`  
Tag: outpatient_clinical

Any status may follow any other; every update stamps last contact.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `FollowUpStatusRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `status` | string (pending, contacted, resolved, requires_visit) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | FollowUp |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/migrations`

Operation: `runOutpatientMigration`  
Tag: outpatient_clinical

Admin only. Idempotent (existing ids skipped, never overwritten). CLINICAL-RISK: historical triage acuity is the stored legacy value, not re-scored; imported encounters raise NO stock event; patients resolve through patient_access only.

Request body: `OutpatientMigrationRequest`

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

### `POST /api/v1/outpatient-clinical/migrations/remote-consults`

Operation: `runRemoteConsultMigration`  
Tag: outpatient_clinical

Admin only. Patients resolved through patient_access and must belong to the facility; existing ids are skipped, never overwritten; creator 'legacy-import'.

Request body: `RemoteConsultMigrationRequest`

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

### `GET /api/v1/outpatient-clinical/preconsults`

Operation: `listWaitingPreconsults`  
Tag: outpatient_clinical

Waiting triage queue, newest first, with each visit's latest vitals.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | QueuePage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/preconsults`

Operation: `recordTriage`  
Tag: outpatient_clinical

CLINICAL-RISK. Acuity (BR-001) and alerts (BR-002) are computed by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TriageRequest`

| Field | Type | Required |
|---|---|---|
| `durationUnit` | string (hours, days, weeks, months) | yes |
| `durationValue` | integer | yes |
| `painScore` | integer | yes |
| `patientId` | string | yes |
| `priorMedicationDetails` | string or null | no |
| `reasonForVisit` | string | yes |
| `symptomNotes` | string or null | no |
| `symptoms` | array of string | no |
| `tookPriorMedication` | boolean | yes |
| `vitals` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | TriageOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/remote-consults`

Operation: `listRemoteConsults`  
Tag: outpatient_clinical

Newest first. The clinician inbox is status=queued; no routing or priority ordering exists in the TypeScript app.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (queued, active, completed, canceled) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RemoteConsultPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/remote-consults`

Operation: `createRemoteConsult`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RemoteConsultRequest`

| Field | Type | Required |
|---|---|---|
| `consultantName` | string or null | no |
| `consultationType` | string or null (video, audio, None) | no |
| `meetingUrl` | string or null | no |
| `patientId` | string | yes |
| `priority` | string (routine, urgent, emergency) | yes |
| `reason` | string | yes |
| `requestingClinician` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | RemoteConsult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/outpatient-clinical/remote-consults/{id}`

Operation: `getRemoteConsult`  
Tag: outpatient_clinical

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RemoteConsult |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/remote-consults/{id}/status`

Operation: `updateRemoteConsultStatus`  
Tag: outpatient_clinical

Any status may follow any other; completed stamps completedAt; notes and duration replace the stored value only when supplied.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RemoteConsultStatusRequest`

| Field | Type | Required |
|---|---|---|
| `durationMinutes` | integer or null | no |
| `notes` | string or null | no |
| `status` | string (queued, active, completed, canceled) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RemoteConsult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
