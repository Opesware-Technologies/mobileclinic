# Specialty programmes

Product slug: `specialty-programs`. 32 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/specialties/behavioural-health/records` | listBehaviouralHealthForms |
| POST | `/api/v1/specialties/behavioural-health/records` | createBehaviouralHealthForm |
| GET | `/api/v1/specialties/behavioural-health/records/{id}` | getBehaviouralHealthForm |
| PUT | `/api/v1/specialties/behavioural-health/records/{id}` | updateBehaviouralHealthForm |
| GET | `/api/v1/specialties/behavioural-health/reports/record-counts` | countBehaviouralHealthForms |
| GET | `/api/v1/specialties/cardiology/records` | listCardiologyForms |
| POST | `/api/v1/specialties/cardiology/records` | createCardiologyForm |
| GET | `/api/v1/specialties/cardiology/records/{id}` | getCardiologyForm |
| PUT | `/api/v1/specialties/cardiology/records/{id}` | updateCardiologyForm |
| GET | `/api/v1/specialties/cardiology/reports/record-counts` | countCardiologyForms |
| GET | `/api/v1/specialties/hiv-program-records` | listHivProgramRecords |
| POST | `/api/v1/specialties/hiv-program-records` | createHivProgramRecord |
| GET | `/api/v1/specialties/hiv-program-records/{id}` | getHivProgramRecord |
| POST | `/api/v1/specialties/migrations` | runSpecialtiesMigration |
| GET | `/api/v1/specialties/nephrology/records` | listNephrologyForms |
| POST | `/api/v1/specialties/nephrology/records` | createNephrologyForm |
| GET | `/api/v1/specialties/nephrology/records/{id}` | getNephrologyForm |
| PUT | `/api/v1/specialties/nephrology/records/{id}` | updateNephrologyForm |
| GET | `/api/v1/specialties/nephrology/reports/record-counts` | countNephrologyForms |
| GET | `/api/v1/specialties/neurology/records` | listNeurologyForms |
| POST | `/api/v1/specialties/neurology/records` | createNeurologyForm |
| GET | `/api/v1/specialties/neurology/records/{id}` | getNeurologyForm |
| PUT | `/api/v1/specialties/neurology/records/{id}` | updateNeurologyForm |
| GET | `/api/v1/specialties/neurology/reports/record-counts` | countNeurologyForms |
| GET | `/api/v1/specialties/pregnancy-records` | listPregnancyRecords |
| POST | `/api/v1/specialties/pregnancy-records` | createPregnancyRecord |
| GET | `/api/v1/specialties/pregnancy-records/{id}` | getPregnancyRecord |
| GET | `/api/v1/specialties/rehabilitation/records` | listRehabilitationForms |
| POST | `/api/v1/specialties/rehabilitation/records` | createRehabilitationForm |
| GET | `/api/v1/specialties/rehabilitation/records/{id}` | getRehabilitationForm |
| PUT | `/api/v1/specialties/rehabilitation/records/{id}` | updateRehabilitationForm |
| GET | `/api/v1/specialties/rehabilitation/reports/record-counts` | countRehabilitationForms |

### `GET /api/v1/specialties/behavioural-health/records`

Operation: `listBehaviouralHealthForms`  
Tag: behavioural_health

Module 32 behavioural health and psychiatry (blueprint 2.21). CONFIDENTIAL: platform staff never read; segregated_psychotherapy_note is clinician-only and omitted from other roles' lists. No rating-scale total or risk level is computed. Restricted reads: segregated_psychotherapy_note = clinician. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (psychiatric_intake_evaluation, standardised_rating_scale, suicide_risk_assessment, group_therapy_attendance_note, segregated_psychotherapy_note, involuntary_admission_detention, mental_state_examination, safety_plan) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BehaviouralHealthFormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/behavioural-health/records`

Operation: `createBehaviouralHealthForm`  
Tag: behavioural_health

Module 32 behavioural health and psychiatry (blueprint 2.21). CONFIDENTIAL: platform staff never read; segregated_psychotherapy_note is clinician-only and omitted from other roles' lists. No rating-scale total or risk level is computed. Clinician only (placeholder). Audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BehaviouralHealthFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (psychiatric_intake_evaluation, standardised_rating_scale, suicide_risk_assessment, group_therapy_attendance_note, segregated_psychotherapy_note, involuntary_admission_detention, mental_state_examination, safety_plan) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | BehaviouralHealthForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/behavioural-health/records/{id}`

