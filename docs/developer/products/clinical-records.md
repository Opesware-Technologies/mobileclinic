# Clinical records

Product slug: `clinical-records`. 80 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/clinical-media/catalogue-entries` | listClinicalMediaCatalogueEntries |
| POST | `/api/v1/clinical-media/catalogue-entries` | createClinicalMediaCatalogueEntry |
| GET | `/api/v1/clinical-media/records` | listClinicalMediaRecords |
| POST | `/api/v1/clinical-media/records` | createClinicalMediaRecord |
| GET | `/api/v1/clinical-media/records/{id}` | getClinicalMediaRecord |
| PATCH | `/api/v1/clinical-media/records/{id}` | updateClinicalMediaRecord |
| GET | `/api/v1/clinical-media/reports/counts` | getClinicalMediaCounts |
| GET | `/api/v1/correctional-health/catalogue-entries` | listCorrectionalHealthCatalogueEntries |
| POST | `/api/v1/correctional-health/catalogue-entries` | createCorrectionalHealthCatalogueEntry |
| GET | `/api/v1/correctional-health/records` | listCorrectionalHealthRecords |
| POST | `/api/v1/correctional-health/records` | createCorrectionalHealthRecord |
| GET | `/api/v1/correctional-health/records/{id}` | getCorrectionalHealthRecord |
| PATCH | `/api/v1/correctional-health/records/{id}` | updateCorrectionalHealthRecord |
| GET | `/api/v1/correctional-health/reports/counts` | getCorrectionalHealthCounts |
| POST | `/api/v1/hospital-operations/administrations` | recordAdministration |
| POST | `/api/v1/hospital-operations/admission-requests` | requestAdmission |
| POST | `/api/v1/hospital-operations/check-ins` | checkInPatient |
| GET | `/api/v1/hospital-operations/queues/{queue}` | listWorkQueue |
| GET | `/api/v1/hospital-operations/worklist-items/{id}` | getWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/complete` | completeWorkItem |
| POST | `/api/v1/hospital-operations/worklist-items/{id}/dispense` | dispenseWorkItem |
| GET | `/api/v1/infection-control/catalogue-entries` | listInfectionControlCatalogueEntries |
| POST | `/api/v1/infection-control/catalogue-entries` | createInfectionControlCatalogueEntry |
| GET | `/api/v1/infection-control/records` | listInfectionControlRecords |
| POST | `/api/v1/infection-control/records` | createInfectionControlRecord |
| GET | `/api/v1/infection-control/records/{id}` | getInfectionControlRecord |
| PATCH | `/api/v1/infection-control/records/{id}` | updateInfectionControlRecord |
| GET | `/api/v1/infection-control/reports/counts` | getInfectionControlCounts |
| GET | `/api/v1/long-term-care/catalogue-entries` | listLongTermCareCatalogueEntries |
| POST | `/api/v1/long-term-care/catalogue-entries` | createLongTermCareCatalogueEntry |
| GET | `/api/v1/long-term-care/records` | listLongTermCareRecords |
| POST | `/api/v1/long-term-care/records` | createLongTermCareRecord |
| GET | `/api/v1/long-term-care/records/{id}` | getLongTermCareRecord |
| PATCH | `/api/v1/long-term-care/records/{id}` | updateLongTermCareRecord |
| GET | `/api/v1/long-term-care/reports/counts` | getLongTermCareCounts |
| GET | `/api/v1/medico-legal-roi/catalogue-entries` | listMedicoLegalRoiCatalogueEntries |
| POST | `/api/v1/medico-legal-roi/catalogue-entries` | createMedicoLegalRoiCatalogueEntry |
| GET | `/api/v1/medico-legal-roi/records` | listMedicoLegalRoiRecords |
| POST | `/api/v1/medico-legal-roi/records` | createMedicoLegalRoiRecord |
| GET | `/api/v1/medico-legal-roi/records/{id}` | getMedicoLegalRoiRecord |
| PATCH | `/api/v1/medico-legal-roi/records/{id}` | updateMedicoLegalRoiRecord |
| GET | `/api/v1/medico-legal-roi/reports/counts` | getMedicoLegalRoiCounts |
| POST | `/api/v1/outpatient-clinical/decision-support/alerts` | evaluateClinicalAlerts |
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
| GET | `/api/v1/patient-relations/catalogue-entries` | listPatientRelationsCatalogueEntries |
| POST | `/api/v1/patient-relations/catalogue-entries` | createPatientRelationsCatalogueEntry |
| GET | `/api/v1/patient-relations/records` | listPatientRelationsRecords |
| POST | `/api/v1/patient-relations/records` | createPatientRelationsRecord |
| GET | `/api/v1/patient-relations/records/{id}` | getPatientRelationsRecord |
| PATCH | `/api/v1/patient-relations/records/{id}` | updatePatientRelationsRecord |
| GET | `/api/v1/patient-relations/reports/counts` | getPatientRelationsCounts |
| GET | `/api/v1/school-health/catalogue-entries` | listSchoolHealthCatalogueEntries |
| POST | `/api/v1/school-health/catalogue-entries` | createSchoolHealthCatalogueEntry |
| GET | `/api/v1/school-health/records` | listSchoolHealthRecords |
| POST | `/api/v1/school-health/records` | createSchoolHealthRecord |
| GET | `/api/v1/school-health/records/{id}` | getSchoolHealthRecord |
| PATCH | `/api/v1/school-health/records/{id}` | updateSchoolHealthRecord |
| GET | `/api/v1/school-health/reports/counts` | getSchoolHealthCounts |
| GET | `/api/v1/vigilance/catalogue-entries` | listVigilanceCatalogueEntries |
| POST | `/api/v1/vigilance/catalogue-entries` | createVigilanceCatalogueEntry |
| GET | `/api/v1/vigilance/records` | listVigilanceRecords |
| POST | `/api/v1/vigilance/records` | createVigilanceRecord |
| GET | `/api/v1/vigilance/records/{id}` | getVigilanceRecord |
| PATCH | `/api/v1/vigilance/records/{id}` | updateVigilanceRecord |
| GET | `/api/v1/vigilance/reports/counts` | getVigilanceCounts |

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

