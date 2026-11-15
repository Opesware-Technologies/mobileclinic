# SaaS pricing (Pass 9G, D360-D368)

Everything about price is configuration owned by the platform owner. The code defines no plan price, limit, discount or module list. The only shipped values are the owner's stated price range (5,000 to 55,000 XAF per month) as the DEFAULT band, a 0 % default for every discount and the planned 3-month trial; all three are settings you can change.

## What is configurable

| Setting | Where | Default | Change with |
|---|---|---|---|
| Allowed monthly price band | `platform.cp_pricing_settings` | 5000 .. 55000 XAF | `PUT /pricing-settings` |
| Quarterly / annual discount % | same | 0 / 0 | `PUT /pricing-settings` |
| Trial length (months) | same | 3 | `PUT /pricing-settings` |
| Plan monthly fee | `cp_plans.monthly_fee_xaf` | NULL (not configured) | `PUT /plans/{id}/price` |
| Plan limits (beds, active staff users, facilities) | `cp_plan_entitlements` | NULL = unlimited | `PUT /plans/{id}/entitlements` |
| Modules a plan includes (`api.<module>`) | `cp_plan_entitlements.api_modules` | empty | `PUT /plans/{id}/entitlements` |

All routes are under `/api/v1/platform/control-plane`, need the `platform_admin` role and the `api.platform_admin` flag on the caller's tenant, are not reachable by API keys, and every change is written to the platform audit chain (CONFIG_UPDATED) in the same transaction. Money is whole XAF (`bigint`); there is no floating point and no tax.

The five plan names (enterprise-health-system, regional-network-tier, district-hospital-tier, standard-clinic-tier, mobile-outreach-free) are seeded with no price, no limits and no modules. `docs/PRICING_CONFIG_EXAMPLE.json` shows the request shapes with made-up numbers; it is illustrative and is never applied.

## Price band

