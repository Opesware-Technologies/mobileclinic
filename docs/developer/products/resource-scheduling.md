# Scheduling and resources

Product slug: `resource-scheduling`. 44 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/cssd/catalogue-entries` | listCssdCatalogueEntries |
| POST | `/api/v1/cssd/catalogue-entries` | createCssdCatalogueEntry |
| GET | `/api/v1/cssd/records` | listCssdRecords |
| POST | `/api/v1/cssd/records` | createCssdRecord |
| GET | `/api/v1/cssd/records/{id}` | getCssdRecord |
| PATCH | `/api/v1/cssd/records/{id}` | updateCssdRecord |
| GET | `/api/v1/cssd/reports/counts` | getCssdCounts |
| GET | `/api/v1/dietary-food-services/catalogue-entries` | listDietaryFoodServicesCatalogueEntries |
| POST | `/api/v1/dietary-food-services/catalogue-entries` | createDietaryFoodServicesCatalogueEntry |
| GET | `/api/v1/dietary-food-services/records` | listDietaryFoodServicesRecords |
| POST | `/api/v1/dietary-food-services/records` | createDietaryFoodServicesRecord |
| GET | `/api/v1/dietary-food-services/records/{id}` | getDietaryFoodServicesRecord |
| PATCH | `/api/v1/dietary-food-services/records/{id}` | updateDietaryFoodServicesRecord |
| GET | `/api/v1/dietary-food-services/reports/counts` | getDietaryFoodServicesCounts |
| GET | `/api/v1/hospital-operations/bookings` | listResourceBookings |
| POST | `/api/v1/hospital-operations/bookings` | bookResource |
| GET | `/api/v1/hospital-operations/bookings/{id}` | getResourceBooking |
| POST | `/api/v1/hospital-operations/bookings/{id}/cancel` | cancelResourceBooking |
| GET | `/api/v1/hospital-operations/emergency-broadcasts` | listEmergencyBroadcasts |
| POST | `/api/v1/hospital-operations/emergency-broadcasts` | triggerEmergencyBroadcast |
| GET | `/api/v1/hospital-operations/emergency-broadcasts/{id}` | getEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge` | acknowledgeEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle` | toggleEmergencyChecklistItem |
| POST | `/api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down` | standDownEmergencyBroadcast |
| POST | `/api/v1/hospital-operations/migrations` | runOperationsMigration |
| POST | `/api/v1/hospital-operations/migrations/emergency-broadcasts` | runEmergencyBroadcastMigration |
| GET | `/api/v1/hospital-operations/resources` | listHospitalResources |
| POST | `/api/v1/hospital-operations/resources` | createHospitalResource |
| GET | `/api/v1/hospital-operations/resources/{id}` | getHospitalResource |
| PUT | `/api/v1/hospital-operations/resources/{id}` | updateHospitalResource |
| GET | `/api/v1/housekeeping/catalogue-entries` | listHousekeepingCatalogueEntries |
| POST | `/api/v1/housekeeping/catalogue-entries` | createHousekeepingCatalogueEntry |
| GET | `/api/v1/housekeeping/records` | listHousekeepingRecords |
| POST | `/api/v1/housekeeping/records` | createHousekeepingRecord |
| GET | `/api/v1/housekeeping/records/{id}` | getHousekeepingRecord |
| PATCH | `/api/v1/housekeeping/records/{id}` | updateHousekeepingRecord |
| GET | `/api/v1/housekeeping/reports/counts` | getHousekeepingCounts |
| GET | `/api/v1/linen-laundry/catalogue-entries` | listLinenLaundryCatalogueEntries |
| POST | `/api/v1/linen-laundry/catalogue-entries` | createLinenLaundryCatalogueEntry |
| GET | `/api/v1/linen-laundry/records` | listLinenLaundryRecords |
| POST | `/api/v1/linen-laundry/records` | createLinenLaundryRecord |
| GET | `/api/v1/linen-laundry/records/{id}` | getLinenLaundryRecord |
| PATCH | `/api/v1/linen-laundry/records/{id}` | updateLinenLaundryRecord |
| GET | `/api/v1/linen-laundry/reports/counts` | getLinenLaundryCounts |

### `GET /api/v1/cssd/catalogue-entries`

Operation: `listCssdCatalogueEntries`  
Tag: cssd

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CssdCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/cssd/catalogue-entries`

Operation: `createCssdCatalogueEntry`  
Tag: cssd

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CssdCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CssdCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/records`

Operation: `listCssdRecords`  
Tag: cssd

Blueprint module 60. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (sterilisation_cycle_log, tray_count_defect_tag) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CssdRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/cssd/records`

