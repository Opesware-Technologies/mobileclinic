# e-Prescribing and pharmacy

Product slug: `e-prescribing-pharmacy`. 25 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/orders-medication/medication-safety/checks` | checkMedicationSafety |
| GET | `/api/v1/orders-medication/medication-safety/datasets` | listMedicationSafetyDatasets |
| POST | `/api/v1/orders-medication/medication-safety/datasets` | importMedicationSafetyDataset |
| GET | `/api/v1/orders-medication/medication-safety/datasets/active` | getActiveMedicationSafetyDataset |
| POST | `/api/v1/orders-medication/migrations` | runStockMigration |
| POST | `/api/v1/orders-medication/migrations/prescription-orders` | runPrescriptionOrderMigration |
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
| `category` | query | no | string (antibiotic, analgesic, antimalarial, antidiabetic, antihypertensive, respiratory, supplies) |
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

Receives stock into a new or existing lot (same name + batch + facility); every receipt is a ledger entry.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StockReceiveRequest`

| Field | Type | Required |
|---|---|---|
| `batchNumber` | string | yes |
| `category` | string (antibiotic, analgesic, antimalarial, antidiabetic, antihypertensive, respiratory, supplies) | yes |
| `expiryDate` | string or null (date) | no |
| `facilityId` | string | yes |
| `form` | string (tablet, syrup, injection, cream, solution, kit) | yes |
| `genericName` | string or null | no |
| `minThreshold` | integer or null | no |
| `name` | string | yes |
| `quantity` | integer | yes |
| `unit` | string or null | no |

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
