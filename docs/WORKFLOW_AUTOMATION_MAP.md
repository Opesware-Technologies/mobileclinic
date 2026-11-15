# Workflow automation map: the clinic's real flow, without paper (D370-D379)

Owner requirement: the platform follows the clinic's REAL workflow. A patient registers; the triage nurse sees them; the nurse/doctor sees them; pharmacy sees them; lab sees them and their orders. A doctor's prescription reaches pharmacy by itself; so do lab, imaging and admission orders. Dispensing deducts stock by itself. Every treatment/service administered, lab or imaging performed, and every night an inpatient sleeps, is added to the patient's bill by itself. Clinics configure their own medications, tariffs and catalogues; other data is imported from the TypeScript data.

Audit date 2026-11-14, against `origin/main` 1326d4c. "TS" = the TypeScript offline engine (`src/db/offlineSqlEngine.ts` unless stated), the behavioural source of truth.

## 1. Audit: the handoffs, where TS does them, what Java did, the gap

| # | Handoff | Where the TypeScript does it today | Java before this PR | Gap (before) | Now |
|---|---|---|---|---|---|
| 1 | Registered patient -> triage queue | `createPatient` (l.1393) only inserts the patient. The triage "queue" is `getPreconsultQueue` (l.1517): preconsult records with status `waiting`, i.e. it exists only AFTER a nurse has recorded vitals. No registration -> triage handoff. | `patient_access.patient.registered` event; `outpatient_clinical` preconsult list | No queue of registered-but-not-yet-triaged patients | TRIAGE worklist item created from the event (`WorkflowConsumer.onRegistered`) |
| 2 | Triage -> doctor queue | `createPreconsultRecord`/queue (l.1517); `createEncounter` removes the patient from the preconsult queue (l.2242) | preconsult list + `closeWaitingPreconsults` on encounter | Not a role worklist; acuity not carried | DOCTOR item from `preconsult.recorded` (priority from stored acuity), triage item closed; closed again when the encounter is saved |
| 3 | Prescription -> pharmacy | None. A prescription is only a line inside the encounter (`PrescribedItem`, D84); `createEncounter` (l.2213-2217) deducts stock IMMEDIATELY (`decrementInventory`). No pharmacy desk exists. | `encounter.recorded` event with items; `DispenseConsumer` deducts at encounter time | No pharmacy worklist; deduction happens before anyone dispenses | PHARMACY item per prescribed line (`rx:<encounter>:<line>`) |
| 4 | Lab order -> lab queue | `createLabOrder` (l.3777) creates a `pending` order; `getLabOrders` is the de-facto list. No queue per desk, no handoff event. | `diagnostics.lab_order.ordered` event; `GET /diagnostics/lab-orders?status=pending` | List only; payload lacked test name/urgency; no item lifecycle | LAB item from the event (urgency -> priority), done on result, cancelled on cancel |
| 5 | Imaging order -> imaging queue | `orderRadiology` (l.3541) creates `ordered` study; `updateRadiologyStudy` (l.3554) completes it | `radiology_study.ordered/completed` events | Same as lab | IMAGING item, done when the report is verified |
| 6 | Admission order -> bed/admission worklist | `admitPatient` (l.3421): the clinician admits directly into a bed. There is NO admission order and no worklist. | `inpatient_acute.admission.admitted` event | Nothing models an "order to admit" | `POST /hospital-operations/admission-requests` (new; no TS equivalent) creates an ADMISSION item; closed when the patient is admitted. Direct admit still works |
| 7 | Dispense -> stock deduction | `decrementInventory` (l.2282): `max(0, stock - qty)`, no ledger, triggered by saving the encounter | `DispenseConsumer` (FEFO-free per lot, movement ledger, shortfall) on `encounter.recorded` | Triggered by the encounter, not by the pharmacist's dispense | `StockService.dispense` + `POST /worklist-items/{id}/dispense`: same `min(onHand, qty)` rule, movement record, shortfall, unique guard per lot+reference. In workflow mode the encounter consumer no longer deducts (D373). W1 (D1017/D1018): the encounter consumer NEVER deducts; the worklist dispense goes through a pharmacist-verified prescription order and is pharmacist-only; the order dispensing API is the other trigger |
| 8 | Treatment/procedure/service administered -> bill | None. Invoices are built by hand (`createInvoice` l.3283, trusts client totals); the discharge screen builds lines with hard-coded prices (`InpatientWardManager.tsx` l.276-289: 10000/25000 per bed-day, 3000 nursing) | `BillingService.createInvoice` (lines fixed at creation) | No automatic charge capture at all | `POST /hospital-operations/administrations` -> `ChargePostingService` (D371) |
| 9 | Lab performed -> bill | None | none | missing | `lab_result.recorded` event -> lab charge (clinic tariff) |
| 10 | Imaging performed -> bill | None | none | missing | `radiology_study.completed` event -> imaging charge |
| 11 | Drug dispensed -> bill | None (the engine deducts, never bills) | none | missing | dispense posts a medication charge for the dispensed quantity |
| 12 | Each inpatient night -> bed-day charge | None automatic. Bed days are typed in at discharge: `days = max(1, dischargeBedDays)` x hard-coded rate by ward category (`InpatientWardManager.tsx` l.276-279) | none | missing | `BedDayService` / `WorkflowJob` (D374): one charge per admission per night, configurable tariff |
| 13 | Open bill -> cashier | `getInvoices` list | invoices list | no cashier desk | CASHIER item opened by `revenue_cycle.charge.posted`, closed when the invoice is paid |
| 14 | Event bus | `src/services/emergencyBroadcastService.ts` only (broadcast alerts); there is no domain event bus in the engine, every cross-entity effect is inline code in a method | transactional outbox (`platform.outbox_events`), `OutboxReader`, `TenantJob` runner | n/a | consumers read the outbox through the platform port |

