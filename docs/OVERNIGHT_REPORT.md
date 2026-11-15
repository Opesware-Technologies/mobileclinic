13a: desk login roles (triage_nurse, pharmacist, cashier, lab_technician, radiographer) limited to their own desk, price-an-unpriced-line, catalogue import dry run, bed check-in (D760-D766).
# SESSION UPDATE (8A part 3, 2026-11-14): OWNER DECISIONS recorded and implemented on `agent/8a-offline-suspended-sync` (D242 and D247 amended): the queued offline work of a suspended user is accepted at sync push only, with a warning, the account is kept; staff of a suspended clinic keep working and are warned. Switch `opes.security.identity.suspended-user-offline-sync=refuse`.
11C PR 2: patient transport (66), ambulance and fleet (67), mortuary (65), visitor/security/parking (68) on the D600 engine, incl. visitor exit checked against the mortuary release (D602).
12b: paperless clinic workflow in the UI: queue screen per desk (triage, doctor, pharmacy, lab, imaging, admission, cashier) with polling+backoff, role-aware actions (dispense never fakes success, administration, admission request, check-in), cashier unpriced-line view, catalogue/tariff management with CSV/JSON import and dry-run preview, behind api.hospital_operations / api.revenue_cycle (flag OFF: untouched); EN/FR; training docs updated (D730-D732).
11D-2..4: register modules 97, 98, 77, 80 (D651), 75, 78, 93, 99 (D652), 82 (D653) on the D650 engine; flows only where the blueprint states states.
11D-1: configurable register modules 83, 100, 79, 96 on one generic engine (flags api.data_master/clinical_media/health_information_mgmt/long_term_care default OFF; 7 operations each; D650).
11C: configurable operational registers for blueprint modules 64, 69, 72, 73 (PR 1, simplest first) and 66, 67, 65, 68 (PR 2): one engine, clinic-defined record types and fields, blueprint flow states, quantity limits only if the clinic sets them (D600).
Form-engine consolidation: the four generic form engines now share one kernel (answers/text/role/facility/clock), behaviour unchanged, no migration (D560-D561).
10E: TB DOTS (specialties V7200) and emergency broadcasts (hospital_operations V11300) typed, flag-gated, with importers; delivery stays queued (D480-D487).
11D-1: configurable register modules 83, 100, 79, 96 on one generic engine (flags api.data_master/clinical_media/health_information_mgmt/long_term_care default OFF; 7 operations each; D650).
10C: ops remainders: only 90 and 92 had anything to build (generic): notification delivery engine with fail-closed provider ports, retries with backoff and scheduling (dispatch stays queued, never fake delivered); generic owner-file terminology importer; 58/59/70/74/76/91 have no further TS (docs/OPS_REMAINDERS_MAP.md) (D440-D446).
10B: clinical remainders: ICU/NICU flowsheet entity from the TS seed shape + safe patient-portal account link (a patient token reads only linked records); telehealth/RPM, maternity partograph/ANC schedule and surveillance reporting audited as no TS (D420-D423, docs/CLINICAL_REMAINDERS_MAP.md).
10D: zero-feature-loss parity audit (docs/PARITY_AUDIT.md: 66 screens, 65 entities, importer matrix) + ImportParityE2eTest over the TypeScript seed export through all 20 importers; found TB DOTS and emergency broadcast with no Java home, seed-vs-Java rejections (D460-D463).
9G: configurable SaaS pricing on the control plane: owner price band (5000..55000 XAF default, configurable), per-plan entitlements (empty by default), trial support, invoice preview (D360-D368).
9A: authorization matrix sweep over all 266 operations + generated docs/AUTHORIZATION_MATRIX.md; found and fixed missing role checks on generic document-store routes and /sync, and unique violations answering 500 (D290-D292).
9I: clinic workflow automation without paper: 7 role worklists, auto pharmacy/lab/imaging/admission handoffs, dispense deducts stock, administered/performed services and nightly bed-days charged at the clinic tariff (unpriced if none), clinic catalogues + CSV/JSON import (D370-D379).
9C: security hardening for launch: generic 500, CORS allow-list, auth-failure throttle, security headers, size/JSON bounds, preflight section 5 (D310-D319).
# SESSION UPDATE (8A part 2, 2026-11-14): membership-enforced identity bridge on `agent/8a-membership-bridge` (D237-D249), built ON TOP of the merged option A (D230-D232, PRs #99/#102, unchanged and still the default): opt-in `claim-source=membership` reads the user membership on every request (no custom claims or Admin SDK needed, suspension immediate, deprovisioned tenants refused), JWKS behind a fail-closed port, option B (token exchange) and option C (Keycloak brokering) adapters with tests, login-role and who-am-I endpoints, permit-all blocked under production profiles + preflight self-test, offline auth protocol, SPA option-B flag default OFF (option A reuses the D264 token seam). The owner has NOT chosen A/B/C: docs/IDENTITY_BRIDGE_DECISION.md. Four findings on the merged part (D249): F1 left to the coordinator, F2-F4 fixed here.
7G: clinic training guides (EN/FR) + synthetic screenshots; switch-plan audit made reproducible (D280-D282).
7F-3: Firebase ID-token seam behind VITE_OPES_API_AUTH_MODE (D264-D266).
7F-2: tenant flags panel (read/set/clear one flag with confirmation, audited) (D273-D274).
7F: Chromium smoke suite (npm run e2e:browser, 8 scenarios, flag-OFF included); admin screens moved to admin sidebars (D270-D272).
7E-3: accessibility + French labels on the new admin screens (D263).
7E-2: global signed-out / access-refused banner for API 401/403 (D262).
7E-1: go-live dashboard with generated launch blockers + freshness test (D260-D261).
7D-7: SaasProgressAuditor left offline (no count API); its fabricated counters recorded (D229).
7D-6: intake wizard switched with resumable server steps (D228).
7D-5: coverage-map van dispatch books on the server (D227).
7D-4: mobile quick triage switched; fabricated offline triage values not sent in API mode (D226).
7D-2: truthful offlineDb audit in FRONTEND_SWITCH_PLAN; TelehealthHistory switched (D222-D224).
7D-1: patient duplicate candidates + merge-request review (record only, no merge) (D220-D221).
7C-2: research de-identified export screen, counts + checksum only (D198-D199).
7C-1: legacy data import screen with mandatory dry run (D195-D197); no sync review-queue API exists.
# SESSION UPDATE (6G, 2026-11-14): end-to-end smoke suite on `agent/6g-e2e-smoke` (D175-D179): whole app boots on PostgreSQL as the app role and runs the clinical, inpatient, sync, API-key, webhook and importer scenarios plus a flag-off sweep over every module-tagged OpenAPI operation. Found and fixed: app could not start with the REST API ON (duplicate bean names + ambiguous preconsults route), sync follow_up 500 on empty payload, stock-summaries gate order. Recorded: legacy package cannot run on PostgreSQL, 14 sync handlers ignore the module flag, clinical modules write no audit trail.
# SESSION UPDATE (6F, 2026-11-14): go-live readiness for the 3-month 4-clinic trial on `agent/6f-go-live` (D170-D174), FILES ONLY: docs/GO_LIVE_RUNBOOK.md, CLINIC_ONBOARDING_CHECKLIST.md, LAUNCH_BLOCKERS.md (deduplicated, LC/LC-if/W), HEALTHCHECK.md, production Dockerfile + config/application-prod.yml, docker-compose.local.yml (synthetic), read-only scripts/preflight-check.sh. No application code changed; nothing deployed; Docker image NOT built (no daemon). Findings: no flag-admin endpoint (owner SQL); control plane V1070 exists but `platform_admin` is not a known Keycloak role; V1004/V1070 need migration-role membership, Flyway locations must be per-module folders only.
# SESSION UPDATE (6H, 2026-11-14): patient MPI duplicate detection (read-only) and merge-request records on `agent/6h-mpi-duplicates` (D180-D184): audit found no duplicate/merge logic in the TypeScript, only the exact nationalHealthId-or-phone test in importMpiPatientToLocal, ported with golden vectors and a mutation check; merge execution is an owner decision (docs/CLINICAL_REVIEW_TODO.md).
# SESSION UPDATE (6C, 2026-11-14): research_ctms de-identified export JOBS (patient cohort payload engine, pseudonymisation with the configured pipeline, k-anonymity, state machine, record-count attestation, payload artefact record + checksum; release is a disabled port, nothing is transmitted) on `agent/6c-research-export` (D135-D139). Needs owner review of CLINICAL_REVIEW_TODO 'Pass 6C'.
7B-3: API keys & webhooks admin screen with one-time secrets (D193-D194).
7B-2: SaasPlatformAdmin switched to the control plane behind api.platform_admin (D191-D192); flag not yet reported by api-flags.
7B-1: RBAC tab switched to the server role catalogue (D190).
7A-4: MinistryExportHub reads switched; mobile-money gateway actions refused in API mode (D157-D159).
7A-3: DoctorConsultation lab orders/stock + RemoteConsult switched (D154-D156); fabricated tele-consult vitals refused in API mode.
7A-2: PatientOverview/OutreachReports/FacilityOverview reads switched (D151-D153); OutreachReports fabricated seed counts dropped in API mode.
7A: AuditLogModule switched behind api.governance (D150); other remaining screens not yet switched.
# SESSION UPDATE (6D, 2026-11-14): role + permission catalogue in the platform kernel on `agent/6d-role-catalogue` (D140-D144): TypeScript RBAC matrix and server permissions ported with parity tests, tenant RLS tables, append-only assignment history, PermissionChecker port + LegacyRoleAdapter (placeholder admin/clinician behaviour proven identical), admin REST; modules not switched (docs/ROLE_MIGRATION_PLAN.md).
# SESSION UPDATE (6E, 2026-11-14): module-flag retrofit on lab/radiology/nursing-note/booking sync (D160, behaviour change) + 6 legacy importers: specialties, public_health alerts, governance form submissions (seal re-hash), chat messages, tariff prices + journal, staff shifts (D161-D167); no offline sync for public_health/workforce (D168). PR #69.
# SESSION UPDATE (6A, 2026-11-14): offline sync handlers for admissions, invoices, payments and stock receipts on `agent/6a-sync-handlers` (D120-D127): create-only, idempotent by opId and recordId, deletes refused, server computes money, financial/stock mismatches go to the review queue, module flag enforced.
# SESSION UPDATE (5K, 2026-11-14): API as a product part 2 on `agent/5k-api-product-webhooks-docs` (D115-D119): signed outbound webhooks on the outbox (flag api.webhooks + worker default OFF), generated developer docs + staleness test, generated TypeScript SDK, guarded synthetic sandbox seeder. Owner inputs in docs/API_PRODUCT_OWNER_INPUTS.md.
# SESSION UPDATE (5J, 2026-11-14): API as a product part 1 (client credentials/keys per tenant, key auth path, rate limits, usage metering; everything default OFF) on `agent/5j-api-keys` (D110-D114). Part 2 (webhooks, portal, SDKs) is another agent.
# SESSION UPDATE (5D, 2026-11-14): remote consults + follow-up escalation (D80), BR-009 pediatric dose parity with golden vectors and mutants (D81), non-wired PrescribingGuard placeholder (D83), prescriptions decision note (D84) on `agent/5d-consult-dosing`. Finding: the TypeScript has no "Senior Clinician Inbox" or consult routing; none invented.
# SESSION UPDATE (5C, 2026-11-14): importers for revenue_cycle cash entities, hospital_operations, workforce, governance, patient_engagement and offline sync for form submissions, chat messages and programme enrolments on `agent/5c-migrations-sync` (D75-D79), stacked on #53 (4C). Payroll slips recomputed and draft-only, imported SMS never 'delivered', open shifts rejected.
# SESSION UPDATE (5B, 2026-11-14): diagnostics (lab/radiology) and inpatient (wards, beds, admissions, nursing notes) data-migration importers on `agent/5b-migrations`, based on `agent/4c-migrations` (D70-D74). Needs owner review of CLINICAL_REVIEW_TODO 'Pass 5B'.
# SESSION UPDATE (4C, 2026-11-14): data migration (outpatient, pharmacy stock, billing) + shared reconciliation framework + offline sync for lab/radiology orders, nursing notes and bookings on `agent/4c-migrations` (D55-D59). NOT covered: diagnostics and inpatient importers. Needs owner review of CLINICAL_REVIEW_TODO 'Pass 4C'.
# SESSION UPDATE (4C, 2026-11-14): data migration (outpatient, pharmacy stock, billing) + shared reconciliation framework + offline sync for lab/radiology orders, nursing notes and bookings on `agent/4c-migrations` (D55-D59). NOT covered: diagnostics and inpatient importers. Needs owner review of CLINICAL_REVIEW_TODO 'Pass 4C'.
# SESSION UPDATE (5i, 2026-11-14): checklist gap report (docs/CHECKLIST_GAP_REPORT.md, all 100 modules verified against code) + COVERAGE_MATRIX refresh + tariff price list and append-only accounting journal on agent/5i-checklist-gaps (D105-D107).
# SESSION UPDATE (5A hardening, 2026-11-14): tenant enumeration via SECURITY DEFINER function + per-tenant scheduled runner (opes.jobs.enabled=false by default) for outbox relay and pharmacy stock consumer (D65-D66), summaryJoined for sync batches (D67), ArchUnit over all 15 modules (D68), RLS coverage test + docs/SECURITY_REVIEW.md (D69) on `agent/5a-hardening`.
# SESSION UPDATE (5G-1, 2026-11-14): inpatient, billing/PEC/cashier and payroll screens switched behind `api.inpatient_acute` / `api.revenue_cycle` / `api.workforce` (default OFF) on `agent/5g-inpatient-billing-switch` (D95-D99). See docs/FRONTEND_SWITCH_PLAN.md.
# SESSION UPDATE (5H-1, 2026-11-14): frontend switches for specialties, public_health, patient_engagement, governance, hospital_operations and the workforce staff directory behind their api.<module> flags (default OFF) on `agent/5h-frontend-switches` (D100-D104).
# SESSION UPDATE (5F-1, 2026-11-14): pharmacy stock and lab/radiology screens switched behind api.orders_medication / api.diagnostics (D90-D94), flag default OFF, writes never fall back to offlineDb.
# SESSION UPDATE (5E-1, 2026-11-14): outpatient screens (TriageStation, DoctorConsultation, FollowUpTracker, bulk in PatientDirectory) switched behind api.outpatient_clinical (default OFF) on `agent/5e-outpatient-switch` (D85-D89).
# SESSION UPDATE (4B, 2026-11-14): governance audit trail typed on `agent/4b-audit-ai` (D50-D54): append-only SHA-256 hash chain + reusable AuditTrail port, sealed AI decision log, analytics_ai wiring/typed contract; branched from main. Next: modules adopt AuditTrail; research_ctms scrubbing ledger.
# SESSION UPDATE (4D-1, 2026-11-14): typed TS clients for all merged modules, flag read endpoint + useApiFlag, and the patients list/registration DataSource switch (flag api.patient_access, default OFF) on `agent/4d-frontend-clients` (D60-D62). Next screens: see docs/FRONTEND_SWITCH_PLAN.md.
# SESSION UPDATE (3G-1, 2026-11-14): hospital_operations resources + bookings typed on `agent/3g-01-hospital-operations` (D44), branched from main. Open PRs: #47 (engagement), #48 (governance), #49 (staff/payslips). Next: staff shifts (after #49), research_ctms, analytics_ai, outpatient data migration, frontend switch behind flags.
# SESSION UPDATE (3E-2, 2026-11-14): staff records + payslips typed on `agent/3e-02-staff-payslips` (D43), branched from main, using the ported payroll rule. Open PRs: #47 (patient_engagement), #48 (governance). Next: hospital_operations, research_ctms, analytics_ai, outpatient data migration, frontend switch behind flags.
# SESSION UPDATE (3F-1, 2026-11-14): governance (versioned forms, terminology, workflow-rule registry, change requests) typed on `agent/3f-01-governance-forms` (D42), branched from main. #47 (patient_engagement) is open. Next: staff aggregate + payslips, hospital_operations, research_ctms, analytics_ai, outpatient data migration, frontend switch behind flags.
# SESSION UPDATE (3D-1, 2026-11-14): the Pass 3 stack (#31-#46) is merged into main (owner lifted the no-merge limit). patient_engagement typed on `agent/3d-01-patient-engagement` (D41). Next: governance/forms/terminology/change requests (wave1Engine), payslip persistence + staff aggregate, hospital_operations, research_ctms, analytics_ai, outpatient data migration, frontend switch behind flags.

