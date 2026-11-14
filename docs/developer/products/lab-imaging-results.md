# Lab and imaging results

Product slug: `lab-imaging-results`. 11 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/diagnostics/lab-orders` | listLabOrders |
| POST | `/api/v1/diagnostics/lab-orders` | orderLabTest |
| GET | `/api/v1/diagnostics/lab-orders/{id}` | getLabOrder |
| POST | `/api/v1/diagnostics/lab-orders/{id}/cancel` | cancelLabOrder |
| POST | `/api/v1/diagnostics/lab-orders/{id}/results` | recordLabResults |
| POST | `/api/v1/diagnostics/lab-orders/{id}/specimen` | updateLabSpecimen |
| POST | `/api/v1/diagnostics/migrations` | runDiagnosticsMigration |
| GET | `/api/v1/diagnostics/radiology-studies` | listRadiologyStudies |
| POST | `/api/v1/diagnostics/radiology-studies` | orderRadiologyStudy |
| GET | `/api/v1/diagnostics/radiology-studies/{id}` | getRadiologyStudy |
| POST | `/api/v1/diagnostics/radiology-studies/{id}/complete` | completeRadiologyStudy |

### `GET /api/v1/diagnostics/lab-orders`

Operation: `listLabOrders`  
Tag: diagnostics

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

CLINICAL-RISK. Clinician only. Assigns the accession number atomically.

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
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/lab-orders/{id}`

Operation: `getLabOrder`  
Tag: diagnostics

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

### `POST /api/v1/diagnostics/lab-orders/{id}/results`

Operation: `recordLabResults`  
Tag: diagnostics

CLINICAL-RISK. Completes the order; results are insert-only. A critical flag raises diagnostics.lab_result.critical.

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

collected/received stamp their time the first time only; completed or cancelled orders are final.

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

### `GET /api/v1/diagnostics/radiology-studies`

Operation: `listRadiologyStudies`  
Tag: diagnostics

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
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/radiology-studies/{id}`

Operation: `getRadiologyStudy`  
Tag: diagnostics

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

CLINICAL-RISK. Records findings and interpretation.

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
