# MIGRATION STATUS (Java coverage of the 100 blueprint modules)

Audit date 2026-11-16, read-only, against `origin/main` (86f3cf7) plus the 51 open PR branches. The module list is the one in `docs/CHECKLIST_GAP_REPORT.md` / the Master Blueprint. **`docs/CHECKLIST_GAP_REPORT.md` is stale**: it still says 56 modules NONE, but main now has a register or typed home for every module (see below). Method: `git ls-tree`/`git grep` on main for `src/main/java/com/opeshealth/*` packages and controllers, `db/migration/*`, `openapi/opes-v1.json` (658 paths) and `ApiModules.ALL` (83 flags); `git diff --stat origin/main...origin/<branch>` per open PR. Classification of typed vs register is a judgment from the class headers (e.g. "each form is a generic record, JSON validated for shape only" = register); nothing was compiled or run.

## Classes
- **MAIN-TYPED**: typed rules or behaviour on main (state machine, scoring, constraints, ported TS logic).
- **MAIN-REGISTER**: only a generic register on main: `registers`/`modules_c` catalogues, the `*FormRecords` / `SpecialtyModule` / `ClinicalRecordSpec` form-record engines, or per-module flagged controllers (hospital_operations 60-69/72/73). No clinical or business rules.
- **IN-PR**: nothing on main and a branch holds it. **Count: 0**, because every module already has at least a register on main.
- **NONE**: no Java anywhere. **Count: 0** (94 is OUT: frontend-only localisation).
- The PR column lists open PRs that would upgrade the module (typed rules over a register, or deepen a typed slice). Draft PRs #277 to #289 and #257 to #284 overlap the combined packs #286 (governance) and #289 (operations).

## Counts
| Class | Modules |
|---|---|
| MAIN-TYPED | 42 |
| MAIN-REGISTER | 57 |
| OUT | 1 (94) |
| IN-PR only | 0 |
| NONE | 0 |
| Modules with an open-PR uplift | 70 |

MAIN-TYPED: 1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12, 14, 16, 18, 19, 21, 23, 42, 45, 46, 47, 48, 50, 51, 52, 53, 55, 70, 71, 74, 76, 81, 84, 85, 86, 87, 88, 89, 90, 91, 92, 95.

Note on partial typing: 19, 21, 23, 42, 47, 81, 85, 86, 87, 89, 91, 95 are typed only in a slice (see GAP_REPORT "TypeScript logic with no Java home" for the remainder). 8 to 11 (CPOE, Rx, CDS, pharmacy safety) have typed ordering/guard code but the clinical-safety rule set is incomplete until #247.

