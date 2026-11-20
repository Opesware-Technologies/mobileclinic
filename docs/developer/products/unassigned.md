# Unassigned operations (generic resources)

Product slug: `unassigned`. 43 operations.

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
| GET | `/api/v1/platform/my-facilities` | listMyFacilities |
| GET | `/api/v1/platform/my-notifications` | listMyNotifications |
| POST | `/api/v1/platform/my-notifications/{id}/read` | markMyNotificationRead |
| GET | `/api/v1/platform/my-policy-acceptance` | getMyPolicyAcceptance |
| POST | `/api/v1/platform/my-policy-acceptance` | acceptMyPolicy |
| GET | `/api/v1/platform/my-privacy-requests` | listMyPrivacyRequests |
| POST | `/api/v1/platform/my-privacy-requests` | createMyPrivacyRequest |
| GET | `/api/v1/platform/push-devices` | listMyPushDevices |
| PUT | `/api/v1/platform/push-devices/{deviceId}` | registerPushDevice |
| DELETE | `/api/v1/platform/push-devices/{deviceId}` | removePushDevice |
| GET | `/api/v1/sync/pull` | syncPull |
| POST | `/api/v1/sync/push` | syncPush |
| GET | `/api/v1/workforce/my-achievements` | getMyAchievements |
| GET | `/api/v1/workforce/my-achievements/shares` | listMyAchievementShares |
| POST | `/api/v1/workforce/my-achievements/shares` | createMyAchievementShare |
| POST | `/api/v1/workforce/my-achievements/shares/{id}/revocation` | revokeMyAchievementShare |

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

### `GET /api/v1/workforce/my-achievements`

Operation: `getMyAchievements`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). Counts only of records attributed to the caller (actor columns) in each module, via read-only ports; current period (week|month|quarter|year in the clinic time zone) vs the previous full period; distinct patients as one aggregate number; streak; milestones with templated EN/FR thank-you messages.

| Parameter | In | Required | Type |
|---|---|---|---|
| `period` | query | no | string (week, month, quarter, year) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Summary | AchievementSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-achievements/shares`

Operation: `listMyAchievementShares`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). The caller's own share cards, newest first (max 50).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Shares | AchievementShareList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-achievements/shares`

Operation: `createMyAchievementShare`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). Freezes 1-6 of the caller's counts (recomputed by the server) with display name, role/department, optional staff number and organisation name under a signed code for the QR (https://medicabria.com/verify/achievement/<code>). No patient data. Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AchievementShareRequest`

| Field | Type | Required |
|---|---|---|
| `displayName` | string or null | no |
| `includeOrganisation` | boolean | no |
| `includeStaffNumber` | boolean | no |
| `metricKeys` | array of string | yes |
| `period` | string (week, month, quarter, year) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | AchievementShare |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-achievements/shares/{id}/revocation`

Operation: `revokeMyAchievementShare`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). The owner revokes their card (404 for anyone else's); If-Match = version (412); 409 when already revoked. The public verification then answers revoked. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | AchievementShare |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
