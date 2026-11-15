# Pricing configurability audit (D800-D809)

Owner requirement: nothing priced may be hardcoded; every organisation sets its own prices; configuration must be easy. This audit lists every place a money amount, price, fee, tariff, tax rate, markup, bed-day rate, plan price or limit can come from in the backend (Java main code, Flyway SQL, yml, sync handlers, workflow engines), what it prices, TODAY's source after this branch (`agent/15-pricing-backend`) and the fix. "Tenant" = a clinic. Method: grep of `src/main` for money/price/fee/tariff/rate/tax/ceiling literals, every migration `INSERT`, `application.yml`, every module that posts a charge, and a read of the revenue_cycle, hospital_operations, workforce, control_plane and research_ctms code.

Legend for the source column: **TENANT** = configurable per clinic, stored per tenant with RLS; **PLATFORM** = configurable by the platform admin; **DATA** = versioned data row, not code; **SEED** = a shipped default (named); **CODE** = a literal in code; **UNPRICED** = no value is invented, the line is visible and flagged.

## A. Clinic prices (what a clinic charges)

| # | Where | What it prices | Source before | Source now | Fix / note |
|---|---|---|---|---|---|
| A1 | `revenue_cycle.tariff_price` (`TariffPricesController`, `TariffLedgerService`) | Consultations, services, procedures, lab, imaging, drugs, beds: standard price, subsidised price, CNPS co-pay %, tax-exempt flag | TENANT (nothing seeded) | TENANT | Unchanged. Categories widened (V34601): `imaging`, `package` added so every priced thing has a category. |
| A2 | `revenue_cycle.catalogue_item` (`CatalogueService`) | The clinic's own medication / lab test / imaging / service / bed items; the link to a tariff | TENANT, no `package` kind | TENANT | V34601 adds kind `package` (forfait). A package is one catalogue item with one flat tariff. |
| A3 | `ChargePostingService.resolve` (automatic charge: drug dispensed, treatment, lab, imaging, bed-day) | Price on the invoice line | TENANT tariff, else UNPRICED line (unit 0, flagged) | same | Already correct (D371). Proven again by `PricingConfigE2eTest` (two clinics, two totals; unpriced line flagged). |
| A4 | `BedDayService` (nightly bed-day) | Bed-day rate per ward category | TENANT bed catalogue item/tariff named by the ward category, else UNPRICED | same | Already correct. New: the readiness check lists any ward category with no priced bed tariff. |
| A5 | `InvoicesController.priceLine` / `BillingService.priceLine` | Cashier prices a flagged line once | TENANT (manual, audited) | same | Unchanged. Readiness counts lines still unpriced. |
| A6 | `BillingService.createInvoice`, sync handlers `RevenueSyncHandlers` (`LineSync.unitPrice`) | Manual and offline-synced invoice lines | Caller supplies the amount; a missing sync price is `-1` which is rejected | same | No default number exists. Not a hardcoded price. |
| A7 | `Invoice` tax and discount | Tax and discount amounts on an invoice | Caller-supplied whole-XAF amounts; no rate in code | TENANT setting `default_tax_rate_bp` stored (V34601) | The rate is stored per clinic and shown in readiness; automatic computation on invoices is NOT applied yet (rounding, exempt lines and who may waive are an owner decision, see CLINICAL_REVIEW_TODO). Nothing is hardcoded. |
| A8 | Currency display | Code, symbol, decimals shown | `application.yml` `opes.platform.currency: "XAF"` (display default of the platform) | TENANT `pricing_settings` (V34601): code, symbol, decimals, tax label | `GET/PUT /api/v1/revenue-cycle/pricing/settings`; unset stays unset (null). The yml value is only the platform label and prices no invoice. |
| A9 | `revenue_cycle.payer_convention` (`PayerConventionsController`) | Insurance / convention discount %, default co-pay %, annual ceiling | TENANT | TENANT | Unchanged; no per-convention price list exists yet: a convention applies a % to the clinic's own tariff (gap for the owner: convention-specific price lists, see "Not done"). |
| A10 | Pharmacy stock (`orders_medication`) | Stock lots | No selling price stored in the module | n/a | A drug's selling price is its catalogue item + tariff (A1/A2), not a stock field. Good: one source. |
| A11 | Seeds `src/main/resources/db/**` | Any price | No tariff, catalogue, plan price or limit is seeded. `db/demo/platform` (V1900/V1901) seeds only demo tenants and flags, no price | same | Verified by grep of every `INSERT`. Sandbox seeder (`SandboxSeeder`) creates no price. |
| A12 | Legacy `mobileclinic/domains/*` (H2-era scaffold, off in production: D233, `LegacyIsolationTest`) | `RevenueFinanceDomainController` seeds 4 payer conventions (discount %, ceilings) for tenant `th-hgy-001`; `WorkforceDomainController` seeds 2 payslips | CODE (demo seed) | CODE, disabled | Not reachable in production (`opes.legacy.enabled=false`). Not touched: deleting it is the open decision E2E-1 in `docs/BLOCKERS.md`. |

## B. Bulk configuration tools added (the easy way)

