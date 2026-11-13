# COVERAGE MATRIX

Legend. **TS** = exists in the current TypeScript app: `partial` = some implementation exists (the blueprint status column is self-reported and was NOT accepted as `yes`: e.g. module 16 FEFO is display-only, 53 cashier totals are never fed by payments, 18 has no discharge clearance); `no` = nothing found. Collections table: `yes` = the collection exists in TS. **Java (PRs 10-25)**: `partial` = a generic JSON `DocumentStore` skeleton exists (no typed columns, no business rules, no workflow); `no` = nothing. **No module qualifies as `yes`**; PRs 13-25 will be superseded in Pass 3. Checklist = `OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md` (the brief calls it docs/OPES_MASTER_CHECKLIST.md; see DECISION D-P2-01).

## 1. Persisted collections (every state key in the engines)

| Collection | Target module | Checklist # | TS | Converted PR | Java | Gap notes |
|---|---|---|---|---|---|---|
| `patients` | patient_access | 1 | yes | #13 | partial | JSON document only; no MPI dedupe/merge, photo, guarantor, biometrics |
| `policies` | patient_access | 1,52 | yes | #13 | partial | insurance policy as JSON |
| `verificationLogs` | patient_access | 52 | yes | #13 | partial | verification log; simulated result |
| `preconsults` | outpatient_clinical | 5,20 | yes | #14 | partial | queue entry; acuity rules (BR-001) NOT ported |
| `vitals` | outpatient_clinical | 5 | yes | - | no | TriageVitalsRecord not converted by any PR |
| `encounters` | outpatient_clinical | 5 | yes | #14 | partial | JSON; BR-006 side effects not ported |
| `followups` | outpatient_clinical | 7,48 | yes | #14 | partial | status machine not ported |
| `inventory` | orders_medication | 16,58 | yes | #22 | partial | PR22 put it in hospital_operations as JSON; recommend pharmacy stock in orders_medication (event-sourced movements, batch/expiry/FEFO), general supply in hospital_operations |
| `labOrders` | diagnostics | 12 | yes | #16 | partial | JSON; lifecycle BR-012 not ported |
| `radiologyStudies` | diagnostics | 14 | yes | #16 | partial | JSON |
| `wards` | inpatient_acute | 18 | yes | - | no | wards not in PR18 (admissions, beds, nursing notes only) |
| `beds` | inpatient_acute | 18 | yes | #18 | partial | JSON; no bed history/states machine |
| `admissions` | inpatient_acute | 18 | yes | #18 | partial | JSON; no transfers/care team/clearance |
| `nursingNotes` | inpatient_acute | 19 | yes | #18 | partial | JSON |
| `pregnancyRecords` | specialties | 23 | yes | #19 | partial | JSON; no partograph/ANC schedule |
| `hivRecords` | specialties | 42,23 | yes | #19 | partial | JSON; vertical programme belongs to public_health (checklist 42) - decide in Pass 3C |
| `alerts` | public_health | 45 | yes | #20 | partial | JSON |
| `messages` | patient_engagement | 74,46 | yes | #21 | partial | staff chat is checklist 74 (workforce); PR21 treated as patient messaging |
| `smsLogs` | patient_engagement | 48,92 | yes | #21 | partial | JSON; no delivery tracking |
| `remoteConsults` | patient_engagement | 47 | yes | - | no | not converted |
| `resources` | hospital_operations | 2,59 | yes | #22 | partial | JSON |
| `bookings` | hospital_operations | 2 | yes | #22 | partial | JSON; no conflict check (BR gap) |
| `shifts` | workforce | 70 | yes | #23 | partial | JSON |
| `invoices` | revenue_cycle | 51,53 | yes | #17 | partial | JSON; mandatory idempotency added; BR-010 quirks not fixed |
| `payments` | revenue_cycle | 53 | yes | #17 | partial | JSON |
| `gatewayConfigs` | revenue_cycle | 53 | yes | - | no | not converted; mobile money ports needed |
| `gatewayLogs` | revenue_cycle | 53 | yes | - | no | not converted |
| `tariffPrices` | revenue_cycle | 50 | yes | - | no | not converted |
| `accountingJournal` | revenue_cycle | 55 | yes | - | no | not converted |
| `payerConventions` | revenue_cycle | 52 | yes | - | no | not converted |
| `lettersOfGuarantee` | revenue_cycle | 52 | yes | - | no | not converted |
| `cashierShifts` | revenue_cycle | 53 | yes | - | no | not converted |
| `staffEmployees` | workforce | 70,71 | yes | - | no | not converted |
| `payrollSlips` | workforce | 71 | yes | - | no | not converted; BR-017 |
| `auditLogs` | governance | 87 | yes | #24 | partial | append-only JSON |
| `changeRequests` | governance | 76 | yes | - | no | not converted |
| `pharmacyRecords` | research_ctms | 81,86 | yes | - | no | Firestore pharmacyDispensations |
| `licensingAgreements` | research_ctms | 81,85 | yes | - | no | Firestore licensingAgreements; PR11 policy only |
| `deidentificationPipelines` | research_ctms | 81 | yes | #11 | partial | Firestore; PR11 = policy/pseudonymiser, not storage |
| `scrubbingLogs` | analytics_ai | 84,87 | yes | #25 | partial | PR25 = scrub requests/decisions (new shape), not the legacy log |
| `studyProtocolSalts` | research_ctms | 81 | yes | #11 | partial | Firestore; salt handling partial |
| `fhirDeadLetters` | platform | 86 | yes | - | no | Firestore; interoperability |
| `zeroPhiClientIsolation` | platform | 87 | yes | - | no | client flag |
| `users` | platform | 87 | yes | - | no | Keycloak (PR3) replaces; user migration is Pass 4 |
| `rbacRoles` | platform | 87,70 | yes | - | no | RBAC matrix; Part 11 in Pass 5 |
| `tenantHospitals` | platform | 85 | yes | - | no | control plane |
| `globalAuditLogs` | platform | 85,87 | yes | - | no | control-plane audit |
| `platformSubscriptions` | platform | 85 | yes | - | no | subscription; Part 14 in Pass 5 |
| `facilityAccount` | platform | 85,93 | yes | - | no | facility settings/branding; Part 10 |
| `generatedDocuments` | platform | 93 | yes | - | no | document service |
| `changelog` | platform | 88 | yes | #9 | partial | sync queue; PR9 protocol + endpoint (flag off), no consumer |
| `syncAuditLogs` | platform | 88 | yes | #9 | partial | sync audit |
| `terminologyConcepts` | platform | 90 | yes | - | no | not converted |
| `versionedForms` | platform | 91 | yes | - | no | not converted |
| `formSubmissions` | platform | 91 | yes | - | no | not converted |
| `workflowRules` | platform | 91 | yes | - | no | toggle only; no engine |
| `notificationTemplates` | platform | 92 | yes | - | no | not converted |
| `clinicianInboxTasks` | outpatient_clinical | 6 | yes | - | no | wave2; not converted |
| `emergencyBays` | inpatient_acute | 20 | yes | - | no | wave2; not converted |
| `icuNicuFlowsheets` | inpatient_acute | 21,24 | yes | - | no | wave2; NEWS2 BR-003 |
| `surgicalTheatreCases` | inpatient_acute | 22 | yes | - | no | wave2; not converted |
| `bloodBankUnits` | diagnostics | 17 | yes | - | no | wave2; not converted |
| `lastSyncTimestamp`, `isSimulatedOffline`, `currentUser`, `rememberMeEmail` | (client session scalars) | 87 | yes | - | n/a | not entities; replaced by auth/session |

