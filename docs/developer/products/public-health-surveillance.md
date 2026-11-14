# Public health reporting

Product slug: `public-health-surveillance`. 4 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/public-health/migrations` | runPublicHealthMigration |
| GET | `/api/v1/public-health/public-health-alerts` | listPublicHealthAlerts |
| POST | `/api/v1/public-health/public-health-alerts` | createPublicHealthAlert |
| GET | `/api/v1/public-health/public-health-alerts/{id}` | getPublicHealthAlert |

### `POST /api/v1/public-health/migrations`

Operation: `runPublicHealthMigration`  
Tag: public_health

Admin only; flag api.public_health. Idempotent (existing ids skipped, never overwritten). Alerts keep their ids and publishedDate (publishedAt = that date 00:00 UTC) and are scoped to facilityId.

Request body: `PublicHealthMigrationRequest`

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

### `GET /api/v1/public-health/public-health-alerts`

Operation: `listPublicHealthAlerts`  
Tag: public_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (epidemic, vaccination, ministry_notice) |
| `severity` | query | no | string (low, medium, high, critical) |
| `region` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PublicHealthAlertPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/public-health/public-health-alerts`

Operation: `createPublicHealthAlert`  
Tag: public_health

Admin only (placeholder). Published once; the published date is set by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PublicHealthAlertRequest`

| Field | Type | Required |
|---|---|---|
| `actionRequired` | string or null | no |
| `category` | string (epidemic, vaccination, ministry_notice) | yes |
| `description` | string | yes |
| `facilityId` | string or null | no |
| `region` | string or null | no |
| `severity` | string (low, medium, high, critical) | yes |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PublicHealthAlert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/public-health/public-health-alerts/{id}`

Operation: `getPublicHealthAlert`  
Tag: public_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PublicHealthAlert |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
