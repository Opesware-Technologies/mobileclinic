# CHECKLIST GAP REPORT (Pass 5i, 2026-11-14; statuses refreshed 2026-11-14 evening, see 'Refresh' below)

Scope: every module of the master blueprint checklist (`OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md`, Part 1, modules 1-100; the brief calls it docs/OPES_MASTER_CHECKLIST.md, see D-P2-01) measured against **current main plus this PR**. Nothing here is copied from older docs: each claim below was re-checked in the Java packages (`src/main/java/com/opeshealth/<module>`), Flyway folders (`src/main/resources/db/migration/<module>`), `openapi/opes-v1.json` (126 paths / 185 operations after this PR) and `src/test/java`. Older statements in `docs/inventory/*` that predate Pass 3/4 (e.g. "no module qualifies", "34 collections have no Java counterpart") are superseded by this report; `COVERAGE_MATRIX.md` was regenerated to match.

## Status legend

| Code | Meaning |
|---|---|
| **DONE** | Typed Java module (migration with constraints + RLS, domain rules, REST behind a default-OFF `api.<module>` flag, tests incl. RLS read+write). Logic that exists in TypeScript is ported; defects fixed and recorded in `docs/DECISIONS_LOG.md`. |
| **PART** | Some typed slice is DONE, other parts of the checklist module have no Java home (listed). |
| **SCAF** | Only the generic JSON `DocumentStore` scaffold (`mobileclinic/domains/*` and generated `data`-blob endpoints). Not production-grade. |
| **NONE** | Nothing in Java; may or may not exist in TypeScript. |
| **OUT** | Not a Java back-end deliverable (frontend-only, infrastructure, or owned by a package in flight). |

"TS" column: what exists in the React/offline-engine app today (`src/db/*`, `src/components/*`, `server.ts`). Checklist self-reported statuses ("Built & verified") were NOT accepted: most are seed data plus UI only.

## Summary

| Status | Count | Modules |
|---|---|---|
| DONE | 9 | 1, 5, 12, 14, 16, 18, 50, 71, 88 |
| PART | 32 | 2, 3, 7, 9, 10, 19, 21, 23, 42, 45, 46, 47, 48, 51, 52, 53, 55, 58, 59, 70, 74, 76, 81, 84, 85, 86, 87, 89, 90, 91, 92, 95 |
| SCAF | 2 | 8, 11 |
| NONE | 56 | 4, 6, 13, 15, 17, 20, 22, 24, 25-41, 43, 44, 49, 54, 56, 57, 60-69, 72, 73, 75, 77-80, 82, 83, 93, 96-100 |
| OUT | 1 | 94 |

Most NONE modules are greenfield (the COVERAGE_MATRIX TS column says `no`); 17, 20, 22, 24 are seed-data-only in TS and 6, 47, 86, 93 have UI/engine fragments. 47 (remote consults) and 86 (interop) are being converted by in-flight packages. Module 81 is PART (domain policy classes) with a generic scaffold for its stored entities.

## Module-by-module status

Evidence abbreviations: **pkg** = Java package under `com.opeshealth`, **V** = Flyway version in `db/migration/<module>/`, **API** = path prefix in `openapi/opes-v1.json` (all under `/api/v1`), **T** = test class under `src/test/java/com/opeshealth/`.