**Totals:** 62 persisted collections (+4 scalars). Skeleton exists for 28; **34 have no Java counterpart at all**; 0 are production-complete.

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
| 1 | Master Patient Index & Registration | patient_access | Not audited | partial (PatientDirectory, ClinicalIntakeWizard) | partial | patients, policies | Skeleton only; PatientDirectory, ClinicalIntakeWizard |
| 2 | Scheduling & Appointments | patient_access | Not audited | partial (ResourcePlanner (bookings)) | partial | resources, bookings | Skeleton only; ResourcePlanner (bookings) |
| 3 | Queue & Patient Flow | patient_access | Not audited | partial ((none; preconsult queue only)) | no | - | No Java; (none; preconsult queue only) |
| 4 | Consent & e-Signature Management | patient_access | Not audited | no | no | - | No Java |
| 5 | Clinical Documentation & Charting (EMR) | outpatient_clinical | Exists – OK | partial (DoctorConsultation, PatientOverview) | partial | preconsults, vitals, encounters | Skeleton only; DoctorConsultation, PatientOverview |
| 6 | Clinician Workspace & Task Inbox | outpatient_clinical | Built & verified | partial | no | clinicianInboxTasks | No Java |
| 7 | Referral & Care Coordination | outpatient_clinical | Built & verified | partial (RemoteConsult (partial)) | partial | followups | Skeleton only; RemoteConsult (partial) |
| 8 | Computerised Provider Order Entry (CPOE) | orders_medication | Built & verified | partial | no | - | No Java |
| 9 | E-Prescribing & Medication Management | orders_medication | Exists – OK | partial | no | - | No Java |
| 10 | Clinical Decision Support | orders_medication | Built & verified | partial (evaluateCdsRules (vitals only)) | no | - | No Java; evaluateCdsRules (vitals only) |
| 11 | Clinical Pharmacy & Medication Safety | orders_medication | Built & verified | partial | no | - | No Java |
| 12 | Laboratory Information System (LIS) | diagnostics | Built & verified | partial | partial | labOrders | Skeleton only |
| 13 | Anatomic Pathology & Cytology | diagnostics | Not audited | no | no | - | No Java |
| 14 | Radiology (RIS) & PACS | diagnostics | Exists – OK | partial | partial | radiologyStudies | Skeleton only |
| 15 | Procedure & Functional Diagnostics Suite | diagnostics | Not audited | no | no | - | No Java |
| 16 | Pharmacy Management | diagnostics | Exists – OK | partial | partial | inventory | Skeleton only |
| 17 | Blood Bank & Transfusion | diagnostics | Built & verified | partial | no | bloodBankUnits | No Java |
| 18 | Admission, Discharge & Transfer (ADT) | inpatient_acute | Exists – OK | partial | partial | wards, beds, admissions | Skeleton only |
| 19 | Nursing Station & eMAR | inpatient_acute | Built & verified | partial | partial | nursingNotes | Skeleton only |
| 20 | Emergency Department | inpatient_acute | Built & verified | partial | partial | preconsults, emergencyBays | Skeleton only |
| 21 | Critical Care (ICU/HDU) & Tele-ICU | inpatient_acute | Built & verified | partial | no | icuNicuFlowsheets | No Java |
| 22 | Operating Theatre, Anaesthesia & Surgery | inpatient_acute | Built & verified | partial | no | surgicalTheatreCases | No Java |
| 23 | Maternity, Obstetrics & Gynaecology | inpatient_acute | Exists – OK | partial (SpecializedClinics (pregnancy enrol)) | partial | pregnancyRecords, hivRecords | Skeleton only; SpecializedClinics (pregnancy enrol) |
| 24 | Paediatrics, Neonatology & NICU | inpatient_acute | Built & verified | partial | no | icuNicuFlowsheets | No Java |
| 25 | Dental & Oral Health | specialties | Not audited | no | no | - | No Java |
| 26 | Ophthalmology & Optometry | specialties | Not audited | no | no | - | No Java |
| 27 | ENT & Audiology | specialties | Not audited | no | no | - | No Java |
| 28 | Oncology, Chemotherapy & Radiation Oncology | specialties | Not audited | no | no | - | No Java |
| 29 | Nephrology, Urology & Dialysis | specialties | Not audited | no | no | - | No Java |
| 30 | Cardiology, Pulmonology & Anticoagulation Clinic | specialties | Not audited | no | no | - | No Java |
| 31 | Neurology, Sleep Medicine & Genetics | specialties | Not audited | no | no | - | No Java |
| 32 | Behavioural Health & Psychiatry | specialties | Not audited | no | no | - | No Java |
| 33 | Physiotherapy, Rehabilitation, Prosthetics & Orthotics | specialties | Not audited | no | no | - | No Java |
| 34 | Clinical Nutrition & Dietetics | specialties | Not audited | no | no | - | No Java |
| 35 | Dermatology, Burns & Wound Care | specialties | Not audited | no | no | - | No Java |
| 36 | Fertility, IVF & Reproductive Health | specialties | Not audited | no | no | - | No Java |
| 37 | Sports Medicine, Pain & Integrative Medicine | specialties | Not audited | no | no | - | No Java |
| 38 | Transplant Management | specialties | Not audited | no | no | - | No Java |
| 39 | Home Health, Palliative & Hospice | specialties | Not audited | no | no | - | No Java |
| 40 | Occupational Health & Corporate Wellness | specialties | Not audited | no | no | - | No Java |
| 41 | Forensic Medicine & Medico-Legal Unit | specialties | Not audited | no | no | - | No Java |
| 42 | Vertical Disease Programmes | public_health | Not audited | partial (SpecializedClinics (HIV enrol)) | partial | hivRecords | Skeleton only; SpecializedClinics (HIV enrol) |
| 43 | Immunisation (EPI) & Vaccine Cold Chain | public_health | Not audited | no | no | - | No Java |
| 44 | Community Health Worker (CHW) Mobile | public_health | Not audited | no | no | - | No Java |
| 45 | Disease Surveillance & Outbreak Response | public_health | Not audited | partial (PublicHealthAlerts) | partial | alerts | Skeleton only; PublicHealthAlerts |
| 46 | Patient Portal & Mobile App | patient_engagement | Not audited | partial (PatientPortal) | partial | messages | Skeleton only; PatientPortal |
| 47 | Telehealth & Remote Patient Monitoring | patient_engagement | Not audited | partial (RemoteConsult) | no | remoteConsults | No Java; RemoteConsult |
| 48 | Patient CRM & Communications | patient_engagement | Not audited | partial (SMS log only) | partial | followups, smsLogs | Skeleton only; SMS log only |
| 49 | Contact Centre & Tele-Triage | patient_engagement | Not audited | no | no | - | No Java |
| 50 | Tariff, Price List & Package Management | revenue_cycle | Built & verified | partial | no | tariffPrices | No Java |
| 51 | Billing & Revenue Cycle | revenue_cycle | Not audited | no | partial | invoices | Skeleton only |
| 52 | Insurance, Third-Party Payers & Claims | revenue_cycle | Built & verified | partial | partial | policies, verificationLogs, payerConventions, lettersOfGuarantee | Skeleton only |
| 53 | Cashier, POS & Digital Payments | revenue_cycle | Built & verified | partial | partial | invoices, payments, gatewayConfigs, gatewayLogs, cashierShifts | Skeleton only |
| 54 | Clinical Coding & Documentation Improvement | revenue_cycle | Not audited | no | no | - | No Java |
| 55 | General Ledger & Accounting (ERP bridge) | revenue_cycle | Not audited | no | no | accountingJournal | No Java |
| 56 | Budgeting, Treasury & Fixed Assets | revenue_cycle | Not audited | no | no | - | No Java |
| 57 | Charity, Donor & Grant Management | revenue_cycle | Not audited | no | no | - | No Java |
| 58 | Inventory, Procurement & Supply Chain | hospital_operations | Not audited | no | partial | inventory | Skeleton only |
| 59 | Biomedical Asset & Equipment Maintenance | hospital_operations | Not audited | no | partial | resources | Skeleton only |
| 60 | Central Sterile Supply (CSSD) | hospital_operations | Not audited | no | no | - | No Java |
| 61 | Housekeeping & Environmental Services | hospital_operations | Not audited | no | no | - | No Java |
| 62 | Dietary & Food Services | hospital_operations | Not audited | no | no | - | No Java |
| 63 | Linen & Laundry | hospital_operations | Not audited | no | no | - | No Java |
| 64 | Medical Waste Management | hospital_operations | Not audited | no | no | - | No Java |
| 65 | Mortuary | hospital_operations | Not audited | no | no | - | No Java |
| 66 | Porter & Internal Patient Transport | hospital_operations | Not audited | no | no | - | No Java |
| 67 | Ambulance & Fleet | hospital_operations | Not audited | no | no | - | No Java |
| 68 | Visitor, Security & Parking | hospital_operations | Not audited | no | no | - | No Java |
| 69 | Facility, Utilities & Emergency Preparedness | hospital_operations | Not audited | no | no | - | No Java |
| 70 | HR, Credentialing & Rostering | workforce | Not audited | no | partial | shifts, staffEmployees, rbacRoles | Skeleton only |
| 71 | Payroll & Staff Benefits | workforce | Built & verified | partial | no | staffEmployees, payrollSlips | No Java |
| 72 | Staff Learning & Certification (LMS) | workforce | Not audited | no | no | - | No Java |
| 73 | Academic & Medical Education | workforce | Not audited | no | no | - | No Java |
| 74 | Secure Clinical Communication | workforce | Not audited | partial (ClinicianCommunication) | partial | messages | Skeleton only; ClinicianCommunication |
| 75 | Infection Prevention & Control | governance | Not audited | no | no | - | No Java |
| 76 | Incident, Risk & Quality Management | governance | Not audited | no | no | changeRequests | No Java |
| 77 | Committees, Policies & Document Control | governance | Not audited | no | no | - | No Java |
| 78 | Medical-Legal & Release of Information | governance | Not audited | no | no | - | No Java |
| 79 | Health Information Management (Medical Records) | governance | Not audited | no | no | - | No Java |
| 80 | Patient Relations, Social Work & Chaplaincy | governance | Not audited | no | no | - | No Java |
| 81 | Clinical Trials & Research (CTMS) | research_ctms | Built & verified | partial (research export/de-id stack) | partial | pharmacyRecords, licensingAgreements, deidentificationPipelines, studyProtocolSalts | Skeleton only; research export/de-id stack |
| 82 | Analytics, BI & Population Health | analytics_ai | Not audited | no | no | - | No Java |
| 83 | Data Warehouse & Master Data | analytics_ai | Not audited | no | no | - | No Java |
| 84 | AI Services Layer | analytics_ai | Not audited | partial (server NER scrub) | partial | scrubbingLogs | Skeleton only; server NER scrub |
| 85 | Multi-Tenant Administration & Subscription | platform | Built & verified | partial (SaasPlatformAdmin) | no | licensingAgreements, tenantHospitals, globalAuditLogs, platformSubscriptions, facilityAccount | No Java; SaasPlatformAdmin |
| 86 | Interoperability & API Gateway | platform | Not audited | partial (IntegrationGateway) | no | pharmacyRecords, fhirDeadLetters | No Java; IntegrationGateway |
| 87 | Security, Privacy & Compliance | platform | Built & verified | partial (auth/rules/audit log) | partial | auditLogs, scrubbingLogs, zeroPhiClientIsolation, users, rbacRoles, globalAuditLogs | Skeleton only; auth/rules/audit log |
| 88 | Offline Sync & Edge Resilience | platform | Exists – OK | partial (sync queue (simulated)) | partial | changelog, syncAuditLogs | Skeleton only; sync queue (simulated) |
| 89 | Developer Marketplace & White-Label | platform | Not audited | partial ((none)) | no | - | No Java; (none) |
| 90 | Terminology Service | platform | Built & verified | partial | no | terminologyConcepts | No Java |
| 91 | Form Builder & Workflow / Rules Engine | platform | Built & verified | partial | no | versionedForms, formSubmissions, workflowRules | No Java |
| 92 | Notification & Messaging Engine | platform | Built & verified | partial | partial | smsLogs, notificationTemplates | Skeleton only |
| 93 | Document, Print & Verification Service | platform | Exists – OK | partial (DocumentTemplates) | no | facilityAccount, generatedDocuments | No Java; DocumentTemplates |
| 94 | Localisation & Regional Compliance | platform | Exists – OK | partial (translations.ts (en/fr/es/pidgin/fulfulde)) | no | - | No Java; translations.ts (en/fr/es/pidgin/fulfulde) |
| 95 | Observability, Backup & Disaster Recovery | platform | Not audited | no | no | - | No Java |
| 96 | Long-Term Care & Nursing Homes | specialties | Not audited | no | no | - | No Java |
| 97 | School Health | specialties | Not audited | no | no | - | No Java |
| 98 | Correctional (Prison) Health | specialties | Not audited | no | no | - | No Java |
| 99 | Pharmacovigilance & Medical Device Vigilance | governance | Not audited | no | no | - | No Java |
| 100 | Clinical Photography & Media Management | outpatient_clinical | Not audited | no | no | - | No Java |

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

## 3. What the Pass 1 skeleton (PRs 13-25) dropped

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
