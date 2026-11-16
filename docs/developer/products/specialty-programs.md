# Specialty programmes

Product slug: `specialty-programs`. 117 operations.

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
| GET | `/api/v1/specialties/dental/records` | listDentalFormRecords |
| POST | `/api/v1/specialties/dental/records` | createDentalFormRecord |
| GET | `/api/v1/specialties/dental/records/{id}` | getDentalFormRecord |
| PUT | `/api/v1/specialties/dental/records/{id}` | updateDentalFormRecord |
| GET | `/api/v1/specialties/dental/reports/activity` | getDentalActivityReport |
| GET | `/api/v1/specialties/ent/records` | listEntFormRecords |
| POST | `/api/v1/specialties/ent/records` | createEntFormRecord |
| GET | `/api/v1/specialties/ent/records/{id}` | getEntFormRecord |
| PUT | `/api/v1/specialties/ent/records/{id}` | updateEntFormRecord |
| GET | `/api/v1/specialties/ent/reports/activity` | getEntActivityReport |
| GET | `/api/v1/specialties/hiv-program-records` | listHivProgramRecords |
| POST | `/api/v1/specialties/hiv-program-records` | createHivProgramRecord |
| GET | `/api/v1/specialties/hiv-program-records/{id}` | getHivProgramRecord |
| GET | `/api/v1/specialties/maternity/form-records` | listMaternityFormRecords |
| POST | `/api/v1/specialties/maternity/form-records` | createMaternityFormRecord |
| GET | `/api/v1/specialties/maternity/form-records/{id}` | getMaternityFormRecord |
| PUT | `/api/v1/specialties/maternity/form-records/{id}` | updateMaternityFormRecord |
| POST | `/api/v1/specialties/migrations` | runSpecialtiesMigration |
| POST | `/api/v1/specialties/migrations/tb-dots` | runTbDotsMigration |
| POST | `/api/v1/specialties/nephrology-scores/ckd-classification` | classifyCkd |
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
| GET | `/api/v1/specialties/oncology/adverse-events` | listOncologyAdverseEvents |
| POST | `/api/v1/specialties/oncology/adverse-events` | createOncologyAdverseEvent |
| GET | `/api/v1/specialties/oncology/adverse-events/{id}` | getOncologyAdverseEvent |
| GET | `/api/v1/specialties/oncology/ctcae-catalogues` | listOncologyCtcaeCatalogues |
| POST | `/api/v1/specialties/oncology/ctcae-catalogues` | importOncologyCtcaeCatalogue |
| GET | `/api/v1/specialties/oncology/ctcae-catalogues/{id}/terms` | listOncologyCtcaeTerms |
| GET | `/api/v1/specialties/oncology/icdo-validation` | validateOncologyIcdo |
| GET | `/api/v1/specialties/oncology/records` | listOncologyFormRecords |
| POST | `/api/v1/specialties/oncology/records` | createOncologyFormRecord |
| GET | `/api/v1/specialties/oncology/records/{id}` | getOncologyFormRecord |
| PUT | `/api/v1/specialties/oncology/records/{id}` | updateOncologyFormRecord |
| GET | `/api/v1/specialties/oncology/regimens` | listOncologyRegimens |
| POST | `/api/v1/specialties/oncology/regimens` | createOncologyRegimen |
| GET | `/api/v1/specialties/oncology/regimens/{id}` | getOncologyRegimen |
| PUT | `/api/v1/specialties/oncology/regimens/{id}` | updateOncologyRegimen |
| GET | `/api/v1/specialties/oncology/reports/activity` | getOncologyActivityReport |
| GET | `/api/v1/specialties/oncology/staging-records` | listOncologyStagings |
| POST | `/api/v1/specialties/oncology/staging-records` | createOncologyStaging |
| GET | `/api/v1/specialties/oncology/staging-records/{id}` | getOncologyStaging |
| GET | `/api/v1/specialties/oncology/tnm-references` | listOncologyTnmReferences |
| POST | `/api/v1/specialties/oncology/tnm-references` | importOncologyTnmReference |
| GET | `/api/v1/specialties/ophthalmology/records` | listOphthalmologyFormRecords |
| POST | `/api/v1/specialties/ophthalmology/records` | createOphthalmologyFormRecord |
| GET | `/api/v1/specialties/ophthalmology/records/{id}` | getOphthalmologyFormRecord |
| PUT | `/api/v1/specialties/ophthalmology/records/{id}` | updateOphthalmologyFormRecord |
| GET | `/api/v1/specialties/ophthalmology/reports/activity` | getOphthalmologyActivityReport |
| GET | `/api/v1/specialties/pregnancy-records` | listPregnancyRecords |
| POST | `/api/v1/specialties/pregnancy-records` | createPregnancyRecord |
| GET | `/api/v1/specialties/pregnancy-records/{id}` | getPregnancyRecord |
| GET | `/api/v1/specialties/rehabilitation/records` | listRehabilitationForms |
| POST | `/api/v1/specialties/rehabilitation/records` | createRehabilitationForm |
| GET | `/api/v1/specialties/rehabilitation/records/{id}` | getRehabilitationForm |
| PUT | `/api/v1/specialties/rehabilitation/records/{id}` | updateRehabilitationForm |
| GET | `/api/v1/specialties/rehabilitation/reports/record-counts` | countRehabilitationForms |
| GET | `/api/v1/specialties/standards/cardiology/assessments` | listSpecialtyPackCardiologyAssessments |
| POST | `/api/v1/specialties/standards/cardiology/assessments` | recordSpecialtyPackCardiologyAssessment |
| GET | `/api/v1/specialties/standards/cardiology/assessments/{id}` | getSpecialtyPackCardiologyAssessment |
| POST | `/api/v1/specialties/standards/cardiology/assessments/{id}/review` | reviewSpecialtyPackCardiologyAssessment |
| PUT | `/api/v1/specialties/standards/cardiology/rule-config/{ruleCode}` | setSpecialtyPackCardiologyRuleConfig |
| GET | `/api/v1/specialties/standards/cardiology/standards` | listSpecialtyPackCardiologyStandards |
| GET | `/api/v1/specialties/standards/dental/assessments` | listSpecialtyPackDentalAssessments |
| POST | `/api/v1/specialties/standards/dental/assessments` | recordSpecialtyPackDentalAssessment |
| GET | `/api/v1/specialties/standards/dental/assessments/{id}` | getSpecialtyPackDentalAssessment |
| POST | `/api/v1/specialties/standards/dental/assessments/{id}/review` | reviewSpecialtyPackDentalAssessment |
| PUT | `/api/v1/specialties/standards/dental/rule-config/{ruleCode}` | setSpecialtyPackDentalRuleConfig |
| GET | `/api/v1/specialties/standards/dental/standards` | listSpecialtyPackDentalStandards |
| GET | `/api/v1/specialties/standards/ent/assessments` | listSpecialtyPackEntAssessments |
| POST | `/api/v1/specialties/standards/ent/assessments` | recordSpecialtyPackEntAssessment |
| GET | `/api/v1/specialties/standards/ent/assessments/{id}` | getSpecialtyPackEntAssessment |
| POST | `/api/v1/specialties/standards/ent/assessments/{id}/review` | reviewSpecialtyPackEntAssessment |
| PUT | `/api/v1/specialties/standards/ent/rule-config/{ruleCode}` | setSpecialtyPackEntRuleConfig |
| GET | `/api/v1/specialties/standards/ent/standards` | listSpecialtyPackEntStandards |
| GET | `/api/v1/specialties/standards/neurology/assessments` | listSpecialtyPackNeurologyAssessments |
| POST | `/api/v1/specialties/standards/neurology/assessments` | recordSpecialtyPackNeurologyAssessment |
| GET | `/api/v1/specialties/standards/neurology/assessments/{id}` | getSpecialtyPackNeurologyAssessment |
| POST | `/api/v1/specialties/standards/neurology/assessments/{id}/review` | reviewSpecialtyPackNeurologyAssessment |
| PUT | `/api/v1/specialties/standards/neurology/rule-config/{ruleCode}` | setSpecialtyPackNeurologyRuleConfig |
| GET | `/api/v1/specialties/standards/neurology/standards` | listSpecialtyPackNeurologyStandards |
| GET | `/api/v1/specialties/standards/ophthalmology/assessments` | listSpecialtyPackOphthalmologyAssessments |
| POST | `/api/v1/specialties/standards/ophthalmology/assessments` | recordSpecialtyPackOphthalmologyAssessment |
| GET | `/api/v1/specialties/standards/ophthalmology/assessments/{id}` | getSpecialtyPackOphthalmologyAssessment |
| POST | `/api/v1/specialties/standards/ophthalmology/assessments/{id}/review` | reviewSpecialtyPackOphthalmologyAssessment |
| PUT | `/api/v1/specialties/standards/ophthalmology/rule-config/{ruleCode}` | setSpecialtyPackOphthalmologyRuleConfig |
| GET | `/api/v1/specialties/standards/ophthalmology/standards` | listSpecialtyPackOphthalmologyStandards |
| GET | `/api/v1/specialties/tb-dots-records` | listTbDotsRecords |
| POST | `/api/v1/specialties/tb-dots-records` | createTbDotsRecord |
| GET | `/api/v1/specialties/tb-dots-records/{id}` | getTbDotsRecord |
| GET | `/api/v1/standards-pack/behavioural-health/assessments` | listBehaviouralHealthAssessments |
| POST | `/api/v1/standards-pack/behavioural-health/assessments` | recordBehaviouralHealthAssessment |
| GET | `/api/v1/standards-pack/behavioural-health/assessments/{id}` | getBehaviouralHealthAssessment |
| POST | `/api/v1/standards-pack/behavioural-health/assessments/{id}/review` | reviewBehaviouralHealthAssessment |
| GET | `/api/v1/standards-pack/behavioural-health/standards` | listBehaviouralHealthStandards |
| GET | `/api/v1/standards-pack/rehabilitation/assessments` | listRehabilitationAssessments |
| POST | `/api/v1/standards-pack/rehabilitation/assessments` | recordRehabilitationAssessment |
| GET | `/api/v1/standards-pack/rehabilitation/assessments/{id}` | getRehabilitationAssessment |
| POST | `/api/v1/standards-pack/rehabilitation/assessments/{id}/review` | reviewRehabilitationAssessment |
| GET | `/api/v1/standards-pack/rehabilitation/standards` | listRehabilitationStandards |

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

