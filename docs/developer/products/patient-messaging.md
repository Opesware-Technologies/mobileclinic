# Patient messaging

Product slug: `patient-messaging`. 65 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/patient-engagement/clinical-messaging/attachment-policy` | getMessagingAttachmentPolicy |
| PUT | `/api/v1/patient-engagement/clinical-messaging/attachment-policy` | putMessagingAttachmentPolicy |
| GET | `/api/v1/patient-engagement/clinical-messaging/attachments/{id}` | getMessagingAttachment |
| GET | `/api/v1/patient-engagement/clinical-messaging/attachments/{id}/content` | getMessagingAttachmentContent |
| GET | `/api/v1/patient-engagement/clinical-messaging/attachments/{id}/thumbnail` | getMessagingAttachmentThumbnail |
| GET | `/api/v1/patient-engagement/clinical-messaging/conversations` | listMessagingConversations |
| POST | `/api/v1/patient-engagement/clinical-messaging/conversations` | createMessagingConversation |
| GET | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}` | getMessagingConversation |
| POST | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/attachments` | uploadMessagingAttachment |
| POST | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/members` | addMessagingMembers |
| GET | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/messages` | listMessagingMessages |
| POST | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/messages` | sendMessagingMessage |
| PUT | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/mute` | muteMessagingConversation |
| POST | `/api/v1/patient-engagement/clinical-messaging/conversations/{id}/read` | markMessagingConversationRead |
| GET | `/api/v1/patient-engagement/clinical-messaging/directory` | searchMessagingDirectory |
| GET | `/api/v1/patient-engagement/clinical-messaging/disclosure-purposes` | getMessagingDisclosurePurposes |
| PUT | `/api/v1/patient-engagement/clinical-messaging/disclosure-purposes` | putMessagingDisclosurePurposes |
| GET | `/api/v1/patient-engagement/clinical-messaging/item-types` | listQuotableItemTypes |
| POST | `/api/v1/patient-engagement/clinical-messaging/messages/{id}/acknowledgements` | acknowledgeMessagingMessage |
| POST | `/api/v1/patient-engagement/clinical-messaging/messages/{id}/chart-entries` | saveMessagingMessageToChart |
| POST | `/api/v1/patient-engagement/clinical-messaging/messages/{id}/disclosures/resolution` | resolveMessagingDisclosure |
| POST | `/api/v1/patient-engagement/clinical-messaging/messages/{id}/hide` | hideMessagingMessage |
| GET | `/api/v1/patient-engagement/clinical-messaging/messages/{id}/items/{position}` | openMessagingQuotedItem |
| GET | `/api/v1/patient-engagement/clinical-messaging/on-call` | lookupMessagingOnCall |
| GET | `/api/v1/patient-engagement/clinical-messaging/settings` | getMessagingSettings |
| PUT | `/api/v1/patient-engagement/clinical-messaging/settings` | putMessagingSettings |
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
| GET | `/api/v1/patient-engagement/portal-messages` | listClinicPortalMessages |
| GET | `/api/v1/patient-engagement/portal-messages/{id}/items/{position}` | openClinicPortalQuotedItem |
| POST | `/api/v1/patient-engagement/portal-messages/{id}/replies` | replyToPortalMessage |
| PUT | `/api/v1/patient-engagement/portal-messages/{id}/triage` | triagePortalMessage |
| GET | `/api/v1/patient-engagement/portal/patients/{patientId}/message-item-types` | listMyPortalQuotableTypes |
| GET | `/api/v1/patient-engagement/portal/patients/{patientId}/messages` | listMyPortalMessages |
| POST | `/api/v1/patient-engagement/portal/patients/{patientId}/messages` | sendMyPortalMessage |
| GET | `/api/v1/patient-engagement/portal/patients/{patientId}/messages/{id}/items/{position}` | openMyPortalQuotedItem |
| POST | `/api/v1/patient-engagement/portal/patients/{patientId}/messages/{id}/read` | markMyPortalMessageRead |
| GET | `/api/v1/patient-engagement/portal/patients/{patientId}/notifications` | listMyPortalNotifications |
| GET | `/api/v1/patient-engagement/secure-comms/escalations` | listEscalations |
| POST | `/api/v1/patient-engagement/secure-comms/escalations` | recordEscalation |
| GET | `/api/v1/patient-engagement/secure-comms/escalations/{id}` | getEscalation |
| POST | `/api/v1/patient-engagement/secure-comms/escalations/{id}/acknowledgements` | acknowledgeEscalation |
| GET | `/api/v1/patient-engagement/secure-comms/on-call` | lookupOnCall |
| POST | `/api/v1/patient-engagement/secure-comms/on-call` | addOnCallEntry |
| POST | `/api/v1/patient-engagement/secure-comms/on-call/{id}/retirements` | retireOnCallEntry |
| GET | `/api/v1/patient-engagement/secure-comms/threads` | listSecureThreads |
| POST | `/api/v1/patient-engagement/secure-comms/threads` | createSecureThread |
| GET | `/api/v1/patient-engagement/secure-comms/threads/{id}` | getSecureThread |
| POST | `/api/v1/patient-engagement/secure-comms/threads/{id}/closures` | closeSecureThread |
| GET | `/api/v1/patient-engagement/secure-comms/threads/{id}/messages` | listSecureThreadMessages |
| POST | `/api/v1/patient-engagement/secure-comms/threads/{id}/messages` | postSecureThreadMessage |

### `GET /api/v1/patient-engagement/clinical-messaging/attachment-policy`

Operation: `getMessagingAttachmentPolicy`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Size and type limits and share policy for the app to show (defaults when never configured). ETag = version.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmAttachmentPolicy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-engagement/clinical-messaging/attachment-policy`

