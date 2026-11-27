# e-Prescribing and pharmacy

Product slug: `e-prescribing-pharmacy`. 50 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/orders-medication/emar/administrations` | listEmarAdministrations |
| POST | `/api/v1/orders-medication/emar/administrations/{id}/administer` | administerEmarTask |
| POST | `/api/v1/orders-medication/emar/administrations/{id}/not-given` | markEmarTaskNotGiven |
| GET | `/api/v1/orders-medication/emar/administrations/{id}/receipt` | getEmarAdministrationReceipt |
| GET | `/api/v1/orders-medication/emar/administrations/{id}/safety-check` | getEmarSafetyCheck |
| POST | `/api/v1/orders-medication/emar/administrations/{id}/witness` | witnessEmarTask |
| GET | `/api/v1/orders-medication/emar/config` | getEmarConfig |
| PUT | `/api/v1/orders-medication/emar/config` | putEmarConfig |
| GET | `/api/v1/orders-medication/emar/high-alert-drugs` | listEmarHighAlertDrugs |
| POST | `/api/v1/orders-medication/emar/high-alert-drugs` | addEmarHighAlertDrug |
| POST | `/api/v1/orders-medication/emar/high-alert-drugs/ismp-import` | importEmarIsmpHighAlertList |
| DELETE | `/api/v1/orders-medication/emar/high-alert-drugs/{drugKey}` | removeEmarHighAlertDrug |
| POST | `/api/v1/orders-medication/emar/offline-reviews` | reportEmarOfflineReview |
| GET | `/api/v1/orders-medication/emar/orders` | listEmarOrders |
| POST | `/api/v1/orders-medication/emar/orders` | createEmarOrder |
| GET | `/api/v1/orders-medication/emar/orders/{id}` | getEmarOrder |
| POST | `/api/v1/orders-medication/emar/orders/{id}/prn-administrations` | administerEmarPrnDose |
| GET | `/api/v1/orders-medication/emar/orders/{id}/safety-check` | getEmarPrnSafetyCheck |
| POST | `/api/v1/orders-medication/emar/orders/{id}/witness` | witnessEmarPrnDose |
| GET | `/api/v1/orders-medication/emar/product-barcodes` | listEmarProductBarcodes |
| POST | `/api/v1/orders-medication/emar/product-barcodes` | addEmarProductBarcode |
| DELETE | `/api/v1/orders-medication/emar/product-barcodes/{id}` | removeEmarProductBarcode |
| PUT | `/api/v1/orders-medication/emar/witness-pin` | setEmarWitnessPin |
| DELETE | `/api/v1/orders-medication/emar/witness-pins/{subjectId}` | resetEmarWitnessPin |
| POST | `/api/v1/orders-medication/medication-safety/checks` | checkMedicationSafety |
| GET | `/api/v1/orders-medication/medication-safety/datasets` | listMedicationSafetyDatasets |
| POST | `/api/v1/orders-medication/medication-safety/datasets` | importMedicationSafetyDataset |
| GET | `/api/v1/orders-medication/medication-safety/datasets/active` | getActiveMedicationSafetyDataset |
| POST | `/api/v1/orders-medication/migrations` | runStockMigration |
| POST | `/api/v1/orders-medication/migrations/prescription-orders` | runPrescriptionOrderMigration |
| GET | `/api/v1/orders-medication/portal/patients/{patientId}/prescriptions` | listMyPortalPrescriptions |
| GET | `/api/v1/orders-medication/stock-counts` | listStockCounts |
| POST | `/api/v1/orders-medication/stock-counts` | createStockCount |
| GET | `/api/v1/orders-medication/stock-counts/{id}` | getStockCount |
| POST | `/api/v1/orders-medication/stock-counts/{id}/applications` | applyStockCount |
| POST | `/api/v1/orders-medication/stock-counts/{id}/signatures` | signStockCount |
| POST | `/api/v1/orders-medication/stock-dispenses` | dispenseStockFefo |
| POST | `/api/v1/orders-medication/stock-item-thresholds` | setStockItemThreshold |
| GET | `/api/v1/orders-medication/stock-lots` | listStockLots |
| POST | `/api/v1/orders-medication/stock-lots` | receiveStock |
| GET | `/api/v1/orders-medication/stock-lots/{id}` | getStockLot |
| POST | `/api/v1/orders-medication/stock-lots/{id}/decrements` | decrementStockLot |
| GET | `/api/v1/orders-medication/stock-lots/{id}/fefo-recommendation` | getStockFefoRecommendation |
| GET | `/api/v1/orders-medication/stock-lots/{id}/movements` | listStockMovements |
| POST | `/api/v1/orders-medication/stock-lots/{id}/status-transitions` | changeStockLotStatus |
| GET | `/api/v1/orders-medication/stock-shortfalls` | listStockShortfalls |
| GET | `/api/v1/orders-medication/stock-shortfalls/{id}` | getStockShortfall |
| POST | `/api/v1/orders-medication/stock-shortfalls/{id}/resolutions` | resolveStockShortfallTyped |
| POST | `/api/v1/orders-medication/stock-shortfalls/{id}/resolve` | resolveStockShortfall |
| GET | `/api/v1/orders-medication/stock-summaries/{id}` | getStockSummary |

### `GET /api/v1/orders-medication/emar/administrations`

Operation: `listEmarAdministrations`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. The pharmacist reads (no write). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (scheduled, given, held, refused, omitted) |
| `dueBefore` | query | no | string (date-time) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of EmarTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/administrations/{id}/administer`

