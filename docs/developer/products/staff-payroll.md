# staff-payroll

Product slug: `staff-payroll`. 1 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/workforce/migrations` | runWorkforceMigration |

### `POST /api/v1/workforce/migrations`

Operation: `runWorkforceMigration`  
Tag: workforce

Admin only. CLINICAL-RISK (payroll): figures are recomputed with the ported rule, never trusted; no approver, payment date or CNPS matricule is invented.

Request body: `WorkforceMigrationRequest`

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
