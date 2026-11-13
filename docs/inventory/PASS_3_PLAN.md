# PASS 3 PLAN - what must exist before each module is "done"

Order: **3A** patient_access, outpatient_clinical, orders_medication -> **3B** diagnostics, inpatient_acute -> **3C** specialties, public_health -> **3D** patient_engagement, revenue_cycle, hospital_operations, workforce, governance, research_ctms, analytics_ai. `platform` items are delivered across Passes 3-5 (identity, sync, flags, terminology, forms, notifications, documents) and are listed last.

Every module PR must satisfy the Definition of Done in the master brief. Common to ALL modules (not repeated below): typed tables with constraints + `tenant_id`/`facility_id` + RLS USING+WITH CHECK; permissions per role enforced server-side; sync handlers (docs/SYNC_PROTOCOL.md); data migration with counts+checksums; unit + RLS read/write + workflow + parity tests; OpenAPI + regenerated TS client; frontend switchable behind a per-tenant flag (default OFF); every known bug listed gets a FAILING test first, then the fix, listed in the PR.

**CLINICAL-RISK flag required** on PRs touching: medication, orders, results, allergies, triage, vital signs, billing amounts.

## 3A - `patient_access`

**Checklist modules in scope:** 1 Master Patient Index & Registration; 2 Scheduling & Appointments; 3 Queue & Patient Flow; 4 Consent & e-Signature Management

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `patients` | `Patient[]` | 1 | PR #13 | JSON document only; no MPI dedupe/merge, photo, guarantor, biometrics |
| `policies` | `PatientInsurancePolicy[]` | 1,52 | PR #13 | insurance policy as JSON |
| `verificationLogs` | `InsuranceVerificationLog[]` | 52 | PR #13 | verification log; simulated result |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-004

**Screens to switch behind the flag (components, see SCREENS.md):** PatientDirectory, ClinicalIntakeWizard, CameraBarcodeScannerModal, LoginView

**Workflows (WORKFLOWS.md):** WF-01 steps 1; WF-16

**Known defects to fix (failing test first):**
- Clinic number from array length (BR-004) -> per-facility sequence
- Patient portal exposes any patient by substring (WF-17) -> belongs to patient_engagement but needs the MPI patient<->account link built here
- Duplicate detection / merge absent (checklist 1)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 1 Master Patient Index & Registration; 2 Scheduling & Appointments; 3 Queue & Patient Flow; 4 Consent & e-Signature Management

## 3A - `outpatient_clinical`

**Checklist modules in scope:** 5 Clinical Documentation & Charting (EMR); 6 Clinician Workspace & Task Inbox; 7 Referral & Care Coordination; 100 Clinical Photography & Media Management

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `preconsults` | `PreconsultRecord[]` | 5,20 | PR #14 | queue entry; acuity rules (BR-001) NOT ported |
| `vitals` | `TriageVitalsRecord[]` | 5 | - | TriageVitalsRecord not converted by any PR |
| `encounters` | `ClinicalEncounter[]` | 5 | PR #14 | JSON; BR-006 side effects not ported |
| `followups` | `FollowUpRecord[]` | 7,48 | PR #14 | status machine not ported |
| `clinicianInboxTasks` | `ClinicianInboxTask[]` | 6 | - | wave2; not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-001, BR-002, BR-005, BR-006, BR-014

**Screens to switch behind the flag (components, see SCREENS.md):** TriageStation, DoctorConsultation, PatientOverview, FollowUpTracker, EncounterSlipModal, PatientHistoryPdfModal, VitalsTrendChart, PatientVitalsTrend, MobileAppSimulator

**Workflows (WORKFLOWS.md):** WF-01; WF-10 (request side)

**Known defects to fix (failing test first):**
- Substring-based emergency override in triage (BR-001)
- Zero vitals treated as missing (BR-001/002)
- Queue removal deletes all entries of a patient (BR-006)
- Encounter side effects not atomic (BR-006)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 100 Clinical Photography & Media Management

## 3A - `orders_medication`