Operation: `administerEmarTask`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. The server verifies the five rights against the order; a mismatch is refused with 422 naming the failed rights and nothing is recorded as given. Outside the window a lateReason is required; a high-alert drug needs a different second checker.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmarAdministerRequest`

| Field | Type | Required |
|---|---|---|
| `allergyOverrideReason` | string or null | no |
| `deviceSentAt` | string or null (date-time) | no |
| `doseUnit` | string | yes |
| `doseValue` | number | yes |
| `drugCode` | string or null | no |
| `givenAt` | string or null (date-time) | no |
| `identificationMethod` | string (wristband_scan, manual_override) | yes |
| `identificationOverrideReason` | string or null | no |
| `identityConfirmed` | boolean | yes |
| `lateReason` | string or null | no |
| `offlineWitness` | object or null | no |
| `patientId` | string or null | no |
| `productBarcode` | string or null | no |
| `productOverrideReason` | string or null | no |
| `recordedOffline` | boolean or null | no |
| `route` | string | yes |
| `secondCheckerId` | string or null | no |
| `witnessToken` | string or null | no |
| `wristbandCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Given | EmarTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/administrations/{id}/not-given`

Operation: `markEmarTaskNotGiven`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. Hold, refuse or omit with a mandatory reason code.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmarNotGivenRequest`

| Field | Type | Required |
|---|---|---|
| `deviceSentAt` | string or null (date-time) | no |
| `note` | string or null | no |
| `reasonCode` | string (clinical_hold, patient_npo, adverse_reaction_suspected, patient_refused, drug_unavailable, patient_off_unit, other) | yes |
| `recordedAt` | string or null (date-time) | no |
| `recordedOffline` | boolean or null | no |
| `status` | string (held, refused, omitted) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Recorded | EmarTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/administrations/{id}/receipt`

Operation: `getEmarAdministrationReceipt`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. Event time vs server receive time and device clock skew of a recorded administration (C-05).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmarReceipt |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/administrations/{id}/safety-check`

Operation: `getEmarSafetyCheck`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. High-alert flag (clinic list) and the allergy check (none | warning needs allergyOverrideReason | stop) for this administration.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmarSafetyCheck |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/administrations/{id}/witness`

Operation: `witnessEmarTask`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. The second checker authenticates with their own eMAR PIN on the giver's device; the server verifies an active member of the tenant with clinician, triage_nurse or pharmacist role at the task's facility, not the giver, and returns a one-time token (5 min) bound to the task and giver. 5 wrong PINs lock it for 15 minutes.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmarWitnessRequest`

