# COVERAGE MATRIX

> **Updated in Pass 5i (2026-11-14) to match main + the tariff/journal PR.** The authoritative per-module status, evidence and backlog is `docs/CHECKLIST_GAP_REPORT.md`. In the tables below the "Java" column of section 1 and the "Java" column of section 2 now hold the verified status (DONE / PART / SCAF / NONE / OUT, legend in the gap report) instead of the Pass 1 "partial JSON skeleton" values. Section 3 describes the Pass 1 skeleton and is kept as history; most of it was superseded by Pass 3/4 (see DECISIONS_LOG D19-D54). Counts: 9 DONE, 28 PART, 2 SCAF, 58 NONE, 3 OUT.

Legend. **TS** = exists in the current TypeScript app: `partial` = some implementation exists (the blueprint status column is self-reported and was NOT accepted as `yes`: e.g. module 16 FEFO is display-only, 53 cashier totals are never fed by payments, 18 has no discharge clearance); `no` = nothing found. Collections table: `yes` = the collection exists in TS. **Java (PRs 10-25)**: `partial` = a generic JSON `DocumentStore` skeleton exists (no typed columns, no business rules, no workflow); `no` = nothing. (Historical Pass 1 wording; see the note above for the current state.) Checklist = `OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md` (the brief calls it docs/OPES_MASTER_CHECKLIST.md; see DECISION D-P2-01).

## 1. Persisted collections (every state key in the engines)

