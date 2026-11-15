# Specialty programmes

Product slug: `specialty-programs`. 35 operations.

| Method | Path | Operation |
|---|---|---|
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
| POST | `/api/v1/specialties/migrations` | runSpecialtiesMigration |
| POST | `/api/v1/specialties/migrations/tb-dots` | runTbDotsMigration |
| GET | `/api/v1/specialties/oncology/records` | listOncologyFormRecords |
| POST | `/api/v1/specialties/oncology/records` | createOncologyFormRecord |
| GET | `/api/v1/specialties/oncology/records/{id}` | getOncologyFormRecord |
| PUT | `/api/v1/specialties/oncology/records/{id}` | updateOncologyFormRecord |
| GET | `/api/v1/specialties/oncology/regimens` | listOncologyRegimens |
| POST | `/api/v1/specialties/oncology/regimens` | createOncologyRegimen |
| GET | `/api/v1/specialties/oncology/regimens/{id}` | getOncologyRegimen |
| PUT | `/api/v1/specialties/oncology/regimens/{id}` | updateOncologyRegimen |
| GET | `/api/v1/specialties/oncology/reports/activity` | getOncologyActivityReport |
| GET | `/api/v1/specialties/ophthalmology/records` | listOphthalmologyFormRecords |
| POST | `/api/v1/specialties/ophthalmology/records` | createOphthalmologyFormRecord |
| GET | `/api/v1/specialties/ophthalmology/records/{id}` | getOphthalmologyFormRecord |
| PUT | `/api/v1/specialties/ophthalmology/records/{id}` | updateOphthalmologyFormRecord |
| GET | `/api/v1/specialties/ophthalmology/reports/activity` | getOphthalmologyActivityReport |
| GET | `/api/v1/specialties/pregnancy-records` | listPregnancyRecords |
| POST | `/api/v1/specialties/pregnancy-records` | createPregnancyRecord |
| GET | `/api/v1/specialties/pregnancy-records/{id}` | getPregnancyRecord |
| GET | `/api/v1/specialties/tb-dots-records` | listTbDotsRecords |
| POST | `/api/v1/specialties/tb-dots-records` | createTbDotsRecord |
| GET | `/api/v1/specialties/tb-dots-records/{id}` | getTbDotsRecord |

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
