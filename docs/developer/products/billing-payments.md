# Payments

Product slug: `billing-payments`. 18 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/revenue-cycle/cashier-shifts` | listCashierShifts |
| POST | `/api/v1/revenue-cycle/cashier-shifts` | openCashierShift |
| GET | `/api/v1/revenue-cycle/cashier-shifts/{id}` | getCashierShift |
| POST | `/api/v1/revenue-cycle/cashier-shifts/{id}/close` | closeCashierShift |
| GET | `/api/v1/revenue-cycle/invoices` | listInvoices |
| POST | `/api/v1/revenue-cycle/invoices` | createInvoice |
| GET | `/api/v1/revenue-cycle/invoices/{id}` | getInvoice |
| GET | `/api/v1/revenue-cycle/invoices/{id}/payments` | listInvoicePayments |
| POST | `/api/v1/revenue-cycle/invoices/{id}/payments` | recordPayment |
| GET | `/api/v1/revenue-cycle/letters-of-guarantee` | listLettersOfGuarantee |
| POST | `/api/v1/revenue-cycle/letters-of-guarantee` | issueLetterOfGuarantee |
| GET | `/api/v1/revenue-cycle/letters-of-guarantee/{id}` | getLetterOfGuarantee |
| POST | `/api/v1/revenue-cycle/letters-of-guarantee/{id}/consumptions` | consumeLetterOfGuarantee |
| GET | `/api/v1/revenue-cycle/payer-conventions` | listPayerConventions |
| POST | `/api/v1/revenue-cycle/payer-conventions` | registerPayerConvention |
| GET | `/api/v1/revenue-cycle/payer-conventions/{id}` | getPayerConvention |
| GET | `/api/v1/revenue-cycle/payments` | listPayments |
| GET | `/api/v1/revenue-cycle/payments/{id}` | getPayment |

### `GET /api/v1/revenue-cycle/cashier-shifts`

Operation: `listCashierShifts`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (open, closed_balanced, closed_variance) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CashierShiftPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/cashier-shifts`

Operation: `openCashierShift`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Opens the calling cashier's shift (one open shift per cashier); their payments accrue to it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CashierShiftRequest`

| Field | Type | Required |
|---|---|---|
| `cashierName` | string or null | no |
| `deskName` | string | yes |
| `facilityId` | string or null | no |
| `notes` | string or null | no |
| `openingFloatXaf` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CashierShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/cashier-shifts/{id}`

Operation: `getCashierShift`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CashierShift |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/cashier-shifts/{id}/close`

Operation: `closeCashierShift`  
Tag: revenue_cycle

CLINICAL-RISK (billing). variance = counted cash - (float + cash collected - refunds); zero => closed_balanced else closed_variance. Supervisor sign-off required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CloseCashierShiftRequest`

| Field | Type | Required |
|---|---|---|
| `countedPhysicalCashXaf` | integer (int64) | yes |
| `notes` | string or null | no |
| `supervisorSignOff` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Closed | CashierShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices`

Operation: `listInvoices`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (draft, unpaid, partial, paid, void) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InvoicePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/invoices`

Operation: `createInvoice`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Admin only (placeholder). Totals are computed by the server; the patient name comes from the patient record.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InvoiceRequest`

| Field | Type | Required |
|---|---|---|
| `discount` | integer (int64) | no |
| `dueDate` | string (date) | yes |
| `insurancePolicyId` | string or null | no |
| `lines` | array of InvoiceLineRequest | yes |
| `patientId` | string | yes |
| `status` | string (draft, unpaid) | no |
| `tax` | integer (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | Invoice |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices/{id}`

Operation: `getInvoice`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Invoice |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices/{id}/payments`

Operation: `listInvoicePayments`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PaymentPage |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/invoices/{id}/payments`

Operation: `recordPayment`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Locks the invoice; only unpaid/partial invoices accept payments; overpayment is rejected (TypeScript silently clamped it).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PaymentRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `method` | string (cash, mobile_money, insurance, bank_transfer) | yes |
| `provider` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | Payment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/letters-of-guarantee`

Operation: `listLettersOfGuarantee`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (active, exhausted, expired, revoked) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LetterOfGuaranteePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/letters-of-guarantee`

Operation: `issueLetterOfGuarantee`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Admin only (placeholder). Starts active with nothing consumed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LetterOfGuaranteeRequest`

| Field | Type | Required |
|---|---|---|
| `ceilingAmountXaf` | integer (int64) | yes |
| `conventionId` | string | yes |
| `coveragePct` | integer | yes |
| `coveredServices` | array of string (consultation, laboratory, pharmacy, inpatient_bed, procedure, imaging) | yes |
| `diagnosisCode` | string or null | no |
| `expiresAt` | string (date) | yes |
| `issuedAt` | string (date) | yes |
| `notes` | string or null | no |
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LetterOfGuarantee |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/letters-of-guarantee/{id}`

Operation: `getLetterOfGuarantee`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LetterOfGuarantee |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/letters-of-guarantee/{id}/consumptions`

Operation: `consumeLetterOfGuarantee`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Only an active, unexpired letter; the amount cannot exceed the remaining ceiling (TypeScript silently clamped it); reaching the ceiling exhausts the letter.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PecConsumeRequest`

| Field | Type | Required |
|---|---|---|
| `amountXaf` | integer (int64) | yes |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Consumed | LetterOfGuarantee |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payer-conventions`

Operation: `listPayerConventions`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (active, pending, suspended, expired) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PayerConventionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/payer-conventions`

Operation: `registerPayerConvention`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Admin only (placeholder). Registered once; the code is assigned by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PayerConventionRequest`

| Field | Type | Required |
|---|---|---|
| `annualCeilingPerBeneficiaryXaf` | integer (int64) | yes |
| `claimSubmissionChannel` | string (API_REST, EDI_837, PAPER_BORDEREAU, PORTAL) | yes |
| `contactPerson` | string or null | no |
| `contactPhone` | string or null | no |
| `defaultCoPayPct` | integer | yes |
| `negotiatedDiscountPct` | integer | yes |
| `payerName` | string | yes |
| `payerType` | string (national_social_security, private_insurer, mutuelle_de_sante, csu_uhc, ngo_sponsor) | yes |
| `paymentTermsDays` | integer | yes |
| `status` | string (active, pending, suspended, expired) | no |
| `validFrom` | string (date) | yes |
| `validUntil` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PayerConvention |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payer-conventions/{id}`

Operation: `getPayerConvention`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PayerConvention |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payments`

Operation: `listPayments`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `invoiceId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PaymentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payments/{id}`

Operation: `getPayment`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Payment |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