| Collection | Target module | Checklist # | TS | Converted PR | Java | Gap notes |
|---|---|---|---|---|---|---|
| `patients` | patient_access | 1 | yes | #13 | typed (V2100) | see CHECKLIST_GAP_REPORT.md |
| `policies` | patient_access | 1,52 | yes | #13 | typed (V2200) | see CHECKLIST_GAP_REPORT.md |
| `verificationLogs` | patient_access | 52 | yes | #13 | typed (V2200) | see CHECKLIST_GAP_REPORT.md |
| `preconsults` | outpatient_clinical | 5,20 | yes | #14 | typed (V3100) | see CHECKLIST_GAP_REPORT.md |
| `vitals` | outpatient_clinical | 5 | yes | - | typed (V3100 triage_vitals) | see CHECKLIST_GAP_REPORT.md |
| `encounters` | outpatient_clinical | 5 | yes | #14 | typed (V3100) | see CHECKLIST_GAP_REPORT.md |
| `followups` | outpatient_clinical | 7,48 | yes | #14 | typed (V3100) | see CHECKLIST_GAP_REPORT.md |
| `inventory` | orders_medication | 16,58 | yes | #22 | typed pharmacy stock (V4100); non-drug supplies generic | see CHECKLIST_GAP_REPORT.md |
| `labOrders` | diagnostics | 12 | yes | #16 | typed (V5100) | see CHECKLIST_GAP_REPORT.md |
| `radiologyStudies` | diagnostics | 14 | yes | #16 | typed (V5100) | see CHECKLIST_GAP_REPORT.md |
| `wards` | inpatient_acute | 18 | yes | - | typed (V6100) | see CHECKLIST_GAP_REPORT.md |
| `beds` | inpatient_acute | 18 | yes | #18 | typed (V6100) | see CHECKLIST_GAP_REPORT.md |
| `admissions` | inpatient_acute | 18 | yes | #18 | typed (V6100) | see CHECKLIST_GAP_REPORT.md |
| `nursingNotes` | inpatient_acute | 19 | yes | #18 | typed (V6100) | see CHECKLIST_GAP_REPORT.md |
| `pregnancyRecords` | specialties | 23 | yes | #19 | typed (V7100) | see CHECKLIST_GAP_REPORT.md |
| `hivRecords` | specialties | 42,23 | yes | #19 | typed (V7100) | see CHECKLIST_GAP_REPORT.md |
| `alerts` | public_health | 45 | yes | #20 | typed (V8100) | see CHECKLIST_GAP_REPORT.md |
| `messages` | patient_engagement | 74,46 | yes | #21 | typed (V9100 staff chat) | see CHECKLIST_GAP_REPORT.md |
| `smsLogs` | patient_engagement | 48,92 | yes | #21 | typed (V9100 dispatch log) | see CHECKLIST_GAP_REPORT.md |
| `remoteConsults` | patient_engagement | 47 | yes | - | no; in flight | see CHECKLIST_GAP_REPORT.md |
| `resources` | hospital_operations | 2,59 | yes | #22 | typed (V11100) | see CHECKLIST_GAP_REPORT.md |
| `bookings` | hospital_operations | 2 | yes | #22 | typed (V11100, conflict check) | see CHECKLIST_GAP_REPORT.md |
| `shifts` | workforce | 70 | yes | #23 | generic scaffold; typed version in flight | see CHECKLIST_GAP_REPORT.md |
| `invoices` | revenue_cycle | 51,53 | yes | #17 | typed (V10100) | see CHECKLIST_GAP_REPORT.md |
| `payments` | revenue_cycle | 53 | yes | #17 | typed (V10100) | see CHECKLIST_GAP_REPORT.md |
| `gatewayConfigs` | revenue_cycle | 53 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `gatewayLogs` | revenue_cycle | 53 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `tariffPrices` | revenue_cycle | 50 | yes | - | typed (V10300, Pass 5i) | see CHECKLIST_GAP_REPORT.md |
| `accountingJournal` | revenue_cycle | 55 | yes | - | typed append-only (V10300, Pass 5i) | see CHECKLIST_GAP_REPORT.md |
| `payerConventions` | revenue_cycle | 52 | yes | - | typed (V10200) | see CHECKLIST_GAP_REPORT.md |
| `lettersOfGuarantee` | revenue_cycle | 52 | yes | - | typed (V10200) | see CHECKLIST_GAP_REPORT.md |
| `cashierShifts` | revenue_cycle | 53 | yes | - | typed (V10200) | see CHECKLIST_GAP_REPORT.md |
| `staffEmployees` | workforce | 70,71 | yes | - | typed (V12100) | see CHECKLIST_GAP_REPORT.md |
| `payrollSlips` | workforce | 71 | yes | - | typed (V12100) | see CHECKLIST_GAP_REPORT.md |
| `auditLogs` | governance | 87 | yes | #24 | typed hash chain (V15200) | see CHECKLIST_GAP_REPORT.md |
| `changeRequests` | governance | 76 | yes | - | typed (V15100) | see CHECKLIST_GAP_REPORT.md |
| `pharmacyRecords` | research_ctms | 81,86 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `licensingAgreements` | research_ctms | 81,85 | yes | - | generic scaffold; in flight | see CHECKLIST_GAP_REPORT.md |
| `deidentificationPipelines` | research_ctms | 81 | yes | #11 | generic scaffold; in flight | see CHECKLIST_GAP_REPORT.md |
| `scrubbingLogs` | analytics_ai | 84,87 | yes | #25 | generic scaffold (research_ctms); AI decision log is separate (V14100) | see CHECKLIST_GAP_REPORT.md |
| `studyProtocolSalts` | research_ctms | 81 | yes | #11 | policy classes only; in flight | see CHECKLIST_GAP_REPORT.md |
| `fhirDeadLetters` | platform | 86 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `zeroPhiClientIsolation` | platform | 87 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `users` | platform | 87 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `rbacRoles` | platform | 87,70 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `tenantHospitals` | platform | 85 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `globalAuditLogs` | platform | 85,87 | yes | - | platform chain in V15200 (AuditTrail.recordPlatform) | see CHECKLIST_GAP_REPORT.md |
| `platformSubscriptions` | platform | 85 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `facilityAccount` | platform | 85,93 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `generatedDocuments` | platform | 93 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `changelog` | platform | 88 | yes | #9 | typed sync queue (V1002) | see CHECKLIST_GAP_REPORT.md |
| `syncAuditLogs` | platform | 88 | yes | #9 | typed sync (V1002) | see CHECKLIST_GAP_REPORT.md |
| `terminologyConcepts` | platform | 90 | yes | - | typed (V15100) | see CHECKLIST_GAP_REPORT.md |
| `versionedForms` | platform | 91 | yes | - | typed (V15100) | see CHECKLIST_GAP_REPORT.md |
| `formSubmissions` | platform | 91 | yes | - | typed (V15100) | see CHECKLIST_GAP_REPORT.md |
| `workflowRules` | platform | 91 | yes | - | typed registry (V15100), no engine | see CHECKLIST_GAP_REPORT.md |
| `notificationTemplates` | platform | 92 | yes | - | typed (V9100) | see CHECKLIST_GAP_REPORT.md |
| `clinicianInboxTasks` | outpatient_clinical | 6 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `emergencyBays` | inpatient_acute | 20 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `icuNicuFlowsheets` | inpatient_acute | 21,24 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `surgicalTheatreCases` | inpatient_acute | 22 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `bloodBankUnits` | diagnostics | 17 | yes | - | no | see CHECKLIST_GAP_REPORT.md |
| `lastSyncTimestamp`, `isSimulatedOffline`, `currentUser`, `rememberMeEmail` | (client session scalars) | 87 | yes | - | n/a | not entities; replaced by auth/session |