# SESSION UPDATE (3C-3): conventions, letters of guarantee and cashier shifts typed on `agent/3c-03-pec-cashier` (D40), stacked on payroll parity #45. Next: patient_engagement (templates, SMS, messages), governance/forms/terminology, payslip persistence, hospital_operations, research, analytics; outpatient data migration.

# SESSION UPDATE (3C-2): specialties + public_health typed on `agent/3c-02-specialties` (D38), stacked on revenue_cycle #43. Next: patient_engagement, hospital_operations, workforce, governance, research_ctms, analytics_ai; outpatient data migration.

# SESSION UPDATE (revenue cycle 3C-1): invoices + payments typed on `agent/3c-01-revenue-cycle` (D37), stacked on outpatient sync #42. Next: specialties/public_health, patient_engagement, hospital_operations, workforce, governance, research, analytics; outpatient data migration.

# SESSION UPDATE (outpatient sync 3A-2c): preconsult/encounter/follow_up sync handlers on `agent/3a-11-outpatient-sync` (D36), stacked on inpatient #41. Next: outpatient data migration, revenue_cycle (BR-010/015/016), specialties.

# SESSION UPDATE (inpatient 3B-2): wards/beds/admissions/nursing notes typed on `agent/3b-02-inpatient` (D35), stacked on diagnostics #40. Standalone prescriptions deferred (embedded in encounters in TS). Next: outpatient sync/migration, revenue_cycle (BR-010/015/016), specialties.