**Checklist modules in scope:** 8 Computerised Provider Order Entry (CPOE); 9 E-Prescribing & Medication Management; 10 Clinical Decision Support; 11 Clinical Pharmacy & Medication Safety

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `inventory` | `InventoryItem[]` | 16,58 | PR #22 | PR22 put it in hospital_operations as JSON; recommend pharmacy stock in orders_medication (event-sourced movements, batch/expiry/FEFO), general supply in hospital_operations |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-007, BR-008, BR-009

**Screens to switch behind the flag (components, see SCREENS.md):** PrescriptionHelper, PharmacyInventory, SmartInventoryDashboard, RestockManifestModal

**Workflows (WORKFLOWS.md):** WF-01 steps 3-4

**Known defects to fix (failing test first):**
- Silent clamp to 0 on over-dispense (BR-007)
- No FEFO/expiry enforcement (BR-007)
- No allergy/interaction/max-dose checks anywhere (add as configurable placeholders -> CLINICAL_REVIEW_TODO)
- Dosing lives in UI and matches by free-text name (BR-008)
- Restock overwrites expiry (BR-007)
- No dose validation in calculator (BR-009)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** none

## 3B - `diagnostics`

**Checklist modules in scope:** 12 Laboratory Information System (LIS); 13 Anatomic Pathology & Cytology; 14 Radiology (RIS) & PACS; 15 Procedure & Functional Diagnostics Suite; 16 Pharmacy Management; 17 Blood Bank & Transfusion

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `labOrders` | `LabOrderRequest[]` | 12 | PR #16 | JSON; lifecycle BR-012 not ported |
| `radiologyStudies` | `RadiologyStudy[]` | 14 | PR #16 | JSON |
| `bloodBankUnits` | `BloodBankUnitRecord[]` | 17 | - | wave2; not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-012, BR-013

**Screens to switch behind the flag (components, see SCREENS.md):** LabManagementDashboard, LabImagingWorkflow

**Workflows (WORKFLOWS.md):** WF-02; WF-03

**Known defects to fix (failing test first):**
- Accession from array length (BR-012)
- Verifier defaults to named demo doctor; verifier may equal performer (BR-012)
- Result flags UI-supplied; reference ranges not stored (BR-012)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 13 Anatomic Pathology & Cytology; 15 Procedure & Functional Diagnostics Suite

## 3B - `inpatient_acute`

**Checklist modules in scope:** 18 Admission, Discharge & Transfer (ADT); 19 Nursing Station & eMAR; 20 Emergency Department; 21 Critical Care (ICU/HDU) & Tele-ICU; 22 Operating Theatre, Anaesthesia & Surgery; 23 Maternity, Obstetrics & Gynaecology; 24 Paediatrics, Neonatology & NICU

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `wards` | `Ward[]` | 18 | - | wards not in PR18 (admissions, beds, nursing notes only) |
| `beds` | `Bed[]` | 18 | PR #18 | JSON; no bed history/states machine |
| `admissions` | `InpatientAdmission[]` | 18 | PR #18 | JSON; no transfers/care team/clearance |
| `nursingNotes` | `NursingNote[]` | 19 | PR #18 | JSON |
| `emergencyBays` | `EmergencyBayRecord[]` | 20 | - | wave2; not converted |
| `icuNicuFlowsheets` | `IcuNicuFlowsheetRecord[]` | 21,24 | - | wave2; NEWS2 BR-003 |
| `surgicalTheatreCases` | `SurgicalTheatreCaseRecord[]` | 22 | - | wave2; not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-003, BR-011

**Screens to switch behind the flag (components, see SCREENS.md):** InpatientWardManager, HospitalAcuteCareAndJavaHub

**Workflows (WORKFLOWS.md):** WF-04

**Known defects to fix (failing test first):**
- Double-booking of beds allowed (BR-011)
- Discharge without financial clearance (BR-011)
- NEWS2 missing single-parameter-3 rule (BR-003) -> clinical review, do not change silently

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** none

## 3C - `specialties`

