# analytics-ai

Product slug: `analytics-ai`. 4 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/analytics-ai/ai-decisions` | listAiDecisions |
| GET | `/api/v1/analytics-ai/ai-decisions/{id}` | getAiDecision |
| PUT | `/api/v1/analytics-ai/ai-decisions/{id}` | recordAiDecision |
| POST | `/api/v1/analytics-ai/ner-scrub-requests` | requestNerScrub |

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
