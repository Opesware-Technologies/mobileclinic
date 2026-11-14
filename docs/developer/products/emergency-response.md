# emergency-response

Product slug: `emergency-response`. 7 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/hospital-operations/emergency-broadcasts` | listEmergencyBroadcasts |
| POST | `/api/v1/hospital-operations/emergency-broadcasts` | triggerEmergencyBroadcast |
| GET | `/api/v1/hospital-operations/emergency-broadcasts/{id}` | getEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge` | acknowledgeEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle` | toggleEmergencyChecklistItem |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down` | standDownEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/migrations/emergency-broadcasts` | runEmergencyBroadcastMigration |

### `GET /api/v1/hospital-operations/emergency-broadcasts`

Operation: `listEmergencyBroadcasts`  
Tag: hospital_operations

Newest first (history; the TypeScript kept only the last 30).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (active, acknowledged, resolved) |
| `codeType` | query | no | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EmergencyBroadcastPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts`

Operation: `triggerEmergencyBroadcast`  
Tag: hospital_operations

Admin or clinician (placeholder). Starts active with the initiator as first acknowledger and the code's default checklist (TypeScript text, CLINICAL-REVIEW). Delivery stays 'queued'. Audited as UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyTriggerRequest`

| Field | Type | Required |
|---|---|---|
| `codeType` | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) | yes |
| `facilityId` | string | yes |
| `initiatorName` | string | yes |
| `initiatorRole` | string | yes |
| `location` | string | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `patientName` | string or null | no |
| `title` | string | yes |
| `wardId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Triggered | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-broadcasts/{id}`

Operation: `getEmergencyBroadcast`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge`

Operation: `acknowledgeEmergencyBroadcast`  
Tag: hospital_operations

A responder already listed (same name) changes nothing; a new one is appended and the status becomes acknowledged. 409 when resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyAcknowledgeRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |
| `role` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle`

Operation: `toggleEmergencyChecklistItem`  
Tag: hospital_operations

Flips the item (checking records who and when). Unknown item: 400 (the TypeScript ignored it). A retried Idempotency-Key does not flip it back.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `itemId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyToggleRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down`

Operation: `standDownEmergencyBroadcast`  
Tag: hospital_operations

Resolves the broadcast with who and when. 409 when already resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyStandDownRequest`

| Field | Type | Required |
|---|---|---|
| `resolverName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/migrations/emergency-broadcasts`

Operation: `runEmergencyBroadcastMigration`  
Tag: hospital_operations

Admin only; flag api.hospital_operations. Idempotent (existing ids skipped). All records take facilityId; delivery is always queued; patient names and notes are never echoed in rejection reasons.

Request body: `EmergencyMigrationRequest`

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