**Checklist modules in scope:** 25 Dental & Oral Health; 26 Ophthalmology & Optometry; 27 ENT & Audiology; 28 Oncology, Chemotherapy & Radiation Oncology; 29 Nephrology, Urology & Dialysis; 30 Cardiology, Pulmonology & Anticoagulation Clinic; 31 Neurology, Sleep Medicine & Genetics; 32 Behavioural Health & Psychiatry; 33 Physiotherapy, Rehabilitation, Prosthetics & Orthotics; 34 Clinical Nutrition & Dietetics; 35 Dermatology, Burns & Wound Care; 36 Fertility, IVF & Reproductive Health; 37 Sports Medicine, Pain & Integrative Medicine; 38 Transplant Management; 39 Home Health, Palliative & Hospice; 40 Occupational Health & Corporate Wellness; 41 Forensic Medicine & Medico-Legal Unit; 96 Long-Term Care & Nursing Homes; 97 School Health; 98 Correctional (Prison) Health

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `pregnancyRecords` | `PregnancyRecord[]` | 23 | PR #19 | JSON; no partograph/ANC schedule |
| `hivRecords` | `HIVProgramRecord[]` | 42,23 | PR #19 | JSON; vertical programme belongs to public_health (checklist 42) - decide in Pass 3C |

**Business rules to port exactly (see BUSINESS_RULES.md):** none existing

**Screens to switch behind the flag (components, see SCREENS.md):** SpecializedClinics

**Workflows (WORKFLOWS.md):** (none beyond enrol)

**Known defects to fix (failing test first):**
- (none found)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 25 Dental & Oral Health; 26 Ophthalmology & Optometry; 27 ENT & Audiology; 28 Oncology, Chemotherapy & Radiation Oncology; 29 Nephrology, Urology & Dialysis; 30 Cardiology, Pulmonology & Anticoagulation Clinic; 31 Neurology, Sleep Medicine & Genetics; 32 Behavioural Health & Psychiatry; 33 Physiotherapy, Rehabilitation, Prosthetics & Orthotics; 34 Clinical Nutrition & Dietetics; 35 Dermatology, Burns & Wound Care; 36 Fertility, IVF & Reproductive Health; 37 Sports Medicine, Pain & Integrative Medicine; 38 Transplant Management; 39 Home Health, Palliative & Hospice; 40 Occupational Health & Corporate Wellness; 41 Forensic Medicine & Medico-Legal Unit; 96 Long-Term Care & Nursing Homes; 97 School Health; 98 Correctional (Prison) Health

## 3C - `public_health`

**Checklist modules in scope:** 42 Vertical Disease Programmes; 43 Immunisation (EPI) & Vaccine Cold Chain; 44 Community Health Worker (CHW) Mobile; 45 Disease Surveillance & Outbreak Response

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `alerts` | `PublicHealthAlert[]` | 45 | PR #20 | JSON |

**Business rules to port exactly (see BUSINESS_RULES.md):** none existing

**Screens to switch behind the flag (components, see SCREENS.md):** PublicHealthAlerts, OutreachReports, MinistryExportHub, FieldCoverageMap, EmergencyBroadcastBanner, TriggerEmergencyModal

**Workflows (WORKFLOWS.md):** WF-11

**Known defects to fix (failing test first):**
- (none found beyond data model)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 42 Vertical Disease Programmes; 43 Immunisation (EPI) & Vaccine Cold Chain; 44 Community Health Worker (CHW) Mobile; 45 Disease Surveillance & Outbreak Response

## 3D - `patient_engagement`

**Checklist modules in scope:** 46 Patient Portal & Mobile App; 47 Telehealth & Remote Patient Monitoring; 48 Patient CRM & Communications; 49 Contact Centre & Tele-Triage

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `messages` | `ChatMessage[]` | 74,46 | PR #21 | staff chat is checklist 74 (workforce); PR21 treated as patient messaging |
| `smsLogs` | `SmsLog[]` | 48,92 | PR #21 | JSON; no delivery tracking |
| `remoteConsults` | `RemoteConsultRequest[]` | 47 | - | not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** none existing

**Screens to switch behind the flag (components, see SCREENS.md):** PatientPortal, RemoteConsult, ClinicianCommunication