## Module table
| # | Module | Class on main | Open PR(s) |
|---|---|---|---|
| 1 | Master Patient Index & Registration | MAIN-TYPED | - |
| 2 | Scheduling & Appointments | MAIN-TYPED | - |
| 3 | Queue & Patient Flow | MAIN-TYPED | - |
| 4 | Consent & e-Signature | MAIN-REGISTER | #248 e-signature |
| 5 | Clinical Documentation (EMR) | MAIN-TYPED | - |
| 6 | Clinician Workspace & Task Inbox | MAIN-TYPED | #258 task-creation rules |
| 7 | Referral & Care Coordination | MAIN-TYPED | #248 referrals |
| 8 | CPOE | MAIN-TYPED | - |
| 9 | E-Prescribing & Medication Mgmt | MAIN-TYPED | - |
| 10 | Clinical Decision Support | MAIN-TYPED | #247 medication-safety engine |
| 11 | Clinical Pharmacy & Medication Safety | MAIN-TYPED | #247 |
| 12 | LIS | MAIN-TYPED | #253 analyser interface; #255 controls |
| 13 | Anatomic Pathology & Cytology | MAIN-REGISTER | - |
| 14 | Radiology (RIS) & PACS | MAIN-TYPED | #253 DICOMweb refs; #255 controls |
| 15 | Procedure & Functional Diagnostics | MAIN-REGISTER | - |
| 16 | Pharmacy Management | MAIN-TYPED | - |
| 17 | Blood Bank & Transfusion | MAIN-REGISTER | #247 ABO/Rh compatibility |
| 18 | ADT | MAIN-TYPED | #255 inpatient controls |
| 19 | Nursing Station & eMAR | MAIN-TYPED | #248 eMAR; #255 |
| 20 | Emergency Department | MAIN-REGISTER | - |
| 21 | Critical Care & Tele-ICU | MAIN-TYPED | - |
| 22 | Theatre, Anaesthesia & Surgery | MAIN-REGISTER | - |
| 23 | Maternity, Obstetrics & Gynae | MAIN-TYPED | - |
| 24 | Paediatrics, Neonatology & NICU | MAIN-REGISTER | #288 growth z-scores |
| 25 | Dental | MAIN-REGISTER | - |
| 26 | Ophthalmology | MAIN-REGISTER | - |
| 27 | ENT | MAIN-REGISTER | - |
| 28 | Oncology | MAIN-REGISTER | #288 TNM/CTCAE/ICD-O |
| 29 | Nephrology | MAIN-REGISTER | #266 KDIGO CKD |
| 30 | Cardiology | MAIN-REGISTER | - |
| 31 | Neurology | MAIN-REGISTER | - |
| 32 | Behavioural Health | MAIN-REGISTER | #259 PHQ-9/GAD-7/AUDIT-C |
| 33 | Rehabilitation (Physio) | MAIN-REGISTER | #261 Barthel/TUG |
| 34 | Clinical Nutrition | MAIN-REGISTER | #262 MUST/BMI |
| 35 | Dermatology & Wound Care | MAIN-REGISTER | #263 Braden |
| 36 | Fertility & IVF | MAIN-REGISTER | #264 semen limits/Naegele |
| 37 | Sports/Pain/Integrative | MAIN-REGISTER | #268 NRS/ODI |
| 38 | Transplant | MAIN-REGISTER | #269 ABO/HLA |
| 39 | Home Health & Palliative | MAIN-REGISTER | #270 PPSv2/ECOG |
| 40 | Occupational Health | MAIN-REGISTER | #271 noise dose |
| 41 | Forensic & Medico-Legal | MAIN-REGISTER | #272 GCS/ISS |
| 42 | Vertical Disease Programmes | MAIN-TYPED | #250 malaria/NCD |
| 43 | Immunisation (EPI) & Cold Chain | MAIN-REGISTER | #250 + #288 EPI schedule |
| 44 | CHW Mobile | MAIN-REGISTER | #273 MUAC/IMCI |
| 45 | Disease Surveillance | MAIN-TYPED | #250 IDSR |
| 46 | Patient Portal & Mobile App | MAIN-TYPED | - |
| 47 | Telehealth & RPM | MAIN-TYPED | #251 video consult |
| 48 | Patient CRM & Communications | MAIN-TYPED | #252 delivery receipts/SMS/WhatsApp |
| 49 | Contact Centre & Tele-Triage | MAIN-REGISTER | #274 ESI v4/Cincinnati |
| 50 | Tariff, Price List & Packages | MAIN-TYPED | - |
| 51 | Billing & Revenue Cycle | MAIN-TYPED | #248 credit notes; #244/#249/#254 invoices/payments |
| 52 | Insurance, Payers & Claims | MAIN-TYPED | #248 claims register; #242 policy list |
| 53 | Cashier, POS & Digital Payments | MAIN-TYPED | #252 MoMo/Orange collections |
| 54 | Clinical Coding & CDI | MAIN-REGISTER | #275 ICD-10 check |
| 55 | General Ledger & Accounting | MAIN-TYPED | #243 minimal GL |
| 56 | Budgeting, Treasury & Fixed Assets | MAIN-REGISTER | #276 IAS16/IPSAS24 |
| 57 | Charity, Donor & Grant | MAIN-REGISTER | #277 fund position |
| 58 | Inventory, Procurement & Supply | MAIN-REGISTER | - |
| 59 | Biomedical Asset & Equipment | MAIN-REGISTER | - |
| 60 | CSSD | MAIN-REGISTER | #289 operations pack |
| 61 | Housekeeping | MAIN-REGISTER | #289 operations pack |
| 62 | Dietary & Food Services | MAIN-REGISTER | #289 operations pack |
| 63 | Linen & Laundry | MAIN-REGISTER | #289 operations pack |
| 64 | Medical Waste | MAIN-REGISTER | #289 operations pack |
| 65 | Mortuary | MAIN-REGISTER | #289 operations pack |
| 66 | Patient Transport (Porter) | MAIN-REGISTER | #289 operations pack |
| 67 | Ambulance & Fleet | MAIN-REGISTER | #289 operations pack |
| 68 | Visitor & Security | MAIN-REGISTER | #289 operations pack |
| 69 | Facility Preparedness / Utilities | MAIN-REGISTER | #289 operations pack |
| 70 | HR, Credentialing & Rostering | MAIN-TYPED | - |
| 71 | Payroll & Benefits | MAIN-TYPED | - |
| 72 | Staff Learning (LMS) | MAIN-REGISTER | #289 operations pack |
| 73 | Academic & Medical Education | MAIN-REGISTER | #289 operations pack |
| 74 | Secure Clinical Communication | MAIN-TYPED | - |
| 75 | Infection Prevention & Control | MAIN-REGISTER | #289 operations pack |
| 76 | Incident, Risk & Quality | MAIN-TYPED | - |
| 77 | Committees, Policies, Document Control | MAIN-REGISTER | #257 / #286 |
| 78 | Medico-Legal & Release of Information | MAIN-REGISTER | #265 / #286 |
| 79 | Health Information Management | MAIN-REGISTER | #267 / #286 |
| 80 | Patient Relations, Social Work, Chaplaincy | MAIN-REGISTER | #278 / #286 |
| 81 | Clinical Trials & Research (CTMS) | MAIN-TYPED | - |
| 82 | Analytics, BI & Population Health | MAIN-REGISTER | #284 / #286 |
| 83 | Data Warehouse & Master Data | MAIN-REGISTER | #283 / #286 |
| 84 | AI Services Layer | MAIN-TYPED | #251 AI port |
| 85 | Multi-Tenant Admin & Subscription | MAIN-TYPED | #235 subscription payment |
| 86 | Interoperability & API Gateway | MAIN-TYPED | #253 device interop |
| 87 | Security, Privacy & Compliance | MAIN-TYPED | #241 BR-023 map; #248 access review |
| 88 | Offline Sync & Edge Resilience | MAIN-TYPED | #239 sync recovery |
| 89 | Developer Marketplace & White-Label | MAIN-TYPED | #241 |
| 90 | Terminology Service | MAIN-TYPED | #237 code systems/concept maps |
| 91 | Form Builder & Workflow/Rules Engine | MAIN-TYPED | - |
| 92 | Notification & Messaging Engine | MAIN-TYPED | #252 |
| 93 | Document, Print & Verification | MAIN-REGISTER | #260 / #286; #242 doc templates |
| 94 | Localisation & Regional Compliance | OUT | - |
| 95 | Observability, Backup & DR | MAIN-TYPED | - |
| 96 | Long-Term Care | MAIN-REGISTER | #279 / #286 |
| 97 | School Health | MAIN-REGISTER | #280 / #286 |
| 98 | Correctional Health | MAIN-REGISTER | #281 / #286 |
| 99 | Pharmacovigilance & Device Vigilance | MAIN-REGISTER | #282 / #286 |
| 100 | Clinical Photography & Media | MAIN-REGISTER | #251 clinical photography |

