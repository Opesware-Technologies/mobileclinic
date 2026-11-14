# governance

Product slug: `governance`. 1 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/governance/migrations` | runGovernanceMigration |

### `POST /api/v1/governance/migrations`

Operation: `runGovernanceMigration`  
Tag: governance

Admin only. All form versions kept under legacy numbers; a legacy 'approved_deployed' change request is imported as draft with a warning.

Request body: `GovernanceMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
