# Payments

Product slug: `billing-payments`. 107 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/revenue-cycle/cashier-shifts` | listCashierShifts |
| POST | `/api/v1/revenue-cycle/cashier-shifts` | openCashierShift |
| GET | `/api/v1/revenue-cycle/cashier-shifts/{id}` | getCashierShift |
| POST | `/api/v1/revenue-cycle/cashier-shifts/{id}/close` | closeCashierShift |
| GET | `/api/v1/revenue-cycle/catalogue-items` | listCatalogueItems |
| POST | `/api/v1/revenue-cycle/catalogue-items` | createCatalogueItem |
| POST | `/api/v1/revenue-cycle/catalogue-items/from-master` | createCatalogueItemFromMaster |
| POST | `/api/v1/revenue-cycle/catalogue-items/import` | importCatalogueItems |
| POST | `/api/v1/revenue-cycle/catalogue-items/master-links/auto` | autoLinkCatalogueToMaster |
| POST | `/api/v1/revenue-cycle/catalogue-items/reconcile-import` | reconcileImportCatalogue |
| GET | `/api/v1/revenue-cycle/catalogue-items/{id}` | getCatalogueItem |
| PUT | `/api/v1/revenue-cycle/catalogue-items/{id}` | updateCatalogueItem |
| PUT | `/api/v1/revenue-cycle/catalogue-items/{id}/master-link` | linkCatalogueItemToMaster |
| DELETE | `/api/v1/revenue-cycle/catalogue-items/{id}/master-link` | unlinkCatalogueItemFromMaster |
| POST | `/api/v1/revenue-cycle/catalogue-items/{id}/master-proposal` | proposeCatalogueItemToMaster |
| GET | `/api/v1/revenue-cycle/claims` | listClaims |
| POST | `/api/v1/revenue-cycle/claims` | createClaim |
| GET | `/api/v1/revenue-cycle/claims/{id}` | getClaim |
| POST | `/api/v1/revenue-cycle/claims/{id}/closure` | closeClaim |
| GET | `/api/v1/revenue-cycle/claims/{id}/fhir` | exportClaimFhir |
| GET | `/api/v1/revenue-cycle/claims/{id}/response/fhir` | exportClaimResponseFhir |
| GET | `/api/v1/revenue-cycle/claims/{id}/responses` | listClaimResponses |
| POST | `/api/v1/revenue-cycle/claims/{id}/submissions` | submitClaim |
| GET | `/api/v1/revenue-cycle/credit-notes` | listCreditNotes |
| POST | `/api/v1/revenue-cycle/credit-notes` | proposeCreditNote |
| GET | `/api/v1/revenue-cycle/credit-notes/{id}` | getCreditNote |
| POST | `/api/v1/revenue-cycle/credit-notes/{id}/approve` | approveCreditNote |
| POST | `/api/v1/revenue-cycle/credit-notes/{id}/reject` | rejectCreditNote |
| GET | `/api/v1/revenue-cycle/gateway-logs` | listGatewayLogs |
| POST | `/api/v1/revenue-cycle/gateway-logs` | recordGatewayLog |
| GET | `/api/v1/revenue-cycle/general-ledger/accounts` | listGlAccounts |
| POST | `/api/v1/revenue-cycle/general-ledger/accounts` | createGlAccount |
| GET | `/api/v1/revenue-cycle/general-ledger/entries` | listGlEntries |
| POST | `/api/v1/revenue-cycle/general-ledger/entries` | proposeGlEntry |
| GET | `/api/v1/revenue-cycle/general-ledger/entries/{id}` | getGlEntry |
| POST | `/api/v1/revenue-cycle/general-ledger/entries/{id}/approve` | approveGlEntry |
| POST | `/api/v1/revenue-cycle/general-ledger/entries/{id}/reject` | rejectGlEntry |
| GET | `/api/v1/revenue-cycle/invoices` | listInvoices |
| POST | `/api/v1/revenue-cycle/invoices` | createInvoice |
| GET | `/api/v1/revenue-cycle/invoices/by-patient/{patientId}` | listPatientInvoices |
| GET | `/api/v1/revenue-cycle/invoices/{id}` | getInvoice |
| POST | `/api/v1/revenue-cycle/invoices/{id}/lines/{position}/price` | priceInvoiceLine |
| GET | `/api/v1/revenue-cycle/invoices/{id}/payments` | listInvoicePayments |
| POST | `/api/v1/revenue-cycle/invoices/{id}/payments` | recordPayment |
| GET | `/api/v1/revenue-cycle/journal-entries` | listJournalEntries |
| POST | `/api/v1/revenue-cycle/journal-entries` | recordJournalEntry |
| GET | `/api/v1/revenue-cycle/journal-entries/{id}` | getJournalEntry |
| GET | `/api/v1/revenue-cycle/letters-of-guarantee` | listLettersOfGuarantee |
| POST | `/api/v1/revenue-cycle/letters-of-guarantee` | issueLetterOfGuarantee |
| GET | `/api/v1/revenue-cycle/letters-of-guarantee/{id}` | getLetterOfGuarantee |
| POST | `/api/v1/revenue-cycle/letters-of-guarantee/{id}/consumptions` | consumeLetterOfGuarantee |
| POST | `/api/v1/revenue-cycle/master-catalogue/match` | matchMasterCatalogue |
| GET | `/api/v1/revenue-cycle/master-catalogue/proposals` | listMyMasterProposals |
| GET | `/api/v1/revenue-cycle/master-catalogue/search` | searchMasterCatalogue |
| POST | `/api/v1/revenue-cycle/migrations` | runBillingMigration |
| POST | `/api/v1/revenue-cycle/migrations/cash` | runCashMigration |
| GET | `/api/v1/revenue-cycle/money-rules` | getMoneyRules |
| PUT | `/api/v1/revenue-cycle/money-rules` | setMoneyRules |
| GET | `/api/v1/revenue-cycle/payer-conventions` | listPayerConventions |
| POST | `/api/v1/revenue-cycle/payer-conventions` | registerPayerConvention |
| GET | `/api/v1/revenue-cycle/payer-conventions/{id}` | getPayerConvention |
| POST | `/api/v1/revenue-cycle/payment-collections` | requestPaymentCollection |
| GET | `/api/v1/revenue-cycle/payment-collections/{id}` | getPaymentCollection |
| POST | `/api/v1/revenue-cycle/payment-collections/{id}/refresh` | refreshPaymentCollection |
| GET | `/api/v1/revenue-cycle/payment-gateways` | listPaymentGateways |
| POST | `/api/v1/revenue-cycle/payment-gateways` | createPaymentGateway |
| GET | `/api/v1/revenue-cycle/payment-gateways/{id}` | getPaymentGateway |
| PUT | `/api/v1/revenue-cycle/payment-gateways/{id}` | updatePaymentGateway |
| POST | `/api/v1/revenue-cycle/payment-gateways/{id}/ping` | pingPaymentGateway |
| GET | `/api/v1/revenue-cycle/payments` | listPayments |
| GET | `/api/v1/revenue-cycle/payments/{id}` | getPayment |
| POST | `/api/v1/revenue-cycle/payments/{id}/reconciliation` | reconcilePayment |
| GET | `/api/v1/revenue-cycle/portal/patients/{patientId}/invoices` | listMyPortalInvoices |
| GET | `/api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}` | getMyPortalInvoice |
| POST | `/api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}/mobile-money-payments` | payMyPortalInvoiceByMobileMoney |
| GET | `/api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}/mobile-money-payments/{id}` | getMyPortalMobileMoneyPayment |
| GET | `/api/v1/revenue-cycle/portal/patients/{patientId}/payments` | listMyPortalPayments |
| GET | `/api/v1/revenue-cycle/pricing/export` | exportPriceList |
| POST | `/api/v1/revenue-cycle/pricing/import` | importPriceList |
| GET | `/api/v1/revenue-cycle/pricing/readiness` | getPricingReadiness |
| GET | `/api/v1/revenue-cycle/pricing/settings` | getPricingSettings |
| PUT | `/api/v1/revenue-cycle/pricing/settings` | setPricingSettings |
| POST | `/api/v1/revenue-cycle/pricing/starter-template` | importStarterTemplate |
| GET | `/api/v1/revenue-cycle/reconciliations/pending` | listPendingReconciliations |
| GET | `/api/v1/revenue-cycle/refunds` | listRefunds |
| POST | `/api/v1/revenue-cycle/refunds` | requestRefund |
| GET | `/api/v1/revenue-cycle/refunds/{id}` | getRefund |
| POST | `/api/v1/revenue-cycle/refunds/{id}/decision` | decideRefund |
| GET | `/api/v1/revenue-cycle/reports/adjustments` | getAdjustmentsReport |
| GET | `/api/v1/revenue-cycle/reports/ar-ageing` | getArAgeingReport |
| GET | `/api/v1/revenue-cycle/reports/balance-sheet` | getBalanceSheetReport |
| GET | `/api/v1/revenue-cycle/reports/cashier-shifts` | getCashierShiftReconciliation |
| GET | `/api/v1/revenue-cycle/reports/claims-denials` | getClaimsDenialReport |
| GET | `/api/v1/revenue-cycle/reports/daily-cash` | getDailyCashReport |
| GET | `/api/v1/revenue-cycle/reports/profit-loss` | getProfitLossReport |
| GET | `/api/v1/revenue-cycle/reports/tax-summary` | getTaxSummaryReport |
| GET | `/api/v1/revenue-cycle/reports/trial-balance` | getTrialBalanceReport |
| GET | `/api/v1/revenue-cycle/tariff-changes` | listTariffChanges |
| GET | `/api/v1/revenue-cycle/tariff-changes/{id}` | getTariffChange |
| POST | `/api/v1/revenue-cycle/tariff-changes/{id}/approve` | approveTariffChange |
| POST | `/api/v1/revenue-cycle/tariff-changes/{id}/reject` | rejectTariffChange |
| POST | `/api/v1/revenue-cycle/tariff-migrations` | runTariffLedgerMigration |
| GET | `/api/v1/revenue-cycle/tariff-prices` | listTariffPrices |
| POST | `/api/v1/revenue-cycle/tariff-prices` | createTariffPrice |
| GET | `/api/v1/revenue-cycle/tariff-prices/{id}` | getTariffPrice |
| PUT | `/api/v1/revenue-cycle/tariff-prices/{id}` | updateTariffPrice |
| POST | `/api/v1/revenue-cycle/tariff-prices/{id}/retire` | retireTariffPrice |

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

CLINICAL-RISK (billing). Admin or cashier. Opens the calling user's own shift (one open shift per cashier; the shift's cashier is always the caller); their payments accrue to it.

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

id = current: the caller's own open shift (admin or cashier; 404 when none is open). Otherwise one shift: admin, clinician, saas_admin and accountant read any; a cashier reads only their own (another cashier's shift is 403).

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

CLINICAL-RISK (billing). Admin (any shift) or cashier (their own shift only; another cashier's shift is 403). variance = counted cash - (float + cash collected - refunds); zero => closed_balanced else closed_variance. Supervisor sign-off required.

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

### `GET /api/v1/revenue-cycle/catalogue-items`

Operation: `listCatalogueItems`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (medication, lab_test, imaging, service, bed, package) |
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | CatalogueItemPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items`