Operation: `putMessagingAttachmentPolicy`  
Tag: patient_engagement

Admin only. Tenant attachment limits and share policy. If-Match. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `CmAttachmentPolicyRequest`

| Field | Type | Required |
|---|---|---|
| `documentsEnabled` | boolean or null | no |
| `imagesEnabled` | boolean or null | no |
| `maxBytes` | integer or null | no |
| `maxPerMessage` | integer or null | no |
| `shareOther` | boolean or null | no |
| `sharePatientData` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmAttachmentPolicy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/attachments/{id}`

Operation: `getMessagingAttachment`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Metadata, re-authorised now (current member, message inside visible history; own unsent upload). 404 otherwise.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmAttachment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/attachments/{id}/content`

Operation: `getMessagingAttachmentContent`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). The file, re-authorised now. download=true: Content-Disposition attachment, only when the tenant share policy allows (403). no-store, nosniff. Audited; patient chats also go to the disclosure log.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `download` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | File | string (binary) |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/attachments/{id}/thumbnail`

Operation: `getMessagingAttachmentThumbnail`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). JPEG thumbnail of an image (404 for documents). Re-authorised and audited like the file.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Thumbnail | string (binary) |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/conversations`

Operation: `listMessagingConversations`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). The caller's conversations with unread counts, newest activity first. ETag; 304 on If-None-Match (polling, no websockets).

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |
| `If-None-Match` | header | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CmConversationPage |
| 304 | Not modified (ETag matched) |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/conversations`

Operation: `createMessagingConversation`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). direct (get-or-create per pair), group, department, consult (routed to the department's current on-call), care_team (get-or-create per patient/encounter; caller must reach the patient's facility; an EXISTING care team admits only invited members, else 403 unless breakGlassPurpose is given). Members must be messageable staff (400 otherwise).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CmConversationRequest`

| Field | Type | Required |
|---|---|---|
| `breakGlassPurpose` | string or null | no |
| `department` | string or null | no |
| `encounterId` | string or null | no |
| `facilityId` | string or null | no |
| `kind` | string (direct, group, care_team, department, consult) | yes |
| `members` | array of CmMemberInput | no |
| `patientId` | string or null | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CmConversation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/conversations/{id}`

Operation: `getMessagingConversation`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Members only (404 otherwise). ETag = version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmConversation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/conversations/{id}/attachments`