### `GET /api/v1/correctional-health/catalogue-entries`

Operation: `listCorrectionalHealthCatalogueEntries`  
Tag: correctional_health

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CorrectionalHealthCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/correctional-health/catalogue-entries`

Operation: `createCorrectionalHealthCatalogueEntry`  
Tag: correctional_health

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CorrectionalHealthCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CorrectionalHealthCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/records`

Operation: `listCorrectionalHealthRecords`  
Tag: correctional_health

Blueprint module 98. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (inmate_intake_screening, sick_call_request, supervised_medication_log, medical_clearance_transfer_court) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CorrectionalHealthRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/correctional-health/records`

Operation: `createCorrectionalHealthRecord`  
Tag: correctional_health

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CorrectionalHealthRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (inmate_intake_screening, sick_call_request, supervised_medication_log, medical_clearance_transfer_court) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CorrectionalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/records/{id}`

Operation: `getCorrectionalHealthRecord`  
Tag: correctional_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CorrectionalHealthRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/correctional-health/records/{id}`

Operation: `updateCorrectionalHealthRecord`  
Tag: correctional_health

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CorrectionalHealthRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CorrectionalHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/correctional-health/reports/counts`

Operation: `getCorrectionalHealthCounts`  
Tag: correctional_health

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CorrectionalHealthCounts |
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

### `GET /api/v1/infection-control/catalogue-entries`

Operation: `listInfectionControlCatalogueEntries`  
Tag: infection_control

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InfectionControlCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/infection-control/catalogue-entries`

Operation: `createInfectionControlCatalogueEntry`  
Tag: infection_control

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InfectionControlCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InfectionControlCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/records`

Operation: `listInfectionControlRecords`  
Tag: infection_control