Operation: `createCatalogueItem`  
Tag: revenue_cycle

Admin only (placeholder). The clinic's own medication / lab test / imaging / service / bed catalogue; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CatalogueItemRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string | yes |
| `kind` | string (medication, lab_test, imaging, service, bed, package) | yes |
| `name` | string | yes |
| `tariffCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CatalogueItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items/from-master`

Operation: `createCatalogueItemFromMaster`  
Tag: revenue_cycle

Admin only; role checked before the body. Adds a catalogue item that REFERENCES a master entry (no retyping). 409 when this facility already has that master item (unique per facility).

Request body: `CatalogueFromMasterRequest`

| Field | Type | Required |
|---|---|---|
| `code` | string or null | no |
| `masterItemId` | string | yes |
| `tariffCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | CatalogueItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items/import`

Operation: `importCatalogueItems`  
Tag: revenue_cycle

Admin only. JSON or CSV (also for catalogue data exported from the TypeScript app). Upserts by (kind, code): a second identical import changes nothing. All or nothing. dryRun=true (D766): the same validation and the same created/updated/unchanged decision per row, but nothing is written and a bad row is counted as rejected (with row number and reason) instead of failing the file.

Request body: `CatalogueImportRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string or null | no |
| `dryRun` | boolean or null | no |
| `items` | array of CatalogueImportRow | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Imported | CatalogueImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items/master-links/auto`