| Field | Type | Required |
|---|---|---|
| `pin` | string (password) | yes |
| `witnessUserId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Granted | EmarWitnessGrant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/config`

Operation: `getEmarConfig`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. Defaults (60 and 30 minutes) apply until the clinic configures its own.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmarConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/emar/config`

Operation: `putEmarConfig`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin only. Optimistic concurrency by If-Match (0 on first set); 412 on mismatch.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |

Request body: `EmarConfigRequest`

| Field | Type | Required |
|---|---|---|
| `timeCriticalWindowMinutes` | integer | yes |
| `windowMinutes` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | EmarConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/high-alert-drugs`

Operation: `listEmarHighAlertDrugs`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. 

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of EmarHighAlert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/high-alert-drugs`

Operation: `addEmarHighAlertDrug`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmarHighAlertRequest`

| Field | Type | Required |
|---|---|---|
| `drugKey` | string | yes |
| `label` | string or null | no |
| `source` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | EmarHighAlert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/high-alert-drugs/ismp-import`

Operation: `importEmarIsmpHighAlertList`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin only. Loads the ISMP 2024 high-alert classes as clinic data (idempotent; the clinic may then edit it).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Imported | EmarIsmpImport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/orders-medication/emar/high-alert-drugs/{drugKey}`

Operation: `removeEmarHighAlertDrug`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `drugKey` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Removed |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/offline-reviews`

Operation: `reportEmarOfflineReview`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. A refused offline write the nurse resolved on the device (C-06); admins are notified.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmarOfflineReviewRequest`

| Field | Type | Required |
|---|---|---|
| `errorDetail` | string or null | no |
| `errorStatus` | integer or null | no |
| `eventAt` | string or null (date-time) | no |
| `idempotencyKey` | string | yes |
| `note` | string or null | no |
| `resolution` | string (documented_elsewhere, not_given, entered_in_error, other) | yes |
| `taskId` | string or null | no |
| `writeKind` | string (emar_administer, emar_not_given, triage) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | EmarOfflineReview |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/orders`

Operation: `listEmarOrders`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. The pharmacist reads (no write). Each PRN order carries lastGivenAt and nextDoseAllowedAt.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `prn` | query | no | boolean |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of EmarOrder |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/orders`

Operation: `createEmarOrder`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Clinician or admin. Creates the order and its scheduled administration tasks.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmarOrderRequest`

| Field | Type | Required |
|---|---|---|
| `doseUnit` | string | yes |
| `doseValue` | number | yes |
| `drugClass` | string or null | no |
| `drugCode` | string | yes |
| `drugName` | string | yes |
| `patientId` | string | yes |
| `prn` | boolean | no |
| `prnMinIntervalMinutes` | integer or null | no |
| `route` | string | yes |
| `scheduledTimes` | array of string (date-time) | yes |
| `timeCritical` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | EmarOrderWithTasks |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/orders/{id}`

Operation: `getEmarOrder`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. The pharmacist reads (no write). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmarOrderWithTasks |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/orders/{id}/prn-administrations`

Operation: `administerEmarPrnDose`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. PRN (as-needed) dose given now: 409 when the order is not PRN; 422 inside the prescriber's minimum interval since the last given dose (the detail names when the next dose is allowed). The dose is created at the server time and goes through the same checks as a scheduled dose (wristband or reasoned manual id, two identifiers, barcode or reasoned manual product, dose and route, allergy stop/override, high-alert witness token from POST .../orders/{id}/witness); no time window or late reason. Online only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmarPrnAdministerRequest`

| Field | Type | Required |
|---|---|---|
| `allergyOverrideReason` | string or null | no |
| `doseUnit` | string | yes |
| `doseValue` | number | yes |
| `drugCode` | string or null | no |
| `identificationMethod` | string (wristband_scan, manual_override) | yes |
| `identificationOverrideReason` | string or null | no |
| `identityConfirmed` | boolean | yes |
| `patientId` | string or null | no |
| `productBarcode` | string or null | no |
| `productOverrideReason` | string or null | no |
| `route` | string | yes |
| `witnessToken` | string or null | no |
| `wristbandCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Given | EmarTask |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/orders/{id}/safety-check`

