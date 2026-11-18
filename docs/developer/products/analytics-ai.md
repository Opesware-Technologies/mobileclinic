# analytics-ai

Product slug: `analytics-ai`. 22 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/analytics-ai/ai-decisions` | listAiDecisions |
| GET | `/api/v1/analytics-ai/ai-decisions/{id}` | getAiDecision |
| PUT | `/api/v1/analytics-ai/ai-decisions/{id}` | recordAiDecision |
| GET | `/api/v1/analytics-ai/ai-services/decisions` | listAiServicesDecisions |
| POST | `/api/v1/analytics-ai/ai-services/decisions` | recordAiServicesDecision |
| GET | `/api/v1/analytics-ai/ai-services/decisions/{id}` | getAiServicesDecision |
| GET | `/api/v1/analytics-ai/ai-services/monitoring-records` | listAiServicesMonitoring |
| POST | `/api/v1/analytics-ai/ai-services/monitoring-records` | recordAiServicesMonitoring |
| POST | `/api/v1/analytics-ai/ai-services/suggestions` | createAiSuggestion |
| GET | `/api/v1/analytics-ai/ai-services/suggestions/{id}` | getAiSuggestion |
| POST | `/api/v1/analytics-ai/ner-scrub-requests` | requestNerScrub |
| GET | `/api/v1/analytics-bi/catalogue-entries` | listAnalyticsBiCatalogueEntries |
| POST | `/api/v1/analytics-bi/catalogue-entries` | createAnalyticsBiCatalogueEntry |
| GET | `/api/v1/analytics-bi/records` | listAnalyticsBiRecords |
| POST | `/api/v1/analytics-bi/records` | createAnalyticsBiRecord |
| GET | `/api/v1/analytics-bi/records/{id}` | getAnalyticsBiRecord |
| PATCH | `/api/v1/analytics-bi/records/{id}` | updateAnalyticsBiRecord |
| GET | `/api/v1/analytics-bi/reports/counts` | getAnalyticsBiCounts |
| GET | `/api/v1/population-health/coverage-clusters` | getCoverageClusters |
| GET | `/api/v1/population-health/registrations` | getPopulationRegistrations |
| GET | `/api/v1/population-health/reporting-config` | getReportingConfig |
| PUT | `/api/v1/population-health/reporting-config` | putReportingConfig |

### `GET /api/v1/analytics-ai/ai-decisions`

Operation: `listAiDecisions`  
Tag: analytics_ai

Admin only (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `humanDecision` | query | no | string (PENDING_HUMAN_REVIEW, ACCEPTED, REJECTED, EDITED) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AiDecisionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-decisions/{id}`

Operation: `getAiDecision`  
Tag: analytics_ai

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AiDecision |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/analytics-ai/ai-decisions/{id}`

Operation: `recordAiDecision`  
Tag: analytics_ai

Records the human decision once; a second attempt is rejected (the database seals the row).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

Request body: `AiDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `decision` | string (ACCEPTED, REJECTED, EDITED) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Recorded |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-services/decisions`

Operation: `listAiServicesDecisions`  
Tag: analytics_ai

Admin only. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `suggestionRef` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AiServicesDecisionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-ai/ai-services/decisions`

Operation: `recordAiServicesDecision`  
Tag: analytics_ai

Admin or clinician. Flag api.ai_services (404 when OFF). Logs a human ACCEPT / EDIT / REJECT of an AI suggestion with a sign-off reference; insert-only (no update, no If-Match). Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AiServicesDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `decision` | string (ACCEPT, EDIT, REJECT) | yes |
| `editedText` | string or null | no |
| `facilityId` | string or null | no |
| `reason` | string or null | no |
| `signoffReference` | string | yes |
| `suggestionRef` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | AiServicesDecision |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-services/decisions/{id}`

Operation: `getAiServicesDecision`  
Tag: analytics_ai

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AiServicesDecision |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-services/monitoring-records`

Operation: `listAiServicesMonitoring`  
Tag: analytics_ai