Operation: `uploadMessagingAttachment`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Members only (404 otherwise). One file, raw body; 413 above the tenant limit, 415 for other types. Then send it with attachments: [id]. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |
| `X-File-Name` | header | no | string |

Request body: raw `image/jpeg` or `image/png` or `application/pdf`

| Response | Meaning | Schema |
|---|---|---|
| 201 | Uploaded | CmAttachment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 413 | RFC 9457 problem details | ProblemDetail |
| 415 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/conversations/{id}/members`

Operation: `addMessagingMembers`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Members add members (not to direct). If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `CmMembersRequest`

| Field | Type | Required |
|---|---|---|
| `includeHistory` | boolean or null | no |
| `members` | array of CmMemberInput | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmConversation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/conversations/{id}/messages`

Operation: `listMessagingMessages`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Newest first; hidden-for-me excluded. beforeSeq pages back, afterSeq polls. ETag; 304 on If-None-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `beforeSeq` | query | no | integer (int64) |
| `afterSeq` | query | no | integer (int64) |
| `limit` | query | no | integer |
| `If-None-Match` | header | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CmMessagePage |
| 304 | Not modified (ETag matched) |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/conversations/{id}/messages`

Operation: `sendMessagingMessage`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Priority routine|urgent|stat; urgent/STAT and consult requests require acknowledgement and escalate to the next on-call after the tenant interval (null = never). Structured templates validated. No free-text orders. Push with a generic key only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CmSendRequest`

| Field | Type | Required |
|---|---|---|
| `attachments` | array of string | no |
| `body` | string or null | no |
| `fields` | object or null | no |
| `items` | array of CmItemRef | no |
| `priority` | string (routine, urgent, stat) | no |
| `purposeCode` | string or null | no |
| `purposeText` | string or null | no |
| `template` | string or null (sbar, consult_request, result_notification, handover_note, callback_request, None) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sent | CmMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-engagement/clinical-messaging/conversations/{id}/mute`

Operation: `muteMessagingConversation`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Per-member mute; urgent and STAT still notify.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CmMuteRequest`

| Field | Type | Required |
|---|---|---|
| `muted` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmConversation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/conversations/{id}/read`

Operation: `markMessagingConversationRead`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Read receipts for everything up to now.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmReadResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/directory`

Operation: `searchMessagingDirectory`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Facility/tenant-scoped staff directory (name, staff ID, department, role); staff with a login only; no contact or HR fields.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `department` | query | no | string |
| `title` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of CmStaffEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/disclosure-purposes`

Operation: `getMessagingDisclosurePurposes`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked first). Flag api.secure_comms. The purpose list senders choose from (tenant list, or the built-in one). ETag = version.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Purposes | CmPurposes |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-engagement/clinical-messaging/disclosure-purposes`

Operation: `putMessagingDisclosurePurposes`  
Tag: patient_engagement

Admin only. Replaces the tenant purpose list. If-Match (0 = never configured). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `CmPurposesRequest`

| Field | Type | Required |
|---|---|---|
| `purposes` | array of CmPurpose | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | CmPurposes |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/item-types`

Operation: `listQuotableItemTypes`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Item types that can be quoted (registered by their source modules).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of CmItemType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/messages/{id}/acknowledgements`

Operation: `acknowledgeMessagingMessage`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). A recipient (not the sender) acknowledges; stops escalation. A quoted actionable item (lab result, imaging, prescription, referral, task, or a handover note) upserts the acknowledger's worklist item (worklistItemId); a quoted lab result is also acknowledged as a result when the tenant setting chatAckCountsAsResultAck is on and the acknowledger is its ordering, covering or delegate clinician.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/messages/{id}/chart-entries`

Operation: `saveMessagingMessageToChart`  
Tag: patient_engagement

Clinician only: files the message of a patient conversation into the patient's record as a progress-note draft (links back both ways); audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Saved | CmMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/messages/{id}/disclosures/resolution`