Operation: `autoLinkCatalogueToMaster`  
Tag: revenue_cycle

Admin only; role checked before the body. Matches every unlinked item: high-confidence matches are linked, items without any candidate are proposed, the rest are left for review. dryRun (default true) writes nothing.

Request body: `CatalogueAutoLinkRequest`

| Field | Type | Required |
|---|---|---|
| `dryRun` | boolean | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | CatalogueAutoLinkResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items/reconcile-import`

Operation: `reconcileImportCatalogue`  
Tag: revenue_cycle

Admin only; role checked before the body. Onboarding import (.xlsx base64 or CSV) reconciled against the master catalogue. dryRun=true: every row with candidates and a suggested action, nothing written. dryRun=false: applies the per-row decisions (unconfirmed review rows become unmatched items + proposals, never a guessed link). Idempotent, all or nothing, audited.

Request body: `CatalogueReconcileRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string or null | no |
| `decisions` | array of object | no |
| `dryRun` | boolean | no |
| `fileName` | string or null | no |
| `xlsxBase64` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | CatalogueReconcileResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/catalogue-items/{id}`

Operation: `getCatalogueItem`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CatalogueItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/catalogue-items/{id}`

Operation: `updateCatalogueItem`  
Tag: revenue_cycle

Admin only. Items are deactivated, never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CatalogueItemUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean or null | no |
| `name` | string or null | no |
| `tariffCode` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | CatalogueItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/catalogue-items/{id}/master-link`

Operation: `linkCatalogueItemToMaster`  
Tag: revenue_cycle

Admin only; role checked before the body. Links an existing item to a master entry of the same type. 409 when another item of the facility already references it.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CatalogueMasterLinkRequest`

| Field | Type | Required |
|---|---|---|
| `masterItemId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Linked | CatalogueItem |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/revenue-cycle/catalogue-items/{id}/master-link`

Operation: `unlinkCatalogueItemFromMaster`  
Tag: revenue_cycle

Admin only; role checked before the body. Removes the link (the item stays, as unmatched).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Unlinked | CatalogueItem |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/catalogue-items/{id}/master-proposal`

Operation: `proposeCatalogueItemToMaster`  
Tag: revenue_cycle

Admin only; role checked before the body. Proposes an unmatched item for the master catalogue (pending review; one open proposal per item).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CatalogueMasterProposalRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Proposed | MasterProposal |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/claims`

Operation: `listClaims`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of Claim |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/claims`

Operation: `createClaim`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. Creates a draft claim.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ClaimRequest`

