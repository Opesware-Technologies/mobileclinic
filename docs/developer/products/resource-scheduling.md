# Scheduling and resources

Product slug: `resource-scheduling`. 64 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/ambulance-fleet/catalogue` | listAmbulanceFleetTypes |
| POST | `/api/v1/ambulance-fleet/catalogue` | createAmbulanceFleetType |
| PUT | `/api/v1/ambulance-fleet/catalogue/{id}` | updateAmbulanceFleetType |
| GET | `/api/v1/ambulance-fleet/records` | listAmbulanceFleetRecords |
| POST | `/api/v1/ambulance-fleet/records` | createAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/records/{id}` | getAmbulanceFleetRecord |
| PUT | `/api/v1/ambulance-fleet/records/{id}` | updateAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/records/{id}/history` | getAmbulanceFleetRecordHistory |
| POST | `/api/v1/ambulance-fleet/records/{id}/transitions` | moveAmbulanceFleetRecord |
| GET | `/api/v1/ambulance-fleet/reports/status-times` | listAmbulanceFleetStatusTimes |
| GET | `/api/v1/ambulance-fleet/reports/summary` | getAmbulanceFleetSummary |
| GET | `/api/v1/facility-preparedness/catalogue` | listFacilityPreparednessTypes |
| POST | `/api/v1/facility-preparedness/catalogue` | createFacilityPreparednessType |
| PUT | `/api/v1/facility-preparedness/catalogue/{id}` | updateFacilityPreparednessType |
| GET | `/api/v1/facility-preparedness/records` | listFacilityPreparednessRecords |
| POST | `/api/v1/facility-preparedness/records` | createFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/records/{id}` | getFacilityPreparednessRecord |
| PUT | `/api/v1/facility-preparedness/records/{id}` | updateFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/records/{id}/history` | getFacilityPreparednessRecordHistory |
| POST | `/api/v1/facility-preparedness/records/{id}/transitions` | moveFacilityPreparednessRecord |
| GET | `/api/v1/facility-preparedness/reports/status-times` | listFacilityPreparednessStatusTimes |
| GET | `/api/v1/facility-preparedness/reports/summary` | getFacilityPreparednessSummary |
| GET | `/api/v1/hospital-operations/bookings` | listResourceBookings |
| POST | `/api/v1/hospital-operations/bookings` | bookResource |
| GET | `/api/v1/hospital-operations/bookings/{id}` | getResourceBooking |
| POST | `/api/v1/hospital-operations/bookings/{id}/cancel` | cancelResourceBooking |
| POST | `/api/v1/hospital-operations/migrations` | runOperationsMigration |
| GET | `/api/v1/hospital-operations/resources` | listHospitalResources |
| POST | `/api/v1/hospital-operations/resources` | createHospitalResource |
| GET | `/api/v1/hospital-operations/resources/{id}` | getHospitalResource |
| PUT | `/api/v1/hospital-operations/resources/{id}` | updateHospitalResource |
| GET | `/api/v1/medical-waste/catalogue` | listMedicalWasteTypes |
| POST | `/api/v1/medical-waste/catalogue` | createMedicalWasteType |
| PUT | `/api/v1/medical-waste/catalogue/{id}` | updateMedicalWasteType |
| GET | `/api/v1/medical-waste/records` | listMedicalWasteRecords |
| POST | `/api/v1/medical-waste/records` | createMedicalWasteRecord |
| GET | `/api/v1/medical-waste/records/{id}` | getMedicalWasteRecord |
| PUT | `/api/v1/medical-waste/records/{id}` | updateMedicalWasteRecord |
| GET | `/api/v1/medical-waste/records/{id}/history` | getMedicalWasteRecordHistory |
| POST | `/api/v1/medical-waste/records/{id}/transitions` | moveMedicalWasteRecord |
| GET | `/api/v1/medical-waste/reports/status-times` | listMedicalWasteStatusTimes |
| GET | `/api/v1/medical-waste/reports/summary` | getMedicalWasteSummary |
| GET | `/api/v1/patient-transport/catalogue` | listPatientTransportTypes |
| POST | `/api/v1/patient-transport/catalogue` | createPatientTransportType |
| PUT | `/api/v1/patient-transport/catalogue/{id}` | updatePatientTransportType |
| GET | `/api/v1/patient-transport/records` | listPatientTransportRecords |
| POST | `/api/v1/patient-transport/records` | createPatientTransportRecord |
| GET | `/api/v1/patient-transport/records/{id}` | getPatientTransportRecord |
| PUT | `/api/v1/patient-transport/records/{id}` | updatePatientTransportRecord |
| GET | `/api/v1/patient-transport/records/{id}/history` | getPatientTransportRecordHistory |
| POST | `/api/v1/patient-transport/records/{id}/transitions` | movePatientTransportRecord |
| GET | `/api/v1/patient-transport/reports/status-times` | listPatientTransportStatusTimes |
| GET | `/api/v1/patient-transport/reports/summary` | getPatientTransportSummary |
| GET | `/api/v1/visitor-security/catalogue` | listVisitorSecurityTypes |
| POST | `/api/v1/visitor-security/catalogue` | createVisitorSecurityType |
| PUT | `/api/v1/visitor-security/catalogue/{id}` | updateVisitorSecurityType |
| GET | `/api/v1/visitor-security/records` | listVisitorSecurityRecords |
| POST | `/api/v1/visitor-security/records` | createVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/records/{id}` | getVisitorSecurityRecord |
| PUT | `/api/v1/visitor-security/records/{id}` | updateVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/records/{id}/history` | getVisitorSecurityRecordHistory |
| POST | `/api/v1/visitor-security/records/{id}/transitions` | moveVisitorSecurityRecord |
| GET | `/api/v1/visitor-security/reports/status-times` | listVisitorSecurityStatusTimes |
| GET | `/api/v1/visitor-security/reports/summary` | getVisitorSecuritySummary |

### `GET /api/v1/ambulance-fleet/catalogue`

Operation: `listAmbulanceFleetTypes`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ambulance-fleet/catalogue`

