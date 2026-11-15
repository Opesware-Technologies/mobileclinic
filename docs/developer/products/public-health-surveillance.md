# Public health reporting

Product slug: `public-health-surveillance`. 18 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/chw-mobile/catalogue-entries` | listChwMobileCatalogueEntries |
| POST | `/api/v1/chw-mobile/catalogue-entries` | createChwMobileCatalogueEntry |
| GET | `/api/v1/chw-mobile/records` | listChwMobileRecords |
| POST | `/api/v1/chw-mobile/records` | createChwMobileRecord |
| GET | `/api/v1/chw-mobile/records/{id}` | getChwMobileRecord |
| PATCH | `/api/v1/chw-mobile/records/{id}` | updateChwMobileRecord |
| GET | `/api/v1/chw-mobile/reports/counts` | getChwMobileCounts |
| GET | `/api/v1/immunisation-cold-chain/catalogue-entries` | listImmunisationColdChainCatalogueEntries |
| POST | `/api/v1/immunisation-cold-chain/catalogue-entries` | createImmunisationColdChainCatalogueEntry |
| GET | `/api/v1/immunisation-cold-chain/records` | listImmunisationColdChainRecords |
| POST | `/api/v1/immunisation-cold-chain/records` | createImmunisationColdChainRecord |
| GET | `/api/v1/immunisation-cold-chain/records/{id}` | getImmunisationColdChainRecord |
| PATCH | `/api/v1/immunisation-cold-chain/records/{id}` | updateImmunisationColdChainRecord |
| GET | `/api/v1/immunisation-cold-chain/reports/counts` | getImmunisationColdChainCounts |
| POST | `/api/v1/public-health/migrations` | runPublicHealthMigration |
| GET | `/api/v1/public-health/public-health-alerts` | listPublicHealthAlerts |
| POST | `/api/v1/public-health/public-health-alerts` | createPublicHealthAlert |
| GET | `/api/v1/public-health/public-health-alerts/{id}` | getPublicHealthAlert |

### `GET /api/v1/chw-mobile/catalogue-entries`

Operation: `listChwMobileCatalogueEntries`  
Tag: chw_mobile

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChwMobileCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chw-mobile/catalogue-entries`

Operation: `createChwMobileCatalogueEntry`  
Tag: chw_mobile

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChwMobileCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ChwMobileCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/records`

Operation: `listChwMobileRecords`  
Tag: chw_mobile

Blueprint module 44. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (chw_field_form, household_registration, verbal_autopsy) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChwMobileRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chw-mobile/records`

Operation: `createChwMobileRecord`  
Tag: chw_mobile

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChwMobileRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (chw_field_form, household_registration, verbal_autopsy) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ChwMobileRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/records/{id}`

Operation: `getChwMobileRecord`  
Tag: chw_mobile

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChwMobileRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/chw-mobile/records/{id}`

Operation: `updateChwMobileRecord`  
Tag: chw_mobile

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ChwMobileRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ChwMobileRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/reports/counts`

Operation: `getChwMobileCounts`  
Tag: chw_mobile

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ChwMobileCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/catalogue-entries`

Operation: `listImmunisationColdChainCatalogueEntries`  
Tag: immunisation_cold_chain

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ImmunisationColdChainCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/catalogue-entries`

Operation: `createImmunisationColdChainCatalogueEntry`  
Tag: immunisation_cold_chain

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ImmunisationColdChainCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ImmunisationColdChainCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/records`

Operation: `listImmunisationColdChainRecords`  
Tag: immunisation_cold_chain

Blueprint module 43. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (vaccination_register, vaccine_stock_wastage_ledger, international_vaccination_certificate, fridge_temperature_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ImmunisationColdChainRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/records`

Operation: `createImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ImmunisationColdChainRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (vaccination_register, vaccine_stock_wastage_ledger, international_vaccination_certificate, fridge_temperature_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ImmunisationColdChainRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/records/{id}`

Operation: `getImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ImmunisationColdChainRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/immunisation-cold-chain/records/{id}`

Operation: `updateImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ImmunisationColdChainRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ImmunisationColdChainRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/reports/counts`

Operation: `getImmunisationColdChainCounts`  
Tag: immunisation_cold_chain

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ImmunisationColdChainCounts |
| default | RFC 9457 problem details | ProblemDetail |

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