| Tool | Endpoint (flag `api.revenue_cycle`, role admin to write) | What it does |
|---|---|---|
| Readiness | `GET /api/v1/revenue-cycle/pricing/readiness` | Every active catalogue item with no tariff, a tariff that does not exist, or price 0; ward categories with no priced bed; invoice lines still flagged unpriced; counts per category; `ready` flag. Read by admin, clinician, saas_admin. |
| Export | `GET /api/v1/revenue-cycle/pricing/export` (text/csv) | The whole price list in the import format; unpriced items appear with blank price columns, ready to fill. Audited `EXPORT_DATA`. Spreadsheet formulas in names are neutralised. |
| Price import | `POST /api/v1/revenue-cycle/pricing/import` `{csv, dryRun}` | Dry run first (counts and per-row reasons), then apply: all or nothing, idempotent, links catalogue items to tariffs, journal entry on a price change, audit per created/changed tariff and per link plus a summary `IMPORT_DATA`. |
| Starter template | `POST /api/v1/revenue-cycle/pricing/starter-template` `{csv, dryRun}` | Loads item NAMES only (`kind,name[,code]`) with no price; they show as unpriced until the clinic prices them. |
| Settings | `GET/PUT /api/v1/revenue-cycle/pricing/settings` | Currency display and default tax rate of the clinic. |

## C. Statutory payroll values (law, not prices)

| # | Where | What | Source before | Source now | Fix |
|---|---|---|---|---|---|
| C1 | `workforce.domain.CameroonPayroll` | CNPS pension ceiling (750,000), employee PVID 4.2 %, employer family 7 %, employer PVID 4.2 %, work injury 1.75 %, IRPP abatement 70 %, monthly allowance 41,667, IRPP threshold 62,000, four IRPP brackets, CAC 10 %, credit foncier 1 %, RAV and TDL fixed amounts | CODE | DATA: `platform.statutory_parameter_set` (V34600), read through `platform.statutory_params_effective(code, date)` | Versioned by effective date, insert-only, written only by a verified `platform_admin` (`POST /api/v1/platform/control-plane/statutory-parameters`, audited `CONFIG_UPDATED` on the platform chain), read-only for the app role. Payroll picks the set in force on the first day of the pay period and fails closed (422/400) when none exists. The numbers are UNCHANGED (the seed row is the ported TypeScript set, status `unconfirmed`); golden-vector parity is kept. A payroll expert must confirm them: CLINICAL_REVIEW_TODO. |
| C2 | Legacy `WorkforceDomainController` (0.042, 750000, 62000...) | Same constants in the disabled legacy scaffold | CODE | CODE, disabled | See A12. |

## D. Platform (SaaS) prices

| # | Where | What | Source | Status |
|---|---|---|---|---|
| D1 | `platform.cp_pricing_settings` | Allowed monthly band (5,000 to 55,000 XAF is the editable seed DEFAULT in SQL, not a code limit: no such literal exists in Java), quarterly and annual discount %, trial months | PLATFORM, DATA, audited | Already configurable (D360-D369) |
| D2 | `cp_plans.monthly_fee_xaf`, `cp_plan_entitlements` | Plan price, limits (beds, staff users, facilities), included modules | PLATFORM, DATA, audited | Already configurable. Seeded with NULL price and no modules. |
| D3 | `cp_subscriptions.monthly_fee_xaf`, billing cycle | Per-tenant negotiated fee | PLATFORM, audited | Already configurable. |
| D4 | `research_ctms.licensing_agreements` terms and compensation (rate per record, cash/in-kind) | Research-data licensing fees | Per agreement data (tenant) | Configurable per agreement. The in-kind catalogue `src/main/resources/research_ctms/in-kind-catalog.json` (14 items with `unitValueXaf`) is a hardcoded REFERENCE price list parity-pinned to the TypeScript (`inKindCatalogGolden.test.ts`): NOT yet editable data (see Not done). |
| D5 | Per-module prices, add-ons, data/storage charges, API/usage metering rates, support tiers, SMS pass-through, platform tax and currency, effective dates on plan prices | Not modelled anywhere | MISSING | Not done in this branch (see below). Usage COUNTS exist (D350); no RATE exists. |

## E. Not done in this branch (honest list)

1. **Clinic salaries** (owner addendum 1: base salary per employee, grades/scales, allowances, deductions, bonuses, overtime rates, pay-period settings, effective dates, HR/payroll roles, a closed period keeps its values). Today the payslip request carries the base and three allowances per payslip (`PayslipInput`) and the statutory deductions now come from data (C1); there is no per-employee salary record, scale, bonus or overtime table. Proposed design for branch `agent/15-salary-config`: `workforce.pay_scale` (grade, base, effective dates), `workforce.employee_pay` (employee, scale or amount, allowances by named component, `effective_from`, insert-only), `workforce.pay_period` (open/closed), the payslip stores the component values and the statutory set id it used (the net figures are already stored), CSV export/import and a readiness check ("employees with no pay record") in the same shape as section B, roles `admin` plus a new HR/payroll login role (the owner must create it: D37), RLS and audit on every change. Not started.
2. **Platform pricing beyond the plan** (owner addendum 2, row D5): per-module prices, add-ons, support tiers, storage/data and API metering rates, SMS pass-through, tax, currency, effective dates, plus the same CSV/readiness tools for the control plane. Proposed branch `agent/15-platform-pricing`: `platform.cp_price_item(kind, code, unit, amount_xaf, effective_from)` insert-only behind the existing `cp_guard` pattern. Not started.
3. **Convention-specific price lists** (A9) and **automatic tax computation** (A7): owner decisions on rounding, exempt lines and waivers.
4. **In-kind catalogue values** (D4): moving the 14 reference values to a table needs a decision on the parity golden file.
5. **Payslip records the parameter set id**: the net figures are stored per payslip and cannot change; the id of the set used is available (`setId` in `CameroonPayroll.Params`) but not yet persisted in a column.