**Workflows (WORKFLOWS.md):** WF-10; WF-17

**Known defects to fix (failing test first):**
- Portal lookup (WF-17)
- SMS/notifications are log-only, no delivery

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 46 Patient Portal & Mobile App; 47 Telehealth & Remote Patient Monitoring; 48 Patient CRM & Communications; 49 Contact Centre & Tele-Triage

## 3D - `revenue_cycle`

**Checklist modules in scope:** 50 Tariff, Price List & Package Management; 51 Billing & Revenue Cycle; 52 Insurance, Third-Party Payers & Claims; 53 Cashier, POS & Digital Payments; 54 Clinical Coding & Documentation Improvement; 55 General Ledger & Accounting (ERP bridge); 56 Budgeting, Treasury & Fixed Assets; 57 Charity, Donor & Grant Management

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `invoices` | `BillingInvoice[]` | 51,53 | PR #17 | JSON; mandatory idempotency added; BR-010 quirks not fixed |
| `payments` | `PaymentTransaction[]` | 53 | PR #17 | JSON |
| `gatewayConfigs` | `PaymentGatewayConfig[]` | 53 | - | not converted; mobile money ports needed |
| `gatewayLogs` | `GatewayApiLog[]` | 53 | - | not converted |
| `tariffPrices` | `TariffPriceItem[]` | 50 | - | not converted |
| `accountingJournal` | `AccountingJournalEntry[]` | 55 | - | not converted |
| `payerConventions` | `PayerConvention[]` | 52 | - | not converted |
| `lettersOfGuarantee` | `LetterOfGuarantee[]` | 52 | - | not converted |
| `cashierShifts` | `CashierShiftRecord[]` | 53 | - | not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-010, BR-015, BR-016

**Screens to switch behind the flag (components, see SCREENS.md):** HospitalRevenueHub, InsuranceVerifier, PaymentGatewayManager ; shared: FacilityManagementHub tabs

**Workflows (WORKFLOWS.md):** WF-05; WF-06; WF-07

**Known defects to fix (failing test first):**
- Ids from array length, year hard-coded (BR-010)
- Overpayment / negative payments accepted; payment on unknown invoice (BR-010, also PR8 characterization)
- coveragePct never applied; no payer split (BR-015)
- Two divergent PEC implementations (BR-015)
- Cashier totals never fed by payments (BR-016)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 51 Billing & Revenue Cycle; 54 Clinical Coding & Documentation Improvement; 55 General Ledger & Accounting (ERP bridge); 56 Budgeting, Treasury & Fixed Assets; 57 Charity, Donor & Grant Management

## 3D - `hospital_operations`

**Checklist modules in scope:** 58 Inventory, Procurement & Supply Chain; 59 Biomedical Asset & Equipment Maintenance; 60 Central Sterile Supply (CSSD); 61 Housekeeping & Environmental Services; 62 Dietary & Food Services; 63 Linen & Laundry; 64 Medical Waste Management; 65 Mortuary; 66 Porter & Internal Patient Transport; 67 Ambulance & Fleet; 68 Visitor, Security & Parking; 69 Facility, Utilities & Emergency Preparedness

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `resources` | `HospitalResource[]` | 2,59 | PR #22 | JSON |
| `bookings` | `ResourceBooking[]` | 2 | PR #22 | JSON; no conflict check (BR gap) |

**Business rules to port exactly (see BUSINESS_RULES.md):** none existing

**Screens to switch behind the flag (components, see SCREENS.md):** ResourcePlanner, FacilityOverview

**Workflows (WORKFLOWS.md):** WF-09

**Known defects to fix (failing test first):**
- No booking conflict check (WF-09)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 58 Inventory, Procurement & Supply Chain; 59 Biomedical Asset & Equipment Maintenance; 60 Central Sterile Supply (CSSD); 61 Housekeeping & Environmental Services; 62 Dietary & Food Services; 63 Linen & Laundry; 64 Medical Waste Management; 65 Mortuary; 66 Porter & Internal Patient Transport; 67 Ambulance & Fleet; 68 Visitor, Security & Parking; 69 Facility, Utilities & Emergency Preparedness

