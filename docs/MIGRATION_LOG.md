# Migration log

| Item | Branch | PR | Status | Blockers |
|---|---|---|---|---|
| 1 Platform kernel + RLS | agent/01-platform-kernel | draft | done, mvn verify green (27 tests) | none |
| 2 Security (Keycloak RS, step-up MFA, prod guard, realm config) | agent/02-security | draft | done, mvn verify green | none |
| 3 Messaging + storage adapters | agent/03-messaging-storage | draft | done; Pub/Sub + GCS adapters compiled, not integration-tested (no emulator/Docker) | see BLOCKERS |
| 4 Terraform (write-only) | agent/04-terraform | draft | written, unvalidated | see BLOCKERS |
| 5a Firestore patients facility isolation | agent/05a-firestore-rules | draft | done (text-level tests only) | see D8 |
| 5b Remove hard-coded admin email | agent/05b-remove-admin-email | draft | done | owner must set saas_admin claim first (D9) |
| 6 Characterization tests | agent/06-characterization | draft | done (14 new tests; server.ts covered by existing serverApi.test.ts 12 tests) | quirks in CLINICAL_REVIEW_TODO |
| 7 Sync protocol (AWAITING APPROVAL) + /api/v1/sync behind flag | agent/07-sync | draft | done, flag default off, 6 tests on real PG | design needs approval |
| 8 OpenAPI 3.1 + events (15 modules) + generated TS client | agent/08-openapi | draft | done; redocly lint 0 errors/51 warnings; 4 contract tests | field schemas minimal placeholders |
| 9 Research + AI (partial) | agent/09-research-ai | draft | policy, pseudonyms, scrubber parity, AI audit/flag, tables done; REST export endpoints + GenAI adapter blocked | see BLOCKERS |
| 10.0 Shared document store, generator, TS client, migration script | agent/10-domain-modules | draft | done, mvn verify green (DomainModulesTest) | D13 |
| 10.1 patient_access | agent/10-01-patient_access | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.2 outpatient_clinical | agent/10-02-outpatient_clinical | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.3 orders_medication | agent/10-03-orders_medication | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.4 diagnostics | agent/10-04-diagnostics | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.5 revenue_cycle | agent/10-05-revenue_cycle | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.6 inpatient_acute | agent/10-06-inpatient_acute | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.7 specialties | agent/10-07-specialties | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.8 public_health | agent/10-08-public_health | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.9 patient_engagement | agent/10-09-patient_engagement | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.10 hospital_operations | agent/10-10-hospital_operations | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.11 workforce | agent/10-11-workforce | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.12 governance | agent/10-12-governance | draft | generated flag-gated CRUD + RLS table(s); verify green; typed model pending | CLINICAL_REVIEW_TODO |
| 10.13 analytics_ai | agent/10-13-analytics_ai | draft | REST endpoints for scrub-requests and ai-decisions; flag-gated; verify green | GenAI HTTP client adapter needed |