| Field | Type | Required |
|---|---|---|
| `diagnoses` | array of object | yes |
| `insurerName` | string | yes |
| `invoiceId` | string or null | no |
| `items` | array of object | yes |
| `patientId` | string | yes |
| `policyId` | string or null | no |
| `priority` | string (stat, normal, deferred) | no |
| `type` | string (institutional, oral, pharmacy, professional, vision) | yes |
| `use` | string (claim, preauthorization, predetermination) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Claim |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/claims/{id}`

Operation: `getClaim`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Claim |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/claims/{id}/closure`

Operation: `closeClaim`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. Cancel or mark entered-in-error; final.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ClaimCloseRequest`

| Field | Type | Required |
|---|---|---|
| `status` | string (cancelled, entered-in-error) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Closed | Claim |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/claims/{id}/fhir`

Operation: `exportClaimFhir`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. Exports the claim as a FHIR R4 Claim resource.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | FHIR R4 Claim | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/claims/{id}/response/fhir`

Operation: `exportClaimResponseFhir`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. Exports the latest response as a FHIR R4 ClaimResponse resource; 404 when none yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | FHIR R4 ClaimResponse | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/claims/{id}/responses`

Operation: `listClaimResponses`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of ClaimResponseRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/claims/{id}/submissions`

Operation: `submitClaim`  
Tag: claims_register

Modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse (status, type, use, priority, diagnosis, item, total Money in XAF; outcome, disposition, payment). Payer connectors are interfaces; only a deterministic mock adapter exists. Create: admin; submit and close: admin or cashier; read: admin, cashier or saas_admin. draft -> active through the payer connector (mock adapter); records the ClaimResponse. Submitted content is frozen. If-Match = claim version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Submitted | ClaimResponseRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/credit-notes`

Operation: `listCreditNotes`  
Tag: credit_notes

Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. Admin, cashier or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `invoiceId` | query | no | string |
| `status` | query | no | string (draft, approved, rejected) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | List | array of CreditNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/credit-notes`

Operation: `proposeCreditNote`  
Tag: credit_notes

Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. Admin or cashier (maker).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CreditNoteRequest`

| Field | Type | Required |
|---|---|---|
| `amountXaf` | integer or null (int64) | no |
| `creditCode` | string | yes |
| `creditName` | string | yes |
| `debitCode` | string | yes |
| `debitName` | string | yes |
| `invoiceId` | string | yes |
| `kind` | string (credit, void) | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Proposed | CreditNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/credit-notes/{id}`

Operation: `getCreditNote`  
Tag: credit_notes

Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | CreditNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/credit-notes/{id}/approve`

Operation: `approveCreditNote`  
Tag: credit_notes

Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. Admin (checker) other than the maker.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CreditNoteDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved | CreditNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/credit-notes/{id}/reject`

Operation: `rejectCreditNote`  
Tag: credit_notes

Standard accounting practice (an issued invoice is never edited or deleted; a linked credit note with a reason reverses it; OHADA SYSCOHADA revised 2017). Maker-checker via the database approval guard: the proposer cannot approve. Approval posts the reversing journal entry through the journal API. Admin (checker) other than the maker; a reason is required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `CreditNoteDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | CreditNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/gateway-logs`

Operation: `listGatewayLogs`  
Tag: revenue_cycle

Admin or saas_admin. Newest first, cursor paginated (the TypeScript kept only the newest 50).

| Parameter | In | Required | Type |
|---|---|---|---|
| `provider` | query | no | string (MTN MoMo, Orange Money) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | GatewayLogPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/gateway-logs`

Operation: `recordGatewayLog`  
Tag: revenue_cycle

Admin or system. Append-only; the phone number is stored masked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GatewayLogRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `endpoint` | string | yes |
| `httpStatus` | integer | yes |
| `phone` | string | yes |
| `provider` | string (MTN MoMo, Orange Money) | yes |
| `rawResponseSnippet` | string or null | no |
| `reference` | string | yes |
| `scope` | string (hospital_collection, platform_subscription) | yes |
| `transactionStatus` | string (SUCCESSFUL, PENDING, FAILED) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | GatewayLog |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/general-ledger/accounts`

Operation: `listGlAccounts`  
Tag: general_ledger

Admin or saas_admin. The clinic's own chart of accounts (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | GlAccountPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/general-ledger/accounts`

Operation: `createGlAccount`  
Tag: general_ledger

Admin. Clinic-entered account; the code is unique per tenant. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GlAccountRequest`

| Field | Type | Required |
|---|---|---|
| `accountType` | string (asset, liability, equity, revenue, expense) | yes |
| `code` | string | yes |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | GlAccount |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/general-ledger/entries`

Operation: `listGlEntries`  
Tag: general_ledger

Admin or saas_admin. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, approved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | GlEntryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/general-ledger/entries`

Operation: `proposeGlEntry`  
Tag: general_ledger

Admin. Records a DRAFT journal entry (maker). Debits must equal credits (400 otherwise); nothing is posted until a DIFFERENT admin approves. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GlEntryRequest`

| Field | Type | Required |
|---|---|---|
| `description` | string | yes |
| `entryDate` | string | yes |
| `lines` | array of GlLine | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Draft recorded | GlEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/general-ledger/entries/{id}`

Operation: `getGlEntry`  
Tag: general_ledger

Admin or saas_admin. Returns an ETag for If-Match on approve/reject.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | GlEntry |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/general-ledger/entries/{id}/approve`