## 3D - `workforce`

**Checklist modules in scope:** 70 HR, Credentialing & Rostering; 71 Payroll & Staff Benefits; 72 Staff Learning & Certification (LMS); 73 Academic & Medical Education; 74 Secure Clinical Communication

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `shifts` | `StaffShift[]` | 70 | PR #23 | JSON |
| `staffEmployees` | `StaffEmployee[]` | 70,71 | - | not converted |
| `payrollSlips` | `PayrollSlipRecord[]` | 71 | - | not converted; BR-017 |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-017

**Screens to switch behind the flag (components, see SCREENS.md):** none existing ; shared: FacilityManagementHub tabs

**Workflows (WORKFLOWS.md):** WF-08; WF-09 (shifts)

**Known defects to fix (failing test first):**
- Hard-coded statutory rates (BR-017) -> configurable rate tables, review by payroll expert
- dipeDeclared set without declaration (BR-017)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 70 HR, Credentialing & Rostering; 72 Staff Learning & Certification (LMS); 73 Academic & Medical Education; 74 Secure Clinical Communication

## 3D - `governance`

**Checklist modules in scope:** 75 Infection Prevention & Control; 76 Incident, Risk & Quality Management; 77 Committees, Policies & Document Control; 78 Medical-Legal & Release of Information; 79 Health Information Management (Medical Records); 80 Patient Relations, Social Work & Chaplaincy; 99 Pharmacovigilance & Medical Device Vigilance

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `auditLogs` | `AuditLogEntry[]` | 87 | PR #24 | append-only JSON |
| `changeRequests` | `ChangeRequestRecord[]` | 76 | - | not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-022

**Screens to switch behind the flag (components, see SCREENS.md):** AuditLogModule, SystemAdminHub

**Workflows (WORKFLOWS.md):** WF-14 (change requests)

**Known defects to fix (failing test first):**
- verificationHash random, unknown patient falls back to first patient (BR-022)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 75 Infection Prevention & Control; 76 Incident, Risk & Quality Management; 77 Committees, Policies & Document Control; 78 Medical-Legal & Release of Information; 79 Health Information Management (Medical Records); 80 Patient Relations, Social Work & Chaplaincy; 99 Pharmacovigilance & Medical Device Vigilance

## 3D - `research_ctms`

**Checklist modules in scope:** 81 Clinical Trials & Research (CTMS)

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `pharmacyRecords` | `IngestedPharmacyRecord[]` | 81,86 | - | Firestore pharmacyDispensations |
| `licensingAgreements` | `FacilityDataLicensingAgreement[]` | 81,85 | - | Firestore licensingAgreements; PR11 policy only |
| `deidentificationPipelines` | `DeidentificationPipelineConfig[]` | 81 | PR #11 | Firestore; PR11 = policy/pseudonymiser, not storage |
| `studyProtocolSalts` | `Record<string, StudyProtocolSaltRecord>` | 81 | PR #11 | Firestore; salt handling partial |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-020, BR-021, BR-024

**Screens to switch behind the flag (components, see SCREENS.md):** PharmacyDataEngineView, ScrubbingLogPanel, ExportCategoryAnalyticsChart, PrivacyExposureMap

**Workflows (WORKFLOWS.md):** WF-12

**Known defects to fix (failing test first):**
- clinician has RESEARCH_DEID_EXPORT by default (BR-023) vs decision: research role + active consent only
- Omniscient cross-tenant master record view in browser (WF-13) must not be ported
- Secret fallback in auth.ts (BR-023)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** none

## 3D - `analytics_ai`

**Checklist modules in scope:** 82 Analytics, BI & Population Health; 83 Data Warehouse & Master Data; 84 AI Services Layer

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `scrubbingLogs` | `ScrubbingAuditLogEntry[]` | 84,87 | PR #25 | PR25 = scrub requests/decisions (new shape), not the legacy log |

**Business rules to port exactly (see BUSINESS_RULES.md):** none existing

**Screens to switch behind the flag (components, see SCREENS.md):** none existing

**Workflows (WORKFLOWS.md):** WF-12 (NER scrub)