| Task 0 / 6a | firestore + auth | agent/task0-6a-patients-facility-isolation | [#26](https://github.com/exerateanalytical/mobileclinic/pull/26) | closed (subsumed by #29) | supersedes Firestore part of #6 | ALLOW_HEADER_AUTH hardening not in main |
| Task 0 / 7a | firestore | agent/task0-7a-remove-admin-email | [#27](https://github.com/exerateanalytical/mobileclinic/pull/27) | closed (subsumed by #29) | supersedes #7 | saas_admin claim must be set BEFORE deploying rules |
| Pass 2 | docs/inventory | agent/pass2-functional-inventory | (this PR) | draft | - | see D16 limits |
| 3A-1a patient_access (typed patient aggregate) | agent/3a-01-patient-access | draft | typed schema V2100, domain, service, JDBC repo, 15 tests; mvn verify green (62 tests) | supersedes the patients part of #13; remaining: policies/verifications (3A-1b), REST+OpenAPI+client+sync+data migration+frontend flag (3A-1c) |
| Task lockfile | agent/task-lockfile-fix | [#30](https://github.com/exerateanalytical/mobileclinic/pull/30) | draft | npm ci fixed (esbuild ^0.28) | owner review |
| 3A-1b patient_access (insurance policies + verification log) | agent/3a-02-insurance-policies | draft (stacked on 3A-1a) | V2200, domain, service, eligibility port, 9 tests | needs insurer adapters (BLOCKERS) |
| 3A-1c patient_access REST layer (typed API, OpenAPI, TS client, contract test) | agent/3a-03-patient-access-api | draft (stacked on 3A-1b) | 13 typed operations, Idempotency-Key, RFC 9457, flag api.patient_access; mvn verify green (87 tests) | remaining for patient_access: sync handlers, data migration + counts/checksums, frontend flag wiring (3A-1d) |
| Specs | agent/3a-03-patient-access-api | (same PR) | docs/specs: stack + API-as-a-product + gap analysis; Pass 7 plan | owner confirmations in DECISIONS_LOG D26 |
| 3A-1d patient_access sync handlers | agent/3a-04-patient-access-sync | draft (stacked on 3A-1c) | EntitySyncHandler SPI + 3 handlers + 8 tests; mvn verify green (95) | remaining for patient_access: data migration with counts/checksums, frontend flag wiring (3A-1e) |
| 3A-1e patient_access data migration + typed TS client | agent/3a-05-patient-access-migration | draft (stacked on 3A-1d) | MigrationService + V2300 + endpoint, 9 tests (+1 HTTP); TS client `patientAccessApi.ts` + 7 vitest; mvn verify green (105), vitest 145/145 | patient_access backend COMPLETE except: appointments (checklist 2; no TS logic beyond bookings), duplicate detection/merge (never existed); screens switch = Pass 4 |
| 3A-2a outpatient_clinical clinical rules (triage BR-001, CDS BR-002) + NEWS2 BR-003 | agent/3a-06-clinical-rules-parity | draft | pure domain ports + 7,700 golden vectors from the real TS code; mvn verify green (109), vitest 147/147 | CLINICAL-RISK: owner clinical sign-off pending; remaining outpatient_clinical: preconsults/vitals/encounters/follow-ups/clinician inbox persistence + side effects (BR-005/006/014) |
| 3A-2b outpatient_clinical persistence + API (triage queue, encounters, follow-ups) | agent/3a-07-outpatient-persistence | draft (stacked on #36) | V3100, services, JDBC, REST+OpenAPI (10 ops), ModuleBoundariesTest; mvn verify green (129), vitest 147/147 | CLINICAL-RISK; remaining: sync handlers + data migration (3A-2c), clinician inbox (wave2), remote-consult requests; stock deduction consumer = orders_medication |
| 3A-3a orders_medication pharmacy stock (ledger, encounter.recorded consumer, shortfalls, REST) | agent/3a-08-pharmacy-stock | draft (stacked on #37) | V4100, OutboxReader port, consumer, 9 service tests + 2 HTTP; mvn verify green (140), vitest 147/147 | needs tenant enumeration to schedule the consumer; remaining orders_medication: prescriptions/orders, dosing BR-008/009 parity, interaction/allergy placeholders, sync + migration |
| 3A-3b orders_medication dosing rules (BR-008) with golden parity | agent/3a-09-dosing-parity | draft (stacked on #38) | dosing.ts extracted verbatim from the component; 5,400 golden vectors; Java port exact; mvn verify green (143), vitest 149/149 | CLINICAL-RISK: sign-off pending; remaining orders_medication: prescriptions/orders typed model, BR-009 dose calculator, prescribing guard (needs clinical spec), sync + migration |
| 3B-1 diagnostics lab orders + radiology (typed, REST, OpenAPI) | agent/3b-01-diagnostics | draft (stacked on #39) | V5100, services, JDBC, 10 ops, 10 service + 4 HTTP + 1 contract tests; vitest 149/149, tsc clean | CLINICAL-RISK |
| 3B-2 inpatient_acute wards/beds/admissions/nursing notes (typed, REST, OpenAPI) | agent/3b-02-inpatient | draft (stacked on #40) | V6100, service, JDBC, 11 ops, 6 service + 2 HTTP + 1 contract tests; vitest 149/149, tsc clean | CLINICAL-RISK |
| 3A-2c outpatient offline sync (preconsult, encounter, follow_up) + 201 fixes | agent/3a-11-outpatient-sync | draft (stacked on #41) | CallerTransaction, 3 handlers, 4 sync tests; diagnostics/inpatient creates now 201 | CLINICAL-RISK |
| 3C-1 revenue_cycle invoices + payments (typed, REST, OpenAPI) | agent/3c-01-revenue-cycle | draft (stacked on #42) | V10100, BillingService, JDBC, 7 ops, 8 service (incl. concurrent payments) + 2 HTTP + 1 contract tests; vitest 149/149, tsc clean | CLINICAL-RISK (billing) |
| 3C-2 specialties (pregnancy, HIV) + public_health alerts (typed, REST, OpenAPI) | agent/3c-02-specialties | draft (stacked on #43) | V7100, V8100, 2 services, 9 ops, 5 service/HTTP + 1 contract tests; vitest 149/149, tsc clean | CLINICAL-RISK (confidential) |
| 3E-1 workforce payroll calculation (BR-017) with golden parity | agent/3d-01-patient-engagement (carries it) | pending PR | CameroonPayroll + 4,249 vectors from real TS; 2 mutants killed; D37 correction | FINANCE-RISK |
| 3C-3 revenue_cycle conventions, letters of guarantee (PEC), cashier shifts | agent/3c-03-pec-cashier | draft (stacked on #45) | V10200, CashService, JDBC, 11 ops, 5 service tests (shift attribution, ledger, RLS); vitest 150/150 | CLINICAL-RISK (billing) |
| 3D-1 patient_engagement chat, notification templates, dispatch log (renderer parity) | agent/3d-01-patient-engagement | PR to open | V9100, 1,020 golden vectors, EngagementService, 8 ops; queued not delivered | PATIENT-FACING TEXT |
| 3F-1 governance forms/terminology/rules/change requests | agent/3f-01-governance-forms | PR to open | V15100, 19 ops, SHA-256 sealed submissions, immutable versions, 12 tests; vitest 150/150 | CLINICAL FORMS + GOVERNANCE |
| 3E-2 workforce staff records + payslips (persisted statutory calc, approval path) | agent/3e-02-staff-payslips | PR to open | V12100, 11 ops, payslip == ported rule, frozen amounts, 7 tests; vitest 150/150 | PERSONAL DATA + FINANCE |
| 3G-1 hospital_operations resources + bookings (no double booking) | agent/3g-01-hospital-operations | PR to open | V11100, 8 ops, row-locked bookings (4-thread test), 7 tests; vitest 150/150 | OPERATIONS |
| 4D-1 typed frontend clients (11 modules) + `GET /api/v1/platform/api-flags` + `useApiFlag` + patients DataSource switch (flag default OFF) | agent/4d-frontend-clients | draft PR | done; clients 1 file each + shared apiCommon, 13 new vitest files, 3 Java tests; mvn verify green | token bridge + facility id (D62) |
| 5E-1 outpatient frontend switch (triage queue, encounter, follow-ups, bulk) behind api.outpatient_clinical, default OFF | agent/5e-outpatient-switch | draft PR | D85-D89; 15 vitest (OFF / ON / write error) |