Operation: `createAmbulanceFleetType`  
Tag: ambulance_fleet

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/ambulance-fleet/catalogue/{id}`

Operation: `updateAmbulanceFleetType`  
Tag: ambulance_fleet

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ambulance-fleet/records`

Operation: `listAmbulanceFleetRecords`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ambulance-fleet/records`

Operation: `createAmbulanceFleetRecord`  
Tag: ambulance_fleet

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ambulance-fleet/records/{id}`

Operation: `getAmbulanceFleetRecord`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/ambulance-fleet/records/{id}`

Operation: `updateAmbulanceFleetRecord`  
Tag: ambulance_fleet

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ambulance-fleet/records/{id}/history`

Operation: `getAmbulanceFleetRecordHistory`  
Tag: ambulance_fleet

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ambulance-fleet/records/{id}/transitions`

Operation: `moveAmbulanceFleetRecord`  
Tag: ambulance_fleet

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ambulance-fleet/reports/status-times`

Operation: `listAmbulanceFleetStatusTimes`  
Tag: ambulance_fleet

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ambulance-fleet/reports/summary`

Operation: `getAmbulanceFleetSummary`  
Tag: ambulance_fleet

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/catalogue`

Operation: `listFacilityPreparednessTypes`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/facility-preparedness/catalogue`

Operation: `createFacilityPreparednessType`  
Tag: facility_preparedness

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/facility-preparedness/catalogue/{id}`

Operation: `updateFacilityPreparednessType`  
Tag: facility_preparedness

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/records`

Operation: `listFacilityPreparednessRecords`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/facility-preparedness/records`