Blueprint module 75. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (hai_log, clabsi_bundle_checklist, ssi_surveillance, hand_hygiene_ppe_audit, needle_stick_exposure_report, isolation_precaution_entry_log) |
| `status` | query | no | string (identified, confirmed, reported, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InfectionControlRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/infection-control/records`

Operation: `createInfectionControlRecord`  
Tag: infection_control

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InfectionControlRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (hai_log, clabsi_bundle_checklist, ssi_surveillance, hand_hygiene_ppe_audit, needle_stick_exposure_report, isolation_precaution_entry_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InfectionControlRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/records/{id}`

Operation: `getInfectionControlRecord`  
Tag: infection_control

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InfectionControlRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/infection-control/records/{id}`

Operation: `updateInfectionControlRecord`  
Tag: infection_control

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `InfectionControlRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (identified, confirmed, reported, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InfectionControlRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/infection-control/reports/counts`

Operation: `getInfectionControlCounts`  
Tag: infection_control

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | InfectionControlCounts |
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

### `GET /api/v1/medico-legal-roi/catalogue-entries`

Operation: `listMedicoLegalRoiCatalogueEntries`  
Tag: medico_legal_roi

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicoLegalRoiCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medico-legal-roi/catalogue-entries`

Operation: `createMedicoLegalRoiCatalogueEntry`  
Tag: medico_legal_roi

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicoLegalRoiCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicoLegalRoiCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/records`

Operation: `listMedicoLegalRoiRecords`  
Tag: medico_legal_roi

Blueprint module 78. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (roi_request_fee_invoice, subpoena_court_order_log, police_case_documentation) |
| `status` | query | no | string (requested, authority_checked, approved, redacted, released, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicoLegalRoiRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medico-legal-roi/records`

Operation: `createMedicoLegalRoiRecord`  
Tag: medico_legal_roi

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicoLegalRoiRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (roi_request_fee_invoice, subpoena_court_order_log, police_case_documentation) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicoLegalRoiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/records/{id}`

Operation: `getMedicoLegalRoiRecord`  
Tag: medico_legal_roi

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MedicoLegalRoiRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/medico-legal-roi/records/{id}`

Operation: `updateMedicoLegalRoiRecord`  
Tag: medico_legal_roi

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MedicoLegalRoiRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (requested, authority_checked, approved, redacted, released, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MedicoLegalRoiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medico-legal-roi/reports/counts`

Operation: `getMedicoLegalRoiCounts`  
Tag: medico_legal_roi

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | MedicoLegalRoiCounts |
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

### `GET /api/v1/patient-relations/catalogue-entries`

Operation: `listPatientRelationsCatalogueEntries`  
Tag: patient_relations

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientRelationsCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-relations/catalogue-entries`

Operation: `createPatientRelationsCatalogueEntry`  
Tag: patient_relations

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientRelationsCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PatientRelationsCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/records`

Operation: `listPatientRelationsRecords`  
Tag: patient_relations

Blueprint module 80. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (grievance_complaint_feedback, interpreter_request_refusal, charity_care_application, safeguarding_report, social_work_discharge_assessment, chaplaincy_visit_request) |
| `status` | query | no | string (received, acknowledged, investigated, response, closed, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientRelationsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-relations/records`

Operation: `createPatientRelationsRecord`  
Tag: patient_relations

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientRelationsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (grievance_complaint_feedback, interpreter_request_refusal, charity_care_application, safeguarding_report, social_work_discharge_assessment, chaplaincy_visit_request) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PatientRelationsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/records/{id}`

Operation: `getPatientRelationsRecord`  
Tag: patient_relations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PatientRelationsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/patient-relations/records/{id}`

Operation: `updatePatientRelationsRecord`  
Tag: patient_relations

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PatientRelationsRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (received, acknowledged, investigated, response, closed, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PatientRelationsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-relations/reports/counts`

Operation: `getPatientRelationsCounts`  
Tag: patient_relations

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | PatientRelationsCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/catalogue-entries`

Operation: `listSchoolHealthCatalogueEntries`  
Tag: school_health

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SchoolHealthCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-health/catalogue-entries`

Operation: `createSchoolHealthCatalogueEntry`  
Tag: school_health

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SchoolHealthCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SchoolHealthCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/records`

Operation: `listSchoolHealthRecords`  
Tag: school_health

Blueprint module 97. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (student_health_screening, school_clinic_visit_log, student_immunisation_record, parent_notification_referral_letter) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SchoolHealthRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/school-health/records`

Operation: `createSchoolHealthRecord`  
Tag: school_health

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SchoolHealthRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (student_health_screening, school_clinic_visit_log, student_immunisation_record, parent_notification_referral_letter) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SchoolHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/records/{id}`

Operation: `getSchoolHealthRecord`  
Tag: school_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SchoolHealthRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/school-health/records/{id}`

Operation: `updateSchoolHealthRecord`  
Tag: school_health

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `SchoolHealthRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | SchoolHealthRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/school-health/reports/counts`

Operation: `getSchoolHealthCounts`  
Tag: school_health

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | SchoolHealthCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/catalogue-entries`

Operation: `listVigilanceCatalogueEntries`  
Tag: vigilance

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | VigilanceCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/vigilance/catalogue-entries`

Operation: `createVigilanceCatalogueEntry`  
Tag: vigilance

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VigilanceCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | VigilanceCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/records`

Operation: `listVigilanceRecords`  
Tag: vigilance

Blueprint module 99. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (adr_report, adr_authority_notification, device_incident_report, product_recall_quarantine) |
| `status` | query | no | string (reported, assessed, causality_assessed, submitted, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | VigilanceRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/vigilance/records`

Operation: `createVigilanceRecord`  
Tag: vigilance

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `VigilanceRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (adr_report, adr_authority_notification, device_incident_report, product_recall_quarantine) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | VigilanceRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/records/{id}`

Operation: `getVigilanceRecord`  
Tag: vigilance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | VigilanceRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/vigilance/records/{id}`

Operation: `updateVigilanceRecord`  
Tag: vigilance

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `VigilanceRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (reported, assessed, causality_assessed, submitted, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | VigilanceRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/vigilance/reports/counts`

Operation: `getVigilanceCounts`  
Tag: vigilance

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | VigilanceCounts |
| default | RFC 9457 problem details | ProblemDetail |