Operation: `createCssdRecord`  
Tag: cssd

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CssdRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (sterilisation_cycle_log, tray_count_defect_tag) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CssdRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/records/{id}`

Operation: `getCssdRecord`  
Tag: cssd

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CssdRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/cssd/records/{id}`

Operation: `updateCssdRecord`  
Tag: cssd

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CssdRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CssdRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/cssd/reports/counts`

Operation: `getCssdCounts`  
Tag: cssd

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | CssdCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/catalogue-entries`

Operation: `listDietaryFoodServicesCatalogueEntries`  
Tag: dietary_food_services

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DietaryFoodServicesCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dietary-food-services/catalogue-entries`

Operation: `createDietaryFoodServicesCatalogueEntry`  
Tag: dietary_food_services

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DietaryFoodServicesCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DietaryFoodServicesCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/records`

Operation: `listDietaryFoodServicesRecords`  
Tag: dietary_food_services

Blueprint module 62. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (meal_service_record) |
| `status` | query | no | string (diet_order, meal_plan, production, delivered, intake_noted) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DietaryFoodServicesRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/dietary-food-services/records`

Operation: `createDietaryFoodServicesRecord`  
Tag: dietary_food_services

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DietaryFoodServicesRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (meal_service_record) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DietaryFoodServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/records/{id}`

Operation: `getDietaryFoodServicesRecord`  
Tag: dietary_food_services

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DietaryFoodServicesRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/dietary-food-services/records/{id}`

Operation: `updateDietaryFoodServicesRecord`  
Tag: dietary_food_services

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DietaryFoodServicesRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (diet_order, meal_plan, production, delivered, intake_noted) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DietaryFoodServicesRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/dietary-food-services/reports/counts`

Operation: `getDietaryFoodServicesCounts`  
Tag: dietary_food_services

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | DietaryFoodServicesCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/bookings`

Operation: `listResourceBookings`  
Tag: hospital_operations

Ordered by start time. from/to select bookings overlapping the window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `resourceId` | query | no | string |
| `patientId` | query | no | string |
| `status` | query | no | string (confirmed, pending, cancelled) |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ResourceBookingPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/bookings`

Operation: `bookResource`  
Tag: hospital_operations

Admin or clinician. Confirms immediately. 409 when the slot overlaps another active booking (TypeScript double-booked freely); only an available resource can be booked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ResourceBookingRequest`

| Field | Type | Required |
|---|---|---|
| `endTime` | string (date-time) | yes |
| `patientId` | string or null | no |
| `purpose` | string | yes |
| `resourceId` | string | yes |
| `startTime` | string (date-time) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Confirmed | ResourceBooking |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/bookings/{id}`

Operation: `getResourceBooking`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ResourceBooking |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/bookings/{id}/cancel`

Operation: `cancelResourceBooking`  
Tag: hospital_operations

Frees the slot. A reason is required; a booking that already ended cannot be cancelled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BookingCancelRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | ResourceBooking |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-broadcasts`

Operation: `listEmergencyBroadcasts`  
Tag: hospital_operations

Newest first (history; the TypeScript kept only the last 30).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (active, acknowledged, resolved) |
| `codeType` | query | no | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | EmergencyBroadcastPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts`

Operation: `triggerEmergencyBroadcast`  
Tag: hospital_operations

Admin or clinician (placeholder). Starts active with the initiator as first acknowledger and the code's default checklist (TypeScript text, CLINICAL-REVIEW). Delivery stays 'queued'. Audited as UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyTriggerRequest`

| Field | Type | Required |
|---|---|---|
| `codeType` | string (code_blue, code_red, code_yellow, code_black, code_pink, trauma) | yes |
| `facilityId` | string | yes |
| `initiatorName` | string | yes |
| `initiatorRole` | string | yes |
| `location` | string | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `patientName` | string or null | no |
| `title` | string | yes |
| `wardId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Triggered | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/emergency-broadcasts/{id}`

Operation: `getEmergencyBroadcast`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/acknowledge`

Operation: `acknowledgeEmergencyBroadcast`  
Tag: hospital_operations

A responder already listed (same name) changes nothing; a new one is appended and the status becomes acknowledged. 409 when resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyAcknowledgeRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |
| `role` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/checklist/{itemId}/toggle`

Operation: `toggleEmergencyChecklistItem`  
Tag: hospital_operations

Flips the item (checking records who and when). Unknown item: 400 (the TypeScript ignored it). A retried Idempotency-Key does not flip it back.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `itemId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyToggleRequest`

| Field | Type | Required |
|---|---|---|
| `responderName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/emergency-broadcasts/{id}/stand-down`