| # | Module | Status | Evidence (verified) | TypeScript logic with no Java home |
|---|---|---|---|---|
| 1 | Master Patient Index & Registration | DONE (core) | pkg `patient_access` (Patient, PatientService, ClinicNumberFormat); V2100/V2101/V2300; API `patient-access/patients`, `/numbering`, `/migrations`; sync handlers; T PatientServiceTest, PatientAccessApiTest, PatientAccessSyncTest, MigrationServiceTest; frontend switch D61 | External MPI search/import (`searchExternalMpi`, `importMpiPatientToLocal`, `getMpiPatients`), duplicate detection (read-only, D181) and merge-request records (D182) done in 6H; merge execution open (not in TS either, owner decision), photo, guarantor, biometrics |
| 2 | Scheduling & Appointments | PART | Resource bookings with no double booking: pkg `hospital_operations`, V11100, API `hospital-operations/{resources,bookings}`, T OperationsServiceTest. `patient-access/appointments` is the generic scaffold | Patient appointments (typed) have no TS logic; recurring/approval bookings not built |
| 3 | Queue & Patient Flow | PART | Pre-consult queue typed: pkg `outpatient_clinical`, V3100, API `outpatient-clinical/preconsults`; queue closing on encounter save (D31) | Wayfinding, multi-station routing, queue display: nothing in TS |
| 4 | Consent & e-Signature | NONE | no package, table or endpoint | Not in TS |
| 5 | Clinical Documentation (EMR) | DONE | pkg `outpatient_clinical` (TriageScoring BR-001, ClinicalDecisionSupport BR-002, VitalSigns, Encounter, FollowUp); V3100; API `outpatient-clinical/{preconsults,encounters,follow-ups,decision-support/alerts}`; sync handlers; T ClinicalRulesParityTest (golden vectors from real TS), OutpatientServicesTest/ApiTest/SyncTest | `getPatientHistoricalVitals` trend queries; vitals trend charts are frontend |
| 6 | Clinician Workspace & Task Inbox | NONE | no `clinician_inbox_task` table. TS has seed tasks and `signClinicianInboxTaskRecord` (sets status/signer/time, signer hard-coded in the component) | Inbox entity, assignment, signing. Task CREATION is not defined in TS (seed only): needs an owner decision on which events create tasks |
| 7 | Referral & Care Coordination | PART | Follow-ups typed (status machine, bulk campaigns, notes): pkg `outpatient_clinical`, API `outpatient-clinical/follow-ups` | Referral objects: none in TS. Remote consults (`createRemoteConsultRequest`, `updateRemoteConsultStatus`, BR-014) are typed, imported and switched (module 47, D80/D211; corrected in Pass 10D) |
| 8 | CPOE | SCAF | API `orders-medication/medication-orders` is the generic blob endpoint (V4000) | No TS order-entry logic besides prescriptions inside encounters |
| 9 | E-Prescribing & Medication Mgmt | PART | Prescriptions embedded in encounters (D31); dosing BR-008 ported with golden parity: pkg `orders_medication` (DosingSuggestions), T DosingParityTest; `orders-medication/prescriptions` is generic | BR-009 paediatric dose calculator (`calculatePediatricDose`): claimed by another package. Standalone prescription aggregate deferred (D35 note) |
| 10 | Clinical Decision Support | PART | BR-002 vitals CDS ported (`ClinicalDecisionSupport`, API `decision-support/alerts`); BR-003 NEWS2 (`inpatient_acute.domain.News2`) | TS CDS covers vitals only. No drug-interaction/allergy rules exist in TS and none may be invented |
| 11 | Clinical Pharmacy & Medication Safety | SCAF | `orders-medication/dispensations` generic; stock shortfall workflow exists but is stock, not clinical pharmacy | No TS logic (no allergy check, interaction, verification) |
| 12 | LIS | DONE | pkg `diagnostics` (LabOrder lifecycle BR-012, critical-result event); V5100; API `diagnostics/lab-orders` (+specimen, results, cancel); T DiagnosticsServicesTest, DiagnosticsApiTest | Analyser interfacing, QC: none in TS |
| 13 | Anatomic Pathology & Cytology | NONE | - | Not in TS |
| 14 | Radiology (RIS) & PACS | DONE (RIS) | pkg `diagnostics` (RadiologyStudy BR-013); V5100; API `diagnostics/radiology-studies` (+complete) | PACS/DICOM: none in TS (viewer is a mock) |
| 15 | Procedure & Functional Diagnostics | NONE | - | Not in TS |
| 16 | Pharmacy Management | DONE (stock) | pkg `orders_medication` (StockLot, StockMovement ledger, Shortfall, DispenseConsumer BR-007); V4100; API `orders-medication/stock-*`; T PharmacyStockTest, StockApiTest | Automatic FEFO lot picking and reorder points (TS inventory is display-only); `DispenseConsumer.drain` unscheduled until tenant enumeration exists (BLOCKERS) |
| 17 | Blood Bank & Transfusion | NONE | no table. TS `bloodBankUnits` is seed data only (wave2) | No TS logic (cross-match, issue, reaction) |
| 18 | ADT | DONE | pkg `inpatient_acute` (wards, beds, admissions, BR-011 bed state machine); V6100; API `inpatient-acute/{wards,beds,admissions}` (+discharge, clean); T InpatientServiceTest, InpatientApiTest | Transfers, bed reservation, one-active-admission, ward capacity (no TS logic, D35) |
| 19 | Nursing Station & eMAR | PART | Nursing notes typed (`inpatient-acute/admissions/{id}/nursing-notes`) | eMAR / medication administration: not in TS |
| 20 | Emergency Department | NONE | no table. TS `emergencyBays` is seed data; triage scoring is DONE under module 5 | Bay board, ED tracking: no TS logic. TS emergency broadcast (code blue/red etc., acknowledgements, checklist, history; `emergencyBroadcastService.ts`, localStorage + BroadcastChannel) has no Java entity or API (Pass 10D F4) |
| 21 | Critical Care & Tele-ICU | PART | NEWS2 score/risk (`News2`, BR-003) ported with tests | `icuNicuFlowsheets` entity: seed only in TS, no Java table |
| 20 | Emergency Department | NONE | no table. TS `emergencyBays` is seed data; triage scoring is DONE under module 5 | Bay board, ED tracking: no TS logic |
| 21 | Critical Care & Tele-ICU | PART | NEWS2 score/risk (`News2`, BR-003) ported with tests | `icu_flowsheet` table + API (D420, Pass 10B); SOFA/APACHE formulas not in TS |
| 22 | Theatre, Anaesthesia & Surgery | NONE | no table. TS `surgicalTheatreCases` is seed data | No TS logic |
| 23 | Maternity, Obstetrics & Gynae | PART | pkg `specialties` (pregnancy records), V7100, API `specialties/pregnancy-records`; T ProgramsAndAlertsTest | Partograph, ANC schedule: not in TS |
| 24 | Paediatrics, Neonatology & NICU | NONE | paediatric dosing is under 9; no NICU entity | NICU flowsheets seed only |
| 25-41 | Dental, Ophthalmology, ENT, Oncology, Nephrology, Cardiology, Neurology, Behavioural, Physio, Nutrition, Dermatology, Fertility, Sports, Transplant, Home health, Occupational, Forensic | NONE (each) | no package content beyond `specialties` programs above | None of these exist in TS: each is a greenfield design needing a clinical spec from the owner |
| 42 | Vertical Disease Programmes | PART | HIV programme records typed: pkg `specialties`, API `specialties/hiv-program-records` | **TB DOTS records exist in TS** (`TbDotsRecord` in `SpecializedClinics.tsx`, localStorage `mobileemr_tb_dots_v1`, not engine state) and have no Java table, endpoint or importer (Pass 10D F3); malaria and NCD programmes: not in TS |
| 43 | Immunisation (EPI) & Cold Chain | NONE | - | Not in TS |
| 44 | CHW Mobile | NONE | - | Not in TS (sync protocol exists, module 88) |
| 45 | Disease Surveillance | PART | pkg `public_health` (Alert), V8100, API `public-health/public-health-alerts` | Surveillance reporting, outbreak case definitions: not in TS |
| 46 | Patient Portal & Mobile App | PART | Messages/notifications typed (module 48/74 data); patient<->account link built (D421, Pass 10B) | `PatientPortal` exposes any patient by name substring (known defect, WF-17): needs the MPI account link before the portal can be switched |
| 47 | Telehealth & RPM | PART | remote consults typed (D80, V3200: `outpatient-clinical/remote-consults`, status vocabulary exactly as TypeScript, escalate-from-follow-up), importer (D211), frontend switch (RemoteConsult) | Video, virtual waiting room, remote patient monitoring devices: nothing in TS; consult routing/priority rules are owner decisions |
| 48 | Patient CRM & Communications | PART | pkg `patient_engagement`, V9100, API `patient-engagement/{notification-templates,notifications,messages}`; T TemplateRenderParityTest (golden from real TS), EngagementServiceTest | Real SMS/WhatsApp/email/IVR provider adapters, delivery receipts, opt-out, seeding the 34 templates (D41) |
| 49 | Contact Centre & Tele-Triage | NONE | - | Not in TS |
| 50 | Tariff, Price List & Packages | DONE (price list) **this PR** | pkg `revenue_cycle` (Tariffs, TariffLedgerService); V10300; API `revenue-cycle/tariff-prices`; T TariffLedgerTest | Package/bundle pricing, payer-specific price lists, effective-dating: not in TS; CNPS/subsidy arithmetic is only stored, never computed in TS |
| 51 | Billing & Revenue Cycle | PART | Invoices + payments typed (V10100, D37); API `revenue-cycle/{invoices,payments}` | Void/refund/credit note, claim co-pay split, deposits: not in TS (verified again, docs/BILLING_REMAINDERS_MAP.md, D400); invoice lines are not yet priced from the tariff list (owner decision) |
| 52 | Insurance, Payers & Claims | PART | Policies + verification (V2200, port `InsurerEligibilityPort` fails closed), conventions + PEC letters (V10200); T InsuranceServiceTest, CashServiceTest | Claim submission/denials, per-insurer adapters (needs contracts, BLOCKERS), `getCoverageClusters` |
| 53 | Cashier, POS & Digital Payments | PART | Cashier shifts with payment attribution (V10200, BR-016) | Gateway configs/logs/ping ported in Pass 10A (V10600, D401-D405: secret references only, masked phone, ping fails closed). Real MTN MoMo/Orange Money adapters need provider contracts and secrets management |
| 54 | Clinical Coding & CDI | NONE | - | Not in TS |
| 55 | General Ledger & Accounting | PART **this PR** | Append-only journal with server vouchers (V10300; API `revenue-cycle/journal-entries`); tariff price changes post a `tariff_adjustment` entry atomically | Auto-posting from invoices/payments/cashier close, chart of accounts, trial balance, period close, ERP bridge: not in TS (only `recordJournalEntry` + the one tariff posting) |
| 56 | Budgeting, Treasury & Fixed Assets | NONE | - | Not in TS |
| 57 | Charity, Donor & Grant | NONE | - | Not in TS |
| 58 | Inventory, Procurement & Supply | PART | Pharmacy stock DONE (module 16); `hospital-operations/inventory-items` is the generic scaffold (no TS logic for non-drug supplies, D44) | Procurement, POs, suppliers, reorder: not in TS |
| 59 | Biomedical Asset & Equipment | PART | `hospital_operations.resource` (rooms/equipment/vehicles, status) | Maintenance scheduling, calibration: not in TS |
| 60-69 | CSSD, Housekeeping, Dietary, Linen, Waste, Mortuary, Porter, Ambulance & Fleet, Visitor/Security, Facility/Utilities | NONE (each) | no package content | None exist in TS |
| 70 | HR, Credentialing & Rostering | PART | Staff employees typed (V12100, D43; offboarding not delete). Shifts typed: `workforce/staff-shifts` with overlap exclusion, status transitions and importer (D45, 4A-1) | `rbacRoles` matrix + `toggleRbacPermission` (platform, see 87); leave, appraisals, licence-expiry alerts not built/not in TS |
| 71 | Payroll & Benefits | DONE | pkg `workforce` (CameroonPayroll BR-017), V12100, API `workforce/payslips` (+approval, payment, dipe-declaration); T PayrollParityTest (golden vectors from real TS), StaffServiceTest | Payroll runs/bank files, DIPE submission to CNPS, tax certificates (not in TS) |
| 72 | Staff Learning (LMS) | NONE | - | Not in TS |
| 73 | Academic & Medical Education | NONE | - | Not in TS |
| 74 | Secure Clinical Communication | PART | Staff chat messages typed (D41, `patient-engagement/messages`) | Attachments, group threads, read receipts: not in TS |
| 75 | Infection Prevention & Control | NONE | - | Not in TS |
| 76 | Incident, Risk & Quality | PART | Only change requests (`governance/change-requests`, placeholder state machine D42) | Incident reporting, RCA, risk register: not in TS |
| 77 | Committees, Policies, Document Control | PART | Configurable register shell (D651, `committees-policies`, flag `api.committees_policies`: committee minutes, policy/SOP approval flow). Policy document control with review dates and staff read-receipts: PR #257 (`policy-control/documents`, V38950) | Committee membership, quorum and action tracking: not built |
| 78 | Medico-Legal & Release of Information | PART | Configurable register shell (D652, `medico-legal-roi`, flag `api.medico_legal_roi`). ROI request flow, redactions and disclosure accounting (45 CFR 164.528 style): PR #265 (`release-of-information`, V38970) | Actual document assembly/redaction of the record: not built; standards unverified (docs/CERTIFICATION_REGISTER.md) |
| 79 | Health Information Management | PART | Configurable register shell (D650, `health-information-mgmt`). Chart tracking and clinic-configured retention schedules with destruction control: PR #267 (`chart-tracking`, V38980) | Deficiency/completeness analysis and coding queues: not built |
| 80 | Patient Relations, Social Work, Chaplaincy | PART | Configurable register shell (D651, `patient-relations`: grievance flow, safeguarding, charity-care and chaplaincy forms). Social-work referral to assessment to plan flow: PR #278 (`social-work`, V38990) | Grievance SLA/escalation rules and chaplaincy scheduling: not built |
| 81 | Clinical Trials & Research (CTMS) | PART / SCAF | pkg `research_ctms`: typed licensing agreements + ledger, scrubbing log, pipelines (D46-D48, V13000, importers D214-D216), de-identified export engine with release disabled (D135-D139); `StudyPseudonymizer` (BR-024) | Pharmacy dispensation ingest, FHIR ingest and dead letters (BR-021), study-salt rotation (typed table has no consumer, D460), privacy-audit route: no Java (Pass 10D, `docs/PARITY_AUDIT.md`) |
| 82 | Analytics, BI & Population Health | PART | Register shell (`analytics-bi`, flag `api.analytics_bi`). `getAgeBracketStats` ported (D1540). Population registration read model with small-cell suppression: PR #284 (`population-health/registrations`, read-only, no migration) | Dashboards beyond registrations, coverage clusters, a reporting store: not built |
| 83 | Data Warehouse & Master Data | PART | Register shell (D650, `data-master`). Master data items with steward approval and unique (domain, code): PR #283 (`master-data-items`, V39040) | The warehouse itself (ETL, history marts): not built |
| 84 | AI Services Layer | PART | pkg `analytics_ai`: NER scrub service (fails closed without a model), `RegexScrubber`, sealed AI decision log (V14100, D52-D54); API `analytics-ai/*` | Real model adapter (needs owner-chosen model + key); no other AI in TS |
| 85 | Multi-Tenant Admin & Subscription | PART | `platform.tenants`, `tenant_feature_flags`, `GET platform/api-flags` and the control plane `platform/control-plane/*` (tenants, plans, pricing, metrics, impersonation with audit, per-tenant flags, usage, health; D191, D360-D368) | `deleteTenantHospital`, `toggleFacilityStatus`, full facility provisioning with schema + admin, `platformSubscriptions` payment records, `facilityAccount`, `getOmniscientMasterRecords`: no Java (Pass 10D) |
| 86 | Interoperability & API Gateway | PART | OpenAPI 3.1 contract + generated TypeScript types, developer docs and SDK (D115-D119), API keys/scopes/rate limits/metering (D110-D114), outbound webhooks (V1750) | HL7/FHIR/DICOM:  HAPI FHIR not in build (BLOCKERS) | `generateFhirBundle`, FHIR ingest, dead-letter replay BR-021 (Firestore), `runMockInteropTest`; API-as-a-product package in flight |
| 87 | Security, Privacy & Compliance | PART | RLS + forced policies (RlsTenantIsolationTest), Keycloak JWT converter, `ProductionSecurityGuard`, `StepUpMfaService`, hash-chained audit trail (V15200, D50-D51, AuditTrailTest); `governance/audit-log-entries` | `users`/`login`/biometrics (Keycloak replaces; migration is Pass 4), RBAC matrix + server permission map BR-023, zero-PHI client isolation flag, impersonation audit |
| 88 | Offline Sync & Edge Resilience | DONE (protocol) | pkg `platform` (SyncService, EntitySyncHandler); V1002; API `sync/push`, `sync/pull`; handlers for `patient_access`, `outpatient_clinical`, diagnostics (lab, radiology), inpatient (nursing note, admission), hospital_operations (booking), revenue_cycle (invoice, payment), orders_medication (stock receipt) (D59, D120-D126); T SyncServiceTest | Handlers for the other modules (each module conversion owes one); snapshots/restore, conflict simulation are frontend demo features |
| 89 | Developer Marketplace & White-Label | PART | API keys and scopes, usage metering, webhooks, generated developer docs and TypeScript SDK, sandbox tenant seeder (D110-D119) | Plugin marketplace, white-label branding, partner lifecycle, billing/quotas (docs/API_PRODUCT_OWNER_INPUTS.md) |
| 90 | Terminology Service | PART | `governance.terminology_concept` typed (V15100, API `governance/terminology-concepts`) | Generic owner-file importer DONE (10C, D444); mapping/versioning/search: not in TS |
| 91 | Form Builder & Workflow/Rules Engine | PART | Versioned forms + submissions + rule registry (V15100, `governance/{forms,workflow-rules}`); T FormsDomainTest, GovernanceServiceTest | A rule ENGINE: TS only records/toggles rules (`triggerCount` never moves); nothing to port |
| 92 | Notification & Messaging Engine | PART | Templates + render parity + dispatch log (module 48) | Provider PORT (fails closed), retries with backoff, scheduling DONE (10C, D441-D443); real provider adapters are owner-supplied |
| 93 | Document, Print & Verification | PART | `governance/generated-documents` CRUD exists (D593, V34595) and the register shell (`document-services`). Template rendering, SHA-256 digest and verification codes: PR #260 (`document-verification`, V38960) | QR image drawing (client), PDF layout, print queues: not built |
| 94 | Localisation & Regional Compliance | OUT (frontend) | `src/i18n/translations.ts` (en/fr/es/pidgin/fulfulde); templates carry en/fr text server-side | - |
| 95 | Observability, Backup & DR | PART | health probes, graceful shutdown, log-redaction test, `docs/OPERATIONS.md` (backup/restore, monitoring table, runbooks), preflight script, Dockerfile (D170-D174, D274-D277); Micrometer metrics follow | Terraform unvalidated (BLOCKERS); no uptime/status page; DR drills not run | `infra/` Terraform unvalidated (BLOCKERS) | - |
| 96 | Long-Term Care | PART | Register shell (D650, `long-term-care`: admission assessment, care plan review, ADL chart, family visit log). Resident plan with typed review dates: PR #279 (`resident-care`, V39000) | ADL scoring and MDS-style assessments: not built |
| 97 | School Health | PART | Register shell (D651, `school-health`). Screening, parent notification and referral flow: PR #280 (`school-screening`, V39010) | Immunisation requirement compliance per school: not built |
| 98 | Correctional Health | PART | Register shell (D651, `correctional-health`). Sick-call triage flow with typed follow-up date: PR #281 (`sick-call`, V39020) | Supervised medication administration and transfer clearance rules: not built |
| 99 | Pharmacovigilance & Device Vigilance | PART | Register shell (D652, `vigilance`: internal ADR report states). ADR reports with WHO-UMC causality chosen by the assessor and regulator submission record: PR #282 (`adr-reporting`, V39030) | E2B(R3) message generation and device vigilance: not built |
| 100 | Clinical Photography & Media | PART | Register shell (D650, `clinical-media`: capture and access logs). Clinical media registry: PR #251 (not part of this refresh) | Image storage and viewer: see PR #251 |

