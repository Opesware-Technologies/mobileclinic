# Platform

Product slug: `platform`. 25 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/platform/api-clients` | listApiClients |
| POST | `/api/v1/platform/api-clients` | createApiClient |
| GET | `/api/v1/platform/api-clients/{id}/keys` | listApiKeys |
| POST | `/api/v1/platform/api-clients/{id}/keys` | issueApiKey |
| POST | `/api/v1/platform/api-clients/{id}/revoke` | revokeApiClient |
| GET | `/api/v1/platform/api-flags` | getApiFlags |
| POST | `/api/v1/platform/api-keys/{id}/revoke` | revokeApiKey |
| POST | `/api/v1/platform/api-keys/{id}/rotate` | rotateApiKey |
| GET | `/api/v1/platform/api-usage` | getApiUsage |
| GET | `/api/v1/platform/roles` | listRoles |
| GET | `/api/v1/platform/roles/assignment-history` | listRoleAssignmentHistory |
| GET | `/api/v1/platform/roles/assignments` | getRoleAssignments |
| POST | `/api/v1/platform/roles/assignments/grant` | grantRole |
| POST | `/api/v1/platform/roles/assignments/revoke` | revokeRole |
| GET | `/api/v1/platform/roles/permission-history` | listRolePermissionHistory |
| PUT | `/api/v1/platform/roles/{roleKey}/permissions/{code}` | setRolePermission |
| GET | `/api/v1/platform/webhooks/deliveries` | listWebhookDeliveries |
| GET | `/api/v1/platform/webhooks/deliveries/{id}` | getWebhookDelivery |
| POST | `/api/v1/platform/webhooks/deliveries/{id}/redeliver` | redeliverWebhook |
| GET | `/api/v1/platform/webhooks/event-types` | listWebhookEventTypes |
| GET | `/api/v1/platform/webhooks/subscriptions` | listWebhookSubscriptions |
| POST | `/api/v1/platform/webhooks/subscriptions` | createWebhookSubscription |
| GET | `/api/v1/platform/webhooks/subscriptions/{id}` | getWebhookSubscription |
| PUT | `/api/v1/platform/webhooks/subscriptions/{id}` | updateWebhookSubscription |
| POST | `/api/v1/platform/webhooks/subscriptions/{id}/rotate-secret` | rotateWebhookSecret |

### `GET /api/v1/platform/api-clients`

Operation: `listApiClients`  
Tag: platform

Tenant admin only (own tenant).

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiClientPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients`

Operation: `createApiClient`  
Tag: platform

Tenant admin only. A facility-limited admin can only list its own facilities.

Request body: `ApiClientRequest`

| Field | Type | Required |
|---|---|---|
| `facilityIds` | array of string | no |
| `name` | string | yes |
| `rateLimitPerMinute` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ApiClient |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-clients/{id}/keys`

Operation: `listApiKeys`  
Tag: platform

Never returns a secret.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiKeyPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients/{id}/keys`

Operation: `issueApiKey`  
Tag: platform

The full key is in this response only (shown once).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ApiKeyRequest`

| Field | Type | Required |
|---|---|---|
| `scopes` | array of ApiKeyScope | yes |
| `ttlDays` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | ApiKeyIssued |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-clients/{id}/revoke`

Operation: `revokeApiClient`  
Tag: platform

Revokes the client and every key it has; idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | ApiClient |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-flags`

Operation: `getApiFlags`  
Tag: platform

Read-only; the tenant comes from the verified token. A module whose flag is off answers 404 on its own endpoints.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Flags | ApiFlags |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-keys/{id}/revoke`

Operation: `revokeApiKey`  
Tag: platform

Immediate and final; idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | ApiKeyView |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/api-keys/{id}/rotate`

Operation: `rotateApiKey`  
Tag: platform

Issues a successor with the same scopes; the old key stops working after overlapDays (never extended).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ApiKeyRotateRequest`

| Field | Type | Required |
|---|---|---|
| `overlapDays` | integer or null | no |
| `ttlDays` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Rotated | ApiKeyIssued |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/api-usage`

Operation: `getApiUsage`  
Tag: platform

The caller's own tenant, aggregated per day, key and product (UTC days, at most 92 days). Counts only: no payloads or personal data.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `product` | query | no | string (analytics-ai, billing-claims, billing-payments, clinical-records, e-prescribing-pharmacy, hr-payroll, inpatient-ward-management, lab-imaging-results, patient-health-id, patient-messaging, platform-governance, public-health-surveillance, resource-scheduling, specialty-programs) |
| `keyId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ApiUsagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles`

Operation: `listRoles`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Roles with permissions | RoleList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/assignment-history`

Operation: `listRoleAssignmentHistory`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | query | no | string |
| `roleKey` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | RoleAssignmentEventList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/assignments`

Operation: `getRoleAssignments`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/roles/assignments/grant`

Operation: `grantRole`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Idempotent; appends an event only when the state changes. Never deletes.

Request body: `RoleAssignmentChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `roleKey` | string | yes |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles of the subject | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/roles/assignments/revoke`

Operation: `revokeRole`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Idempotent; appends an event only when the state changes. Never deletes.

Request body: `RoleAssignmentChange`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |
| `roleKey` | string | yes |
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active roles of the subject | RoleAssignments |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/roles/permission-history`

Operation: `listRolePermissionHistory`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds.

| Parameter | In | Required | Type |
|---|---|---|---|
| `roleKey` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Newest first | RolePermissionEventList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/roles/{roleKey}/permissions/{code}`

Operation: `setRolePermission`  
Tag: platform

Tenant admin only (default deny); cannot escalate: only a role the caller holds, or whose every permission the caller holds. Appends a permission-history event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `roleKey` | path | yes | string |
| `code` | path | yes | string |

Request body: `RolePermissionChange`

| Field | Type | Required |
|---|---|---|
| `allowed` | boolean | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated role | RoleView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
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
