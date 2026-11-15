# Specialty programmes

Product slug: `specialty-programs`. 11 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/specialties/hiv-program-records` | listHivProgramRecords |
| POST | `/api/v1/specialties/hiv-program-records` | createHivProgramRecord |
| GET | `/api/v1/specialties/hiv-program-records/{id}` | getHivProgramRecord |
| POST | `/api/v1/specialties/migrations` | runSpecialtiesMigration |
| POST | `/api/v1/specialties/migrations/tb-dots` | runTbDotsMigration |
| GET | `/api/v1/specialties/pregnancy-records` | listPregnancyRecords |
| POST | `/api/v1/specialties/pregnancy-records` | createPregnancyRecord |
| GET | `/api/v1/specialties/pregnancy-records/{id}` | getPregnancyRecord |
| GET | `/api/v1/specialties/tb-dots-records` | listTbDotsRecords |
| POST | `/api/v1/specialties/tb-dots-records` | createTbDotsRecord |
| GET | `/api/v1/specialties/tb-dots-records/{id}` | getTbDotsRecord |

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
