# Production readiness, group G1 (modules 2, 3, 7, 8, 9, 10, 19, 21, 23)

Re-audit of `docs/CHECKLIST_GAP_REPORT.md` rows against origin/main (Java packages, Flyway folders, controllers, tests) and the TypeScript (`src/db/*`, `src/components/*`, `src/lib/*`). Wording: MIGRATE = exact port of existing TypeScript behaviour; BUILD = greenfield from the blueprint (no TypeScript exists). Nothing clinical, financial or legal is invented: BUILD items are limited to typed records, catalogues, worklists and events, with configurable empty placeholders listed in `docs/CLINICAL_REVIEW_TODO.md`.

Status: audit and plan only (decision D900). No code changed in this PR. Flyway range reserved: V35000 to V35199 (unused on origin/main at time of writing; latest version in the tree is V34800).

Evidence method: file listing and grep of `src/main/java`, `src/main/resources/db/migration/*`, `src/test/java` and the TypeScript sources. "Done" means the artefact exists; the test suite was not re-run for this audit. Items marked "not re-verified" were not traced endpoint by endpoint.

## Module 2, Scheduling & Appointments
- Done (Java): resource bookings with no double booking (`hospital_operations`, V11100, `OperationsServiceTest`); generic `patient_access` `AppointmentsController` (JSON scaffold).
- TypeScript with no Java home: none found (appointments in TS are seed data only).
- BUILD: typed patient appointment (provider, room, visit-type catalogue, status flow only as the blueprint states), recurring visits, waitlist, overbooking limit as a clinic setting (UNSET by default), reminders via the outbox.

## Module 3, Queue & Patient Flow
- Done: pre-consult queue typed (`outpatient_clinical`, V3100); queue closes on encounter save (D31); desk queues (`DeskQueue.tsx`) served by the workflow engine (not re-verified endpoint by endpoint).
- TypeScript with no Java home: none identified.
- BUILD: ticket/token, check-in/check-out timestamps, derived wait time, service-point location trail. Wait-time targets are clinic settings, UNSET by default. Display screen and kiosk are frontend (out of scope this round).

## Module 7, Referral & Care Coordination
- Done: follow-ups (status machine, campaigns, notes); remote consults BR-014 (module 47).
- TypeScript with no Java home: none (TS referral content is template text only: `lab_referral`, `counter_referral`).
- BUILD: external physician directory, referral and counter-referral records linked to the sending facility, closed-loop tracking through the outbox. Statuses only as the blueprint states; letter wording is legal/clinical text, placeholder.

## Module 8, CPOE
- Done: `orders-medication/medication-orders` is the generic endpoint (V4000); stock and dispensing typed (V4100).
- TypeScript with no Java home: none (no order-entry logic in TS besides prescriptions in encounters).
- BUILD: empty order-set catalogue (clinic authored), verbal/telephone order co-sign record. Order-set contents are clinical: never seeded.

## Module 9, E-Prescribing & Medication Management
- Done and MIGRATED: BR-008 dosing (`DosingSuggestions`, `DosingParityTest`); BR-009 paediatric dose (`PediatricDose`, golden test `src/lib/pediatricDose.golden.test.ts`), so the gap-report row is stale; prescribing guard; stock and dispensing.
- Open: standalone prescription aggregate (deferred, D35, `docs/PRESCRIPTIONS_DECISION.md`); `orders-medication/prescriptions` is still generic.
- BUILD: medication reconciliation record, refill/renewal worklist. Controlled-substance policy, PDMP and 2FA rules are legal/clinical: placeholders.

## Module 10, Clinical Decision Support
- Done and MIGRATED: BR-002 vitals CDS (`ClinicalDecisionSupport`, `decision-support/alerts`), BR-003 NEWS2, BR-008/BR-009.
- Open: none in TS. Drug-drug, drug-allergy, drug-condition rules and critical-value thresholds do not exist in TS and must not be invented; BUILD only an empty clinic-configurable rule catalogue with UNSET thresholds.

## Module 19, Nursing Station & eMAR
- Done: nursing notes typed (`inpatient_acute`); NEWS2.
- TypeScript with no Java home: none (eMAR is not in TS).
- BUILD: medication administration record (given/held/refused, actor, time, linked order), intake/output entries, care plan and SBAR handover as typed text records. Braden, Morse and pain scoring tables are clinical: placeholders.

## Module 21, Critical Care & Tele-ICU
- Done: NEWS2; `icu_flowsheet` table and API (V6250, `IcuFlowsheetsController`, `IcuFlowsheetTest`), so the TS `icuNicuFlowsheets` seed entity has a Java home.
- Open: no TS logic. SOFA, APACHE II, sedation and delirium scores are clinical formulas absent from TS: not built, listed in CLINICAL_REVIEW_TODO.

## Module 23, Maternity, Obstetrics & Gynaecology
- Done: pregnancy records (`specialties`, V7100, `ProgramsAndAlertsTest`).
- TypeScript with no Java home: none beyond pregnancy seed data.
- BUILD: antenatal visit, labour/delivery event log, postnatal and PMTCT typed records. Partograph alert lines, ANC schedule and thresholds are clinical: placeholders.

## Plan and honest status
1. This PR: audit, D900, CLINICAL_REVIEW_TODO placeholders, migration log row.
2. Proposed PRs, at most 3 modules each (`agent/16-g1-<name>`): (a) 2+3, (b) 7+23, (c) 8+9+10, (d) 19+21. Each needs: migration in V35000-V35199, role checks before body validation, authz-matrix additions, typed OpenAPI generator functions, RLS and workflow tests, e2e test, docs.
3. Not started: every BUILD item above. No code changed, so the Maven/tsc/vitest gate was not run.