### `GET /api/v1/specialties/dental/records`

Operation: `listDentalFormRecords`  
Tag: dental

Module 25 dental & oral health (blueprint 2.22); flag api.dental. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (odontogram, periodontal_chart, endodontic_treatment, dental_lab_work_order, orthodontic_treatment_plan) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DentalFormRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/dental/records`

Operation: `createDentalFormRecord`  
Tag: dental

Module 25 dental & oral health (blueprint 2.22); flag api.dental. clinician. Emits specialties.dental.record_created (ids only); audited CREATE_ENCOUNTER for patient forms.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DentalFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (odontogram, periodontal_chart, endodontic_treatment, dental_lab_work_order, orthodontic_treatment_plan) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DentalFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/dental/records/{id}`

Operation: `getDentalFormRecord`  
Tag: dental

Module 25 dental & oral health (blueprint 2.22); flag api.dental. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DentalFormRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/dental/records/{id}`

Operation: `updateDentalFormRecord`  
Tag: dental

Module 25 dental & oral health (blueprint 2.22); flag api.dental. clinician. Revises notes and answers; emits specialties.dental.record_updated. Records are never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `DentalFormRevision`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DentalFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/dental/reports/activity`

Operation: `getDentalActivityReport`  
Tag: dental

Module 25 dental & oral health (blueprint 2.22); flag api.dental. admin|clinician. Inclusive dates (UTC), at most 366 days.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date) |
| `to` | query | yes | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | SpecialtyActivityReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ent/records`

Operation: `listEntFormRecords`  
Tag: ent

Module 27 ENT & audiology (blueprint 2.23); flag api.ent. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (pure_tone_audiogram_tympanometry, nasal_endoscopy_laryngoscopy, hearing_aid_fitting) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EntFormRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/ent/records`