**Totals (Pass 5i):** 62 persisted collections (+4 scalars). Typed Java tables exist for 39 (inventory counted once, pharmacy stock only); generic scaffold only for shifts, licensingAgreements, deidentificationPipelines, scrubbingLogs; no Java for the rest (gateway configs/logs, remote consults, pharmacy dispensation ingest, FHIR dead letters, identity/RBAC, control plane, documents, wave-2 acute-care seed entities).

### Totals per target module

| Module | Collections | Skeleton | None |
|---|---|---|---|
| patient_access | 3 | 3 | 0 |
| outpatient_clinical | 5 | 3 | 2 |
| orders_medication | 1 | 1 | 0 |
| diagnostics | 3 | 2 | 1 |
| inpatient_acute | 7 | 3 | 4 |
| specialties | 2 | 2 | 0 |
| public_health | 1 | 1 | 0 |
| patient_engagement | 3 | 2 | 1 |
| revenue_cycle | 9 | 2 | 7 |
| hospital_operations | 2 | 2 | 0 |
| workforce | 3 | 1 | 2 |
| governance | 2 | 1 | 1 |
| research_ctms | 4 | 2 | 2 |
| analytics_ai | 1 | 1 | 0 |
| platform | 16 | 2 | 14 |

## 2. Checklist Part 1 modules (1-100)

