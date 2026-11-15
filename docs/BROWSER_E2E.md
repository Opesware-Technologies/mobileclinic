# Browser smoke tests (D270-D272)

`npm run e2e:browser` runs a small Chromium suite in `e2e-browser/` with Node's built-in test runner and the pre-installed `playwright` library. It is **not** part of `npx vitest run` (vitest only includes `src/**`) and needs no `playwright install`.

## How it works
- `e2e-browser/harness.mjs` starts the Vite dev server (port 5179, override with `E2E_PORT`) with `VITE_OPES_API_BASE_URL=http://mock-api.test`, so the app's typed client is configured exactly as in production.
- That origin is answered **in-process** by Playwright request routing (`mockApi(flags, routes)`): per-scenario `api.<module>` flags, synthetic data only, contract-valid responses, CORS + preflight handled. Every other non-localhost request (Firebase, fonts, CDNs) is aborted, so nothing leaves the machine.
- Login goes through the real login screen (demo profiles), then the page reloads to pick up the stored session.
- No sleeps: every step waits on a locator, a request (`page.waitForRequest`) or a page condition.
- Screenshots are written only on failure, to `e2e-browser/artifacts/<scenario>.png` (git-ignored).

## Scenarios (one module flag ON at a time)
| # | Flags | Proves |
|---|---|---|
| 1 | none (all OFF) | offline registration still works and the new patient is listed; no patient API call |
| 2 | patient_access | directory list from the API; registration POST with Idempotency-Key |
| 3 | keys | API key shown once; absent from local/session storage and from the page after the dialog closes |
| 4 | patient_access | data import: real run disabled until a dry run on exactly this data; editing invalidates it; rejection reason shown |
| 5 | patient_access (401) | global signed-out banner |
| 6 | revenue_cycle | invoice created on the server (Idempotency-Key); overpayment refused visibly |
| 7 | inpatient_acute | admit to a server bed and discharge through the API; no auto-billing call |
| 8 | outpatient_clinical | triage then encounter, both POSTed with Idempotency-Keys |
| 9 | hospital_operations + revenue_cycle | pharmacy desk: dispense POST once, stock shortfall shown honestly; cashier desk flags the unpriced line (D730-D749) |

## Defects found by the suite (fixed in the same PR)
- The four admin screens added in 7B-7E (API Keys & Webhooks, Go-live Status, Research De-identified Exports, Legacy Data Import) had been added to the **clinician** sidebar instead of the admin / SaaS-admin sidebars (D271).
- The revenue receipt close button had no accessible name (now `aria-label="Close receipt"`).

## Running
```
npm run e2e:browser
```
Typical run: ~25 s for 9 scenarios.
Typical run: ~25 s for 8 scenarios.

## Added in 12A (D710-D714)
| # | Flags | Proves |
|---|---|---|
| 9 | platform_admin (saas user) | onboarding wizard: price band from pricing-settings, fee outside the band stopped before any request, provision with Idempotency-Key, plan entitlements become one PUT per module, first-admin 409 shown, invoice preview; nothing in browser storage |
| 10 | none (admin user, kernel routes) | user memberships: role-gap warning visible, create, suspend sends the membership version, stale-version 409 shown and not retried |

The facility selector (build flag `VITE_OPES_FACILITY_SELECTOR=on`) and the sync review queue are covered by vitest (`FacilitySelector.test.tsx`, `SyncReviewQueue.test.tsx`), not by the browser suite.

## Added in 12c (D780-D789)
| # | Flags | Proves |
|---|---|---|
| 12 | medical_waste ON, mortuary OFF (admin) | "More modules" lists only the ON module; create a record with a typed field (Idempotency-Key), move to the next flow state, read the history; no request to the OFF module |

## Added in 12d (D800-D819)
| # | Flags | Proves |
|---|---|---|
| 13 | theatre ON, emergency OFF, patient_access ON (clinician) | "Clinical modules" lists only the ON module; patient search with the typed patient client; create a theatre case (Idempotency-Key, patientId, answers); move to the next step with If-Match; no request to the OFF module |
