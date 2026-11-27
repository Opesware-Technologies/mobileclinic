# Pharmacy audit (`pharmacist`, standalone pharmacy tenant), 2026-11-26

Scope: the pharmacist's dashboard and every screen in the pharmacist menu, plus the standalone-pharmacy facility type
(`src/platform/facilityTypes.ts`), pricing and the pharmacy data engine. Method and format are the same as the
[nurse](NURSE_ACCOUNT_AUDIT.md) and [doctor](CLINICIAN_ACCOUNT_AUDIT.md) audits: I read the code and compared each action
with the server role lists (`src/test/resources/authz/expected-roles.json`).

**Answer: a pharmacist can't run a pharmacy end to end, and a standalone pharmacy tenant can't run at all.**
- **Server mode:** the server refuses the pharmacist on the stock list, stock receiving and patient search. Verifying a
  prescription is one blind click.
- **Device-only mode:** there's no dispensing step. Stock is deducted when the doctor saves the consultation.
- **Standalone pharmacy:** nobody in the tenant can create a prescription or a walk-in sale.

The server already has much of what's missing, with the pharmacist allowed but no screen using it:
- a dispense review (allergies, alerts, the batch to use first, price);
- barcode-confirmed dispensing and voiding a dispense;
- stock counts with signatures and reorder levels;
- dispensing without a prescription;
- controlled-drug and expiry reports;
- adverse drug reaction reports.

Severity: **B** = blocker, **M** = major, **m** = polish.

## 1. Cross-cutting

| # | Sev | Finding | Evidence |
|---|---|---|---|
| X1 | B | **The server refuses the pharmacist on stock reads and writes.** This covers stock lots, movements, summaries, shortfalls and receiving. Every stock screen and widget falls back to the device copy. The client also resolves shortfalls on `/resolve`, which the pharmacist may not call, instead of `/resolutions`. | `StockService.java:38,41`, `pharmacyStockApi.ts:126-135` |
| X2 | B | **Pharmacists (and cashiers) can't look up patients.** The `directory` and `GET patient-access/patients` routes exclude them, and the top-bar search is off. Allergies can't be read in the ordering desk. | `TopBar.tsx:164`, `tabs.ts:64`, `OrderingDeskPanel.tsx:123` |
| X3 | B | **There's no pharmacist step in device-only mode.** Stock is deducted when the encounter is created, and `quantityDispensed` is set by the doctor. | `offlineSqlEngine.ts:2362-2366`, `DoctorConsultation.tsx:640` |
| X4 | B | **Drug pricing is wrong.** When the price list has a single pharmacy entry, every drug gets that price. A substring match can pick the wrong strength. Device-mode lines are billed at quantity 1, at prescribing time. | `priceBook.ts:78,80`, `DoctorConsultation.tsx:784` |
| X5 | M | **The pharmacist dashboard disagrees with itself.** Its tiles read the device and its widgets read the server. "Awaiting verification" counts the wrong thing, the 7-day chart plots encounters, and low stock disagrees between tile and widget. | `clinical.tsx:1275-1475` |
| X6 | m | **XAF is formatted four different ways.** | `priceBook.ts:105`, `DeskQueue.tsx:464,479`, `CatalogueManager.tsx:326` |

## 2. Dispensing (desk, prescription orders, ordering desk)

- **B: Verify is blind.**
  - It shows no patient, allergies or alerts, and it sends no override reasons.
  - When the clinic enforces overrides, verification fails with no way to enter a reason.
  - The server already provides `dispense-review` for this, but nothing calls it.
- **M: dispensing has no safeguards.**
  - There's no barcode scan, no batch choice and no way to void a dispense. The server's `confirmed-dispensings` and `dispensings/{id}/void` routes are unused.
  - The worklist "Dispense" is one click, with no quantity or batch.
  - There are two entry points for dispensing the same items.
- **M: the pharmacist can't close a desk item.** `worklist-items/{id}/complete` excludes the pharmacist, so an item with a shortfall stays open forever.
- **M: the order list is unusable.** It shows every dispensed order with no paging, raw patient IDs and an incorrect empty message.
- **M: the ordering desk is read-only for the pharmacist.**
  - There's no verify or reject action there.
  - The verbal-orders tab returns 403.
  - Reconciliation is clinician only.
- **m: the panels use raw HTML** instead of the shared `ui/` components, have untranslated headers, and don't say when a charge went to the invoice.

## 3. Stock