Operation: `createEntFormRecord`  
Tag: ent

Module 27 ENT & audiology (blueprint 2.23); flag api.ent. clinician. Emits specialties.ent.record_created (ids only); audited CREATE_ENCOUNTER for patient forms.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EntFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (pure_tone_audiogram_tympanometry, nasal_endoscopy_laryngoscopy, hearing_aid_fitting) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | EntFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ent/records/{id}`

Operation: `getEntFormRecord`  
Tag: ent

Module 27 ENT & audiology (blueprint 2.23); flag api.ent. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EntFormRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/ent/records/{id}`

Operation: `updateEntFormRecord`  
Tag: ent

Module 27 ENT & audiology (blueprint 2.23); flag api.ent. clinician. Revises notes and answers; emits specialties.ent.record_updated. Records are never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `EntFormRevision`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | EntFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ent/reports/activity`

Operation: `getEntActivityReport`  
Tag: ent

Module 27 ENT & audiology (blueprint 2.23); flag api.ent. admin|clinician. Inclusive dates (UTC), at most 366 days.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date) |
| `to` | query | yes | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | SpecialtyActivityReport |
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

### `GET /api/v1/specialties/maternity/form-records`

Operation: `listMaternityFormRecords`  
Tag: specialties

Flag api.specialties (default OFF => 404). Read: admin|clinician; write: clinician. Module 23 (blueprint 2.8). Answers stored as entered: no partograph alert line, ANC schedule or risk threshold is computed. linkedPatientId links the infant of a PMTCT pair. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (anc_card, birth_preparedness_plan, partograph, labour_delivery_record, caesarean_checklist, postnatal_care_mother, pmtct_pair_register, family_planning_log, cervical_screening, maternal_death_notification) |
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

### `POST /api/v1/specialties/maternity/form-records`

Operation: `createMaternityFormRecord`  
Tag: specialties

Flag api.specialties (default OFF => 404). Read: admin|clinician; write: clinician. Module 23 (blueprint 2.8). Answers stored as entered: no partograph alert line, ANC schedule or risk threshold is computed. linkedPatientId links the infant of a PMTCT pair.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MaternityFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (anc_card, birth_preparedness_plan, partograph, labour_delivery_record, caesarean_checklist, postnatal_care_mother, pmtct_pair_register, family_planning_log, cervical_screening, maternal_death_notification) | yes |
| `linkedPatientId` | string or null | no |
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

### `GET /api/v1/specialties/maternity/form-records/{id}`

Operation: `getMaternityFormRecord`  
Tag: specialties

Flag api.specialties (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/maternity/form-records/{id}`

