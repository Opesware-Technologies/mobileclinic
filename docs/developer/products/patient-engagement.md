# patient-engagement

Product slug: `patient-engagement`. 1 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/patient-engagement/migrations` | runEngagementMigration |

### `POST /api/v1/patient-engagement/migrations`

Operation: `runEngagementMigration`  
Tag: patient_engagement

Admin only. Imported log rows carry creator 'legacy-import' and are never 'delivered'.

Request body: `EngagementMigrationRequest`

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
