# Unassigned operations (generic resources)

Product slug: `unassigned`. 53 operations.

These operations are generic module resources that are not assigned to an API product yet.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/hospital-operations/inventory-items` | listInventoryItems |
| POST | `/api/v1/hospital-operations/inventory-items` | createInventoryItem |
| GET | `/api/v1/hospital-operations/inventory-items/{id}` | getInventoryItem |
| PUT | `/api/v1/hospital-operations/inventory-items/{id}` | updateInventoryItem |
| GET | `/api/v1/orders-medication/dispensations` | listDispensations |
| POST | `/api/v1/orders-medication/dispensations` | createDispensation |
| GET | `/api/v1/orders-medication/dispensations/{id}` | getDispensation |
| PUT | `/api/v1/orders-medication/dispensations/{id}` | updateDispensation |
| GET | `/api/v1/orders-medication/medication-orders` | listMedicationOrders |
| POST | `/api/v1/orders-medication/medication-orders` | createMedicationOrder |
| GET | `/api/v1/orders-medication/medication-orders/{id}` | getMedicationOrder |
| PUT | `/api/v1/orders-medication/medication-orders/{id}` | updateMedicationOrder |
| GET | `/api/v1/orders-medication/prescriptions` | listPrescriptions |
| POST | `/api/v1/orders-medication/prescriptions` | createPrescription |
| GET | `/api/v1/orders-medication/prescriptions/{id}` | getPrescription |
| PUT | `/api/v1/orders-medication/prescriptions/{id}` | updatePrescription |
| GET | `/api/v1/patient-access/appointments` | listAppointments |
| POST | `/api/v1/patient-access/appointments` | createAppointment |
| GET | `/api/v1/patient-access/appointments/{id}` | getAppointment |
| PUT | `/api/v1/patient-access/appointments/{id}` | updateAppointment |
| GET | `/api/v1/patient-access/consent-records` | listConsentRecords |
| POST | `/api/v1/patient-access/consent-records` | createConsentRecord |
| GET | `/api/v1/patient-access/consent-records/summary` | summarizeConsentRecord |
| GET | `/api/v1/patient-access/consent-records/{id}` | getConsentRecord |
| PUT | `/api/v1/patient-access/consent-records/{id}` | updateConsentRecord |
| POST | `/api/v1/patient-access/consent-records/{id}/advance` | advanceConsentRecord |
| POST | `/api/v1/patient-access/consent-records/{id}/withdraw` | withdrawConsentRecord |
| GET | `/api/v1/platform/handoff/links` | listMyDeviceLinks |
| POST | `/api/v1/platform/handoff/links/revocation-all` | revokeAllDeviceLinks |
| POST | `/api/v1/platform/handoff/links/{id}/revocation` | revokeDeviceLink |
| POST | `/api/v1/platform/handoff/pairings` | createHandoffPairing |
| POST | `/api/v1/platform/handoff/pairings/claim` | claimHandoffPairing |
| GET | `/api/v1/platform/handoff/pairings/{id}` | getHandoffPairing |
| POST | `/api/v1/platform/handoff/pairings/{id}/approve` | approveHandoffPairing |
| POST | `/api/v1/platform/handoff/pairings/{id}/deny` | denyHandoffPairing |
| POST | `/api/v1/platform/handoff/transfers` | sendHandoffTransfer |
| GET | `/api/v1/platform/handoff/transfers/pending` | listPendingHandoffTransfers |
| POST | `/api/v1/platform/handoff/transfers/{id}/acceptance` | acceptHandoffTransfer |
| GET | `/api/v1/platform/my-facilities` | listMyFacilities |
| GET | `/api/v1/platform/my-notifications` | listMyNotifications |
| POST | `/api/v1/platform/my-notifications/{id}/read` | markMyNotificationRead |
| GET | `/api/v1/platform/my-policy-acceptance` | getMyPolicyAcceptance |
| POST | `/api/v1/platform/my-policy-acceptance` | acceptMyPolicy |
| GET | `/api/v1/platform/my-privacy-requests` | listMyPrivacyRequests |
| POST | `/api/v1/platform/my-privacy-requests` | createMyPrivacyRequest |
| POST | `/api/v1/platform/my-telemetry` | postMyTelemetry |
| GET | `/api/v1/platform/push-alert-settings` | getPushAlertSetting |
| PUT | `/api/v1/platform/push-alert-settings` | putPushAlertSetting |
| GET | `/api/v1/platform/push-devices` | listMyPushDevices |
| PUT | `/api/v1/platform/push-devices/{deviceId}` | registerPushDevice |
| DELETE | `/api/v1/platform/push-devices/{deviceId}` | removePushDevice |
| GET | `/api/v1/sync/pull` | syncPull |
| POST | `/api/v1/sync/push` | syncPush |

### `GET /api/v1/hospital-operations/inventory-items`

Operation: `listInventoryItems`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InventoryItemPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/inventory-items`