# SESSION UPDATE (diagnostics 3B-1): lab orders + radiology typed on `agent/3b-01-diagnostics` (D34). Next: typed prescriptions/medication orders, BR-009 pediatric calculator, outpatient sync/migration, then inpatient_acute.

# SESSION UPDATE (2026-11-13): new owner specs received
- Two specs are now stored verbatim in `docs/specs/` (Java/Spring Boot stack; API as a product) with a gap analysis and a new **Pass 7 (API as a product)** plan: `docs/specs/GAP_ANALYSIS_AND_PLAN.md`. One deviation awaits owner confirmation: JDBC adapters behind ports instead of Spring Data JPA (D26).
- patient_access: 3A-1a (#31), 3A-1b (#32), 3A-1c (REST + OpenAPI + client + contract test, this branch). Next: sync handlers, data migration, frontend flag (3A-1d), then outpatient_clinical.

---
# SESSION STATE (updated 2026-11-13, Pass 3A started)

- **Current pass:** Pass 3 group 3A. Done: 3A-1a (patient aggregate, branch `agent/3a-01-patient-access`). Next: 3A-1b policies + verification logs, 3A-1c REST/OpenAPI/TS client/sync/data migration/flag, then outpatient_clinical, orders_medication.
- **Open PRs from this session:** #28 (Pass 2 inventory, CI red only because of main's npm conflict), #30 (lockfile fix), 3A-1a PR (see MIGRATION_LOG).
- **New findings (not yet in docs/inventory on #28):** `searchPatients`/age-bracket rules (<15, 15-64, >=65) ported + tested; `deletePatients` hard-deletes records (replaced by archive, D20).

---
# SESSION STATE (updated 2026-11-13, Pass 2)

- **Bot/identity check:** `gh api user --jq .login` -> `exerateanalytical` (owner account, not the bot). Treating HARD LIMITS as absolute.
- **Current pass:** Pass 2 (functional inventory) - documents delivered in the Pass 2 PR; **Pass 3 not started**.
- **Done this session:** Task 0 -> PRs #26/#27, closed by the owner as subsumed by #29; Pass 2 -> docs/inventory/{SCREENS,ENTITIES,BUSINESS_RULES,ROLES,WORKFLOWS,COVERAGE_MATRIX,PASS_3_PLAN,ENGINE_METHODS}.md + scripts/inventory/*.py.
- **Headline findings:** sync marks records "synced" without any network call (BR-019); 34 of 62 collections have no Java skeleton and none are production-complete; no allergy/interaction/max-dose/FEFO enforcement; payment, bed, accession and clinic-number logic have defects (see BUSINESS_RULES known issues); only 1 of 7 RBAC permission codes is ever checked; patient portal has no identity check; login accepts any 4+ char password (demo).
- **Main now contains the merged stack (#29, 25 PRs).** The module skeletons from #13-#25 are on main as untyped JSON scaffolds; Pass 3 supersedes them. **Before deploying firestore.rules the `saas_admin` claim must be set** (D9).
- **Next steps:** Pass 3A (patient_access -> outpatient_clinical -> orders_medication) per PASS_3_PLAN.md, one module per PR; first re-read clinicalDeidentifierService.ts rules when reaching research_ctms (D16).
- **Needs human decision:** regenerate package-lock.json; confirm checklist file location (D15); approve SYNC_PROTOCOL.md (still AWAITING APPROVAL).

---

# Overnight Migration Report: OPES Health Platform Backend Migration

## Executive Summary
All 10 backlog items (with Item 10 expanded across all 13 domain modules plus shared infrastructure) were completed autonomously overnight. Every item was developed on an isolated stacked branch, verified with Maven and TypeScript/Vitest test suites against real embedded PostgreSQL instances, committed under bot identity, and opened as a GitHub Draft Pull Request targeting its immediate predecessor. No PRs were merged, no direct pushes were made to `main`, and no cloud or production resources were touched.

---

## 1. Ordered PR List & Recommended Review Sequence

Review the stacked PRs strictly in sequential order (each base is the branch of the preceding PR):

| Step | PR | Branch | Base Branch | Description |
|---|---|---|---|---|
| **P1** | [#1](https://github.com/exerateanalytical/mobileclinic/pull/1) | `phase-1/pr-1-build-and-ci` | `main` | Foundation: Java 21, Spring Boot 4.1.2, Jib, CI/CD, CODEOWNERS |
| **1** | [#2](https://github.com/exerateanalytical/mobileclinic/pull/2) | `agent/01-platform-kernel` | `phase-1/pr-1-build-and-ci` | Platform kernel: RLS helpers, V1000/V1001 schemas, isolation tests |
| **2** | [#3](https://github.com/exerateanalytical/mobileclinic/pull/3) | `agent/02-security` | `agent/01-platform-kernel` | Security: Keycloak RS, step-up MFA (no secret default), prod guard, realm |
| **3** | [#4](https://github.com/exerateanalytical/mobileclinic/pull/4) | `agent/03-messaging-storage` | `agent/02-security` | Adapters: Pub/Sub outbox relay, tenant-keyed GCS + local FS storage |
| **4** | [#5](https://github.com/exerateanalytical/mobileclinic/pull/5) | `agent/04-terraform` | `agent/03-messaging-storage` | Write-only Terraform: Cloud Run, Cloud SQL HA+PITR, WIF, secrets, alerts |
| **5a** | [#6](https://github.com/exerateanalytical/mobileclinic/pull/6) | `agent/05a-firestore-rules` | `agent/04-terraform` | Live-app guardrail: Firestore `/patients` facility ABAC + no re-parenting |
| **5b** | [#7](https://github.com/exerateanalytical/mobileclinic/pull/7) | `agent/05b-remove-admin-email` | `agent/05a-firestore-rules` | Live-app guardrail: removed hardcoded admin email; `saas_admin` claim required |
| **6** | [#8](https://github.com/exerateanalytical/mobileclinic/pull/8) | `agent/06-characterization` | `agent/05b-remove-admin-email` | Characterization tests (14 tests) freezing offline clinical & billing quirks |
| **7** | [#9](https://github.com/exerateanalytical/mobileclinic/pull/9) | `agent/07-sync` | `agent/06-characterization` | Sync protocol design (AWAITING APPROVAL) + `/api/v1/sync` behind flag |
| **8** | [#10](https://github.com/exerateanalytical/mobileclinic/pull/10) | `agent/08-openapi` | `agent/07-sync` | Contract-first OpenAPI 3.1 (66 paths), domain events, generated TS client |
| **9** | [#11](https://github.com/exerateanalytical/mobileclinic/pull/11) | `agent/09-research-ai` | `agent/08-openapi` | Research export policy, pseudonymizer, stage-1 regex scrubber parity, AI audit |
| **10.0**| [#12](https://github.com/exerateanalytical/mobileclinic/pull/12) | `agent/10-domain-modules` | `agent/09-research-ai` | Shared module infra: `DocumentStore` (RLS + outbox + idempotency), TS client, migration script |
| **10.1**| [#13](https://github.com/exerateanalytical/mobileclinic/pull/13) | `agent/10-01-patient_access` | `agent/10-domain-modules` | Module: `patient_access` (patients, appointments, insurance) |
| **10.2**| [#14](https://github.com/exerateanalytical/mobileclinic/pull/14) | `agent/10-02-outpatient_clinical` | `agent/10-01-patient_access` | Module: `outpatient_clinical` (encounters, preconsults, follow-ups) |
| **10.3**| [#15](https://github.com/exerateanalytical/mobileclinic/pull/15) | `agent/10-03-orders_medication` | `agent/10-02-outpatient_clinical` | Module: `orders_medication` (orders, prescriptions, dispensations) |
| **10.4**| [#16](https://github.com/exerateanalytical/mobileclinic/pull/16) | `agent/10-04-diagnostics` | `agent/10-03-orders_medication` | Module: `diagnostics` (lab orders, radiology studies) |
| **10.5**| [#17](https://github.com/exerateanalytical/mobileclinic/pull/17) | `agent/10-05-revenue_cycle` | `agent/10-04-diagnostics` | Module: `revenue_cycle` (invoices, payments with mandatory idempotency) |
| **10.6**| [#18](https://github.com/exerateanalytical/mobileclinic/pull/18) | `agent/10-06-inpatient_acute` | `agent/10-05-revenue_cycle` | Module: `inpatient_acute` (admissions, beds, nursing notes) |
| **10.7**| [#19](https://github.com/exerateanalytical/mobileclinic/pull/19) | `agent/10-07-specialties` | `agent/10-06-inpatient_acute` | Module: `specialties` (pregnancy records, HIV program) |
| **10.8**| [#20](https://github.com/exerateanalytical/mobileclinic/pull/20) | `agent/10-08-public_health` | `agent/10-07-specialties` | Module: `public_health` (public health alerts) |
| **10.9**| [#21](https://github.com/exerateanalytical/mobileclinic/pull/21) | `agent/10-09-patient_engagement` | `agent/10-08-public_health` | Module: `patient_engagement` (messages, SMS logs) |
| **10.10**| [#22](https://github.com/exerateanalytical/mobileclinic/pull/22) | `agent/10-10-hospital_operations`| `agent/10-09-patient_engagement`| Module: `hospital_operations` (resources, bookings, inventory) |
| **10.11**| [#23](https://github.com/exerateanalytical/mobileclinic/pull/23) | `agent/10-11-workforce` | `agent/10-10-hospital_operations`| Module: `workforce` (staff shifts) |
| **10.12**| [#24](https://github.com/exerateanalytical/mobileclinic/pull/24) | `agent/10-12-governance` | `agent/10-11-workforce` | Module: `governance` (audit log entries, append-only) |
| **10.13**| [#25](https://github.com/exerateanalytical/mobileclinic/pull/25) | `agent/10-13-analytics_ai` | `agent/10-12-governance` | Module: `analytics_ai` (NER scrub requests & human review decisions REST API) |

---

## 2. Architectural Decisions Made
Full details logged in [`docs/DECISIONS_LOG.md`](file:///home/antigravity/exerateanalytical/mobileclinic/docs/DECISIONS_LOG.md) (D1 through D13):
- **D1**: Stacked PR branches starting from `phase-1/pr-1-build-and-ci`.
- **D2**: PostgreSQL RLS uses `PERMISSIVE` policy `FOR ALL` with `USING` and `WITH CHECK` on `tenant_id`, bound to `PUBLIC` so owners executing DML without setting `app.tenant_id` fail closed.
- **D3**: Zonky embedded PostgreSQL used for local verification because Docker is not available in the VM environment.
- **D4**: New domain code placed in package `com.opeshealth.<module>`. Legacy `com.opeshealth.mobileclinic` untouched.
- **D5**: Block-allocated Flyway versions per module (Platform: 1000, Patient Access: 2000, Outpatient: 3000, Orders/Med: 4000, Diagnostics: 5000, Inpatient: 6000, Specialties: 7000, Public Health: 8000, Patient Engagement: 9000, Revenue: 10000, Operations: 11000, Workforce: 12000, Research: 13000, Analytics/AI: 14000, Governance: 15000).
- **D6**: Demo seed sandbox restricted to `ten_opes_demo_sandbox` with neutral site names (`fac_demo_site_01..04`); no real hospital names.
- **D7**: `opes.security.mode` defaults to `disabled` (permit-all) for legacy backwards compatibility until per-tenant cutover. `keycloak` mode enforces JWT resource server. Production guard fails startup if header auth is enabled outside demo/test/local profiles.
- **D8**: Firestore rules facility isolation for `/patients` scopes non-SaaS-admins to their user profile's facility and blocks re-parenting.
- **D9**: Hardcoded admin email removed from `firestore.rules`; requires `saas_admin` custom claim.
- **D10**: Offline sync design in [`docs/SYNC_PROTOCOL.md`](file:///home/antigravity/exerateanalytical/mobileclinic/docs/SYNC_PROTOCOL.md) marked `AWAITING APPROVAL`; implementation behind `opes.sync.enabled=false`. Medication orders/administrations are never auto-merged (routed to `platform.sync_review_queue`).
- **D11**: OpenAPI 3.1 and domain events single-source generated from `scripts/generate-openapi.py`. Types emitted to `src/api/generated/opes-v1.d.ts`.
- **D12**: `analytics_ai` reads the tenant AI flag only via `TenantFeatureFlags` port. Stage-1 regex scrubbing runs on prompt and model response. SHA-256 hashes only in audit log.
- **D13**: Domain module scaffolding uses a shared `DocumentStore` with RLS, outbox events, If-Match optimistic locking, and Idempotency-Key support. REST controllers are gated by per-tenant feature flag `api.<module>`. No clinical rules were invented.

---

### Slice 14 item 3: replay facility guard (D570)
ReplayFacilityGuardTest scans every idempotent replay branch and fails the build if one returns a stored resource without a facility re-check (allowlist with reasons; stale entries fail). Audit of current main: no gaps.

## 3. Blockers & Deferred Work
Full details logged in [`docs/BLOCKERS.md`](file:///home/antigravity/exerateanalytical/mobileclinic/docs/BLOCKERS.md):
1. **Google Cloud Pub/Sub & Storage Integration Testing**: Pub/Sub emulator and GCS live integration tests deferred to GitHub Actions CI because Docker/emulator binaries are not installed on the VM.
2. **Terraform Validation**: Terraform/OpenTofu CLI binary is not installed on the VM; Terraform configurations are write-only and must be planned/validated in CI or by the cloud architect.
3. **Outbound GenAI Adapter**: `AiModelPort` exists and fails closed if `OPES_AI_MODEL` is empty. A concrete HTTP client adapter for the Google Gemini SDK with live API keys must be added once credentials and an approved model name are provided.
4. **Research Cross-Tenant Read Model**: Cross-tenant data aggregation requires a separate de-identified analytics read model; current tables are strictly isolated to single tenants via RLS.

---

### Slice 14: parity, facility account profile (D591)
Port of `getFacilityAccount`/`updateFacilityAccount`: tenant singleton GET/PUT, merge + expectedVersion, UPDATE_FACILITY audit, no demo seed. Vitals history: TS is hard-coded demo data, not ported.
### Slice 14: parity, manual stock decrement (D590)
Port of `decrementInventory`: `POST stock-lots/{id}/decrements`, clamp at zero, ledger + DISPENSE_INVENTORY audit, idempotent, facility re-checked on replay.

### Slice 14: parity, generated documents (D593)
Save/list/get of generated clinical documents; the TS hard delete is a retained void. Hard tenant delete recorded as an owner/legal decision, not built.
### Slice 14: parity, FHIR R4 bundle export (D592)
Exact port of `generateFhirBundle`, golden vectors generated from the TypeScript itself; read-only, facility-scoped; demo fallbacks not ported; CLINICAL-RISK constants listed for the owner.

## 4. Items Needing Clinical, Financial & Security Review
Full details logged in [`docs/CLINICAL_REVIEW_TODO.md`](file:///home/antigravity/exerateanalytical/mobileclinic/docs/CLINICAL_REVIEW_TODO.md):
- **CRITICAL DEPLOY ORDER (PR 5b)**: Do **NOT** deploy the updated `firestore.rules` until the `saas_admin` custom claim has been set on the administrative account via Firebase Admin SDK.
- **Offline Clinical Engine Quirks**:
  - Overpayments are accepted and clamp `balanceDue` to 0 without generating credit balances or refund ledger records.
  - Negative payment amounts increase `balanceDue`.
  - Inpatient admissions allow multiple patients to be admitted to the same bed without a double-booking check.
- **Domain Module Strongly-Typed Fields**: All 12 domain module document stores currently accept JSON payloads (`data`). Clinical and finance domain owners must provide specific schemas, dosage thresholds, and drug interaction rules before flags are turned on.

---

## 5. Next Steps
1. Review PR #1 description and verify branch protection script settings.
2. Review PRs in order starting from PR #2 through PR #25.
3. Run `scripts/configure-branch-protection.sh` once machine bot credentials are provided.
4. Set the `saas_admin` claim on the owner account before approving and deploying PR #6 and PR #7.
5. Review and approve the offline sync protocol in [`docs/SYNC_PROTOCOL.md`](file:///home/antigravity/exerateanalytical/mobileclinic/docs/SYNC_PROTOCOL.md).
# SESSION UPDATE (4A, 2026-11-14): workforce staff shifts typed (D45) and research_ctms licensing agreements + compensation ledger, scrubbing log and pipeline configuration typed (D46-D48) on `agent/4a-shifts-research`; export-jobs deliberately left generic (D49, defects recorded). Owner decisions needed: shift status transitions and roles; finance/legal review of the licensing money flow; a withdrawal-of-consent workflow.
# SESSION UPDATE (6B, 2026-11-14): platform control plane (module 85: tenants, subscriptions/plans, facility provisioning, time-boxed impersonation with audit) on `agent/6b-control-plane` (D130-D134): platform-owned NOLOGIN role + SECURITY DEFINER functions (no BYPASSRLS), platform_admin placeholder role, flag `api.platform_admin` default OFF, product `platform` (no API-key access).
6I: platform_admin added to the Keycloak role mapping (no other role widened) and tenant api.<module> flag set/clear/read in the control plane (D200-D204); docs/PLATFORM_FLAG_ADMIN.md.
9D: deployment pack (CI full + manual build-image workflows, staging-smoke, INFRA_REVIEW, RELEASE_AND_ROLLBACK, DEPLOY_DAY_CHECKLIST) on `agent/9d-deployment-pack` (D320-D323); nothing deployed.
9B: database performance and index review (D300-D303): synthetic-volume EXPLAIN guard (DbPerformanceTest), 15 additive indexes in 6 modules, outbox cursor reads 45 ms to 0.1 ms on 200,000 rows; docs/DB_PERFORMANCE.md.
11B: configurable registers for blueprint modules 34-63 without TypeScript or Java (D550-D553): one engine, 18 modules, each behind its own api.<module> flag (default OFF); forms are the blueprint's, no field or clinical rule invented.
9E: SaaS onboarding rehearsal on `agent/9e-onboarding` (D330-D333): `POST .../tenants/{id}/first-admin` closes the owner-SQL first-admin gap (V1231, audited, one-shot, role before body), `OnboardingRehearsalE2eTest` (provision, flags, first admin, bridge sign-in, staff, workflow to payment, isolation, suspension), `scripts/provision-clinic.sh` + selftest, docs/CLINIC_PROVISIONING.md, docs/SAAS_READINESS.md; nothing deployed, no live system touched.
10A: billing remainders: TS has no void/refund/credit-note/co-pay split/denial logic (mapped, not invented); ported gateway configs (secret REFERENCES only), append-only masked gateway log and a fail-closed ping port (D400-D406, docs/BILLING_REMAINDERS_MAP.md).
11B: configurable registers for blueprint modules 34-63 without TypeScript or Java (D550-D553): one engine, 18 modules, each behind its own api.<module> flag (default OFF); forms are the blueprint's, no field or clinical rule invented.
12A: admin screens on existing APIs: platform-admin tenant onboarding wizard (provision within the configured price band, plan entitlements as flags, first admin, invoice preview), tenant user memberships with the nurse/pharmacist/cashier login-role warning, facility selector from identity/me behind a flag, sync review queue; English + French; browser suite now 10 scenarios (D710-D714).
12c: ONE generic, schema-driven register module screen for the 39 configurable blueprint modules (sidebar "More modules"/"Autres modules", only api.<module> ON; records, counts, history, admin catalogue; EN+FR, a11y; D780-D789): `src/components/RegisterModuleScreen.tsx`, `src/api/registerApi.ts`; frontend only, no backend change, flags default OFF.
12d: ONE patient-bound clinical forms screen for 17 modules (consent, clinician inbox, pathology, procedure diagnostics, blood bank, ED, theatre, neonatal, dental, ophthalmology, ENT, oncology, nephrology, cardiology, neurology, behavioural health, rehabilitation; sidebar "Clinical modules", only api.<module> ON; EN+FR, a11y; D800-D809): `src/components/ClinicalFormsScreen.tsx`, `src/api/clinicalApi.ts`; registry generated from the OpenAPI spec; status steps only where the server flow exists; no offline path.

## Slice 14: tenant-first index guard (D580-D581)
TenantListIndexTest checks every tenant table for a tenant-first index on its list order and patient filter; V33020 adds the one missing index (clinician inbox by patient).