Operation: `getEmarPrnSafetyCheck`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. PRN order: high-alert flag (clinic list) and the allergy check before a dose is given on demand. 409 when the order is not PRN.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | EmarPrnSafetyCheck |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/orders/{id}/witness`

Operation: `witnessEmarPrnDose`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Nurse, clinician or admin. PRN order, high-alert drug: the second checker authenticates with their own eMAR PIN on the giver's device (same rules as POST .../administrations/{id}/witness); the one-time token (5 min) is bound to the order and the giver. 409 when the order is not PRN.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmarWitnessRequest`

| Field | Type | Required |
|---|---|---|
| `pin` | string (password) | yes |
| `witnessUserId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Granted | EmarWitnessGrant |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/emar/product-barcodes`

Operation: `listEmarProductBarcodes`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin, clinician, nurse or pharmacist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `drugCode` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of EmarProductBarcode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/emar/product-barcodes`

Operation: `addEmarProductBarcode`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin or pharmacist. Maps a medication barcode (GS1 GTIN; EAN-13/UPC-A normalised to GTIN-14) to a drug code.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `EmarProductBarcodeRequest`

| Field | Type | Required |
|---|---|---|
| `barcode` | string | yes |
| `drugCode` | string | yes |
| `expiry` | string or null (date) | no |
| `label` | string or null | no |
| `lotNumber` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | EmarProductBarcode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/orders-medication/emar/product-barcodes/{id}`

Operation: `removeEmarProductBarcode`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin or pharmacist. By the mapping id.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Removed |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/orders-medication/emar/witness-pin`

Operation: `setEmarWitnessPin`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Clinician, triage nurse or pharmacist sets their own second-checker PIN (current PIN required to change it).

Request body: `EmarWitnessPinRequest`

| Field | Type | Required |
|---|---|---|
| `currentPin` | string or null | no |
| `pin` | string (password) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Saved |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/orders-medication/emar/witness-pins/{subjectId}`

Operation: `resetEmarWitnessPin`  
Tag: emar

Standards: five rights of medication administration (ISMP; Joint Commission NPSG.03.06.01; WHO Medication Without Harm), administration windows per CMS 42 CFR 482.23(c) and ISMP timing guidelines (clinic-configurable), high-alert list per ISMP List of High-Alert Medications in Acute Care Settings (2024) held as clinic data. Admin only. Clears a user's second-checker PIN.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Reset |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-safety/checks`

Operation: `checkMedicationSafety`  
Tag: orders_medication

Admin, clinician or pharmacist. Checks proposed drugs against recorded allergies and current medications using the ACTIVE imported dataset (422 NOT_CONFIGURED while none exists). Absence of a finding never means safe: unchecked items are listed. CLINICAL-RISK. Role first, then per-tenant gate medication_safety (default OFF, 403 FEATURE_NOT_ENABLED). Standard: clinic-imported dataset. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | MedicationSafetyCheckResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-safety/datasets`

Operation: `listMedicationSafetyDatasets`  
Tag: orders_medication

Dataset versions, newest first. Admin, clinician or pharmacist. Gate medication_safety.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Versions | object |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/medication-safety/datasets`

Operation: `importMedicationSafetyDataset`  
Tag: orders_medication

Admin or pharmacist. Imports a clinic-licensed dataset in the interchange shape opes.medication-safety.dataset/1 (codes: RxNorm, ATC, UNII, SNOMED CT; severity contraindicated|major|moderate|minor; optional NCC MERP harmCategory A-I). Validated completely before anything is written (400 lists the errors), versioned, append-only, audited, Idempotency-Key required. No pharmacology ships with the product. CLINICAL-RISK. Role first, then per-tenant gate medication_safety (default OFF, 403 FEATURE_NOT_ENABLED). Standard: interchange shape; severity per FDA labelling classes and NCC MERP index. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 201 | Imported | MedicationSafetyDatasetView |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/medication-safety/datasets/active`

Operation: `getActiveMedicationSafetyDataset`  
Tag: orders_medication

The active dataset version (404 when none imported). Gate medication_safety.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Active dataset | MedicationSafetyDatasetView |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/migrations`