Operation: `createInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `InventoryItem`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InventoryItem |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/inventory-items/{id}`

Operation: `getInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InventoryItem |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/inventory-items/{id}`

Operation: `updateInventoryItem`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `InventoryItem`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InventoryItem |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/dispensations`

Operation: `listDispensations`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DispensationPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/dispensations`

Operation: `createDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `Dispensation`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Dispensation |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/dispensations/{id}`

Operation: `getDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Dispensation |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/dispensations/{id}`

Operation: `updateDispensation`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Dispensation`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Dispensation |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-orders`

Operation: `listMedicationOrders`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MedicationOrderPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-orders`

Operation: `createMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MedicationOrder`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | MedicationOrder |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-orders/{id}`

Operation: `getMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MedicationOrder |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/medication-orders/{id}`

Operation: `updateMedicationOrder`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `MedicationOrder`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MedicationOrder |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescriptions`

Operation: `listPrescriptions`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PrescriptionPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/prescriptions`

Operation: `createPrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `Prescription`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Prescription |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/prescriptions/{id}`

Operation: `getPrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Prescription |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/prescriptions/{id}`

Operation: `updatePrescription`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Prescription`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Prescription |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/appointments`

Operation: `listAppointments`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AppointmentPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/appointments`

Operation: `createAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | no | string |

Request body: `Appointment`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Appointment |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/appointments/{id}`

Operation: `getAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Appointment |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/appointments/{id}`

Operation: `updateAppointment`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `Appointment`

| Field | Type | Required |
|---|---|---|
| `createdAt` | string (date-time) | no |
| `data` | object | no |
| `facilityId` | string or null | no |
| `id` | string | yes |
| `tenantId` | string | yes |
| `updatedAt` | string (date-time) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Appointment |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/consent-records`

