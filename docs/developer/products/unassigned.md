# Unassigned operations (generic resources)

Product slug: `unassigned`. 50 operations.

These operations are generic module resources that are not assigned to an API product yet.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/analytics-ai/ai-decisions` | listAiDecisions |
| GET | `/api/v1/analytics-ai/ai-decisions/{id}` | getAiDecision |
| GET | `/api/v1/analytics-ai/ner-scrub-requests` | listNerScrubRequests |
| POST | `/api/v1/analytics-ai/ner-scrub-requests` | createNerScrubRequest |
| GET | `/api/v1/analytics-ai/ner-scrub-requests/{id}` | getNerScrubRequest |
| PUT | `/api/v1/analytics-ai/ner-scrub-requests/{id}` | updateNerScrubRequest |
| GET | `/api/v1/governance/audit-log-entries` | listAuditLogEntries |
| GET | `/api/v1/governance/audit-log-entries/{id}` | getAuditLogEntry |
| GET | `/api/v1/hospital-operations/inventory-items` | listInventoryItems |
| POST | `/api/v1/hospital-operations/inventory-items` | createInventoryItem |
| GET | `/api/v1/hospital-operations/inventory-items/{id}` | getInventoryItem |
| PUT | `/api/v1/hospital-operations/inventory-items/{id}` | updateInventoryItem |
| GET | `/api/v1/orders-medication/dispensations` | listDispensations |
| POST | `/api/v1/orders-medication/dispensations` | createDispensation |
| GET | `/api/v1/orders-medication/dispensations/{id}` | getDispensation |
| PUT | `/api/v1/orders-medication/dispensations/{id}` | updateDispensation |
| GET | `/api/v1/orders-medication/medication-orders` | listMedicationOrders |
| POST | `/api/v1/orders-medication/medication-orders` | createMedicationOrder |
| GET | `/api/v1/orders-medication/medication-orders/{id}` | getMedicationOrder |
| PUT | `/api/v1/orders-medication/medication-orders/{id}` | updateMedicationOrder |
| GET | `/api/v1/orders-medication/prescriptions` | listPrescriptions |
| POST | `/api/v1/orders-medication/prescriptions` | createPrescription |
| GET | `/api/v1/orders-medication/prescriptions/{id}` | getPrescription |
| PUT | `/api/v1/orders-medication/prescriptions/{id}` | updatePrescription |
| GET | `/api/v1/patient-access/appointments` | listAppointments |
| POST | `/api/v1/patient-access/appointments` | createAppointment |
| GET | `/api/v1/patient-access/appointments/{id}` | getAppointment |
| PUT | `/api/v1/patient-access/appointments/{id}` | updateAppointment |
| GET | `/api/v1/research-ctms/export-jobs` | listExportJobs |
| POST | `/api/v1/research-ctms/export-jobs` | createExportJob |
| GET | `/api/v1/research-ctms/export-jobs/{id}` | getExportJob |
| PUT | `/api/v1/research-ctms/export-jobs/{id}` | updateExportJob |
| GET | `/api/v1/research-ctms/licensing-agreements` | listLicensingAgreements |
| POST | `/api/v1/research-ctms/licensing-agreements` | createLicensingAgreement |
| GET | `/api/v1/research-ctms/licensing-agreements/{id}` | getLicensingAgreement |
| PUT | `/api/v1/research-ctms/licensing-agreements/{id}` | updateLicensingAgreement |
| GET | `/api/v1/research-ctms/pipelines` | listPipelines |
| POST | `/api/v1/research-ctms/pipelines` | createPipeline |
| GET | `/api/v1/research-ctms/pipelines/{id}` | getPipeline |
| PUT | `/api/v1/research-ctms/pipelines/{id}` | updatePipeline |
| GET | `/api/v1/research-ctms/scrubbing-logs` | listScrubbingLogs |
| POST | `/api/v1/research-ctms/scrubbing-logs` | createScrubbingLog |
| GET | `/api/v1/research-ctms/scrubbing-logs/{id}` | getScrubbingLog |
| PUT | `/api/v1/research-ctms/scrubbing-logs/{id}` | updateScrubbingLog |
| GET | `/api/v1/sync/pull` | syncPull |
| POST | `/api/v1/sync/push` | syncPush |
| GET | `/api/v1/workforce/staff-shifts` | listStaffShifts |
| POST | `/api/v1/workforce/staff-shifts` | createStaffShift |
| GET | `/api/v1/workforce/staff-shifts/{id}` | getStaffShift |
| PUT | `/api/v1/workforce/staff-shifts/{id}` | updateStaffShift |

### `GET /api/v1/analytics-ai/ai-decisions`

Operation: `listAiDecisions`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AiDecisionPage |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-decisions/{id}`