Operation: `getBehaviouralHealthForm`  
Tag: behavioural_health

admin|clinician. Restricted reads: segregated_psychotherapy_note = clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BehaviouralHealthForm |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/behavioural-health/records/{id}`

Operation: `updateBehaviouralHealthForm`  
Tag: behavioural_health

Clinician only (placeholder). Optimistic: If-Match = current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `BehaviouralHealthFormUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | BehaviouralHealthForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/behavioural-health/reports/record-counts`

Operation: `countBehaviouralHealthForms`  
Tag: behavioural_health

Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date-time) |
| `to` | query | yes | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | BehaviouralHealthFormCounts |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/cardiology/records`

Operation: `listCardiologyForms`  
Tag: cardiology

Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16). Procedures and functional tests (ECG, echo, spirometry, catheterisation) belong to module 15. No INR range or dose rule. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (anticoagulation_inr_monitoring, cardiac_rehabilitation_session) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CardiologyFormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/cardiology/records`

Operation: `createCardiologyForm`  
Tag: cardiology

Module 30 cardiology and pulmonology clinic follow-up (blueprint 2.16). Procedures and functional tests (ECG, echo, spirometry, catheterisation) belong to module 15. No INR range or dose rule. Clinician only (placeholder). Audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CardiologyFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (anticoagulation_inr_monitoring, cardiac_rehabilitation_session) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | CardiologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/cardiology/records/{id}`

Operation: `getCardiologyForm`  
Tag: cardiology

admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CardiologyForm |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/cardiology/records/{id}`

Operation: `updateCardiologyForm`  
Tag: cardiology

Clinician only (placeholder). Optimistic: If-Match = current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CardiologyFormUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CardiologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/cardiology/reports/record-counts`

Operation: `countCardiologyForms`  
Tag: cardiology

Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date-time) |
| `to` | query | yes | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CardiologyFormCounts |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/hiv-program-records`

Operation: `listHivProgramRecords`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (active, lost_to_followup, transferred, deceased) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HivProgramRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/hiv-program-records`

Operation: `createHivProgramRecord`  
Tag: specialties

CLINICAL-RISK, highly confidential: reads exclude platform staff. Enrolment only; events carry ids only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HivProgramRequest`

| Field | Type | Required |
|---|---|---|
| `artStartDate` | string or null (date) | no |
| `enrollmentDate` | string (date) | yes |
| `latestCd4` | integer or null (int64) | no |
| `latestViralLoad` | integer or null (int64) | no |
| `patientId` | string | yes |
| `regimen` | string | yes |
| `status` | string (active, lost_to_followup, transferred, deceased) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HivProgramRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/hiv-program-records/{id}`

Operation: `getHivProgramRecord`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HivProgramRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/migrations`

Operation: `runSpecialtiesMigration`  
Tag: specialties

Admin only; flag api.specialties. Idempotent (existing ids skipped, never overwritten). Pregnancy and HIV/ART enrolments keep their ids; patients resolve through patient_access only and must belong to facilityId. HIV values are never echoed: a rejection reason names the field only. enrolledAt is the import time (the legacy records have none).

Request body: `SpecialtiesMigrationRequest`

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

### `GET /api/v1/specialties/nephrology/records`

Operation: `listNephrologyForms`  
Tag: nephrology

Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records). dialysis_water_quality_log is facility-level: facilityId, no patientId. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (dialysis_session_flow_sheet, vascular_access_log, dialysis_water_quality_log, uroflowmetry_post_void_residual, urinary_catheter_cauti_bundle, kidney_transplant_compatibility_checklist, post_transplant_follow_up) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NephrologyFormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/nephrology/records`

Operation: `createNephrologyForm`  
Tag: nephrology

Module 29 nephrology, urology and dialysis (blueprint 2.18; transplant forms as plain records). dialysis_water_quality_log is facility-level: facilityId, no patientId. Clinician only (placeholder). Audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NephrologyFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (dialysis_session_flow_sheet, vascular_access_log, dialysis_water_quality_log, uroflowmetry_post_void_residual, urinary_catheter_cauti_bundle, kidney_transplant_compatibility_checklist, post_transplant_follow_up) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | NephrologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/nephrology/records/{id}`

Operation: `getNephrologyForm`  
Tag: nephrology

admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NephrologyForm |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/nephrology/records/{id}`