Operation: `createFacilityPreparednessRecord`  
Tag: facility_preparedness

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/records/{id}`

Operation: `getFacilityPreparednessRecord`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/facility-preparedness/records/{id}`

Operation: `updateFacilityPreparednessRecord`  
Tag: facility_preparedness

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/records/{id}/history`

Operation: `getFacilityPreparednessRecordHistory`  
Tag: facility_preparedness

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/facility-preparedness/records/{id}/transitions`

Operation: `moveFacilityPreparednessRecord`  
Tag: facility_preparedness

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/reports/status-times`

Operation: `listFacilityPreparednessStatusTimes`  
Tag: facility_preparedness

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/facility-preparedness/reports/summary`

Operation: `getFacilityPreparednessSummary`  
Tag: facility_preparedness

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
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

### `GET /api/v1/medical-waste/catalogue`

Operation: `listMedicalWasteTypes`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-waste/catalogue`

Operation: `createMedicalWasteType`  
Tag: medical_waste

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/medical-waste/catalogue/{id}`

Operation: `updateMedicalWasteType`  
Tag: medical_waste

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/records`

Operation: `listMedicalWasteRecords`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-waste/records`

Operation: `createMedicalWasteRecord`  
Tag: medical_waste

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/records/{id}`

Operation: `getMedicalWasteRecord`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/medical-waste/records/{id}`

Operation: `updateMedicalWasteRecord`  
Tag: medical_waste

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/records/{id}/history`

Operation: `getMedicalWasteRecordHistory`  
Tag: medical_waste

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-waste/records/{id}/transitions`

Operation: `moveMedicalWasteRecord`  
Tag: medical_waste

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/reports/status-times`

Operation: `listMedicalWasteStatusTimes`  
Tag: medical_waste

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-waste/reports/summary`

Operation: `getMedicalWasteSummary`  
Tag: medical_waste

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/catalogue`

Operation: `listPatientTransportTypes`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-transport/catalogue`

Operation: `createPatientTransportType`  
Tag: patient_transport

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-transport/catalogue/{id}`

Operation: `updatePatientTransportType`  
Tag: patient_transport

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/records`

Operation: `listPatientTransportRecords`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-transport/records`

Operation: `createPatientTransportRecord`  
Tag: patient_transport

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/records/{id}`

Operation: `getPatientTransportRecord`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-transport/records/{id}`

Operation: `updatePatientTransportRecord`  
Tag: patient_transport

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/records/{id}/history`

Operation: `getPatientTransportRecordHistory`  
Tag: patient_transport

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-transport/records/{id}/transitions`

Operation: `movePatientTransportRecord`  
Tag: patient_transport

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/reports/status-times`

Operation: `listPatientTransportStatusTimes`  
Tag: patient_transport

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-transport/reports/summary`

Operation: `getPatientTransportSummary`  
Tag: patient_transport

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/catalogue`

Operation: `listVisitorSecurityTypes`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/visitor-security/catalogue`

Operation: `createVisitorSecurityType`  
Tag: visitor_security

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/visitor-security/catalogue/{id}`

Operation: `updateVisitorSecurityType`  
Tag: visitor_security

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/records`

Operation: `listVisitorSecurityRecords`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/visitor-security/records`

Operation: `createVisitorSecurityRecord`  
Tag: visitor_security

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/records/{id}`

Operation: `getVisitorSecurityRecord`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/visitor-security/records/{id}`

Operation: `updateVisitorSecurityRecord`  
Tag: visitor_security

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/records/{id}/history`

Operation: `getVisitorSecurityRecordHistory`  
Tag: visitor_security

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/visitor-security/records/{id}/transitions`

Operation: `moveVisitorSecurityRecord`  
Tag: visitor_security

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/reports/status-times`

Operation: `listVisitorSecurityStatusTimes`  
Tag: visitor_security

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/visitor-security/reports/summary`

Operation: `getVisitorSecuritySummary`  
Tag: visitor_security

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