Operation: `resolveMessagingDisclosure`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked first). Flag api.secure_comms. The sender (every recipient row) or a recipient (own row) marks the purpose of a patient-data share resolved or not needed, optional note. Members only (404). 409 when already resolved. Audited CHAT_DISCLOSURE_RESOLVE.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CmResolutionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `status` | string (resolved, not_needed) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Disclosures of the message | CmDisclosureList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/clinical-messaging/messages/{id}/hide`

Operation: `hideMessagingMessage`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Delete for me: hidden for the caller only; the record is retained (retention, legal hold).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Hidden |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/messages/{id}/items/{position}`

Operation: `openMessagingQuotedItem`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Opens a quoted item, re-authorised for THIS reader by its source module (role, facility, patient). Permitted: live content + sensitive-read audit. Not permitted: generic 'Clinical item' only, denied attempt audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `position` | path | yes | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmOpenedItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/on-call`

Operation: `lookupMessagingOnCall`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Current clinic-entered on-call (module 74 roster), optionally per department.

| Parameter | In | Required | Type |
|---|---|---|---|
| `department` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | array of CmOnCall |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/clinical-messaging/settings`

Operation: `getMessagingSettings`  
Tag: patient_engagement

Roles admin, clinician, triage_nurse, pharmacist, lab_technician, radiographer, cashier (checked before any header or body). Escalation intervals (null = no escalation). ETag = version.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-engagement/clinical-messaging/settings`

Operation: `putMessagingSettings`  
Tag: patient_engagement

Admin only. Escalation interval in minutes for unacknowledged urgent / STAT messages; null = no escalation. If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `CmSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `chatAckCountsAsResultAck` | boolean or null | no |
| `statEscalateMinutes` | integer or null | no |
| `urgentEscalateMinutes` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CmSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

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

Admin only; flag api.patient_engagement and gate messaging. Records a provider delivery receipt for a SENT message (sent -> delivered | failed). The receipt must quote the stored provider reference (400 otherwise). Replaying the same outcome returns the stored state; a different outcome after a final one is 409. Audited; outbox event patient_engagement.notification.delivered|failed.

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

### `GET /api/v1/patient-engagement/portal-messages`

Operation: `listClinicPortalMessages`  
Tag: patient_engagement

Admin or clinician: messages patients sent through the portal to the caller's facilities, newest first. Flag api.patient_engagement.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalMessagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/portal-messages/{id}/items/{position}`

Operation: `openClinicPortalQuotedItem`  
Tag: patient_engagement

Admin or clinician: opens a quoted item of a portal message of the caller's facilities, re-authorised for the caller by the source module.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `position` | path | yes | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpenedQuotedItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/portal-messages/{id}/replies`

Operation: `replyToPortalMessage`  
Tag: patient_engagement

Admin or clinician: replies to a patient's portal message; idempotent; audited; outbox event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PortalMessageRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `items` | array of QuotedItemRef | no |
| `subject` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | PortalMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-engagement/portal-messages/{id}/triage`

Operation: `triagePortalMessage`  
Tag: patient_engagement

Admin or clinician: clinician triage of a patient message (status, priority, assignee). If-Match: triage version, 0 before the first triage. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PortalTriageRequest`

| Field | Type | Required |
|---|---|---|
| `assignedActor` | string or null | no |
| `note` | string or null | no |
| `priority` | string or null (routine, urgent, stat, None) | no |
| `status` | string (new, in_review, actioned, closed) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/portal/patients/{patientId}/message-item-types`

Operation: `listMyPortalQuotableTypes`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Record types a patient can quote from their own records.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | QuotedItemTypeList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/portal/patients/{patientId}/messages`

Operation: `listMyPortalMessages`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Both directions, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalMessagePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/portal/patients/{patientId}/messages`

Operation: `sendMyPortalMessage`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Sends a secure message to the clinic; idempotent; audited; outbox event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PortalMessageRequest`

