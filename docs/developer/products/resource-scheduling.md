# Scheduling and resources

Product slug: `resource-scheduling`. 9 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/hospital-operations/bookings` | listResourceBookings |
| POST | `/api/v1/hospital-operations/bookings` | bookResource |
| GET | `/api/v1/hospital-operations/bookings/{id}` | getResourceBooking |
| POST | `/api/v1/hospital-operations/bookings/{id}/cancel` | cancelResourceBooking |
| POST | `/api/v1/hospital-operations/migrations` | runOperationsMigration |
| GET | `/api/v1/hospital-operations/resources` | listHospitalResources |
| POST | `/api/v1/hospital-operations/resources` | createHospitalResource |
| GET | `/api/v1/hospital-operations/resources/{id}` | getHospitalResource |
| PUT | `/api/v1/hospital-operations/resources/{id}` | updateHospitalResource |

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
