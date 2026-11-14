# Clinical records

Product slug: `clinical-records`. 10 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/outpatient-clinical/decision-support/alerts` | evaluateClinicalAlerts |
| GET | `/api/v1/outpatient-clinical/encounters` | listPatientEncounters |
| POST | `/api/v1/outpatient-clinical/encounters` | recordEncounter |
| GET | `/api/v1/outpatient-clinical/encounters/{id}` | getEncounter |
| GET | `/api/v1/outpatient-clinical/follow-ups` | listFollowUps |
| POST | `/api/v1/outpatient-clinical/follow-ups/bulk` | bulkAssignFollowUps |
| GET | `/api/v1/outpatient-clinical/follow-ups/{id}` | getFollowUp |
| POST | `/api/v1/outpatient-clinical/follow-ups/{id}/status` | updateFollowUpStatus |
| GET | `/api/v1/outpatient-clinical/preconsults` | listWaitingPreconsults |
| POST | `/api/v1/outpatient-clinical/preconsults` | recordTriage |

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