Operation: `listConsentRecords`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `formType` | query | no | string (advance_directive_living_will, authorization_release_medical_information, clinical_photography_consent, consent_data_research_teaching, consent_telehealth_virtual_consultation, consent_withdrawal_form, contrast_media_consent, cosmetic_before_after_photo_consent, do_not_resuscitate_order, financial_responsibility_agreement, general_consent_to_treat, genetic_testing_consent, hiv_testing_consent, informed_consent_anaesthesia, informed_consent_blood_transfusion, informed_consent_surgery_invasive_procedure, leaving_against_medical_advice_waiver, minor_guardian_proxy_consent, organ_tissue_donation_consent, refusal_of_treatment_procedure) |
| `stage` | query | no | string (shown, explained, signed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ConsentRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/consent-records`

Operation: `createConsentRecord`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Emits an outbox event (ids, form type and stage only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ConsentRecordCreateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `formType` | string (advance_directive_living_will, authorization_release_medical_information, clinical_photography_consent, consent_data_research_teaching, consent_telehealth_virtual_consultation, consent_withdrawal_form, contrast_media_consent, cosmetic_before_after_photo_consent, do_not_resuscitate_order, financial_responsibility_agreement, general_consent_to_treat, genetic_testing_consent, hiv_testing_consent, informed_consent_anaesthesia, informed_consent_blood_transfusion, informed_consent_surgery_invasive_procedure, leaving_against_medical_advice_waiver, minor_guardian_proxy_consent, organ_tissue_donation_consent, refusal_of_treatment_procedure) | yes |
| `formVersion` | string or null | no |
| `notes` | string or null | no |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ConsentRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/consent-records/summary`

Operation: `summarizeConsentRecord`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Counts by form type and stage (no derived figures).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ConsentRecordSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/consent-records/{id}`

Operation: `getConsentRecord`  
Tag: consent

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ConsentRecordRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/consent-records/{id}`

Operation: `updateConsentRecord`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Replaces answers and notes; refused (409) once signed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ConsentRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ConsentRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/consent-records/{id}/advance`

Operation: `advanceConsentRecord`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Exactly one step forward along: shown -> explained -> signed. Entering the sign stage stamps the verified actor and time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ConsentRecordAdvanceRequest`

| Field | Type | Required |
|---|---|---|
| `signatories` | array of ConsentRecordSignatory | no |
| `toStage` | string (shown, explained, signed) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Advanced | ConsentRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/consent-records/{id}/withdraw`

Operation: `withdrawConsentRecord`  
Tag: consent

Flag api.consent (default OFF => 404). Read, write and sign admin|clinician (placeholders). Signing names at least one signatory (patient, guardian, witness). Not exposed to API keys. Withdraws a signed record; stamps the verified actor and time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ConsentRecordWithdrawRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Withdrawn | ConsentRecordRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/handoff/links`

Operation: `listMyDeviceLinks`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Active links only (max 50), newest first.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Links | DeviceLinkList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/links/revocation-all`

Operation: `revokeAllDeviceLinks`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Every active link of the caller ends (called on sign-out from any device). Audited.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | DeviceLinksRevoked |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/links/{id}/revocation`

Operation: `revokeDeviceLink`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Signs the linked device out of handoff (idempotent). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | DeviceLink |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/pairings`

Operation: `createHandoffPairing`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Called by the signed-in PC. Pairing NEVER signs anyone in. Returns an 8-character Crockford base32 code (120 s), the QR payload and a 2-digit match number; only hashes are stored. Records the browser/OS (User-Agent), IP and the token's sid. 5 per 10 minutes per user (429). Not idempotent by design (a replay could not re-disclose a hashed code); Cache-Control: no-store. Audited.

| Response | Meaning | Schema |
|---|---|---|
| 201 | Pairing started | HandoffPairingCreated |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 429 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/pairings/claim`

Operation: `claimHandoffPairing`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Called by the phone, signed in as the SAME user. Single use; 404 for an unknown code or another user's code, 409 for the caller's expired/used code. A failed claim counts against the pairings involved; the third burns them. 10 per minute per IP (429). Returns the PC details and 3 number choices. Audited.

Request body: `HandoffClaimRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `deviceLabel` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Claimed | HandoffClaim |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 429 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/handoff/pairings/{id}`

Operation: `getHandoffPairing`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). The PC polls its pairing (bound to the creating browser session when the token has a sid). status expired is derived.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Pairing | HandoffPairing |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/pairings/{id}/approve`

Operation: `approveHandoffPairing`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). The phone confirms with the number the PC shows. A wrong number burns the pairing (422). Success creates a device link valid up to 12 h (configurable). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

Request body: `HandoffApproveRequest`

| Field | Type | Required |
|---|---|---|
| `number` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Linked | DeviceLink |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/pairings/{id}/deny`

Operation: `denyHandoffPairing`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). The phone refuses the pairing. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Denied | HandoffPairing |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/transfers`

Operation: `sendHandoffTransfer`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Sends "continue here" for an encounter / treatment draft, a recorded encounter or a progress note to the other end of an active link. Facility-checked; expires after 5 min; accepted once. Idempotency-Key required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HandoffTransferRequest`

| Field | Type | Required |
|---|---|---|
| `linkId` | string (uuid) | yes |
| `resource` | HandoffResource | yes |
| `step` | string or null | no |
| `target` | string (pc, phone) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sent | HandoffTransfer |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/handoff/transfers/pending`

Operation: `listPendingHandoffTransfers`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). The target device polls (max 20, newest first). target=pc narrows to links made from this browser session when the token has a sid.

| Parameter | In | Required | Type |
|---|---|---|---|
| `target` | query | yes | string (pc, phone) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Pending | HandoffTransferList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/handoff/transfers/{id}/acceptance`

Operation: `acceptHandoffTransfer`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer; only the caller's OWN pairings, links and transfers (actor, tenant from the token). Once, before expiry, over an active link; access to the resource's facility is checked AGAIN (403). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (uuid) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Accepted | HandoffTransfer |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/my-facilities`

Operation: `listMyFacilities`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer, saas_admin, platform_admin); only the caller's OWN feed. The caller's allowed facilities with display names (every facility of the tenant for '*'), for the app's facility switcher.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Facilities | MyFacilityList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/my-notifications`

Operation: `listMyNotifications`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer, saas_admin, platform_admin); only the caller's OWN feed. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `unread` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Feed | StaffNotificationPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/my-notifications/{id}/read`

Operation: `markMyNotificationRead`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer, saas_admin, platform_admin); only the caller's OWN feed. Idempotent; If-Match optional (412 on mismatch).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | no | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Read | StaffNotification |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/my-policy-acceptance`