Operation: `updateMaternityFormRecord`  
Tag: specialties

Flag api.specialties (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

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

### `POST /api/v1/specialties/migrations/tb-dots`

Operation: `runTbDotsMigration`  
Tag: specialties

Admin only; flag api.specialties. Idempotent (existing ids skipped, never overwritten). Patients resolve through patient_access and must belong to facilityId. enrolledAt is the import time.

Request body: `TbDotsMigrationRequest`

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

### `POST /api/v1/specialties/nephrology-scores/ckd-classification`

Operation: `classifyCkd`  
Tag: nephrology

Flag api.nephrology (default OFF => 404). KDIGO 2012/2024 GFR (G1-G5) and albuminuria (A1-A3) categories and the heat-map risk. Stateless; clinician review required. Roles admin|clinician (placeholders).

Request body: `CkdClassificationRequest`

| Field | Type | Required |
|---|---|---|
| `acr` | number | no |
| `acrUnit` | string (mg_per_g, mg_per_mmol) | no |
| `albuminuriaCategory` | string (A1, A2, A3) | no |
| `egfr` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Classification | CkdClassification |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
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

### `GET /api/v1/specialties/oncology/adverse-events`

Operation: `listOncologyAdverseEvents`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OncologyAdverseEventPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/adverse-events`

Operation: `createOncologyAdverseEvent`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. clinician. The grade must be one the imported CTCAE term defines. Immutable; emits specialties.oncology.adverse_event_recorded (ids and grade only); audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyAdverseEventRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueId` | string | yes |
| `facilityId` | string | yes |
| `grade` | integer | yes |
| `note` | string or null | no |
| `onsetDate` | string (date) | yes |
| `patientId` | string | yes |
| `termCode` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OncologyAdverseEvent |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/adverse-events/{id}`

Operation: `getOncologyAdverseEvent`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyAdverseEvent |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/ctcae-catalogues`

Operation: `listOncologyCtcaeCatalogues`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, at most 200.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyReferenceSetList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/ctcae-catalogues`

Operation: `importOncologyCtcaeCatalogue`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin. Imports the CTCAE term catalogue with each term's defined grades and the CTCAE version. Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyCtcaeImportRequest`

| Field | Type | Required |
|---|---|---|
| `edition` | string | yes |
| `source` | string | yes |
| `terms` | array of OncologyCtcaeTerm | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Imported | OncologyReferenceSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/ctcae-catalogues/{id}/terms`

Operation: `listOncologyCtcaeTerms`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician; ordered by code; q matches code or name.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OncologyCtcaeTermPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/icdo-validation`

Operation: `validateOncologyIcdo`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician. ICD-O-3 FORMAT check of a topography (C00-C80) and/or morphology (nnnn/b[g]); does not check that the code exists.

| Parameter | In | Required | Type |
|---|---|---|---|
| `topography` | query | no | string |
| `morphology` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyIcdoValidation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/records`

Operation: `listOncologyFormRecords`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (tnm_staging, tumour_board_case_summary, bsa_chemotherapy_dosing_administration, chemotherapy_toxicity_grading_ctcae, chemotherapy_spill_cleanup_checklist, radiation_therapy_dosimetry_plan, radiotherapy_daily_treatment_record) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OncologyFormRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/records`

Operation: `createOncologyFormRecord`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. clinician. Emits specialties.oncology.record_created (ids only); audited CREATE_ENCOUNTER for patient forms.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (tnm_staging, tumour_board_case_summary, bsa_chemotherapy_dosing_administration, chemotherapy_toxicity_grading_ctcae, chemotherapy_spill_cleanup_checklist, radiation_therapy_dosimetry_plan, radiotherapy_daily_treatment_record) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `regimenId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OncologyFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/records/{id}`

Operation: `getOncologyFormRecord`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyFormRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/oncology/records/{id}`

Operation: `updateOncologyFormRecord`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. clinician. Revises notes and answers; emits specialties.oncology.record_updated. Records are never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `OncologyFormRevision`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `regimenId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | OncologyFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/regimens`

Operation: `listOncologyRegimens`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OncologyRegimenPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/regimens`

Operation: `createOncologyRegimen`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). admin. Audited UPDATE_SYSTEM_CONFIG; emits specialties.oncology.regimen_created.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyRegimenRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `description` | string or null | no |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OncologyRegimen |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/regimens/{id}`

Operation: `getOncologyRegimen`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyRegimen |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/oncology/regimens/{id}`