| # | Module | Domain module | Checklist status | TS | Java (PRs 10-25) | Related collections | Gap notes |
|---|---|---|---|---|---|---|---|
| 1 | Master Patient Index & Registration | patient_access | Not audited | partial (PatientDirectory, ClinicalIntakeWizard) | DONE (core) | patients, policies | see docs/CHECKLIST_GAP_REPORT.md |
| 2 | Scheduling & Appointments | patient_access | Not audited | partial (ResourcePlanner (bookings)) | PART | resources, bookings | see docs/CHECKLIST_GAP_REPORT.md |
| 3 | Queue & Patient Flow | patient_access | Not audited | partial ((none; preconsult queue only)) | PART | - | see docs/CHECKLIST_GAP_REPORT.md |
| 4 | Consent & e-Signature Management | patient_access | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 5 | Clinical Documentation & Charting (EMR) | outpatient_clinical | Exists – OK | partial (DoctorConsultation, PatientOverview) | DONE | preconsults, vitals, encounters | see docs/CHECKLIST_GAP_REPORT.md |
| 6 | Clinician Workspace & Task Inbox | outpatient_clinical | Built & verified | partial | NONE | clinicianInboxTasks | see docs/CHECKLIST_GAP_REPORT.md |
| 7 | Referral & Care Coordination | outpatient_clinical | Built & verified | partial (RemoteConsult (partial)) | PART | followups | see docs/CHECKLIST_GAP_REPORT.md |
| 8 | Computerised Provider Order Entry (CPOE) | orders_medication | Built & verified | partial | SCAF | - | see docs/CHECKLIST_GAP_REPORT.md |
| 9 | E-Prescribing & Medication Management | orders_medication | Exists – OK | partial | PART | - | see docs/CHECKLIST_GAP_REPORT.md |
| 10 | Clinical Decision Support | orders_medication | Built & verified | partial (evaluateCdsRules (vitals only)) | PART | - | see docs/CHECKLIST_GAP_REPORT.md |
| 11 | Clinical Pharmacy & Medication Safety | orders_medication | Built & verified | partial | SCAF | - | see docs/CHECKLIST_GAP_REPORT.md |
| 12 | Laboratory Information System (LIS) | diagnostics | Built & verified | partial | DONE | labOrders | see docs/CHECKLIST_GAP_REPORT.md |
| 13 | Anatomic Pathology & Cytology | diagnostics | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 14 | Radiology (RIS) & PACS | diagnostics | Exists – OK | partial | DONE (RIS) | radiologyStudies | see docs/CHECKLIST_GAP_REPORT.md |
| 15 | Procedure & Functional Diagnostics Suite | diagnostics | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 16 | Pharmacy Management | diagnostics | Exists – OK | partial | DONE (stock) | inventory | see docs/CHECKLIST_GAP_REPORT.md |
| 17 | Blood Bank & Transfusion | diagnostics | Built & verified | partial | NONE | bloodBankUnits | see docs/CHECKLIST_GAP_REPORT.md |
| 18 | Admission, Discharge & Transfer (ADT) | inpatient_acute | Exists – OK | partial | DONE | wards, beds, admissions | see docs/CHECKLIST_GAP_REPORT.md |
| 19 | Nursing Station & eMAR | inpatient_acute | Built & verified | partial | PART | nursingNotes | see docs/CHECKLIST_GAP_REPORT.md |
| 20 | Emergency Department | inpatient_acute | Built & verified | partial | NONE | preconsults, emergencyBays | see docs/CHECKLIST_GAP_REPORT.md |
| 21 | Critical Care (ICU/HDU) & Tele-ICU | inpatient_acute | Built & verified | partial | PART | icuNicuFlowsheets | see docs/CHECKLIST_GAP_REPORT.md |
| 22 | Operating Theatre, Anaesthesia & Surgery | inpatient_acute | Built & verified | partial | NONE | surgicalTheatreCases | see docs/CHECKLIST_GAP_REPORT.md |
| 23 | Maternity, Obstetrics & Gynaecology | inpatient_acute | Exists – OK | partial (SpecializedClinics (pregnancy enrol)) | PART | pregnancyRecords, hivRecords | see docs/CHECKLIST_GAP_REPORT.md |
| 24 | Paediatrics, Neonatology & NICU | inpatient_acute | Built & verified | partial | NONE | icuNicuFlowsheets | see docs/CHECKLIST_GAP_REPORT.md |
| 25 | Dental & Oral Health | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 26 | Ophthalmology & Optometry | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 27 | ENT & Audiology | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 28 | Oncology, Chemotherapy & Radiation Oncology | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 29 | Nephrology, Urology & Dialysis | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 30 | Cardiology, Pulmonology & Anticoagulation Clinic | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 31 | Neurology, Sleep Medicine & Genetics | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 32 | Behavioural Health & Psychiatry | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 33 | Physiotherapy, Rehabilitation, Prosthetics & Orthotics | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 34 | Clinical Nutrition & Dietetics | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 35 | Dermatology, Burns & Wound Care | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 36 | Fertility, IVF & Reproductive Health | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 37 | Sports Medicine, Pain & Integrative Medicine | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 38 | Transplant Management | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 39 | Home Health, Palliative & Hospice | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 40 | Occupational Health & Corporate Wellness | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 41 | Forensic Medicine & Medico-Legal Unit | specialties | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 42 | Vertical Disease Programmes | public_health | Not audited | partial (SpecializedClinics (HIV enrol)) | PART | hivRecords | see docs/CHECKLIST_GAP_REPORT.md |
| 43 | Immunisation (EPI) & Vaccine Cold Chain | public_health | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 44 | Community Health Worker (CHW) Mobile | public_health | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 45 | Disease Surveillance & Outbreak Response | public_health | Not audited | partial (PublicHealthAlerts) | PART | alerts | see docs/CHECKLIST_GAP_REPORT.md |
| 46 | Patient Portal & Mobile App | patient_engagement | Not audited | partial (PatientPortal) | PART | messages | see docs/CHECKLIST_GAP_REPORT.md |
| 47 | Telehealth & Remote Patient Monitoring | patient_engagement | Not audited | partial (RemoteConsult) | NONE | remoteConsults | see docs/CHECKLIST_GAP_REPORT.md |
| 48 | Patient CRM & Communications | patient_engagement | Not audited | partial (SMS log only) | PART | followups, smsLogs | see docs/CHECKLIST_GAP_REPORT.md |
| 49 | Contact Centre & Tele-Triage | patient_engagement | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 50 | Tariff, Price List & Package Management | revenue_cycle | Built & verified | partial | DONE (price list) **this PR** | tariffPrices | see docs/CHECKLIST_GAP_REPORT.md |
| 51 | Billing & Revenue Cycle | revenue_cycle | Not audited | no | PART | invoices | see docs/CHECKLIST_GAP_REPORT.md |
| 52 | Insurance, Third-Party Payers & Claims | revenue_cycle | Built & verified | partial | PART | policies, verificationLogs, payerConventions, lettersOfGuarantee | see docs/CHECKLIST_GAP_REPORT.md |
| 53 | Cashier, POS & Digital Payments | revenue_cycle | Built & verified | partial | PART | invoices, payments, gatewayConfigs, gatewayLogs, cashierShifts | see docs/CHECKLIST_GAP_REPORT.md |
| 54 | Clinical Coding & Documentation Improvement | revenue_cycle | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 55 | General Ledger & Accounting (ERP bridge) | revenue_cycle | Not audited | no | PART **this PR** | accountingJournal | see docs/CHECKLIST_GAP_REPORT.md |
| 56 | Budgeting, Treasury & Fixed Assets | revenue_cycle | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 57 | Charity, Donor & Grant Management | revenue_cycle | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 58 | Inventory, Procurement & Supply Chain | hospital_operations | Not audited | no | PART | inventory | see docs/CHECKLIST_GAP_REPORT.md |
| 59 | Biomedical Asset & Equipment Maintenance | hospital_operations | Not audited | no | PART | resources | see docs/CHECKLIST_GAP_REPORT.md |
| 60 | Central Sterile Supply (CSSD) | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 61 | Housekeeping & Environmental Services | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 62 | Dietary & Food Services | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 63 | Linen & Laundry | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 64 | Medical Waste Management | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 65 | Mortuary | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 66 | Porter & Internal Patient Transport | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 67 | Ambulance & Fleet | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 68 | Visitor, Security & Parking | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 69 | Facility, Utilities & Emergency Preparedness | hospital_operations | Not audited | no | NONE (each) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 70 | HR, Credentialing & Rostering | workforce | Not audited | no | PART | shifts, staffEmployees, rbacRoles | see docs/CHECKLIST_GAP_REPORT.md |
| 71 | Payroll & Staff Benefits | workforce | Built & verified | partial | DONE | staffEmployees, payrollSlips | see docs/CHECKLIST_GAP_REPORT.md |
| 72 | Staff Learning & Certification (LMS) | workforce | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 73 | Academic & Medical Education | workforce | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 74 | Secure Clinical Communication | workforce | Not audited | partial (ClinicianCommunication) | PART | messages | see docs/CHECKLIST_GAP_REPORT.md |
| 75 | Infection Prevention & Control | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 76 | Incident, Risk & Quality Management | governance | Not audited | no | PART | changeRequests | see docs/CHECKLIST_GAP_REPORT.md |
| 77 | Committees, Policies & Document Control | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 78 | Medical-Legal & Release of Information | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 79 | Health Information Management (Medical Records) | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 80 | Patient Relations, Social Work & Chaplaincy | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 81 | Clinical Trials & Research (CTMS) | research_ctms | Built & verified | partial (research export/de-id stack) | PART / SCAF | pharmacyRecords, licensingAgreements, deidentificationPipelines, studyProtocolSalts | see docs/CHECKLIST_GAP_REPORT.md |
| 82 | Analytics, BI & Population Health | analytics_ai | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 83 | Data Warehouse & Master Data | analytics_ai | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 84 | AI Services Layer | analytics_ai | Not audited | partial (server NER scrub) | PART | scrubbingLogs | see docs/CHECKLIST_GAP_REPORT.md |
| 85 | Multi-Tenant Administration & Subscription | platform | Built & verified | partial (SaasPlatformAdmin) | PART | licensingAgreements, tenantHospitals, globalAuditLogs, platformSubscriptions, facilityAccount | see docs/CHECKLIST_GAP_REPORT.md |
| 86 | Interoperability & API Gateway | platform | Not audited | partial (IntegrationGateway) | NONE | pharmacyRecords, fhirDeadLetters | see docs/CHECKLIST_GAP_REPORT.md |
| 87 | Security, Privacy & Compliance | platform | Built & verified | partial (auth/rules/audit log) | PART | auditLogs, scrubbingLogs, zeroPhiClientIsolation, users, rbacRoles, globalAuditLogs | see docs/CHECKLIST_GAP_REPORT.md |
| 88 | Offline Sync & Edge Resilience | platform | Exists – OK | partial (sync queue (simulated)) | DONE (protocol) | changelog, syncAuditLogs | see docs/CHECKLIST_GAP_REPORT.md |
| 89 | Developer Marketplace & White-Label | platform | Not audited | partial ((none)) | OUT (in flight) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 90 | Terminology Service | platform | Built & verified | partial | PART | terminologyConcepts | see docs/CHECKLIST_GAP_REPORT.md |
| 91 | Form Builder & Workflow / Rules Engine | platform | Built & verified | partial | PART | versionedForms, formSubmissions, workflowRules | see docs/CHECKLIST_GAP_REPORT.md |
| 92 | Notification & Messaging Engine | platform | Built & verified | partial | PART | smsLogs, notificationTemplates | see docs/CHECKLIST_GAP_REPORT.md |
| 93 | Document, Print & Verification Service | platform | Exists – OK | partial (DocumentTemplates) | NONE | facilityAccount, generatedDocuments | see docs/CHECKLIST_GAP_REPORT.md |
| 94 | Localisation & Regional Compliance | platform | Exists – OK | partial (translations.ts (en/fr/es/pidgin/fulfulde)) | OUT (frontend) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 95 | Observability, Backup & Disaster Recovery | platform | Not audited | no | OUT (in flight, hardening/scheduler; infra) | - | see docs/CHECKLIST_GAP_REPORT.md |
| 96 | Long-Term Care & Nursing Homes | specialties | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 97 | School Health | specialties | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 98 | Correctional (Prison) Health | specialties | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 99 | Pharmacovigilance & Medical Device Vigilance | governance | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |
| 100 | Clinical Photography & Media Management | outpatient_clinical | Not audited | no | NONE | - | see docs/CHECKLIST_GAP_REPORT.md |