Pricing in TS: `TariffPriceItem` (`getTariffPricing`, l.3973) is a clinic-editable price list but nothing links a service performed to a tariff row. The Java tariff API (`/revenue-cycle/tariff-prices`) existed; the link (catalogue item -> tariff code) and the lookup are new.

### Existing Java hooks reused (no rewrite)
`patient_access` (registered event, `PatientService.summary`), `outpatient_clinical` (preconsult/encounter events), `orders_medication` (stock lots, movement ledger, shortfalls, `DispenseConsumer`), `diagnostics` (lab/radiology events), `inpatient_acute` (admission events, wards), `revenue_cycle` (invoices, tariff list, sequences), `hospital_operations` (host module of the flag `api.hospital_operations`), platform `OutboxReader`, `TenantJobRunner`, `IdempotencyKeys`, `AuditRecorder`.

## 2. What was built (all in-process, transactional, idempotent; no cross-module table access)

```
patient_access.patient.registered ─┐
outpatient_clinical.preconsult.recorded ─┤
outpatient_clinical.encounter.recorded ──┤      hospital_operations.WorkflowConsumer   (one transaction per event:
diagnostics.lab_order.ordered/cancelled ─┤  ->  mark event processed, then worklist / stay / charge)
diagnostics.lab_result.recorded ─────────┤        │ ChargePort ──> revenue_cycle.ChargePostingService (idempotent on a source key)
diagnostics.radiology_study.ordered/completed ┤   │ PharmacyPort ─> orders_medication.StockService.dispense (idempotent per lot+reference)
inpatient_acute.admission.admitted/discharged ┤
revenue_cycle.charge.posted / payment.recorded ┘
WorkflowJob (TenantJob, per tenant, only if api.hospital_operations ON; charges only if api.revenue_cycle ON)
  = consumer drain + BedDayService
```

Queues: `triage`, `doctor`, `pharmacy`, `lab`, `imaging`, `admission`, `cashier`. Read API `GET /api/v1/hospital-operations/queues/{queue}` (cursor paginated, facility scoped, oldest first, default status open). Actions: `check-ins`, `admission-requests`, `worklist-items/{id}/complete`, `worklist-items/{id}/dispense`, `administrations`. Catalogues: `/api/v1/revenue-cycle/catalogue-items` (+ `/import`).

Flags (all per tenant, default OFF): `api.hospital_operations` OFF => queue/action endpoints 404, `WorkflowJob` does nothing, the encounter still deducts stock exactly as before (TS behaviour). `api.revenue_cycle` OFF => catalogue API 404 and the charge-producing events stay unconsumed until it is switched on (nothing is lost).

Idempotency layers: processed-event table (per consumer type) + consumer offset with lookback; worklist `dedupe_key` unique; `revenue_cycle.charge_posting(source_key)` primary key; `bed_day_charge(admission, night)` primary key; stock movement unique `(lot, reference)` for dispenses; `Idempotency-Key` on the administration/check-in/admission-request APIs.

Tenant/facility isolation: every table has RLS (`enable_tenant_rls`); reads apply the caller's facility scope; actions check the item's facility. Audit: `DISPENSE_INVENTORY`, `CREATE_INVOICE` (charge lines, bed-days, requests), `UPDATE_TARIFF`/`IMPORT_DATA` (catalogue); details carry ids and amounts only, no names or diagnoses.

## 3. Gaps that remain (owner decisions, none invented)
1. `labTests` typed inside an encounter (free text results) are NOT turned into lab orders: the TS records them as part of the encounter and creates lab orders only through the separate lab screen. Ordering a lab test = POST `/diagnostics/lab-orders` (flows to the lab queue).
2. Standalone `orders_medication.prescriptions` / `medication_orders` document resources have no event; the pharmacy queue is fed by encounter prescriptions (D84).
3. Roles: there is still no nurse / pharmacist / lab technician / cashier role; queues are readable by `admin|clinician|saas_admin` and actions need `admin|clinician` (placeholders, `ROLE_MIGRATION_PLAN.md`). The queue itself is the per-desk view; per-desk authorisation arrives with Part 11 RBAC.
4. Insurance / co-pay (TS `cnpsCoPayPercentage`, `subsidizedPriceXaf`, letters of guarantee) is NOT applied automatically: charges use the clinic's standard price. Applying a payer rule is a billing decision.
5. Medication given on the ward (medication administration record) is billed through `administrations` (`kind: medication`) but does not deduct stock; only pharmacy dispense deducts stock.
6. The bed-day night rule and time zone are placeholders (see `CLINICAL_REVIEW_TODO.md`).
7. Queue order is oldest first (the paper queue). A clinical priority order (stat/urgent first) is exposed as the `priority` field but not imposed.
8. A charge for an archived patient (patient not found) is skipped and logged by key, never blocking the other hand-offs.
