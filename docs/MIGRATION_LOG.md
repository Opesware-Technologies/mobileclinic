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