Operation: `standDownEmergencyBroadcast`  
Tag: hospital_operations

Resolves the broadcast with who and when. 409 when already resolved.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `EmergencyStandDownRequest`

| Field | Type | Required |
|---|---|---|
| `resolverName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmergencyBroadcast |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/migrations`

Operation: `runOperationsMigration`  
Tag: hospital_operations

Admin only. Overlaps rejected; a cancelled legacy booking keeps an explicit 'reason not recorded' text.

Request body: `OperationsMigrationRequest`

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

### `POST /api/v1/hospital-operations/migrations/emergency-broadcasts`

Operation: `runEmergencyBroadcastMigration`  
Tag: hospital_operations

Admin only; flag api.hospital_operations. Idempotent (existing ids skipped). All records take facilityId; delivery is always queued; patient names and notes are never echoed in rejection reasons.

Request body: `EmergencyMigrationRequest`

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

### `GET /api/v1/hospital-operations/resources`

Operation: `listHospitalResources`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (room, equipment, vehicle) |
| `status` | query | no | string (available, maintenance, out_of_service) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HospitalResourcePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/hospital-operations/resources`

Operation: `createHospitalResource`  
Tag: hospital_operations

Admin only (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HospitalResourceRequest`

| Field | Type | Required |
|---|---|---|
| `category` | string (room, equipment, vehicle) | yes |
| `description` | string or null | no |
| `facilityId` | string or null | no |
| `location` | string or null | no |
| `name` | string | yes |
| `status` | string (available, maintenance, out_of_service) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HospitalResource |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/hospital-operations/resources/{id}`

Operation: `getHospitalResource`  
Tag: hospital_operations

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HospitalResource |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/hospital-operations/resources/{id}`

Operation: `updateHospitalResource`  
Tag: hospital_operations

Admin only. Existing bookings are kept; a resource that is not available accepts no new booking.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HospitalResourceUpdate`

| Field | Type | Required |
|---|---|---|
| `description` | string or null | no |
| `location` | string or null | no |
| `status` | string or null (available, maintenance, out_of_service) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HospitalResource |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/catalogue-entries`

Operation: `listHousekeepingCatalogueEntries`  
Tag: housekeeping

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HousekeepingCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/housekeeping/catalogue-entries`

Operation: `createHousekeepingCatalogueEntry`  
Tag: housekeeping

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HousekeepingCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HousekeepingCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/records`

Operation: `listHousekeepingRecords`  
Tag: housekeeping

Blueprint module 61. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (cleaning_request, terminal_cleaning_signoff) |
| `status` | query | no | string (requested, assigned, cleaned, inspected, available, recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HousekeepingRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/housekeeping/records`

Operation: `createHousekeepingRecord`  
Tag: housekeeping

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HousekeepingRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (cleaning_request, terminal_cleaning_signoff) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | HousekeepingRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/records/{id}`

Operation: `getHousekeepingRecord`  
Tag: housekeeping

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | HousekeepingRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/housekeeping/records/{id}`

Operation: `updateHousekeepingRecord`  
Tag: housekeeping

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `HousekeepingRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (requested, assigned, cleaned, inspected, available, recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | HousekeepingRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/housekeeping/reports/counts`

Operation: `getHousekeepingCounts`  
Tag: housekeeping

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | HousekeepingCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/catalogue-entries`

Operation: `listLinenLaundryCatalogueEntries`  
Tag: linen_laundry

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LinenLaundryCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/linen-laundry/catalogue-entries`

Operation: `createLinenLaundryCatalogueEntry`  
Tag: linen_laundry

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LinenLaundryCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LinenLaundryCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/records`

Operation: `listLinenLaundryRecords`  
Tag: linen_laundry

Blueprint module 63. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (linen_count_sheet) |
| `status` | query | no | string (collected, counted, washed, returned, stock_updated) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LinenLaundryRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/linen-laundry/records`

Operation: `createLinenLaundryRecord`  
Tag: linen_laundry

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LinenLaundryRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (linen_count_sheet) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LinenLaundryRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/records/{id}`

Operation: `getLinenLaundryRecord`  
Tag: linen_laundry

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LinenLaundryRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/linen-laundry/records/{id}`

Operation: `updateLinenLaundryRecord`  
Tag: linen_laundry

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `LinenLaundryRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (collected, counted, washed, returned, stock_updated) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LinenLaundryRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/linen-laundry/reports/counts`

Operation: `getLinenLaundryCounts`  
Tag: linen_laundry

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | LinenLaundryCounts |
| default | RFC 9457 problem details | ProblemDetail |