Operation: `approveGlEntry`  
Tag: general_ledger

Admin, a DIFFERENT user than the maker (409 SEPARATION_OF_DUTIES; the database refuses it too). Posts the entry; posted entries are append-only. Period close is an owner decision and not built. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `GlDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Posted | GlEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/general-ledger/entries/{id}/reject`

Operation: `rejectGlEntry`  
Tag: general_ledger

Admin, not the maker. A reason is required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `GlDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | GlEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices`

Operation: `listInvoices`  
Tag: revenue_cycle

Also the cashier (D760).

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

CLINICAL-RISK (billing). Admin or cashier. Totals are computed by the server; the patient name comes from the patient record. A walk-in counter sale (no patient record) gives customerName + facilityId instead of patientId.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InvoiceRequest`

| Field | Type | Required |
|---|---|---|
| `customerName` | string or null | no |
| `discount` | integer (int64) | no |
| `dueDate` | string (date) | yes |
| `facilityId` | string or null | no |
| `insurancePolicyId` | string or null | no |
| `lines` | array of InvoiceLineRequest | yes |
| `patientId` | string | no |
| `priceOverrideReason` | string or null | no |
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

### `GET /api/v1/revenue-cycle/invoices/by-patient/{patientId}`

Operation: `listPatientInvoices`  
Tag: revenue_cycle

Invoices of one patient, newest first (patient chart use; staff roles only). The patient must exist in the caller's facility scope.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InvoicePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices/{id}`

Operation: `getInvoice`  
Tag: revenue_cycle

Also the cashier (D760).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Invoice |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/invoices/{id}/lines/{position}/price`

Operation: `priceInvoiceLine`  
Tag: revenue_cycle

CLINICAL-RISK (billing). Admin or cashier. Prices ONE unpriced charge line (the clinic had no tariff for it) of an open invoice (draft, unpaid or partial) at the unit price supplied; subtotal, total and balance are recalculated from the lines in whole XAF. Locks the invoice; a paid or void invoice is refused (400); a line that is already priced is refused (400), pricing it again at the SAME price is a replay (nothing changes), at another price is 409. Audited; the pricing (who, when, price) is stored insert-only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `position` | path | yes | string |

Request body: `PriceLineRequest`

| Field | Type | Required |
|---|---|---|
| `overrideReason` | string or null | no |
| `unitPrice` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Priced | PricedInvoiceLine |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/invoices/{id}/payments`

Operation: `listInvoicePayments`  
Tag: revenue_cycle

Also the cashier (D760).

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

CLINICAL-RISK (billing). Locks the invoice; only unpaid/partial invoices accept payments; overpayment is rejected (TypeScript silently clamped it). Also the cashier (D760); invoices are still created by an admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PaymentRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `method` | string (cash, mobile_money, insurance, bank_transfer) | yes |
| `proofReference` | string or null | no |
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

### `GET /api/v1/revenue-cycle/journal-entries`

Operation: `listJournalEntries`  
Tag: revenue_cycle

Admin or saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `transactionType` | query | no | string (patient_billing, momo_collection, tariff_adjustment, cnps_subsidy) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | JournalEntryPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/journal-entries`

Operation: `recordJournalEntry`  
Tag: revenue_cycle

CLINICAL-RISK (billing amounts). Append-only: entries are never edited or deleted. Voucher number assigned by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `JournalEntryRequest`

| Field | Type | Required |
|---|---|---|
| `accountCreditCode` | string | yes |
| `accountCreditName` | string | yes |
| `accountDebitCode` | string | yes |
| `accountDebitName` | string | yes |
| `amountXaf` | integer (int64) | yes |
| `description` | string | yes |
| `referenceId` | string | yes |
| `transactionType` | string (patient_billing, momo_collection, tariff_adjustment, cnps_subsidy) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | JournalEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/journal-entries/{id}`

Operation: `getJournalEntry`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | JournalEntry |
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

### `POST /api/v1/revenue-cycle/master-catalogue/match`

Operation: `matchMasterCatalogue`  
Tag: revenue_cycle

admin, clinician or saas_admin. Batch reconciliation of free-text rows (at most 500): best candidates with scores and a suggested action link | review | new. Nothing is written.

Request body: `MasterMatchRequest`

| Field | Type | Required |
|---|---|---|
| `rows` | array of object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Matches | MasterMatchResponse |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/master-catalogue/proposals`

Operation: `listMyMasterProposals`  
Tag: revenue_cycle

admin, clinician or saas_admin. This facility's proposals of unmatched items and the platform's decisions (applied to the catalogue on read).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, accepted, merged, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Proposals | MasterProposalPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/master-catalogue/search`

Operation: `searchMasterCatalogue`  
Tag: revenue_cycle

admin, clinician or saas_admin. Typeahead over the platform master catalogue: exact, synonym (brand, local, FR/EN) and fuzzy (trigram) matches with a 0..1 score, best first. q needs 2+ characters; limit at most 50.