**Modules listed: 100** (blueprint says 100; 0 number(s) not found by the parser - verify: []).

### Totals per domain module

| Domain module | Checklist modules | TS (blueprint-claimed built/exists) | TS (any implementation) | Java skeleton | Java complete |
|---|---|---|---|---|---|
| patient_access | 4 | 0 | 3 | 2 | 0 |
| outpatient_clinical | 4 | 3 | 3 | 2 | 0 |
| orders_medication | 4 | 4 | 4 | 0 | 0 |
| diagnostics | 6 | 4 | 4 | 3 | 0 |
| inpatient_acute | 7 | 7 | 7 | 4 | 0 |
| specialties | 20 | 0 | 0 | 0 | 0 |
| public_health | 4 | 0 | 2 | 2 | 0 |
| patient_engagement | 4 | 0 | 3 | 2 | 0 |
| revenue_cycle | 8 | 3 | 3 | 3 | 0 |
| hospital_operations | 12 | 0 | 0 | 2 | 0 |
| workforce | 5 | 1 | 2 | 2 | 0 |
| governance | 7 | 0 | 0 | 0 | 0 |
| research_ctms | 1 | 1 | 1 | 1 | 0 |
| analytics_ai | 3 | 0 | 1 | 1 | 0 |
| platform | 11 | 8 | 10 | 3 | 0 |
| **Total** | 100 | 31 | 43 | 27 | 0 |