## TypeScript logic with no Java home (src/db, src/components, server.ts), re-checked on main
1. `server.ts` routes: `POST /api/exports/privacy-audit`, `/api/exports/generate`, `/exports/preview-stream`, `/exports/jobs` (+download), `/api/exports/fhir-bundle` (FhirBundleController exists; the async export job engine and category datasets for AI training / drug betterment / epidemiology / clinical research do not), `/api/fhir/ingest` with dead-letter replay (BR-021; only the legacy `mobileclinic/domains/platform_saas` scaffold), pharmacy dispensation ingest (`pharmacyRecords`).
2. Study-protocol salts (`studyProtocolSalts`): typed table V13000, no Java consumer (D460, deferred by design).
3. Reporting helpers `getCoverageClusters` (FieldCoverageMap, PrivacyExposureMap): no read model (module 82 read model is only in PR #284); `getAgeBracketStats` only partly (PatientRepository.AgeBracket).
4. Tenant/facility admin: `toggleFacilityStatus`, `getOmniscientMasterRecords`, full facility provisioning (schema plus admin); `deleteTenantHospital` only as offboarding.
5. Identity and RBAC: `users`/`login`/biometrics (Keycloak replaces; no migration), `rbacRoles` matrix / `toggleRbacPermission` and the server permission map BR-023 (only in PR #241, partial), zero-PHI client isolation beyond the flag.
6. Offline-engine tooling by design not ported: `exportSqlDump`/`exportJson`/`importJson` full restore, `resolveSyncConflict` simulation, browser snapshots, `simulateCloudRecovery` (SystemRecoveryModule), MobileAppSimulator, demo mode.
7. Wave-2 seed-only entities now have registers but no rules from TS (none existed): bloodBankUnits cross-match/issue, emergencyBays tracking, ICU/NICU flowsheet scoring, surgical theatre scoring (ASA/Aldrete).
8. Previously listed and now HOME FOUND on main (remove from the stale report): TB DOTS (`TbDotsRecordsController`, V-migration plus importer), emergency broadcast (`EmergencyBroadcastsController`), generatedDocuments (`GeneratedDocumentsController`), facilityAccount, payment-gateway configs, calculatePediatricDose (`PediatricDose`), clinician inbox (`InboxTask`), consent, interop test run (`InteropTestRun`), platform subscription read.
9. Still no home in either main or a PR: refund/void beyond #248/#244 scope, platform plugin marketplace and white-label (89), real provider adapters needing contracts (#252 only adds MoMo/SMS skeletons), HL7/DICOM wire protocols (HAPI not in build).

Caveats: PR contents were inferred from added files under `src/main/java` and `db/migration` (`git diff origin/main...branch`), not from reading code; #246, #254, #255, #285 are frontend/docs/rebases and add no modules beyond those listed.