| Parameter | In | Required | Type |
|---|---|---|---|
| `type` | query | no | string (drug, lab_test, imaging, service) |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Candidates | MasterCandidatePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/migrations`

Operation: `runBillingMigration`  
Tag: revenue_cycle

Admin only. Money is whole XAF: a fraction is rejected, never rounded. Totals are checked, not recomputed. Numbering counters are raised past the imported numbers.

Request body: `BillingMigrationRequest`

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

### `POST /api/v1/revenue-cycle/migrations/cash`

Operation: `runCashMigration`  
Tag: revenue_cycle

Admin only. Whole XAF; ledger rebuilt; shift variance recomputed; counters raised past imported numbers.

Request body: `CashMigrationRequest`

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

### `GET /api/v1/revenue-cycle/money-rules`

Operation: `getMoneyRules`  
Tag: revenue_cycle

Roles: admin, cashier, clinician, saas_admin. Whether the price list and mobile-money proof rules are enforced for this tenant.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rules | MoneyRules |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/money-rules`

Operation: `setMoneyRules`  
Tag: revenue_cycle

Role: admin. Switches the rules for this tenant with a written reason; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MoneyRulesRequest`

| Field | Type | Required |
|---|---|---|
| `enforce` | boolean | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | MoneyRules |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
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

### `POST /api/v1/revenue-cycle/payment-collections`

Operation: `requestPaymentCollection`  
Tag: revenue_cycle

Role: admin or cashier (checked before the body). Flag api.provider_adapters (default OFF). Starts a request-to-pay (MTN MoMo Collection API) or web payment (Orange Money Web Payment API); answers 202 with status pending. Success is never reported here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PaymentCollectionRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `invoiceId` | string | yes |
| `payerPhone` | string | yes |
| `provider` | string (MTN MoMo, Orange Money) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Accepted, pending | PaymentCollection |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 503 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payment-collections/{id}`

Operation: `getPaymentCollection`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaymentCollection |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/payment-collections/{id}/refresh`

Operation: `refreshPaymentCollection`  
Tag: revenue_cycle

Asks the provider for the authoritative status (server-to-server). Only a provider-confirmed SUCCESS records the payment (reference = provider transaction id) and reconciles it. 503 when the provider is unreachable; the collection stays pending.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Current state | PaymentCollection |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 503 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payment-gateways`

Operation: `listPaymentGateways`  
Tag: revenue_cycle

Admin or saas_admin (placeholder roles). One record per provider and environment; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PaymentGatewayPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/payment-gateways`

Operation: `createPaymentGateway`  
Tag: revenue_cycle

FINANCE-RISK. Admin only. Stores configuration and secret REFERENCES only; starts inactive. No provider is contacted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PaymentGatewayRequest`

| Field | Type | Required |
|---|---|---|
| `apiEndpoint` | string | yes |
| `callbackWebhookUrl` | string | yes |
| `disbursementEnabled` | boolean or null | no |
| `environment` | string (sandbox, production) | yes |
| `merchantCode` | string | yes |
| `primaryKeyRef` | string or null | no |
| `provider` | string (MTN MoMo, Orange Money) | yes |
| `scopes` | array of string (hospital_collection, platform_subscription) | yes |
| `secondaryKeyRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PaymentGateway |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payment-gateways/{id}`

Operation: `getPaymentGateway`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaymentGateway |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/payment-gateways/{id}`

Operation: `updatePaymentGateway`  
Tag: revenue_cycle

Admin only. Partial update (optimistic version); gateways are deactivated, never deleted.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PaymentGatewayUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `apiEndpoint` | string or null | no |
| `callbackWebhookUrl` | string or null | no |
| `disbursementEnabled` | boolean or null | no |
| `environment` | string or null (sandbox, production) | no |
| `isActive` | boolean or null | no |
| `merchantCode` | string or null | no |
| `primaryKeyRef` | string or null | no |
| `scopes` | array of string (hospital_collection, platform_subscription) | no |
| `secondaryKeyRef` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PaymentGateway |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/payment-gateways/{id}/ping`

Operation: `pingPaymentGateway`  
Tag: revenue_cycle

Admin only. FAILS CLOSED: reports offline and records lastPing*; no provider is contacted (no adapter exists). The TypeScript random latency is not ported.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ping result | PaymentGatewayPing |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/payments`

Operation: `listPayments`  
Tag: revenue_cycle

Also the cashier (D760).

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

Also the cashier (D760).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Payment |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/payments/{id}/reconciliation`

Operation: `reconcilePayment`  
Tag: revenue_cycle

Role: admin (finance), not the person who recorded the payment. Marks a manual mobile-money, bank or insurance entry reconciled after the merchant statement was checked.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ReconcileRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `statementReference` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Reconciled | PaymentReconciliation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/portal/patients/{patientId}/invoices`

Operation: `listMyPortalInvoices`  
Tag: revenue_cycle

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Issued invoices (drafts hidden). Flag api.revenue_cycle.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalInvoicePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}`

Operation: `getMyPortalInvoice`  
Tag: revenue_cycle

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. One issued invoice with its lines and payments (drafts are 404).

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `invoiceId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalInvoiceDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}/mobile-money-payments`