Operation: `updateOncologyRegimen`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. CLINICAL-RISK: the clinic's own regimen catalogue, EMPTY by default (nothing is seeded). admin. Renames, re-describes or (de)activates; never deleted. Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `OncologyRegimenRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `description` | string or null | no |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | OncologyRegimen |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/reports/activity`

Operation: `getOncologyActivityReport`  
Tag: oncology

Module 28 oncology, chemotherapy & radiation oncology (blueprint 2.19 and the radiation-oncology forms of 2.14); flag api.oncology. admin|clinician. Inclusive dates (UTC), at most 366 days.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date) |
| `to` | query | yes | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | SpecialtyActivityReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/staging-records`

Operation: `listOncologyStagings`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OncologyStagingPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/staging-records`

Operation: `createOncologyStaging`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. clinician. Stage group from the imported grouping table; the AJCC/UICC edition is recorded on the record. Immutable; emits specialties.oncology.staging_recorded (ids only); audited CREATE_ENCOUNTER.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyStagingRequest`

| Field | Type | Required |
|---|---|---|
| `basis` | string (clinical, pathological) | yes |
| `facilityId` | string | yes |
| `icdoMorphology` | string or null | no |
| `icdoTopography` | string or null | no |
| `m` | string | yes |
| `n` | string | yes |
| `note` | string or null | no |
| `patientId` | string | yes |
| `stagedOn` | string (date) | yes |
| `t` | string | yes |
| `tnmReferenceId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OncologyStaging |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/staging-records/{id}`

Operation: `getOncologyStaging`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyStaging |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/oncology/tnm-references`