**Known defects to fix (failing test first):**
- (none; module new in Java)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 82 Analytics, BI & Population Health; 83 Data Warehouse & Master Data; 84 AI Services Layer

## 3D(+Pass 4/5) - `platform`

**Checklist modules in scope:** 85 Multi-Tenant Administration & Subscription; 86 Interoperability & API Gateway; 87 Security, Privacy & Compliance; 88 Offline Sync & Edge Resilience; 89 Developer Marketplace & White-Label; 90 Terminology Service; 91 Form Builder & Workflow / Rules Engine; 92 Notification & Messaging Engine; 93 Document, Print & Verification Service; 94 Localisation & Regional Compliance; 95 Observability, Backup & Disaster Recovery

**Entities to convert (typed tables):**

| Collection | TS type | Checklist # | Existing skeleton | Note |
|---|---|---|---|---|
| `fhirDeadLetters` | `FhirDeadLetterEntry[]` | 86 | - | Firestore; interoperability |
| `zeroPhiClientIsolation` | `boolean` | 87 | - | client flag |
| `users` | `UserAccount[]` | 87 | - | Keycloak (PR3) replaces; user migration is Pass 4 |
| `rbacRoles` | `RbacRoleMatrixItem[]` | 87,70 | - | RBAC matrix; Part 11 in Pass 5 |
| `tenantHospitals` | `TenantHospital[]` | 85 | - | control plane |
| `globalAuditLogs` | `PlatformGlobalAuditEntry[]` | 85,87 | - | control-plane audit |
| `platformSubscriptions` | `PlatformSubscription[]` | 85 | - | subscription; Part 14 in Pass 5 |
| `facilityAccount` | `FacilityAccountProfile` | 85,93 | - | facility settings/branding; Part 10 |
| `generatedDocuments` | `GeneratedDocument[]` | 93 | - | document service |
| `changelog` | `SyncQueueItem[]` | 88 | PR #9 | sync queue; PR9 protocol + endpoint (flag off), no consumer |
| `syncAuditLogs` | `SyncAuditLog[]` | 88 | PR #9 | sync audit |
| `terminologyConcepts` | `TerminologyConcept[]` | 90 | - | not converted |
| `versionedForms` | `VersionedFormTemplate[]` | 91 | - | not converted |
| `formSubmissions` | `FormSubmissionRecord[]` | 91 | - | not converted |
| `workflowRules` | `WorkflowRuleRecord[]` | 91 | - | toggle only; no engine |
| `notificationTemplates` | `BilingualNotificationTemplate[]` | 92 | - | not converted |

**Business rules to port exactly (see BUSINESS_RULES.md):** BR-018, BR-019, BR-022, BR-023

**Screens to switch behind the flag (components, see SCREENS.md):** SaasPlatformAdmin, SaasProgressAuditor, PlatformMultipliersHub, SystemRecoveryModule, SyncQueueDashboard, SyncHealthMonitor, IntegrationGateway, DocumentTemplates, TopBar, Sidebar ; shared: FacilityManagementHub tabs

**Workflows (WORKFLOWS.md):** WF-13; WF-14; WF-15; WF-16

**Known defects to fix (failing test first):**
- Any 4+ char password logs in (BR-018) - demo profile only
- Sync marks synced without sending (BR-019)
- Tab routing has no role enforcement (ROLES.md)

**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** 86 Interoperability & API Gateway; 89 Developer Marketplace & White-Label; 95 Observability, Backup & Disaster Recovery

## FacilityManagementHub split (shared screen)

workforce (payroll, HR, shifts) + revenue_cycle (tariffs, ledger) + platform (facility settings, RBAC tabs): split by tab in Pass 3

## Express server (server.ts) and Firestore -> Java

The 18 endpoints and 11 Firestore collections map to: research_ctms (exports, pipelines, licensing, salts, jobs), analytics_ai (scrub-notes-ner, scrubbing logs), platform (health, step-up MFA, FHIR ingest + dead letters, users/admins). Each endpoint keeps its characterization test (PR 8) until the Java equivalent passes the same test.
