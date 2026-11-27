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

## Nurse shift (`e2e-browser/nurse.spec.mjs`, NURSE_ACCOUNT_AUDIT fixes)
Signed in as `triage_nurse` (the harness opens the app root for role-only accounts, so the nurse lands on her own dashboard).
| # | Flags | Proves |
|---|---|---|
| N1 | none (device only) | lands on My dashboard; menu has Triage and vitals and Wards but no Clinical intake / Admission desk / flag-gated screens (sidebar and top bar); `/intake` shows Not authorised; walk-in registered, triage with RR, SpO2, ACVPU, oxygen gives NEWS2 5 (medium); confirmation says where the patient went; Re-triage row in the queue; "Triaged today" tile +1; no request but api-flags |
| N2 | outpatient_clinical + patient_access + hospital_operations | triage desk: nurse may act (check-in POST with Idempotency-Key, Mark done), "Start triage" opens triage with the patient selected; save POSTs `/nursing/preconsults` (never `/preconsults`) with Idempotency-Key, vitals and observations; server acuity and NEWS2 shown; walk-in registration POSTs `/patient-access/patients` |
| N3 | inpatient_acute + patient_access | ward board from server beds/admissions; no Admit / Discharge / Mark clean / Consult for a nurse; round form starts empty; NEWS2 12 emergency banner, server evaluation, nursing-note POST with the signed-in author; transfer POST with If-Match and Idempotency-Key |
| N4 | emar + inpatient_acute (French UI) | medication rounds show patient names and bed; safety-check GET before administer; high-alert dose blocked until witness POST, `witnessToken` sent, never `secondCheckerId`, PIN not stored; not given with the translated reason "Refus du patient" |
| N5 | mobile_practitioner + patient_access | notifications bell unread badge, mark as read with If-Match; incoming SBAR handover acknowledged with If-Match; new handover POST with Idempotency-Key |
| N6 | workforce | My shifts: today's shift, clock-in POST with If-Match and Idempotency-Key |
| N7 | outpatient_clinical | dashboard "Waiting for triage" KPI equals the "Patients waiting triage" widget (one source) |
| N8 | hospital_operations + emar + inpatient_acute, 390x844 | phone top bar controls fit and do not overlap; bottom bar Home / Queue / Vitals / Wards / Meds / Menu; no horizontal scroll |

Smoke scenarios 7 and 8 were updated with these fixes: admit is clinician-only on the server, so scenario 7 signs in as a clinician and picks the patient and diagnosis (no defaults); triage duration is required (no invented default), so scenario 8 fills it.

## Doctor day (`e2e-browser/doctor.spec.mjs`, CLINICIAN_ACCOUNT_AUDIT fixes)
Signed in as `clinician` (demo doctor profile). Screens are opened by URL path, except in D7 where the language must survive (it is not kept across a reload).
| # | Flags | Proves |
|---|---|---|
| D1 | none (device only) | doctor dashboard loads; consultation of a seeded triaged patient: complaint starts from the triage reason, exam notes and diagnosis start empty; saving without them is refused and names the three fields; ICD-10 picker fills `I10 — …`; amoxicillin for a penicillin-allergic patient shows the allergy conflict and blocks signing until an override reason is typed (stored with the encounter); slip shows the facility letterhead, never "Mobile Medical Van"; no request but api-flags |
| D2 | outpatient_clinical + orders_medication + hospital_operations + patient_access | doctor queue "Mark done" asks for confirmation before POST `/worklist-items/{id}/complete`; "Open consultation" opens the consultation with that patient; Request admission POSTs `/hospital-operations/admission-requests` (Idempotency-Key, patientId, provisionalDiagnosis, wardCategory); encounter POST carries `primaryDiagnosis` `J18.9 — …` from the picker and no prescriptions; server medication-safety check (ATC coded) before the encounter, encounter before the prescription order (licence, signature, Idempotency-Key) |
| D3 | inpatient_acute + hospital_operations + mobile_practitioner + emar | admission request row → Assign bed and admit POSTs `/worklist-items/{id}/bed-assignment` and the bed fills; Doctor’s review writes a SOAP `ward_round` progress note (Idempotency-Key) and signs it (If-Match); with GET `/census` answering a real census body, Discharge opens the structured discharge, refuses empty sections and POSTs `structured-discharge` with If-Match = admission version (never the plain discharge); eMAR order TDS × 2 days POSTs 6 `scheduledTimes` 8 h apart from the first dose |
| D4 | emergency + theatre + patient_access + hospital_operations | ED: new visit POST (patient from the registry, arrival mode, complaint, assigned to me), triage colour PUT (If-Match), assign PUT, next step transition (If-Match), disposition "admit" transition then the admission request dialog opens; theatre: book a case POST (Idempotency-Key), next step to pre_op (If-Match), outcome "ward" for a case in recovery |
| D5 | diagnostics + mobile_practitioner | dashboard "Critical results to acknowledge" lists the critical result; lab screen acknowledges it (If-Match = order version from the loop, Idempotency-Key) and shows who acknowledged; radiology "Sign final report" POSTs `final-report` with If-Match = study version (not the plain report) |
| D6 | patient_access + neonatal + orders_medication + immunisation_cold_chain | Paediatrics: child picker lists children only; no measured weight → no dose (server button disabled); growth measurement → three server z-scores then a `growth_curve` form record; server `paediatric-doses` called with the measured weight and the typed mg/kg; due vaccines from the server; IMCI cough + fast breathing at 38 months → yellow "Pneumonia", saved as `imci_sick_child` |
| D7 | inpatient_acute + mobile_practitioner + hospital_operations (French UI) | ward doctor buttons, admission requests and the doctor’s review are in French, empty review refused in French; bed controls OFF (403 FEATURE_NOT_ENABLED on `/census`) raises no "access refused" banner; consultation labels and the required-fields refusal are in French, no "van" text |
| D8 | none (device only) | programmes, patient directory, follow-ups, telehealth, templates and messaging open for a doctor with no page error, no demo clinical values and no API request |

Defects found by this suite (fixed with it): the admission request dialog opened behind the consultation modal (rendered before it in the DOM, same z-index); a tenant gate that is OFF (403 FEATURE_NOT_ENABLED, e.g. the ward's bed-controls probe) showed the global "your role does not allow this action" banner to every ward user; the prescription field was labelled "Select from Van Inventory".
