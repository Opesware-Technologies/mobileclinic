# Platform

Product slug: `platform`. 10 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/platform/api-flags` | getApiFlags |
| GET | `/api/v1/platform/webhooks/deliveries` | listWebhookDeliveries |
| GET | `/api/v1/platform/webhooks/deliveries/{id}` | getWebhookDelivery |
| POST | `/api/v1/platform/webhooks/deliveries/{id}/redeliver` | redeliverWebhook |
| GET | `/api/v1/platform/webhooks/event-types` | listWebhookEventTypes |
| GET | `/api/v1/platform/webhooks/subscriptions` | listWebhookSubscriptions |
| POST | `/api/v1/platform/webhooks/subscriptions` | createWebhookSubscription |
| GET | `/api/v1/platform/webhooks/subscriptions/{id}` | getWebhookSubscription |
| PUT | `/api/v1/platform/webhooks/subscriptions/{id}` | updateWebhookSubscription |
| POST | `/api/v1/platform/webhooks/subscriptions/{id}/rotate-secret` | rotateWebhookSecret |

### `GET /api/v1/platform/api-flags`

Operation: `getApiFlags`  
Tag: platform

Read-only; the tenant comes from the verified token. A module whose flag is off answers 404 on its own endpoints.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Flags | ApiFlags |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/deliveries`

Operation: `listWebhookDeliveries`  
Tag: platform

Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subscriptionId` | query | no | string |
| `status` | query | no | string (pending, delivered, retrying, dead) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WebhookDeliveryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/deliveries/{id}`

Operation: `getWebhookDelivery`  
Tag: platform

Includes the append-only attempt log.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WebhookDeliveryDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/deliveries/{id}/redeliver`

Operation: `redeliverWebhook`  
Tag: platform

Requeues a dead or delivered delivery for a fresh retry cycle (409 when already queued).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Queued | WebhookDelivery |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/event-types`

Operation: `listWebhookEventTypes`  
Tag: platform

The subscribable event types (the event catalogue).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Event types | WebhookEventTypes |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/subscriptions`

Operation: `listWebhookSubscriptions`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WebhookSubscriptionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/subscriptions`

Operation: `createWebhookSubscription`  
Tag: platform

Admin only (placeholder). Deliveries are POSTed as JSON with headers Opes-Signature (t=<unix>,v1=<hex HMAC-SHA256(secret, t + '.' + body)>), Opes-Event-Id, Opes-Event-Type, Opes-Delivery-Id. Bodies carry the event envelope and the aggregate id only (no clinical or personal values). At-least-once: dedupe on Opes-Event-Id.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `WebhookSubscriptionRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `eventTypes` | array of string | yes |
| `status` | string (active, paused, disabled) | no |
| `url` | string (uri) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created; the secret is returned once | WebhookSubscriptionCreated |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/webhooks/subscriptions/{id}`

Operation: `getWebhookSubscription`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WebhookSubscription |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/webhooks/subscriptions/{id}`

Operation: `updateWebhookSubscription`  
Tag: platform

Replaces url, eventTypes, description and status. There is no hard delete: set status to disabled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `WebhookSubscriptionRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `eventTypes` | array of string | yes |
| `status` | string (active, paused, disabled) | no |
| `url` | string (uri) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | WebhookSubscription |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/webhooks/subscriptions/{id}/rotate-secret`

Operation: `rotateWebhookSecret`  
Tag: platform

The old secret stops signing immediately; the new one is returned once.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | New secret | WebhookSubscriptionCreated |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