| Field | Type | Required |
|---|---|---|
| `body` | string | yes |
| `items` | array of QuotedItemRef | no |
| `subject` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | OK | PortalMessage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/portal/patients/{patientId}/messages/{id}/items/{position}`

Operation: `openMyPortalQuotedItem`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Opens a quoted item of one of the patient's own messages, re-authorised as the patient (own linked patient, released data only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `id` | path | yes | string |
| `position` | path | yes | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpenedQuotedItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/portal/patients/{patientId}/messages/{id}/read`

Operation: `markMyPortalMessageRead`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Marks a clinic message as read.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalMessage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/portal/patients/{patientId}/notifications`

Operation: `listMyPortalNotifications`  
Tag: patient_engagement

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Flag api.patient_engagement.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalNotificationPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/escalations`

Operation: `listEscalations`  
Tag: patient_engagement

Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally.

| Parameter | In | Required | Type |
|---|---|---|---|
| `acknowledged` | query | no | boolean |
| `pagedActor` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EscalationPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/escalations`

Operation: `recordEscalation`  
Tag: patient_engagement

Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally. Records who was paged and when; it does not page anyone.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EscalationRequest`

| Field | Type | Required |
|---|---|---|
| `escalatedFrom` | string or null | no |
| `onCallEntryId` | string or null | no |
| `pagedActor` | string or null | no |
| `pagedName` | string or null | no |
| `subject` | string | yes |
| `threadId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | Escalation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/escalations/{id}`

Operation: `getEscalation`  
Tag: patient_engagement

ETag carries the version for If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Escalation |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/escalations/{id}/acknowledgements`

Operation: `acknowledgeEscalation`  
Tag: patient_engagement

The paged person or an admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `AcknowledgeRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Acknowledged | Escalation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/on-call`

Operation: `lookupOnCall`  
Tag: patient_engagement

Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally. Returns only what the clinic entered as covering at the instant (default now); empty when nothing was entered.

| Parameter | In | Required | Type |
|---|---|---|---|
| `at` | query | no | string (date-time) |
| `roleLabel` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OnCallLookup |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/on-call`

Operation: `addOnCallEntry`  
Tag: patient_engagement

Admin only. Clinic-entered roster line; no schedule is ever generated.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OnCallRequest`

| Field | Type | Required |
|---|---|---|
| `contactNote` | string or null | no |
| `endsAt` | string (date-time) | yes |
| `facilityId` | string or null | no |
| `roleLabel` | string | yes |
| `staffActor` | string | yes |
| `staffName` | string | yes |
| `startsAt` | string (date-time) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | OnCallEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/on-call/{id}/retirements`

Operation: `retireOnCallEntry`  
Tag: patient_engagement

Admin only. Entries are retired, never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Retired | OnCallEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/threads`

Operation: `listSecureThreads`  
Tag: patient_engagement

Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally. Members see their threads; admins see all.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SecureThreadPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/threads`

Operation: `createSecureThread`  
Tag: patient_engagement

Flag api.secure_comms (default OFF => 404); messaging gate applies. Admin or clinician. Nothing is sent externally.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `SecureThreadRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `members` | array of ThreadMember | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | SecureThread |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/threads/{id}`

Operation: `getSecureThread`  
Tag: patient_engagement

Members and admins. ETag carries the version for If-Match.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | SecureThread |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/threads/{id}/closures`

Operation: `closeSecureThread`  
Tag: patient_engagement

Creator or admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Closed | SecureThread |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-engagement/secure-comms/threads/{id}/messages`

Operation: `listSecureThreadMessages`  
Tag: patient_engagement

Members and admins. Messages are rows of the existing staff chat.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | SecureThreadPostPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-engagement/secure-comms/threads/{id}/messages`

Operation: `postSecureThreadMessage`  
Tag: patient_engagement

Members only; the thread must be open.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `SecureThreadPostRequest`

| Field | Type | Required |
|---|---|---|
| `text` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Posted | SecureThreadPost |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