Operation: `payMyPortalInvoiceByMobileMoney`  
Tag: revenue_cycle

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Starts a mobile-money collection through the payment-provider port; 202 pending until the provider confirms. Needs flags api.revenue_cycle and api.provider_adapters. Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `invoiceId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PortalMobileMoneyRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer | yes |
| `payerPhone` | string | yes |
| `provider` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | OK | PortalMobileMoneyCollection |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 503 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/portal/patients/{patientId}/invoices/{invoiceId}/mobile-money-payments/{id}`

Operation: `getMyPortalMobileMoneyPayment`  
Tag: revenue_cycle

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Status of one of the patient's own mobile-money collections (pending until the provider confirms). Needs flags api.revenue_cycle and api.provider_adapters.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `invoiceId` | path | yes | string |
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalMobileMoneyCollection |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/portal/patients/{patientId}/payments`

Operation: `listMyPortalPayments`  
Tag: revenue_cycle

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Payments recorded against the patient's invoices. Flag api.revenue_cycle.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPaymentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/pricing/export`

Operation: `exportPriceList`  
Tag: revenue_cycle

The clinic's whole price list as CSV in the import format (header kind,code,name,tariffCode,category,standardPriceXaf,subsidizedPriceXaf,cnpsCoPayPercentage,isTaxExempt,ledgerAccountCode,ledgerAccountName). Unpriced items have blank price columns. Audited (EXPORT_DATA).

| Response | Meaning | Schema |
|---|---|---|
| 200 | CSV | string |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/pricing/import`

Operation: `importPriceList`  
Tag: revenue_cycle

Admin only. Upserts tariffs from CSV (standardPriceXaf required; tariffCode or code; optional kind, name, category, subsidizedPriceXaf, cnpsCoPayPercentage, isTaxExempt, ledgerAccountCode, ledgerAccountName). kind+code also links the catalogue item to the tariff. Whole XAF only. dryRun=true counts and lists per-row reasons; apply is all or nothing and idempotent; every change is audited and a price change writes the tariff journal entry.

Request body: `PricingCsvRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string | yes |
| `dryRun` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | PriceImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/pricing/readiness`

Operation: `getPricingReadiness`  
Tag: revenue_cycle

Every catalogued item, ward category and posted invoice line that has no price, with counts per category and a ready flag. Read: admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Readiness | PricingReadiness |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/pricing/settings`

Operation: `getPricingSettings`  
Tag: revenue_cycle

The clinic's currency display and default tax rate (all null until configured).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | PricingSettings |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/pricing/settings`

Operation: `setPricingSettings`  
Tag: revenue_cycle

Admin only. Full replace; audited.

Request body: `PricingSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `currencyCode` | string or null | no |
| `currencyDecimals` | integer or null | no |
| `currencySymbol` | string or null | no |
| `defaultTaxRateBp` | integer or null | no |
| `taxLabel` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PricingSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/pricing/starter-template`

Operation: `importStarterTemplate`  
Tag: revenue_cycle

Admin only. CSV of item NAMES only (header kind,name[,code]) into the catalogue with NO price; the clinic then fills the prices. A price column is refused. Idempotent.

Request body: `PricingCsvRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string | yes |
| `dryRun` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | StarterImportResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reconciliations/pending`

Operation: `listPendingReconciliations`  
Tag: revenue_cycle

Role: admin. Non-cash payments not yet reconciled, oldest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Pending | PendingReconciliations |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/refunds`

Operation: `listRefunds`  
Tag: revenue_cycle

Roles: admin, cashier, clinician, saas_admin, accountant. An accountant-only reader gets reasonCategory without the free-text reasons (redacted=true).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (requested, approved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RefundPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/refunds`

Operation: `requestRefund`  
Tag: revenue_cycle

Roles: admin, cashier (checked before the body is read). Requests a refund of a payment with a written reason and a reason category. Nothing moves until a DIFFERENT supervisor approves (dual control).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RefundRequest`

| Field | Type | Required |
|---|---|---|
| `amount` | integer (int64) | yes |
| `paymentId` | string | yes |
| `reason` | string | yes |
| `reasonCategory` | string (overpayment, duplicate_payment, service_not_rendered, billing_error, insurance_adjustment, patient_request, other) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Requested | Refund |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/refunds/{id}`

Operation: `getRefund`  
Tag: revenue_cycle

Roles: admin, cashier, clinician, saas_admin, accountant. An accountant-only reader gets reasonCategory without the free-text reasons (redacted=true).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Refund |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/refunds/{id}/decision`

Operation: `decideRefund`  
Tag: revenue_cycle

Role: admin (supervisor), and never the person who requested it. A written reason is required for approve and reject. Approval reopens the invoice balance by the refunded amount.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `RefundDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `decision` | string (approve, reject) | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided | Refund |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/adjustments`

Operation: `getAdjustmentsReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Discounts, price overrides and credit/void notes (waivers and write-offs) with who requested and who approved them, newest first. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `kind` | query | no | string (discount, price_override, credit, void) |
| `tz` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/ar-ageing`

Operation: `getArAgeingReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Open invoice balances aged from the invoice date into 0-30/31-60/61-90/91-120/120+ days, overall and by payer (latest claim insurer, else Self-pay or Insurance (no claim)). Balances are current balances. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |
| `tz` | query | no | string |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/balance-sheet`

Operation: `getBalanceSheetReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Assets, liabilities and equity from posted ledger lines to the as-of date, with current earnings; balanced = assets equal liabilities + equity + earnings. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/cashier-shifts`

Operation: `getCashierShiftReconciliation`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Cashier shifts opened in the range, newest first: expected vs counted cash and variance, with totals over the whole range. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `status` | query | no | string (open, closed_balanced, closed_variance) |
| `tz` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/claims-denials`

