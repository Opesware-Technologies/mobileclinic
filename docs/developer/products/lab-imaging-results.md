# Lab and imaging results

Product slug: `lab-imaging-results`. 43 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/device-interop/imaging/study-references` | listImagingStudyReferences |
| POST | `/api/v1/device-interop/imaging/study-references` | createImagingStudyReference |
| GET | `/api/v1/device-interop/imaging/study-references/{id}` | getImagingStudyReference |
| PUT | `/api/v1/device-interop/imaging/study-references/{id}` | updateImagingStudyReference |
| GET | `/api/v1/device-interop/imaging/study-references/{id}/dicomweb` | getImagingStudyReferenceDicomWebLinks |
| GET | `/api/v1/device-interop/imaging/study-references/{id}/fhir` | getImagingStudyReferenceFhir |
| GET | `/api/v1/device-interop/lab-interface/messages` | listLabInterfaceMessages |
| POST | `/api/v1/device-interop/lab-interface/messages` | ingestLabInterfaceMessage |
| GET | `/api/v1/device-interop/lab-interface/order-results` | listLabInterfaceOrderResults |
| GET | `/api/v1/device-interop/lab-interface/order-results/{id}` | getLabInterfaceOrderResult |
| POST | `/api/v1/device-interop/lab-interface/order-results/{id}/assign` | assignLabInterfaceOrderResult |
| POST | `/api/v1/device-interop/lab-interface/order-results/{id}/reject` | rejectLabInterfaceOrderResult |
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
| POST | `/api/v1/diagnostics/lab-orders/{id}/results` | recordLabResults |
| POST | `/api/v1/diagnostics/lab-orders/{id}/specimen` | updateLabSpecimen |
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

### `GET /api/v1/device-interop/imaging/study-references`

Operation: `listImagingStudyReferences`  
Tag: device_interop

admin, clinician, radiographer, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (registered, available, cancelled, entered-in-error) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ImagingStudyReferencePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/imaging/study-references`

Operation: `createImagingStudyReference`  
Tag: device_interop

admin or clinician. Registers a DICOM study by Study Instance UID and DICOMweb service root.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ImagingStudyReferenceRequest`

| Field | Type | Required |
|---|---|---|
| `accessionNumber` | string or null | no |
| `description` | string or null | no |
| `dicomWebBaseUrl` | string (uri) | yes |
| `modalities` | array of string | yes |
| `numberOfInstances` | integer or null | no |
| `numberOfSeries` | integer or null | no |
| `patientId` | string | yes |
| `radiologyStudyId` | string or null | no |
| `startedAt` | string or null (date-time) | no |
| `status` | string (registered, available, cancelled, entered-in-error) | no |
| `studyInstanceUid` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | ImagingStudyReference |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/imaging/study-references/{id}`

Operation: `getImagingStudyReference`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ImagingStudyReference |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/device-interop/imaging/study-references/{id}`

Operation: `updateImagingStudyReference`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ImagingStudyReferenceUpdate`

| Field | Type | Required |
|---|---|---|
| `accessionNumber` | string or null | no |
| `description` | string or null | no |
| `dicomWebBaseUrl` | string (uri) | no |
| `modalities` | array of string | no |
| `numberOfInstances` | integer or null | no |
| `numberOfSeries` | integer or null | no |
| `startedAt` | string or null (date-time) | no |
| `status` | string (registered, available, cancelled, entered-in-error) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ImagingStudyReference |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/imaging/study-references/{id}/dicomweb`

Operation: `getImagingStudyReferenceDicomWebLinks`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Links | DicomWebLinks |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/imaging/study-references/{id}/fhir`

Operation: `getImagingStudyReferenceFhir`  
Tag: device_interop

FHIR R4 ImagingStudy (identifier urn:dicom:uid / urn:oid:, modality from the DICOM DCM system, contained Endpoint dicom-wado-rs).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | ImagingStudy | FhirResource |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/lab-interface/messages`

Operation: `listLabInterfaceMessages`  
Tag: device_interop

admin, lab_technician, clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LabInterfaceMessagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/lab-interface/messages`

Operation: `ingestLabInterfaceMessage`  
Tag: device_interop

CLINICAL-RISK. admin or lab_technician. HL7 v2.5.1 ORU^R01 or ASTM E1394 / LIS2-A2 result message; results are matched to lab orders by accession number, unmatched results are parked for review.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LabInterfaceMessageRequest`

| Field | Type | Required |
|---|---|---|
| `format` | string (hl7v2, astm) | yes |
| `message` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ingested | LabInterfaceIngestResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/lab-interface/order-results`

Operation: `listLabInterfaceOrderResults`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `state` | query | no | string (applied, parked, resolved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LabInterfaceOrderResultPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/device-interop/lab-interface/order-results/{id}`

Operation: `getLabInterfaceOrderResult`  
Tag: device_interop

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LabInterfaceOrderResult |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/lab-interface/order-results/{id}/assign`

Operation: `assignLabInterfaceOrderResult`  
Tag: device_interop

CLINICAL-RISK. Parked results only; the same safety rules re-run against the accession given.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `LabInterfaceAssignRequest`

| Field | Type | Required |
|---|---|---|
| `accessionNumber` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Assigned | LabInterfaceOrderResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/device-interop/lab-interface/order-results/{id}/reject`

Operation: `rejectLabInterfaceOrderResult`  
Tag: device_interop

Parked results only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `LabInterfaceRejectRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | LabInterfaceOrderResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/diagnostics/blood-bank/form-records`

Operation: `listBloodBankFormRecords`  
Tag: diagnostics

Flag api.blood_bank (default OFF => 404). Read: admin|clinician; write: clinician. Module 17 (blueprint 2.13). CLINICAL-RISK: no compatibility or cross-match rule is computed; the slip stores the result recorded by staff. patientId optional (donor forms). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (donor_health_screening, donor_deferral_notice, group_crossmatch_slip, cold_chain_issue_voucher, transfusion_reaction_investigation, unit_discard_log) |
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
| `kind` | string (donor_health_screening, donor_deferral_notice, group_crossmatch_slip, cold_chain_issue_voucher, transfusion_reaction_investigation, unit_discard_log) | yes |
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

### `POST /api/v1/diagnostics/lab-orders/{id}/results`

Operation: `recordLabResults`  
Tag: diagnostics

CLINICAL-RISK. Completes the order; results are insert-only. A critical flag raises diagnostics.lab_result.critical. Also the lab_technician (D760); a lab technician cannot order or cancel.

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

CLINICAL-RISK. Records findings and interpretation. Also the radiographer (D760); a radiographer cannot order.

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
