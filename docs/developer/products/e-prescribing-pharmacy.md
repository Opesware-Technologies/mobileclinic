# e-Prescribing and pharmacy

Product slug: `e-prescribing-pharmacy`. 12 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/orders-medication/migrations` | runStockMigration |
| POST | `/api/v1/orders-medication/stock-dispenses` | dispenseStockFefo |
| GET | `/api/v1/orders-medication/stock-lots` | listStockLots |
| POST | `/api/v1/orders-medication/stock-lots` | receiveStock |
| GET | `/api/v1/orders-medication/stock-lots/{id}` | getStockLot |
| POST | `/api/v1/orders-medication/stock-lots/{id}/decrements` | decrementStockLot |
| GET | `/api/v1/orders-medication/stock-lots/{id}/fefo-recommendation` | getStockFefoRecommendation |
| GET | `/api/v1/orders-medication/stock-lots/{id}/movements` | listStockMovements |
| POST | `/api/v1/orders-medication/stock-lots/{id}/status-transitions` | changeStockLotStatus |
| GET | `/api/v1/orders-medication/stock-shortfalls` | listStockShortfalls |
| POST | `/api/v1/orders-medication/stock-shortfalls/{id}/resolve` | resolveStockShortfall |
| GET | `/api/v1/orders-medication/stock-summaries/{id}` | getStockSummary |

### `POST /api/v1/orders-medication/migrations`

Operation: `runStockMigration`  
Tag: orders_medication

Admin only. Each lot's legacy quantity becomes one opening RECEIPT ledger entry so on_hand stays the projection of the ledger. A re-run never resets a balance.

Request body: `StockMigrationRequest`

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
| `minThreshold` | integer | yes |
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