## 3. What the Pass 1 skeleton (PRs 13-25) dropped (HISTORICAL, superseded by Pass 3/4; see CHECKLIST_GAP_REPORT.md)

- **Entities not converted at all (34):** `vitals`, `wards`, `remoteConsults`, `gatewayConfigs`, `gatewayLogs`, `tariffPrices`, `accountingJournal`, `payerConventions`, `lettersOfGuarantee`, `cashierShifts`, `staffEmployees`, `payrollSlips`, `changeRequests`, `pharmacyRecords`, `licensingAgreements`, `fhirDeadLetters`, `zeroPhiClientIsolation`, `users`, `rbacRoles`, `tenantHospitals`, `globalAuditLogs`, `platformSubscriptions`, `facilityAccount`, `generatedDocuments`, `terminologyConcepts`, `versionedForms`, `formSubmissions`, `workflowRules`, `notificationTemplates`, `clinicianInboxTasks`, `emergencyBays`, `icuNicuFlowsheets`, `surgicalTheatreCases`, `bloodBankUnits`
- **Typing:** every converted entity is a JSON `data` payload in the generic DocumentStore (PR 12) - no columns, constraints, enums or relations (violates Definition of Done).
- **Business rules dropped:** all 24 rules in BUSINESS_RULES.md (triage scoring, CDS, NEWS2, inventory decrement, payment balance, bed state machine, lab lifecycle, PEC, cashier, payroll...).
- **Workflows dropped:** every status transition (WF-01..WF-17); skeletons are CRUD + optimistic locking only.
- **Side effects dropped:** encounter->inventory decrement, encounter->follow-up, queue removal, admit->bed occupied, discharge->bed cleaning, payment->invoice balance.
- **Sync handlers:** none per entity (only the generic endpoint, flag off, no client consumer).
- **Data migration:** only a generic script (PR 12); no reconciliation counts for localStorage/Firestore.
- **Screens:** no frontend switch-over; 57 components still read localStorage only.
- **Firestore-only server features** (18 Express endpoints; 11 collections): research/de-id exports, step-up MFA, FHIR ingest/DLQ, pipelines, scrubbing logs, salts: only policy/pseudonymiser/scrubber parity (PR 11) and NER request shape (PR 25) exist; export jobs, pipelines, licensing agreements, dead letters, pharmacy dispensations have no Java counterpart.
- **Wave 1/2 modules** (payer conventions, PEC, cashier shifts, payroll slips, terminology, forms, workflow rules, notification templates, change requests, clinician inbox, ED bays, ICU/NICU, theatre, blood bank): none converted.