## TypeScript logic that still has no Java home (executable code, not UI)

1. `pingGateway`, `updatePaymentGateway`, `recordGatewayLog` (payment gateways, module 53). Needs provider contracts; the TS ping is random and fabricated. Do not port the random ping.
2. `signClinicianInboxTaskRecord` + seed tasks (module 6): signer hard-coded; creation undefined.
3. Remote consults BR-014 (in flight). Paediatric dose calculator BR-009 (in flight).
4. Firestore server features: research export, pipelines, licensing compensation BR-020, FHIR dead letters BR-021, salts (in flight under research_ctms / importers).
5. Control plane: tenant hospitals, subscriptions, impersonation, facility provisioning, facility account (module 85).
6. RBAC matrix toggling and server permission map BR-023; login, biometrics, remember-me (BR-018): identity replaced by Keycloak, bridge undecided (D62).
7. `generateFhirBundle`, MPI external search/import, `exportSqlDump`/`exportJson`/`importJson` (the latter is superseded by the migration endpoint for patients only; other modules' data migration is open).
8. Snapshots (`createSnapshot`, `restoreFromSnapshot`) and demo sync-conflict simulation: demo features, intentionally not ported.
9. Pure-seed entities with NO executable logic anywhere: emergency bays, ICU/NICU flowsheets, theatre cases, blood bank units. A Java home is a design task, not a port.

## Prioritised backlog

Size: S <= 1 day, M 2-4 days, L >= 1 week (agent days, incl. tests). "Decisions" = what the owner must answer before or during the work.

| Pri | Item | Modules | Size | Owner decisions needed |
|---|---|---|---|---|
| P0 (DONE) | Sync handlers for every already-typed module: done for all offline-written entities (18), each gated by its module flag (D59, D120-D126, D160, D210, D251); public_health/workforce have no offline write path (D168) | 88 | - | remaining owner decision: conflict policy for financial/stock records (D124, CLINICAL_REVIEW_TODO) |
| P0 | Scheduler / tenant enumeration source for outbox relay and `DispenseConsumer.drain` (hardening package) | 16, 5, 87 | M | platform-owned role (BLOCKERS) |
| P0 | Identity bridge Keycloak <-> SPA token; facility selector; role model (cashier, pharmacist, billing, finance roles do not exist, every module uses placeholder roles) | 87 | M | D62 items; role catalogue |
| P1 | Link invoice lines to the tariff price list (price lookup, never client-supplied price) and post invoice/payment/cashier-close journal entries automatically | 50, 51, 55 | M | chart of accounts and posting rules (accountant); tax handling; which price (standard vs subsidised vs CNPS co-pay) applies when. TS has no such computation: must be specified |
| P1 | Payment gateway adapters (MTN MoMo, Orange Money) behind a port, gateway config with secrets in the secret store, callback webhook, reconciliation into cashier shifts | 53 | L | provider contracts, sandbox credentials, settlement rules; where keys live |
| P1 | Standalone prescription / medication-order aggregates and eMAR | 8, 9, 11, 19 | L | clinical spec (no TS logic): dispensing verification, allergy/interaction policy, administration windows. CLINICAL-RISK |
| P1 | Treasury/claims: insurance claim submission, denials, remittance | 52, 51 | L | per-insurer contracts; claim formats (EDI 837 vs paper bordereau vs portal) |
| P1 | Remaining Firestore-backed research server surface | 81, 86 | L (in flight) | de-identification policy sign-off, cross-tenant read model design (BLOCKERS) |
| P2 | Clinician inbox entity + sign flow | 6 | S | which events create tasks; who may sign/cosign (resident rules) |
| P2 | Control plane (tenants, subscriptions, facility provisioning, impersonation with audit) | 85 | L | platform-owned role and DB; billing model for SaaS |
| P2 | Patient portal account link and switch of portal screens | 46 | M | identity of patients (OTP vs account); consent policy |
| P2 | Wave-2 acute-care entities (ED bays, ICU/NICU flowsheets, theatre cases, blood bank units) | 17, 20, 21, 22, 24 | L (each M) | clinical specs; none exist in TS beyond seed data. Blood bank is CLINICAL-RISK |
| P2 | Terminology import and mapping; rule engine for workflow rules | 90, 91 | M each | code systems to license/import; which events fire rules |
| P2 | Frontend switches for typed modules (flag OFF today) | all DONE | L (in flight, frontend screens) | rollout order per tenant |
| P3 | Document service (PDF generation, verification QR, object storage) | 93 | M | document templates, retention, legal signature rules |
| P3 | MPI duplicate detection/merge + external MPI | 1 | M | matching rules (never invented); merge governance |
| P3 | Consent and e-signature | 4 | M | legal consent forms and retention (Cameroon law) |
| P3 | Hospital-operations modules 59-69 | 59-69 | M each | processes per department; none in TS |
| P4 | 20 specialty modules, IPC, HIM, LMS, CRM extras, finance extras | 13, 15, 25-41, 43, 44, 49, 54, 56, 57, 60-69, 72, 73, 75, 77-80, 82, 83, 96-99, 100 | L each | greenfield, needs clinical/operational specs and owner prioritisation; nothing may be invented |

## In-flight packages (excluded from this report's implementation scope)

Staff shifts (module 70), research_ctms (81), hardening/scheduler (95, 16, 87), importers (data migration), frontend screens (all switches), API-as-a-product (86, 89), outpatient remote consults (47, 7), BR-009 (9).

## Implemented in this PR (small, fully specified by existing TypeScript)

Tariff price list and append-only accounting journal (revenue_cycle, modules 50 and 55). Ported: `getTariffPricing`, `updateTariffPrice` (with its automatic `tariff_adjustment` journal entry), `recordJournalEntry` (offlineSqlEngine.ts:3974-4036). Details, defects fixed and owner decisions in D105. Tests: `TariffLedgerTest`, `RevenueContractTest` (updated for the 7 new routes). Considered and rejected as not "fully specified": gateway configs/logs (random ping, secrets, provider contracts), clinician inbox (creation undefined), wave-2 seed-only entities.


## Refresh (2026-11-14 evening, against main after PR #117)
Changes since Pass 5i, all verified against merged code: **47** NONE to PART (remote consults, D80/D211); **86** NONE to PART (OpenAPI, SDK, API keys, webhooks; HL7/FHIR/DICOM still absent); **89** OUT to PART (API product, sandbox); **95** OUT to PART (probes, graceful shutdown, log redaction, operations guide; metrics pending). Counts now: DONE 9, PART 32, SCAF 2, NONE 56, OUT 1 (total 100).
Also landed that move rows within their status but add no new module: module 1 gained duplicate detection and merge-request records (D180-D184; merge execution is an owner decision); 70/71 gained typed shifts and payslips; 81 gained the de-identified export engine with release disabled (D135-D139) and importers; 85 gained the control plane and tenant-flag administration (D130-D134, D200-D204); 87 gained the role catalogue (D140-D144), user membership, Firebase token verification (D230-D232, D236), audit wiring (D250-D252) and the audit-import security review (D234); 88 sync handlers all flag-gated (D251) with a review queue API (D260); 90/91/92 unchanged.
Not-in-TypeScript modules stay NONE: nothing may be invented for them.


## Parity audit corrections (Pass 10D, 2026-11-14)
`docs/PARITY_AUDIT.md` re-verified this report against code. Module statuses and the 9/32/2/56/1 counts are unchanged (re-derived from the rows). Corrected cells: modules 7, 20, 42, 70, 81, 85 (stale "in flight"/"generic" text, and two TS features that were missed because they live in localStorage outside the engine state: TB DOTS records and emergency broadcasts). Open findings F1-F7 (importer rejections on the TS seed, seal parity, TB DOTS, emergency broadcast) are listed there.


## Refresh 2026-11-16 (modules 77-80, 82, 83, 93, 96-100)

The earlier NONE status for these modules was stale: 77, 78, 79, 80, 83, 93, 96-99 and 100 already had configurable register shells (D650-D652, engine `com.opeshealth.registers`), 82 already had the ported age-bracket helper (D1540) and 93 already had the generated-documents CRUD (D593). Draft PRs listed in the rows add the behaviour on top of those shells. Their rules are written from memory of published standards, are all `pending` in `docs/CERTIFICATION_REGISTER.md`, and sit behind the per-tenant `api.<module>` flags (default OFF). PR numbers are drafts and not merged at the time of writing; the status column reads PART because nothing is merged yet and part of each module is deliberately not built.