A monthly fee outside `[min, max]` is rejected, never clamped: HTTP 422, `application/problem+json`, title `PRICE_BAND`, detail naming the band. It applies to set plan fee, to provisioning (an explicit fee or the plan's configured fee) and to every subscription fee change. Changing the band does not touch existing subscription fees; they are only re-checked when changed again. The "mobile-outreach-free" plan cannot be priced at 0 while the band minimum is above 0 (owner decision R1).

## Entitlements

- Limits are enforced only when set (NULL = unlimited). Beds: `POST` a bed in inpatient acute; active staff users: creating or reactivating a membership. Beyond the limit: HTTP 409, title `ENTITLEMENT_LIMIT_EXCEEDED`, with `resource`, `limit` and `current`. Nothing is written.
- A tenant is checked against ITS OWN plan only (`platform.tenant_entitlements()` returns just the caller's row). A tenant without a subscription is unlimited.
- Lowering a limit below current usage keeps existing beds and users; only new creation is refused.
- Provisioning switches ON the plan's modules for the new tenant (existing `cp_set_tenant_flag`). A later plan change does not (owner decision R3).
- Not enforced: bulk migration importers, offline sync of beds, and a concurrent burst of creates can overshoot by the burst size.

## Billing cycles and invoice preview

Cycles: monthly (1 month), quarterly (3), annual (12). `GET /tenants/{id}/invoice-preview?cycle=` is read-only (nothing is stored or invoiced) and returns for one period: `grossXaf = monthlyFee x months`, `discountXaf = floor(gross x pct / 100)`, `amountDueXaf = gross - discount`. Example with the made-up numbers fee 10,000 and quarterly discount 10 %: gross 30,000, discount 3,000, due 27,000. The cycle defaults to the subscription's own; the query parameter is a what-if.

## Trial

A subscription provisioned with, or moved to, status `trial` gets `trial_started_at` and `trial_ends_at = start + trialMonths calendar months (UTC)`, set once and never reset. `GET /tenants/{id}/health` reports the trial: `NONE`, `ACTIVE` (`daysRemaining`), `EXPIRED` (still `trial` past the end date, `daysOverdue`) or `CONVERTED`. Nothing is suspended automatically; what happens at expiry is an owner decision (LAUNCH_BLOCKERS R2).

## Security model

New tables follow V1070: no grant to the application role, one policy that matches only while running as the NOLOGIN `opes_platform_admin`, SECURITY DEFINER functions that fail closed without the verified `app.platform_actor`. The single function callable by the application role without an actor is `tenant_entitlements()`, which can only return the calling tenant's own limits. Tests: `PricingConfigTest` (isolation, defaults, band edges, entitlements, flags, preview, trial, limit enforcement per tenant, HTTP, three killed mutants).

## How a clinic sets its own prices (D801-D809), in plain words

Nothing a clinic charges is built into the software. A clinic owner (the `admin` role) does this, in this order, in the clinic's own tenant:

1. **Load the names, no prices.** Send a CSV with two columns, `kind,name` (kinds: medication, lab_test, imaging, service, bed, package), to `POST /api/v1/revenue-cycle/pricing/starter-template`. Try it first with `"dryRun": true`. Items are created with no price. Running it twice changes nothing.
2. **Download the price list.** `GET /api/v1/revenue-cycle/pricing/export` gives a CSV. Open it in a spreadsheet and fill the `standardPriceXaf` column (whole francs, digits only). For a `service` row also write the `category` (`consultation` or `procedure`).
3. **Check, then apply.** Send the file to `POST /api/v1/revenue-cycle/pricing/import` with `"dryRun": true`: you get counts and, for every bad row, its row number and the reason. Fix the file and send it again with `"dryRun": false`. Applying is all or nothing; sending the same file again changes nothing. Every created or changed price is recorded in the audit trail, and a price change also writes the usual tariff journal entry.
4. **Check readiness.** `GET /api/v1/revenue-cycle/pricing/readiness` lists everything that is catalogued or used but has no price (items, ward categories without a bed price, invoice lines still flagged unpriced) with a count per category and `ready: true/false`.
5. **Change one price later.** Edit the same CSV and import it, or use the single-tariff screen (`PUT /api/v1/revenue-cycle/tariff-prices/{id}`).
6. **Currency and tax display.** `PUT /api/v1/revenue-cycle/pricing/settings` (currency code, symbol, decimals, tax label, default tax rate in basis points). Unset stays unset.

A service with no price is never given a number: its invoice line is stored at 0 and flagged `unpriced`, and the cashier prices it once (audited). Two clinics can price the same service differently; neither sees the other's list. A clinic can only do this if its tenant has the `api.revenue_cycle` flag ON.

### Statutory payroll parameters (platform admin, not a clinic price)
CNPS/IRPP rates, ceilings and brackets are law. They are rows in `platform.statutory_parameter_set`, each with an effective date. The platform admin adds a new set with `POST /api/v1/platform/control-plane/statutory-parameters` (`code`, `effectiveFrom`, `params`, `status`, `sourceNote`) and lists them with `GET`. A set is never edited: a correction is a new set with a later date. Payroll uses the set in force on the first day of the pay period and refuses to run if there is none. The shipped set is the ported TypeScript one, marked `unconfirmed`; a payroll expert must confirm it before real payroll (`docs/CLINICAL_REVIEW_TODO.md`).

### Not yet configurable (see `docs/PRICING_CONFIGURABILITY_AUDIT.md`, section E)
Clinic salary scales and per-employee pay records; platform per-module prices, add-ons, support tiers, metering rates, SMS pass-through, tax and currency with effective dates; convention-specific price lists; automatic tax on invoices.

## How a clinic sets its own salaries (D830-D839), in plain words

Flag `api.workforce` (default OFF). Nothing is pre-filled: no grade, salary, allowance or rate ships with the product.

1. **Grades (optional).** `PUT /api/v1/workforce/pay-scales/{gradeCode}` with `effectiveFrom` and `baseSalaryXaf` defines or re-prices a grade. A new amount is a new version; it applies to everyone on that grade from its date.
2. **Pay settings.** `PUT /api/v1/workforce/pay-period-settings`: pay day and a default payment method.
3. **Each employee.** `PUT /api/v1/workforce/pay-configurations/employees/{employeeId}`: `effectiveFrom`, then a grade and/or `baseSalaryXaf`, the allowances (on-call, clinical risk, transport/housing, other), bonus, fixed deductions and overtime rate per hour. Every save adds a version; history is never edited.
4. **In bulk.** `GET /pay-configurations/export`, edit the CSV, `POST /pay-configurations/import` with `dryRun: true` first (every bad row is listed with its reason), then the same file with `dryRun: false`. Re-importing the same file changes nothing.
5. **Check.** `GET /pay-configurations/readiness` lists the active employees that still have no pay configuration.
6. **Payslips** read the version in force on the first day of the month; with none (or no base salary) generation is refused (422). A payslip never changes after it is generated, and records which version and statutory set it used (`GET /payslips/{id}/pay-source`).

Roles: admin and the `hr_payroll` login role write; an employee reads only their own record (`GET /pay-configurations/me`, after an admin links their login). Bonus, other allowances, fixed deductions and overtime are stored and versioned but not yet part of the payslip calculation (D838).
