# Patient messaging

Product slug: `patient-messaging`. 16 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/patient-engagement/contact-opt-outs` | listContactOptOuts |
| POST | `/api/v1/patient-engagement/contact-opt-outs` | recordContactOptOut |
| GET | `/api/v1/patient-engagement/contact-opt-outs/{id}` | getContactOptOut |
| POST | `/api/v1/patient-engagement/contact-opt-outs/{id}/revocations` | revokeContactOptOut |
| GET | `/api/v1/patient-engagement/messages` | listChatMessages |
| POST | `/api/v1/patient-engagement/messages` | sendChatMessage |
| POST | `/api/v1/patient-engagement/migrations` | runEngagementMigration |
| POST | `/api/v1/patient-engagement/migrations/chat-messages` | runChatMigration |
| GET | `/api/v1/patient-engagement/notification-templates` | listNotificationTemplates |
| POST | `/api/v1/patient-engagement/notification-templates` | registerNotificationTemplate |
| GET | `/api/v1/patient-engagement/notification-templates/{id}` | getNotificationTemplate |
| GET | `/api/v1/patient-engagement/notifications` | listNotifications |
| POST | `/api/v1/patient-engagement/notifications` | dispatchNotification |
| GET | `/api/v1/patient-engagement/notifications/{id}` | getNotification |
| GET | `/api/v1/patient-engagement/notifications/{id}/delivery` | getNotificationDelivery |
| POST | `/api/v1/patient-engagement/notifications/{id}/receipt` | recordNotificationReceipt |

### `GET /api/v1/patient-engagement/contact-opt-outs`

Operation: `listContactOptOuts`  
Tag: patient_engagement

Admin or clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ContactOptOutPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/contact-opt-outs`

Operation: `recordContactOptOut`  
Tag: patient_engagement

Admin or clinician. Idempotent per patient and channel: an active opt-out is returned unchanged. Dispatch refuses an opted-out channel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ContactOptOutRequest`

| Field | Type | Required |
|---|---|---|
| `channel` | string (sms, whatsapp, email, push, voice_ivr) | yes |
| `patientId` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | ContactOptOut |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/contact-opt-outs/{id}`

Operation: `getContactOptOut`  
Tag: patient_engagement

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ContactOptOut |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/contact-opt-outs/{id}/revocations`

Operation: `revokeContactOptOut`  
Tag: patient_engagement

Opt-outs are revoked, never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | ContactOptOut |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/messages`

Operation: `listChatMessages`  
Tag: patient_engagement

| Parameter | In | Required | Type |
|---|---|---|---|
| `channelId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page (newest first) | ChatMessagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/messages`

Operation: `sendChatMessage`  
Tag: patient_engagement

Admin or clinician. Messages are never edited or deleted.

Request body: `ChatMessageRequest`

| Field | Type | Required |
|---|---|---|
| `channelId` | string | no |
| `facilityId` | string or null | no |
| `senderName` | string or null | no |
| `text` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sent | ChatMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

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

### `POST /api/v1/patient-engagement/migrations/chat-messages`

Operation: `runChatMigration`  
Tag: patient_engagement

Admin only; flag api.patient_engagement. Idempotent. Message bodies may contain PHI and never appear in rejection reasons, logs or events.

Request body: `ChatMigrationRequest`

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

### `GET /api/v1/patient-engagement/notification-templates`

Operation: `listNotificationTemplates`  
Tag: patient_engagement

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (Appointments, Before & after care, Results & medicines, Prevention, Billing, Feedback, Account & security, Staff-facing) |
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NotificationTemplatePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/notification-templates`

Operation: `registerNotificationTemplate`  
Tag: patient_engagement

Admin only. The template code is unique per tenant.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NotificationTemplateRequest`

| Field | Type | Required |
|---|---|---|
| `bodyEn` | string | yes |
| `bodyFr` | string | yes |
| `category` | string (Appointments, Before & after care, Results & medicines, Prevention, Billing, Feedback, Account & security, Staff-facing) | yes |
| `channels` | array of string (sms, whatsapp, email, push, voice_ivr) | yes |
| `isActive` | boolean | no |
| `isVerifiedBilingual` | boolean | no |
| `nameEn` | string | yes |
| `nameFr` | string | yes |
| `subjectEn` | string | yes |
| `subjectFr` | string | yes |
| `templateCode` | string | yes |
| `variables` | array of string | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | NotificationTemplate |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/notification-templates/{id}`

Operation: `getNotificationTemplate`  
Tag: patient_engagement

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NotificationTemplate |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/notifications`

Operation: `listNotifications`  
Tag: patient_engagement

Dispatch log. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (queued, sent, delivered, failed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NotificationLogPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/notifications`

Operation: `dispatchNotification`  
Tag: patient_engagement

Renders the template for the patient (bilingual, patient language) and QUEUES it. The template must be active and support the channel.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NotificationDispatchRequest`

| Field | Type | Required |
|---|---|---|
| `channel` | string (sms, whatsapp, email, push, voice_ivr) | yes |
| `facilityName` | string | yes |
| `overrideLanguage` | string or null (en, fr) | no |
| `patientId` | string | yes |
| `scheduledFor` | string or null (date-time) | no |
| `templateId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Queued | NotificationLog |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/notifications/{id}`

Operation: `getNotification`  
Tag: patient_engagement

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NotificationLog |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/notifications/{id}/delivery`

Operation: `getNotificationDelivery`  
Tag: patient_engagement

Admin only. Delivery state of a dispatch. No messaging provider ships: until the owner supplies one for the channel the dispatch stays queued.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | NotificationDelivery |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/notifications/{id}/receipt`

Operation: `recordNotificationReceipt`  
Tag: patient_engagement

Admin or system; flag api.patient_engagement and gate messaging. Records a provider delivery receipt for a SENT message (sent -> delivered | failed). The receipt must quote the stored provider reference (400 otherwise). Replaying the same outcome returns the stored state; a different outcome after a final one is 409. Audited; outbox event patient_engagement.notification.delivered|failed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `NotificationReceiptRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string (delivered, failed) | yes |
| `providerRef` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Receipt recorded | NotificationDelivery |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
