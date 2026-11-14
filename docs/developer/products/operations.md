# operations

Product slug: `operations`. 1 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/hospital-operations/migrations` | runOperationsMigration |

### `POST /api/v1/hospital-operations/migrations`

Operation: `runOperationsMigration`  
Tag: hospital_operations

Admin only. Overlaps rejected; a cancelled legacy booking keeps an explicit 'reason not recorded' text.

Request body: `OperationsMigrationRequest`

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