Operation: `getClaimsDenialReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Submitted claims created in the range by insurer, classified by their latest response (denied = error outcome or nothing paid), with top denial reasons. Default range: last 90 days. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `tz` | query | no | string |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/daily-cash`

Operation: `getDailyCashReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Payments collected per local day and method, approved refunds per day, and net. Default range: last 30 days; at most 400 days. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `tz` | query | no | string |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/profit-loss`

Operation: `getProfitLossReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Revenue and expense account movements in the range from posted ledger lines. Not by cost centre: the ledger has no cost centres. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/tax-summary`

Operation: `getTaxSummaryReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Issued invoices per month: subtotal, discount, tax and total as invoiced (no tax rate is assumed), plus credit notes approved in the range. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `tz` | query | no | string |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/reports/trial-balance`

Operation: `getTrialBalanceReport`  
Tag: revenue_cycle

Admin or saas_admin (role checked before any parameter). Read-only. Posted (approved) general-ledger lines to the as-of date per clinic-entered account. format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/tariff-changes`

Operation: `listTariffChanges`  
Tag: revenue_cycle

Admin or saas_admin. Proposed, approved and rejected tariff changes, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, approved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TariffChangePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/tariff-changes/{id}`

Operation: `getTariffChange`  
Tag: revenue_cycle

Admin or saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TariffChange |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/tariff-changes/{id}/approve`

Operation: `approveTariffChange`  
Tag: revenue_cycle

Admin. A DIFFERENT user than the proposer (409 SEPARATION_OF_DUTIES otherwise; the database refuses it too). Applies the change to the price list in the same transaction and stamps the approval id on the tariff. 409 when the change was already decided or the tariff moved on since the proposal. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `TariffDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved and applied | TariffChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/tariff-changes/{id}/reject`

Operation: `rejectTariffChange`  
Tag: revenue_cycle

Admin, not the proposer (409 SEPARATION_OF_DUTIES). A reason is required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `TariffDecisionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | TariffChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/tariff-migrations`

Operation: `runTariffLedgerMigration`  
Tag: revenue_cycle

Admin only; flag api.revenue_cycle. Idempotent (existing ids skipped, never overwritten). Journal entries are checked and rejected, never fixed: whole positive XAF, distinct debit/credit accounts, tariff-update amounts recomputed as |new - old|. Legacy voucher numbers are kept when valid and unique; the voucher counter is raised past them.

Request body: `TariffLedgerMigrationRequest`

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

### `GET /api/v1/revenue-cycle/tariff-prices`

Operation: `listTariffPrices`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (consultation, laboratory, pharmacy, inpatient_bed, procedure, imaging, package) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TariffPricePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/tariff-prices`

Operation: `createTariffPrice`  
Tag: revenue_cycle

CLINICAL-RISK (billing amounts). Admin only (placeholder). Tariff code unique per tenant. Maker-checker (D1080): creates a DRAFT change.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TariffPriceRequest`

| Field | Type | Required |
|---|---|---|
| `category` | string (consultation, laboratory, pharmacy, inpatient_bed, procedure, imaging, package) | yes |
| `cnpsCoPayPercentage` | integer | yes |
| `isTaxExempt` | boolean | yes |
| `ledgerAccountCode` | string | yes |
| `ledgerAccountName` | string | yes |
| `minsanteTariffCode` | string | yes |
| `name` | string | yes |
| `standardPriceXaf` | integer (int64) | yes |
| `subsidizedPriceXaf` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft change; nothing is priced from it until a DIFFERENT admin approves it (D1080) | TariffChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/revenue-cycle/tariff-prices/{id}`

Operation: `getTariffPrice`  
Tag: revenue_cycle

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TariffPrice |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/revenue-cycle/tariff-prices/{id}`

Operation: `updateTariffPrice`  
Tag: revenue_cycle

CLINICAL-RISK (billing amounts). Partial update guarded by version, proposed as a DRAFT change (D1080). On approval a standard-price change writes a tariff_adjustment journal entry (debit = ledger account, credit 311000, amount = |new - old|) in the same transaction.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `TariffPriceUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `cnpsCoPayPercentage` | integer or null | no |
| `isTaxExempt` | boolean or null | no |
| `ledgerAccountCode` | string or null | no |
| `ledgerAccountName` | string or null | no |
| `name` | string or null | no |
| `standardPriceXaf` | integer or null (int64) | no |
| `subsidizedPriceXaf` | integer or null (int64) | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft change | TariffChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/revenue-cycle/tariff-prices/{id}/retire`

Operation: `retireTariffPrice`  
Tag: revenue_cycle

Admin. Proposes retiring a tariff (a retired tariff prices no new charge); a different admin approves (D1080).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `TariffRetireRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 202 | Proposed as a draft change | TariffChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