Operation: `getAiDecision`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AiDecision |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ner-scrub-requests`

Operation: `listNerScrubRequests`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NerScrubRequestPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-ai/ner-scrub-requests`

Operation: `createNerScrubRequest`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `NerScrubRequest`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | NerScrubRequest |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ner-scrub-requests/{id}`

Operation: `getNerScrubRequest`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NerScrubRequest |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/analytics-ai/ner-scrub-requests/{id}`

Operation: `updateNerScrubRequest`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `NerScrubRequest`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | NerScrubRequest |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit-log-entries`

Operation: `listAuditLogEntries`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AuditLogEntryPage |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/audit-log-entries/{id}`

Operation: `getAuditLogEntry`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AuditLogEntry |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/inventory-items`

Operation: `listInventoryItems`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InventoryItemPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/inventory-items`

Operation: `createInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `InventoryItem`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InventoryItem |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/inventory-items/{id}`

Operation: `getInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InventoryItem |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/inventory-items/{id}`

Operation: `updateInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `InventoryItem`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InventoryItem |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/dispensations`

Operation: `listDispensations`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DispensationPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/dispensations`

Operation: `createDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `Dispensation`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Dispensation |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/dispensations/{id}`

Operation: `getDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Dispensation |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/dispensations/{id}`

Operation: `updateDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Dispensation`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Dispensation |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-orders`

Operation: `listMedicationOrders`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicationOrderPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-orders`

Operation: `createMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicationOrder`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicationOrder |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-orders/{id}`

Operation: `getMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MedicationOrder |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/medication-orders/{id}`

Operation: `updateMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `MedicationOrder`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MedicationOrder |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescriptions`

Operation: `listPrescriptions`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PrescriptionPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescriptions`

Operation: `createPrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `Prescription`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Prescription |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescriptions/{id}`

Operation: `getPrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Prescription |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/prescriptions/{id}`

Operation: `updatePrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Prescription`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Prescription |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/appointments`

Operation: `listAppointments`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AppointmentPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/appointments`

Operation: `createAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `Appointment`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Appointment |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/appointments/{id}`

Operation: `getAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Appointment |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/appointments/{id}`

Operation: `updateAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Appointment`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Appointment |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs`

Operation: `listExportJobs`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ExportJobPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/export-jobs`

Operation: `createExportJob`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ExportJob`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ExportJob |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/export-jobs/{id}`

Operation: `getExportJob`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ExportJob |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/export-jobs/{id}`

Operation: `updateExportJob`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ExportJob`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ExportJob |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/licensing-agreements`

Operation: `listLicensingAgreements`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LicensingAgreementPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/licensing-agreements`

Operation: `createLicensingAgreement`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `LicensingAgreement`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LicensingAgreement |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/licensing-agreements/{id}`

Operation: `getLicensingAgreement`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LicensingAgreement |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/licensing-agreements/{id}`

Operation: `updateLicensingAgreement`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `LicensingAgreement`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LicensingAgreement |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pipelines`

Operation: `listPipelines`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PipelinePage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pipelines`

Operation: `createPipeline`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `Pipeline`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Pipeline |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pipelines/{id}`

Operation: `getPipeline`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Pipeline |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/pipelines/{id}`

Operation: `updatePipeline`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Pipeline`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Pipeline |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/scrubbing-logs`

Operation: `listScrubbingLogs`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ScrubbingLogPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/scrubbing-logs`

Operation: `createScrubbingLog`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `ScrubbingLog`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ScrubbingLog |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/scrubbing-logs/{id}`

Operation: `getScrubbingLog`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ScrubbingLog |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/scrubbing-logs/{id}`

Operation: `updateScrubbingLog`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ScrubbingLog`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ScrubbingLog |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sync/pull`

Operation: `syncPull`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | integer (int64) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page |  |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sync/push`

Operation: `syncPush`  
Tag: platform

Feature-flagged (opes.sync.enabled).

Request body: `object`

| Field | Type | Required |
|---|---|---|
| `changes` | array of SyncChange | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Per-change results | array of SyncResult |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-shifts`

Operation: `listStaffShifts`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StaffShiftPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-shifts`

Operation: `createStaffShift`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `StaffShift`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | StaffShift |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-shifts/{id}`

Operation: `getStaffShift`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StaffShift |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-shifts/{id}`

Operation: `updateStaffShift`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `StaffShift`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffShift |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