- **B: the dosing label prints a fake patient** ("Marie-Claire Ngo Biyong", MC-2026-081, BD, 5 days, quantity 10) (`PharmacyInventory.tsx:487-500`).
- **B: server mode silently shows device stock**, which is always the case for a pharmacist because of X1.
- **M: buttons invent stock and checks.**
  - "+5" and "Quick restock" invent receipts of the same batch with no supplier or delivery note.
  - "Lot audit" shows static quality checks as if they were done.
- **M: offline edits have no safeguards.** Adjustments (−1) have no reason or audit. An offline receipt turns 0 into 10 and defaults the expiry to 2028-06-30. The facility is typed as free text.
- **m: the stock dashboard is English only** (`SmartInventoryDashboard` has no language support).

## 4. Procurement, cold chain and account

- **B: purchase requests from a pharmacist stay on the device.** The admin works on the server register, which excludes the pharmacist, so the admin never sees them (`ProcurementBiomedHub.tsx:71`).
- **B: "Receive goods" doesn't create a stock batch.** Procurement and stock are disconnected.
- **M: the pharmacist can't add suppliers.** The supplier is free text.
- **M: pharmacy fridge readings stay on the device**, because the pharmacist is excluded from the cold-chain register. An excursion raises no alert.
- **M: the quick view is empty for server stock rows**, and "My shifts" is missing from the pharmacist's menu.
- **m: notifications and handover.** No pharmacy notifications are produced (new prescription, stockout, expiry). There's no pharmacy handover (controlled-drug count, cash).

## 5. Wards

- **M: the pharmacist is excluded from every eMAR read.** The pharmacy can't see inpatient or "as needed" (PRN) orders, and there's no ward-supply flow.

## 6. Standalone pharmacy tenant

- **B: there's no prescription source.** Only clinicians may create prescription orders, and the tenant has no clinicians. Paper prescriptions can't be entered, so the dispensing queue stays empty.
- **B: there's no walk-in (OTC) sale.**
  - Dispensing without a prescription (`POST stock-dispenses`) is unused.
  - An invoice requires a registered patient.
  - Creating an invoice and opening or closing a cashier shift are admin only, so the cashier gets 403 on buttons the screen shows them.
- **B: procurement and cold chain are outside the tenant's screen scope.** Only the admin can receive stock.
- **M: customer records are admin only.**
- **M: the "Reports" menu item opens the wrong report** (outreach / DHIS2). The daily cash report is buried in billing.
- **M: the pricing checklist assumes a hospital** (consultations, lab, bed-days).
- **M: insurance on invoices is device-only.**
- **M: offline actions write demo data.** The cashier name is fixed to "M. Fabrice Kenfack" and insurance cover to 90/80/70%.
- **M: pharmacists and cashiers can't read drug prices** (`catalogue-items` and `tariff-prices` exclude them).
- **M: stock batches have no supplier, cost or sale price**, so there's no margin. The category list has no parapharmacy.

## 7. Pharmacy data engine

- **B: "Simulate" writes fake identified records** (a fake patient, doctor and hospital) into the store, and the admin can see the button.
- **M: the screen is almost entirely English.**

## 8. Proposed order of work

1. **Roles.** Widen the server roles:
   - **Pharmacist:** stock read and receive, movements, summaries, shortfalls, the cold-chain register, the procurement register, eMAR reads, completing pharmacy desk items, patient lookup (read), and catalogue and price reads.
   - **Cashier:** patient lookup, catalogue and price reads, creating an invoice, and opening and closing their own shift.

   Then align the UI checks and fix the `/resolutions` route.
2. **Dispensing loop.**
   - Verify sheet from `dispense-review` with override reasons, and a reject action.
   - Barcode or batch-confirmed dispense, and void.
   - A device-only queue (pending → verified → dispensed) that deducts stock at the dispense step.
   - One entry point, names instead of IDs, paging.
3. **Stock.**
   - Receive with supplier, cost, batch and expiry.
   - Counts and adjustments with a reason, reorder levels, quarantine, and real labels from dispensing records.
   - No invented receipts or quality checks.
4. **Standalone pharmacy.**
   - A pharmacist-entered external (paper) prescription and an OTC counter sale (`stock-dispenses`) that produce an invoice. The receipt works without a registered patient.
   - Put procurement, cold chain and My shifts in scope.
   - "Reports" opens the daily sales and cash report, and the pricing checklist is pharmacy-aware.
5. **Pricing.** Exact catalogue match, billing the dispensed quantity, and one XAF format.
6. **Dashboard.** One data source, correct metrics, and a fridge widget based on temperatures.
7. **Wards.** The pharmacist sees ward and PRN orders (read).
8. **Data engine.** Put "Simulate" behind demo mode, and translate the screen.
9. **Polish.** Use the shared `ui/` components, translate to FR, add loading and empty states, and fix the phone layout.