Operation: `listOncologyTnmReferences`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, at most 200.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OncologyReferenceSetList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/oncology/tnm-references`

Operation: `importOncologyTnmReference`  
Tag: oncology

Module 28 oncology; flag api.oncology (default OFF => 404). CLINICAL-RISK: reference data is imported by the clinic with its edition (nothing is shipped), 422 NOT_CONFIGURED until then. admin. Imports one stage-grouping table (site + AJCC/UICC + edition); becomes the active set for that site and system. Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OncologyTnmImportRequest`

| Field | Type | Required |
|---|---|---|
| `edition` | string | yes |
| `rules` | array of OncologyTnmRule | yes |
| `siteCode` | string | yes |
| `source` | string | yes |
| `stagingSystem` | string (AJCC, UICC) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Imported | OncologyReferenceSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ophthalmology/records`

Operation: `listOphthalmologyFormRecords`  
Tag: ophthalmology

Module 26 ophthalmology & optometry (blueprint 2.23); flag api.ophthalmology. admin|clinician; newest first, in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (visual_acuity_refraction, intraocular_pressure_log, slit_lamp_exam, eyeglass_contact_lens_prescription, cataract_surgery_biometry) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OphthalmologyFormRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/ophthalmology/records`

Operation: `createOphthalmologyFormRecord`  
Tag: ophthalmology

Module 26 ophthalmology & optometry (blueprint 2.23); flag api.ophthalmology. clinician. Emits specialties.ophthalmology.record_created (ids only); audited CREATE_ENCOUNTER for patient forms.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OphthalmologyFormRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (visual_acuity_refraction, intraocular_pressure_log, slit_lamp_exam, eyeglass_contact_lens_prescription, cataract_surgery_biometry) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OphthalmologyFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ophthalmology/records/{id}`

Operation: `getOphthalmologyFormRecord`  
Tag: ophthalmology

Module 26 ophthalmology & optometry (blueprint 2.23); flag api.ophthalmology. admin|clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OphthalmologyFormRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/specialties/ophthalmology/records/{id}`

Operation: `updateOphthalmologyFormRecord`  
Tag: ophthalmology