Operation: `getMyPolicyAcceptance`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; only the caller's OWN acceptance (actor from the token). The current privacy-notice/terms version of the caller's audience (configuration) and whether it was accepted.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Policy | PolicyAcceptance |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/my-policy-acceptance`

Operation: `acceptMyPolicy`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. Every staff login role and patient; only the caller's OWN acceptance (actor from the token). Accepts the CURRENT version (409 for any other). Naturally idempotent: 201 the first time, 200 on a repeat. Audited.

Request body: `PolicyAcceptanceRequest`

| Field | Type | Required |
|---|---|---|
| `appVersion` | string or null | no |
| `version` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Already accepted | PolicyAcceptance |
| 201 | Accepted | PolicyAcceptance |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/my-privacy-requests`

Operation: `listMyPrivacyRequests`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. patient only; the caller's OWN requests. Newest first (max 50).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Requests | PrivacyRequestList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/my-privacy-requests`

Operation: `createMyPrivacyRequest`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. patient only; the caller's OWN requests. Records a data-export or account-deletion request for an administrator to process (nothing is exported or deleted by this call). One open request per type: a repeat answers the open one (200). Idempotency-Key required. Audited; outbox event (ids only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PrivacyRequestInput`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `type` | string (export, deletion) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Already open | PrivacyRequest |
| 201 | Recorded | PrivacyRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/platform/my-telemetry`

Operation: `postMyTelemetry`  
Tag: mobile_practitioner

Any staff role or patient; the caller's OWN registered device only (404 otherwise). Flag api.mobile_practitioner. Strict per-type schema, no free text; rate-limited per actor (429). Stored as source=client, NOT in the audit hash chain; screenshot_detected is also audited as CHAT_SCREENSHOT_DETECTED. Idempotent on the key (replay 200).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClientTelemetryRequest`

| Field | Type | Required |
|---|---|---|
| `appVersion` | string | yes |
| `channel` | string | no |
| `clientTime` | string (date-time) | no |
| `conversationId` | string | no |
| `deviceId` | string | yes |
| `eventType` | string (push_opened, ota_applied, app_version, screenshot_detected) | yes |
| `messageKey` | string | no |
| `platform` | string (ios, android) | no |
| `runtimeVersion` | string | no |
| `screen` | string | no |
| `updateId` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Replay | ClientTelemetryAccepted |
| 201 | Accepted | ClientTelemetryAccepted |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 429 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/push-alert-settings`

Operation: `getPushAlertSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin only. Includes the Android channel list the app must register.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Setting | PushAlertSetting |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/push-alert-settings`

Operation: `putPushAlertSetting`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin only. Create without If-Match (or 0); change with If-Match = current version. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | no | integer (int64) |

Request body: `PushAlertSettingRequest`

| Field | Type | Required |
|---|---|---|
| `iosCriticalAlerts` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | PushAlertSetting |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/platform/push-devices`

Operation: `listMyPushDevices`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician; only the caller's OWN devices (actor from the token). Tokens are masked.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Devices | PushDeviceList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/platform/push-devices/{deviceId}`

Operation: `registerPushDevice`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician; only the caller's OWN devices (actor from the token). Upsert by device id (naturally idempotent): 201 when created, 200 when replaced. If-Match optional; when sent it must equal the current version (412). Sending is a stub port until a provider is chosen (owner decision).

| Parameter | In | Required | Type |
|---|---|---|---|
| `deviceId` | path | yes | string |
| `If-Match` | header | no | integer (int64) |

Request body: `PushDeviceRequest`

| Field | Type | Required |
|---|---|---|
| `appVersion` | string or null | no |
| `platform` | string (ios, android) | yes |
| `pushToken` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Replaced | PushDevice |
| 201 | Registered | PushDevice |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/platform/push-devices/{deviceId}`

Operation: `removePushDevice`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician; only the caller's OWN devices (actor from the token). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `deviceId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Removed |  |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/sync/pull`

Operation: `syncPull`  
Tag: platform

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | integer (int64) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page |  |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/sync/push`

Operation: `syncPush`  
Tag: platform

Feature-flagged (opes.sync.enabled).

| Parameter | In | Required | Type |
|---|---|---|---|
| `X-Device-Id` | header | no | string |

Request body: `object`

| Field | Type | Required |
|---|---|---|
| `changes` | array of SyncChange | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Per-change results | array of SyncResult |
| default | RFC 9457 problem details | ProblemDetail |
