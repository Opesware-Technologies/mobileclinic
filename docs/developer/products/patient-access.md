# patient-access

Product slug: `patient-access`. 8 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/patient-access/gateway/mpi/import-check` | checkMpiImport |
| POST | `/api/v1/patient-access/gateway/mpi/search` | searchMpiLocal |
| GET | `/api/v1/patient-access/gateway/nodes` | listGatewayNodes |
| POST | `/api/v1/patient-access/gateway/nodes` | createGatewayNode |
| PUT | `/api/v1/patient-access/gateway/nodes/{id}` | updateGatewayNode |
| DELETE | `/api/v1/patient-access/gateway/nodes/{id}` | deleteGatewayNode |
| GET | `/api/v1/patient-access/gateway/nodes/{id}/test-runs` | listInteropTestRuns |
| POST | `/api/v1/patient-access/gateway/nodes/{id}/test-runs` | recordInteropTestRun |

### `POST /api/v1/patient-access/gateway/mpi/import-check`

Operation: `checkMpiImport`  
Tag: patient_access

Reports whether an MPI patient would duplicate a local one. Creates nothing; import dispatch is configuration only.

Request body: `MpiQuery`

| Field | Type | Required |
|---|---|---|
| `nationalHealthId` | string or null | no |
| `phone` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | MpiImportCheck |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/mpi/search`

Operation: `searchMpiLocal`  
Tag: patient_access

Searches the LOCAL registry with the existing duplicate rule (national health id or phone). No external call.

Request body: `MpiQuery`

| Field | Type | Required |
|---|---|---|
| `nationalHealthId` | string or null | no |
| `phone` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Matches | array of MpiMatch |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/gateway/nodes`

Operation: `listGatewayNodes`  
Tag: patient_access

Admin only.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Nodes | array of GatewayNode |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/nodes`

Operation: `createGatewayNode`  
Tag: patient_access

Admin only. Metadata only; the server never calls the endpoint. Idempotent per Idempotency-Key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GatewayNodeInput`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | no |
| `endpointUrl` | string | yes |
| `kind` | string (mpi, fhir, hl7v2, other) | yes |
| `name` | string | yes |
| `secretRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | GatewayNode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/gateway/nodes/{id}`

Operation: `updateGatewayNode`  
Tag: patient_access

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `GatewayNodeInput`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | no |
| `endpointUrl` | string | yes |
| `kind` | string (mpi, fhir, hl7v2, other) | yes |
| `name` | string | yes |
| `secretRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | GatewayNode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/patient-access/gateway/nodes/{id}`

Operation: `deleteGatewayNode`  
Tag: patient_access

Admin only. 412 when the version differs or runs reference the node (disable it instead).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Deleted |  |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/gateway/nodes/{id}/test-runs`

Operation: `listInteropTestRuns`  
Tag: patient_access

Admin only. Newest first, at most 100.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Runs | array of InteropTestRun |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/nodes/{id}/test-runs`

Operation: `recordInteropTestRun`  
Tag: patient_access

Admin only. Insert-only log of an operator-supplied result; nothing is dispatched.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `InteropTestRunInput`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `outcome` | string (passed, failed, skipped) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | InteropTestRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