Module 26 ophthalmology & optometry (blueprint 2.23); flag api.ophthalmology. clinician. Revises notes and answers; emits specialties.ophthalmology.record_updated. Records are never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `OphthalmologyFormRevision`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | OphthalmologyFormRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/ophthalmology/reports/activity`

Operation: `getOphthalmologyActivityReport`  
Tag: ophthalmology

Module 26 ophthalmology & optometry (blueprint 2.23); flag api.ophthalmology. admin|clinician. Inclusive dates (UTC), at most 366 days.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | yes | string (date) |
| `to` | query | yes | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | SpecialtyActivityReport |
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

### `GET /api/v1/specialties/standards/cardiology/assessments`

Operation: `listSpecialtyPackCardiologyAssessments`  
Tag: cardiology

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

### `POST /api/v1/specialties/standards/cardiology/assessments`

Operation: `recordSpecialtyPackCardiologyAssessment`  
Tag: cardiology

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

### `GET /api/v1/specialties/standards/cardiology/assessments/{id}`

Operation: `getSpecialtyPackCardiologyAssessment`  
Tag: cardiology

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

### `POST /api/v1/specialties/standards/cardiology/assessments/{id}/review`

Operation: `reviewSpecialtyPackCardiologyAssessment`  
Tag: cardiology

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

### `PUT /api/v1/specialties/standards/cardiology/rule-config/{ruleCode}`

Operation: `setSpecialtyPackCardiologyRuleConfig`  
Tag: cardiology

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

### `GET /api/v1/specialties/standards/cardiology/standards`

Operation: `listSpecialtyPackCardiologyStandards`  
Tag: cardiology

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

### `GET /api/v1/specialties/standards/dental/assessments`

Operation: `listSpecialtyPackDentalAssessments`  
Tag: dental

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

### `POST /api/v1/specialties/standards/dental/assessments`

Operation: `recordSpecialtyPackDentalAssessment`  
Tag: dental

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

### `GET /api/v1/specialties/standards/dental/assessments/{id}`

Operation: `getSpecialtyPackDentalAssessment`  
Tag: dental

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

### `POST /api/v1/specialties/standards/dental/assessments/{id}/review`

Operation: `reviewSpecialtyPackDentalAssessment`  
Tag: dental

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

### `PUT /api/v1/specialties/standards/dental/rule-config/{ruleCode}`

Operation: `setSpecialtyPackDentalRuleConfig`  
Tag: dental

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

### `GET /api/v1/specialties/standards/dental/standards`

Operation: `listSpecialtyPackDentalStandards`  
Tag: dental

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

### `GET /api/v1/specialties/standards/ent/assessments`

Operation: `listSpecialtyPackEntAssessments`  
Tag: ent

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

### `POST /api/v1/specialties/standards/ent/assessments`

Operation: `recordSpecialtyPackEntAssessment`  
Tag: ent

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

### `GET /api/v1/specialties/standards/ent/assessments/{id}`

Operation: `getSpecialtyPackEntAssessment`  
Tag: ent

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

### `POST /api/v1/specialties/standards/ent/assessments/{id}/review`

Operation: `reviewSpecialtyPackEntAssessment`  
Tag: ent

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

### `PUT /api/v1/specialties/standards/ent/rule-config/{ruleCode}`

Operation: `setSpecialtyPackEntRuleConfig`  
Tag: ent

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

### `GET /api/v1/specialties/standards/ent/standards`

Operation: `listSpecialtyPackEntStandards`  
Tag: ent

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

### `GET /api/v1/specialties/standards/neurology/assessments`

Operation: `listSpecialtyPackNeurologyAssessments`  
Tag: neurology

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

### `POST /api/v1/specialties/standards/neurology/assessments`

Operation: `recordSpecialtyPackNeurologyAssessment`  
Tag: neurology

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

### `GET /api/v1/specialties/standards/neurology/assessments/{id}`

Operation: `getSpecialtyPackNeurologyAssessment`  
Tag: neurology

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

### `POST /api/v1/specialties/standards/neurology/assessments/{id}/review`

Operation: `reviewSpecialtyPackNeurologyAssessment`  
Tag: neurology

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

### `PUT /api/v1/specialties/standards/neurology/rule-config/{ruleCode}`

Operation: `setSpecialtyPackNeurologyRuleConfig`  
Tag: neurology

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

### `GET /api/v1/specialties/standards/neurology/standards`

Operation: `listSpecialtyPackNeurologyStandards`  
Tag: neurology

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

### `GET /api/v1/specialties/standards/ophthalmology/assessments`

Operation: `listSpecialtyPackOphthalmologyAssessments`  
Tag: ophthalmology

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

### `POST /api/v1/specialties/standards/ophthalmology/assessments`

Operation: `recordSpecialtyPackOphthalmologyAssessment`  
Tag: ophthalmology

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

### `GET /api/v1/specialties/standards/ophthalmology/assessments/{id}`

Operation: `getSpecialtyPackOphthalmologyAssessment`  
Tag: ophthalmology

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

### `POST /api/v1/specialties/standards/ophthalmology/assessments/{id}/review`

Operation: `reviewSpecialtyPackOphthalmologyAssessment`  
Tag: ophthalmology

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

### `PUT /api/v1/specialties/standards/ophthalmology/rule-config/{ruleCode}`

Operation: `setSpecialtyPackOphthalmologyRuleConfig`  
Tag: ophthalmology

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

### `GET /api/v1/specialties/standards/ophthalmology/standards`

Operation: `listSpecialtyPackOphthalmologyStandards`  
Tag: ophthalmology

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

### `GET /api/v1/specialties/tb-dots-records`

Operation: `listTbDotsRecords`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (active, completed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TbDotsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/specialties/tb-dots-records`