Operation: `runStockMigration`  
Tag: orders_medication

Admin only. W2: a real run needs countId of a signed count record (409 otherwise); a dry run writes nothing. Each lot's legacy quantity becomes one opening RECEIPT ledger entry so on_hand stays the projection of the ledger. A re-run never resets a balance.

Request body: `StockMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `countId` | string or null | no |
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/migrations/prescription-orders`

Operation: `runPrescriptionOrderMigration`  
Tag: orders_medication

Admin only. Maps the two old generic prescription tables (prescriptions, medication_orders) into order records with provenance (origin, legacy id). An unmappable record is rejected with the reason, never guessed. Imported orders are closed history: they cannot be dispensed or returned and move no stock. Idempotent.

Request body: `PrescriptionMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `dryRun` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/portal/patients/{patientId}/prescriptions`

Operation: `listMyPortalPrescriptions`  
Tag: orders_medication

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. ACTIVE prescriptions only. Flag api.orders_medication.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPrescriptionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-counts`

Operation: `listStockCounts`  
Tag: orders_medication

Opening count records, newest first. Admin or pharmacist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StockCountPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-counts`

Operation: `createStockCount`  
Tag: orders_medication

Pharmacist only. Records a lot-level opening count as a draft (item, lot, expiry, unit, shelf, quantity, variance). Only for lots not yet in the ledger.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StockCountRequest`

| Field | Type | Required |
|---|---|---|
| `countedOn` | string (date) | yes |
| `facilityId` | string | yes |
| `lines` | array of StockCountLineRequest | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Draft count | StockCount |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-counts/{id}`

Operation: `getStockCount`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StockCount |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-counts/{id}/applications`

Operation: `applyStockCount`  
Tag: orders_medication

Pharmacist only. Takes opening stock from an approved count: a lot per line (quarantined without an expiry date) and one opening receipt. 409 unless both signatures are in. Once only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Applied count | StockCount |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-counts/{id}/signatures`

Operation: `signStockCount`  
Tag: orders_medication

The pharmacist signs as pharmacist, the clinic lead (admin role) as clinic_lead. The two signers must be two different authenticated people; both signatures approve the count.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `StockCountSignRequest`

| Field | Type | Required |
|---|---|---|
| `signerRole` | string or null (pharmacist, clinic_lead, None) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Count with the signature | StockCount |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-dispenses`

Operation: `dispenseStockFefo`  
Tag: orders_medication

Pharmacist only. Dispenses from the earliest-expiring valid lot (spilling to the next). A chosen lot that is not the first-expiring one needs overrideReason (recorded on the ledger and audited); an expired, recalled or quarantined lot is refused with 409 whoever asks. Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StockDispenseRequest`

| Field | Type | Required |
|---|---|---|
| `chosenLotId` | string or null | no |
| `facilityId` | string | yes |
| `medicationRef` | string | yes |
| `overrideReason` | string or null | no |
| `quantity` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dispensed | StockDispense |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-item-thresholds`

Operation: `setStockItemThreshold`  
Tag: orders_medication

Pharmacist only. Sets the minimum threshold of one item at one site (replaces the previous value). No threshold is seeded: an item without one is UNSET and never reported low.

Request body: `StockItemThresholdRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `itemName` | string | yes |
| `minThreshold` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Threshold | StockItemThreshold |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-lots`

Operation: `listStockLots`  
Tag: orders_medication

Pharmacy lot list. sort=fefo orders by earliest expiry first (a lot without an expiry date last). Dispensing enforces FEFO.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `category` | query | no | string (antibiotic, analgesic, antimalarial, antidiabetic, antihypertensive, respiratory, supplies, parapharmacy, vitamins, hygiene, baby_care, medical_device, other) |
| `sort` | query | no | string (name, fefo) |
| `lowOnly` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StockLotPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-lots`

Operation: `receiveStock`  
Tag: orders_medication