Operation: `updateNephrologyForm`  
Tag: nephrology

Clinician only (placeholder). Optimistic: If-Match = current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `NephrologyFormUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | NephrologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/nephrology/reports/record-counts`

Operation: `countNephrologyForms`  
Tag: nephrology

Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date-time) |
| `to` | query | yes | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | NephrologyFormCounts |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/neurology/records`

Operation: `listNeurologyForms`  
Tag: neurology

Module 31 neurology, sleep medicine and genetics (blueprint 2.20). No scale total (Epworth, ISI, NIHSS) is computed. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (eeg_interpretation, emg_nerve_conduction, polysomnography_cpap_titration, epworth_sleepiness_scale, insomnia_severity_index, nihss, seizure_chart, family_pedigree_chart, genetic_counselling_wgs_consent) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NeurologyFormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/neurology/records`

Operation: `createNeurologyForm`  
Tag: neurology

Module 31 neurology, sleep medicine and genetics (blueprint 2.20). No scale total (Epworth, ISI, NIHSS) is computed. Clinician only (placeholder). Audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NeurologyFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (eeg_interpretation, emg_nerve_conduction, polysomnography_cpap_titration, epworth_sleepiness_scale, insomnia_severity_index, nihss, seizure_chart, family_pedigree_chart, genetic_counselling_wgs_consent) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | NeurologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/neurology/records/{id}`

Operation: `getNeurologyForm`  
Tag: neurology

admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NeurologyForm |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/neurology/records/{id}`

Operation: `updateNeurologyForm`  
Tag: neurology

Clinician only (placeholder). Optimistic: If-Match = current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `NeurologyFormUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | NeurologyForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/neurology/reports/record-counts`

Operation: `countNeurologyForms`  
Tag: neurology

Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date-time) |
| `to` | query | yes | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | NeurologyFormCounts |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/pregnancy-records`

Operation: `listPregnancyRecords`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (active, completed, terminated) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PregnancyRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/pregnancy-records`

Operation: `createPregnancyRecord`  
Tag: specialties

CLINICAL-RISK. Clinician only (placeholder). Enrolment only: the TypeScript had no scoring, schedule or status workflow, none is invented.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PregnancyRequest`

| Field | Type | Required |
|---|---|---|
| `expectedDeliveryDate` | string (date) | yes |
| `gravidity` | integer | yes |
| `parity` | integer | yes |
| `patientId` | string | yes |
| `riskFactors` | array of string | no |
| `status` | string (active, completed, terminated) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PregnancyRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/pregnancy-records/{id}`

Operation: `getPregnancyRecord`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PregnancyRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/rehabilitation/records`

Operation: `listRehabilitationForms`  
Tag: rehabilitation

Module 33 rehabilitation and physiotherapy (blueprint 2.25; nutrition forms are module 34). No ROM, strength or FIM score is computed. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (rom_muscle_strength_chart, functional_independence_measure, rehabilitation_progress, limb_measurement_casting, prosthetic_fitting_delivery_signoff, speech_language_assessment, occupational_therapy_assessment) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RehabilitationFormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/rehabilitation/records`

Operation: `createRehabilitationForm`  
Tag: rehabilitation

Module 33 rehabilitation and physiotherapy (blueprint 2.25; nutrition forms are module 34). No ROM, strength or FIM score is computed. Clinician only (placeholder). Audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RehabilitationFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (rom_muscle_strength_chart, functional_independence_measure, rehabilitation_progress, limb_measurement_casting, prosthetic_fitting_delivery_signoff, speech_language_assessment, occupational_therapy_assessment) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | RehabilitationForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/rehabilitation/records/{id}`

Operation: `getRehabilitationForm`  
Tag: rehabilitation

admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RehabilitationForm |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/rehabilitation/records/{id}`

Operation: `updateRehabilitationForm`  
Tag: rehabilitation

Clinician only (placeholder). Optimistic: If-Match = current version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `RehabilitationFormUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RehabilitationForm |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/rehabilitation/reports/record-counts`

Operation: `countRehabilitationForms`  
Tag: rehabilitation

Blueprint specialist report 'sessions completed': records per form type created in [from, to). Counts only, no PHI. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date-time) |
| `to` | query | yes | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | RehabilitationFormCounts |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
