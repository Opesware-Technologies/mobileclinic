# Commercial configuration compliance (W5, D1075)

Policy: no price, tariff, bed-day rate, tax, discount, salary, fee, conversion, trial length, grace period, plan count, billing cycle, entitlement or usage limit is a compiled or seeded business constant. Absent = UNCONFIGURED. Audit date 2026-11-15, main at 06846ae.

| # | Where | Constant | Fix | PR |
|---|---|---|---|---|
| 1 | `platform/V1791__pricing_config.sql` `cp_pricing_settings` | price band 5000..55000 XAF seeded and as column DEFAULT | V36600 drops defaults, NULLs the untouched seed (`updated_by IS NULL`); admin-set values kept | PR1 |
| 2 | same | `trial_months` DEFAULT 3 | same; no trial end invented when unconfigured | PR1 |
| 3 | same | quarterly/annual discount DEFAULT 0 | NULL = UNCONFIGURED, none applied, flagged in preview and settings read | PR1 |
| 4 | `ControlPlaneService.toProvision` | billing cycle defaulted to MONTHLY | required, 400 when absent | PR1 |
| 5 | `TenantOnboardingWizard.tsx` | `billingCycle: 'monthly'` preselected; band/trial shown as numbers | blank choice; shows UNCONFIGURED | PR1 |
| 6 | `PlatformPricing.tsx` | settings always sent as numbers | empty stays UNCONFIGURED | PR1 |
| 7 | `ApiKeyProperties` | 60/600 per minute, 90/365 day lifetime, 7/30 day overlap compiled | moved to `application.yml` `opes.api-keys.*`, labelled placeholders (non-monetary safety defaults) | PR1 |
| 8 | `V1070` `cp_plans` | five named plans seeded (no prices, no limits) | names only, no amount; plan count stays data (plans are rows). Entitlement limits are NULL (unlimited) until configured | none needed |
| 9 | grace period | only in docs as an example figure; no code constant exists | `platform.cp_contract_terms` (billing cycle, grace period, post-grace action; maker-checker, empty until configured), D1104 | PR2c |
| 10 | platform tax, currency | `cp_price_item` rows, no seed; currency CHECK `= 'XAF'` on subscriptions and gateways | tax and amounts are catalogue data. The XAF-only CHECK is a single-currency platform safety limit; multi-currency needs an owner decision | open |
| 11 | `revenue_cycle` `pricing_settings` (V34601) | nothing seeded; tenant row null | compliant | none |
| 12 | `AuthRateLimitProperties` | 20/5 failures per 300 s | security control, not a plan limit; stays in code | none |
| 13 | React `src/db/initialHospitalData.ts`, `enterpriseFacilityData.ts`, `wave1SeedData.ts`, `SaasProgressAuditor.tsx` (375000 MRR fallback), `PaymentGatewayManager.tsx` (test amounts), `PharmacyDataEngineView.tsx`, `InsuranceVerifier.tsx` | sample invoice lines, demo prices, test amounts | sandbox/demo seed data only; must stay clearly marked sample data and never reach a real tenant. Follow-up: mark with a `SAMPLE_` prefix and gate behind the demo seeder | follow-up |
| 14 | workforce salary configuration | pay as data (D830-D839); changes applied directly | scales and employee pay configurations are maker-checker; a payslip reads and the database accepts only approved versions (D1090-D1095, V36620) | PR2b |
| 15 | clinic invoice tax/discount | `default_tax_rate_bp` is tenant data; no snapshot of applied rates on finalised invoices | clinic tariffs are maker-checker (draft, a different admin approves, retire); `invoice.pricing_snapshot` is written by the database when an invoice is paid or void and is immutable (D1080-D1089, V36602) | PR2a |
| 16 | platform catalogue prices, tenant overrides, plan fees | written directly by one platform admin | proposals approved by a different platform admin; the direct writer functions are revoked from the application role (D1100-D1102, V36640) | PR2c |
| 17 | trial eligibility, dates, duration, credit, conversion terms | no home (only `trial_months` in pricing settings) | `platform.cp_trial_campaign`, per campaign or clinic, maker-checker, empty until configured (D1103) | PR2c |