Operation: `createTbDotsRecord`  
Tag: specialties

CLINICAL-RISK. Clinician only (placeholder). Enrolment only: the TypeScript had no edit, scoring or schedule (phase/GeneXpert/status are its literals verbatim).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TbDotsRequest`

| Field | Type | Required |
|---|---|---|
| `adherencePct` | integer | no |
| `enrollmentDate` | string (date) | no |
| `geneXpertStatus` | string (MTB Detected / RIF Sensitive, Smear Negative / Clinical TB) | yes |
| `patientId` | string | yes |
| `phase` | string (Intensive (2HRZE), Continuation (4HR)) | yes |
| `status` | string (active, completed) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | TbDotsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/specialties/tb-dots-records/{id}`

Operation: `getTbDotsRecord`  
Tag: specialties

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TbDotsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/behavioural-health/assessments`

Operation: `listBehaviouralHealthAssessments`  
Tag: behavioural_health

Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BehaviouralHealthAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/behavioural-health/assessments`

Operation: `recordBehaviouralHealthAssessment`  
Tag: behavioural_health

Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BehaviouralHealthAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | BehaviouralHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/behavioural-health/assessments/{id}`

Operation: `getBehaviouralHealthAssessment`  
Tag: behavioural_health

Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BehaviouralHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/behavioural-health/assessments/{id}/review`

Operation: `reviewBehaviouralHealthAssessment`  
Tag: behavioural_health

Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `BehaviouralHealthReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | BehaviouralHealthAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/behavioural-health/standards`

Operation: `listBehaviouralHealthStandards`  
Tag: behavioural_health

Flag api.behavioural_health (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BehaviouralHealthStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/rehabilitation/assessments`

Operation: `listRehabilitationAssessments`  
Tag: rehabilitation

Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RehabilitationAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/rehabilitation/assessments`

Operation: `recordRehabilitationAssessment`  
Tag: rehabilitation

Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RehabilitationAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RehabilitationAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/rehabilitation/assessments/{id}`

Operation: `getRehabilitationAssessment`  
Tag: rehabilitation

Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RehabilitationAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/rehabilitation/assessments/{id}/review`

Operation: `reviewRehabilitationAssessment`  
Tag: rehabilitation

Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `RehabilitationReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | RehabilitationAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/rehabilitation/standards`

Operation: `listRehabilitationStandards`  
Tag: rehabilitation

Flag api.rehabilitation (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RehabilitationStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
