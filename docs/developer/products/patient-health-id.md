# Patient and Health ID

Product slug: `patient-health-id`. 14 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/patient-access/duplicate-candidates` | listDuplicateCandidates |
| GET | `/api/v1/patient-access/merge-requests` | listMergeRequests |
| POST | `/api/v1/patient-access/merge-requests` | requestPatientMerge |
| GET | `/api/v1/patient-access/merge-requests/{id}` | getMergeRequest |
| POST | `/api/v1/patient-access/merge-requests/{id}/decision` | decideMergeRequest |
| POST | `/api/v1/patient-access/migrations` | runPatientAccessMigration |
| GET | `/api/v1/patient-access/numbering/{id}` | getPatientNumbering |
| PUT | `/api/v1/patient-access/numbering/{id}` | updatePatientNumbering |
| GET | `/api/v1/patient-access/patients` | listPatients |
| POST | `/api/v1/patient-access/patients` | registerPatient |
| GET | `/api/v1/patient-access/patients/{id}` | getPatient |
| PUT | `/api/v1/patient-access/patients/{id}` | updatePatient |
| POST | `/api/v1/patient-access/patients/{id}/archive` | archivePatient |
| PUT | `/api/v1/patient-access/patients/{id}/clinic-number` | changePatientClinicNumber |

### `GET /api/v1/patient-access/duplicate-candidates`

Operation: `listDuplicateCandidates`  
Tag: patient_access

Read only. admin|clinician. Only pairs where BOTH patients are inside the caller's facility scope; unarchived patients only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of candidate pairs | DuplicateCandidatePage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/merge-requests`

Operation: `listMergeRequests`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending_review, approved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MergeRequestPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/merge-requests`

Operation: `requestPatientMerge`  
Tag: patient_access

Records a pending_review request for a matching pair (re-verified server-side). No data is merged. Idempotent by Idempotency-Key; one request per pair.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MergeRequestInput`

| Field | Type | Required |
|---|---|---|
| `patientIdA` | string | yes |
| `patientIdB` | string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | MergeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/merge-requests/{id}`

Operation: `getMergeRequest`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MergeRequest |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/merge-requests/{id}/decision`

Operation: `decideMergeRequest`  
Tag: patient_access

Admin only; never the requester (separation of duties). Records the decision; merge execution is an owner decision and is not implemented.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MergeDecisionInput`

| Field | Type | Required |
|---|---|---|
| `decision` | string (approved, rejected) | yes |
| `note` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided | MergeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/migrations`

Operation: `runPatientAccessMigration`  
Tag: patient_access

Admin only. Idempotent: existing ids are skipped, never overwritten; legacy clinic numbers and registration times are preserved. Each run is audited.

Request body: `MigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | MigrationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/numbering/{id}`

Operation: `getPatientNumbering`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Numbering | Numbering |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/numbering/{id}`

Operation: `updatePatientNumbering`  
Tag: patient_access

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `NumberingRequest`

| Field | Type | Required |
|---|---|---|
| `prefix` | string | yes |
| `start` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Numbering |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients`

Operation: `listPatients`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `ageBracket` | query | no | string (all, pediatric, adult, geriatric) |
| `includeArchived` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients`

Operation: `registerPatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientInput`

| Field | Type | Required |
|---|---|---|
| `age` | integer | yes |
| `chronicConditions` | array of string | no |
| `coordinates` | object | no |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | yes |
| `fullName` | string | yes |
| `gender` | string (male, female, other) | yes |
| `healthDistrict` | string or null | no |
| `knownAllergies` | array of string | no |
| `nationalHealthId` | string or null | no |
| `phone` | string | yes |
| `preferredLanguage` | string or null (en, fr, es, pidgin, fulfulde, None) | no |
| `region` | string or null | no |
| `village` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | Patient |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/{id}`

Operation: `getPatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Patient |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/patients/{id}`

Operation: `updatePatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PatientInput`

| Field | Type | Required |
|---|---|---|
| `age` | integer | yes |
| `chronicConditions` | array of string | no |
| `coordinates` | object | no |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | yes |
| `fullName` | string | yes |
| `gender` | string (male, female, other) | yes |
| `healthDistrict` | string or null | no |
| `knownAllergies` | array of string | no |
| `nationalHealthId` | string or null | no |
| `phone` | string | yes |
| `preferredLanguage` | string or null (en, fr, es, pidgin, fulfulde, None) | no |
| `region` | string or null | no |
| `village` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Patient |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/archive`

Operation: `archivePatient`  
Tag: patient_access

Replaces hard delete; the record is kept.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ArchiveRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Archived |  |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/patients/{id}/clinic-number`

Operation: `changePatientClinicNumber`  
Tag: patient_access

Admin only; audited with reason.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicNumberRequest`

| Field | Type | Required |
|---|---|---|
| `clinicNumber` | string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Patient |
| 403 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