Admin, clinician or pharmacist. Receives stock into a new or existing lot (same name + batch + facility); every receipt is a ledger entry. Optional supplier, delivery note, unit cost and selling price (whole XAF).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StockReceiveRequest`

| Field | Type | Required |
|---|---|---|
| `batchNumber` | string | yes |
| `category` | string (antibiotic, analgesic, antimalarial, antidiabetic, antihypertensive, respiratory, supplies, parapharmacy, vitamins, hygiene, baby_care, medical_device, other) | yes |
| `expiryDate` | string or null (date) | no |
| `facilityId` | string | yes |
| `form` | string (tablet, syrup, injection, cream, solution, kit) | yes |
| `genericName` | string or null | no |
| `minThreshold` | integer or null | no |
| `name` | string | yes |
| `quantity` | integer | yes |
| `sellingPriceXaf` | integer or null (int64) | no |
| `supplierName` | string or null | no |
| `supplierReference` | string or null | no |
| `unit` | string or null | no |
| `unitCostXaf` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Lot after the receipt | StockLot |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-lots/{id}`

Operation: `getStockLot`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StockLot |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-lots/{id}/decrements`

Operation: `decrementStockLot`  
Tag: orders_medication

Manual stock decrement (D590, port of the TypeScript decrementInventory): stock = max(0, stock - quantity), one ledger entry, no shortfall. Idempotent on the key. 409 for an expired, recalled or quarantined lot; 403 when the lot is not the first-expiring valid lot of its item (use POST stock-dispenses with a pharmacist authorisation).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `StockDecrementRequest`

| Field | Type | Required |
|---|---|---|
| `quantity` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Lot after the decrement | StockLot |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-lots/{id}/fefo-recommendation`

Operation: `getStockFefoRecommendation`  
Tag: orders_medication

The first-expiring valid lot with stock for the item that this lot belongs to. Expired, recalled and quarantined lots are never recommended.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Recommendation | StockFefoRecommendation |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-lots/{id}/movements`

Operation: `listStockMovements`  
Tag: orders_medication

Append-only ledger, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StockMovementPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-lots/{id}/status-transitions`

Operation: `changeStockLotStatus`  
Tag: orders_medication

Pharmacist only. Moves a lot between available, quarantined, recalled and expired with a mandatory reason; audited and written to an append-only event table. Recalled and expired are final.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `StockLotStatusChangeRequest`

| Field | Type | Required |
|---|---|---|
| `expectedVersion` | integer (int64) | yes |
| `expiryDate` | string or null (date) | no |
| `reason` | string | yes |
| `status` | string (available, quarantined, recalled, expired) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Lot after the change | StockLot |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-shortfalls`

Operation: `listStockShortfalls`  
Tag: orders_medication

Quantities the system could not deduct (insufficient stock, unknown or other-facility lot).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (open, resolved) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StockShortfallPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-shortfalls/{id}`

Operation: `getStockShortfall`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StockShortfall |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-shortfalls/{id}/resolutions`

Operation: `resolveStockShortfallTyped`  
Tag: orders_medication

Pharmacist only. A typed resolution with a mandatory reason and reference. verified_receipt and transfer create stock on the ledger (a transfer deducts the source lot, never below zero); the others carry the revised order or cancellation reference. The old note-only resolve is refused with 422.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `StockShortfallResolutionRequest`

| Field | Type | Required |
|---|---|---|
| `lotId` | string or null | no |
| `quantity` | integer or null | no |
| `reason` | string | yes |
| `reference` | string | yes |
| `sourceLotId` | string or null | no |
| `type` | string (verified_receipt, approved_substitution_with_revised_order, transfer, unfulfilled_cancelled) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Resolved | StockShortfall |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/orders-medication/stock-shortfalls/{id}/resolve`

Operation: `resolveStockShortfall`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `StockShortfallResolveRequest`

| Field | Type | Required |
|---|---|---|
| `resolution` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Resolved | StockShortfall |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/orders-medication/stock-summaries/{id}`

Operation: `getStockSummary`  
Tag: orders_medication

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string (current) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Totals | StockSummary |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