Admin only. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AiServicesMonitoringPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-ai/ai-services/monitoring-records`

Operation: `recordAiServicesMonitoring`  
Tag: analytics_ai

Admin only. Flag api.ai_services (404 when OFF). A clinic-entered model metric; insert-only. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AiServicesMonitoringRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `metricName` | string | yes |
| `metricValue` | number | yes |
| `modelName` | string | yes |
| `modelVersion` | string or null | no |
| `notes` | string or null | no |
| `periodEnd` | string (date) | yes |
| `periodStart` | string (date) | yes |
| `sampleSize` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | AiServicesMonitoringRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-ai/ai-services/suggestions`

Operation: `createAiSuggestion`  
Tag: analytics_ai

Admin or clinician. Flag api.ai_services (404 when OFF), tenant AI terms and a configured model are all required (else 403/503); no inference otherwise. Text is PHI-scrubbed first. Idempotency-Key required. The result is a draft that a clinician must ACCEPT / EDIT / REJECT via the decision log.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AiSuggestionRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `patientNameHint` | string or null | no |
| `purpose` | string | yes |
| `text` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | AiSuggestion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-ai/ai-services/suggestions/{id}`

Operation: `getAiSuggestion`  
Tag: analytics_ai

Admin or clinician. Includes the status derived from the newest decision.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AiSuggestion |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-ai/ner-scrub-requests`

Operation: `requestNerScrub`  
Tag: analytics_ai

Admin or clinician (placeholder). 403 when the tenant has not enabled AI. Regex scrub first, model sees scrubbed text only, output re-scrubbed, one audit row (hashes only). Fails closed when no model is configured.

Request body: `NerScrubRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `patientNameHint` | string or null | no |
| `rawText` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Suggestion awaiting human review | NerScrubOutcome |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-bi/catalogue-entries`

Operation: `listAnalyticsBiCatalogueEntries`  
Tag: analytics_bi

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AnalyticsBiCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-bi/catalogue-entries`

Operation: `createAnalyticsBiCatalogueEntry`  
Tag: analytics_bi

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AnalyticsBiCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | AnalyticsBiCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-bi/records`

Operation: `listAnalyticsBiRecords`  
Tag: analytics_bi

Blueprint module 82. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (generic) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AnalyticsBiRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/analytics-bi/records`

Operation: `createAnalyticsBiRecord`  
Tag: analytics_bi

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AnalyticsBiRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (generic) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | AnalyticsBiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-bi/records/{id}`

Operation: `getAnalyticsBiRecord`  
Tag: analytics_bi

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AnalyticsBiRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/analytics-bi/records/{id}`

Operation: `updateAnalyticsBiRecord`  
Tag: analytics_bi

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `AnalyticsBiRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | AnalyticsBiRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/analytics-bi/reports/counts`

Operation: `getAnalyticsBiCounts`  
Tag: analytics_bi

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | AnalyticsBiCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/population-health/coverage-clusters`

Operation: `getCoverageClusters`  
Tag: analytics_bi

Flag api.analytics_bi (default OFF => 404). Admin only (placeholder role). TS getCoverageClusters: patient counts per region, health district and village, suppressed below the clinic's configured minimum cell size; 409 when that size is not configured. No identifiers or coordinates.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CoverageClusters |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/population-health/registrations`

Operation: `getPopulationRegistrations`  
Tag: analytics_bi

Flag api.analytics_bi (default OFF => 404). Admin only (placeholder role). Registration counts per facility, gender and age band with small-cell suppression; aggregates only, no complementary suppression. Verification required against the CMS cell size suppression policy and 45 CFR 164.514(b).

| Parameter | In | Required | Type |
|---|---|---|---|
| `bandWidthYears` | query | yes | integer |
| `minCellSize` | query | yes | integer |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PopulationRegistrations |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/population-health/reporting-config`

Operation: `getReportingConfig`  
Tag: analytics_bi

Flag api.analytics_bi. Admin only. Clinic reporting configuration (minimum cell size).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ReportingConfig |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/population-health/reporting-config`

Operation: `putReportingConfig`  
Tag: analytics_bi

Flag api.analytics_bi. Admin only. Sets the minimum cell size; reason required; audited (UPDATE_SYSTEM_CONFIG).

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |

Request body: `ReportingConfigRequest`

| Field | Type | Required |
|---|---|---|
| `minCellSize` | integer | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ReportingConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
