# CHECKLIST GAP REPORT (Java coverage of the 100 blueprint modules)

Rewritten 2026-11-18 against `origin/main` (b2e99076). Supersedes the Pass 5i report (2026-11-14) and the row refreshes proposed in #256 (modules 60-69, 72, 73, 75) and #285 (77-80, 82, 83, 93, 96-100). Every file named in the evidence column was checked with `git ls-tree origin/main`; `V` numbers are Flyway migrations on main. Summary counts and open-PR detail: `docs/MIGRATION_STATUS.md`.

## Legend
- **TYPED**: typed Java on main (own tables or typed rows, domain rules or scores, REST behind its `api.<module>` flag). "slice" in the note means only part of the checklist module is typed.
- **REGISTER**: only a generic register on main (`registers` / `modules_c` catalogues or form-record engines); no module-specific rules.
- **OUT**: not a Java deliverable.

Typed is not certified: published scores and thresholds in the specialty, standards and operations packs stay subject to `docs/CERTIFICATION_REGISTER.md` and `docs/LAUNCH_BLOCKERS.md`. Flags stay OFF per tenant until the go-live runbook enables them.

## Base layer still true from #256
Before the packs, modules 60-63 were `modules_c` catalogue keys and 64-69, 72, 73 `hospital_operations` registers (`MortuaryController`, `StaffLearningController`, ...); 75 a `registers` key. Those registers are still on main; the operations pack (#289, `V54000`) adds standards-based assessments on top.

## Module table
| # | Module | On main | Java home on main (verified) | Note | Open PR, not on main |
|---|---|---|---|---|---|
| 1 | Master Patient Index & Registration | TYPED | `PatientsController`, `DuplicatesController` |  | - |
| 2 | Scheduling & Appointments | TYPED | `SchedulingController`, `V60030` | G1 port, #246 | - |
| 3 | Queue & Patient Flow | TYPED | `PatientQueueController`, `V60040` | G1 port, #246 | - |
| 4 | Consent & e-Signature | TYPED | `ESignaturesController`, `V40010`, `ConsentRecordsController` | #248 | - |
| 5 | Clinical Documentation (EMR) | TYPED | `EncountersController` |  | #255 |
| 6 | Clinician Workspace & Task Inbox | TYPED | `ClinicianInboxTasksController` |  | #258 |
| 7 | Referral & Care Coordination | TYPED | `ReferralsController`, `V40200` | #248 | - |
| 8 | CPOE | TYPED | `CpoeController` |  | - |
| 9 | E-Prescribing & Medication Mgmt | TYPED | `RxController`, `PrescriptionsController` |  | - |
| 10 | Clinical Decision Support | TYPED | `CdsRuleController`, `ClinicalScoresController` | #247 | - |
| 11 | Clinical Pharmacy & Medication Safety | TYPED | `MedicationSafetyController`, `V39020` | #247 | - |
| 12 | LIS | TYPED | `LabOrdersController` |  | #255; #253 |
| 13 | Anatomic Pathology & Cytology | TYPED | `SpecialtyPackController`, `V55000`, `PathologyRecordsController` | #286 (specialty pack) | - |
| 14 | Radiology (RIS) & PACS | TYPED | `RadiologyStudiesController` |  | #255; #253 |
| 15 | Procedure & Functional Diagnostics | TYPED | `SpecialtyPackController`, `V55000`, `ProcedureRecordsController` | #286 (specialty pack) | - |
| 16 | Pharmacy Management | TYPED | `DispensationsController`, `StockController` |  | #294 |
| 17 | Blood Bank & Transfusion | TYPED | `BloodCompatibilityController`, `BloodUnitsController` | #247 (ABO/Rh) | - |
| 18 | ADT | TYPED | `AdmissionsController`, `BedsController` |  | #255 |
| 19 | Nursing Station & eMAR | TYPED | `EmarController`, `V40100`, `NursingFormRecordsController` | #248 | #255 |
| 20 | Emergency Department | REGISTER | `EmergencyVisitsController`, `EmergencyFormRecordsController` |  | - |
| 21 | Critical Care & Tele-ICU | TYPED | `IcuFlowsheetsController` | slice | - |
| 22 | Theatre, Anaesthesia & Surgery | REGISTER | `TheatreCasesController`, `TheatreFormRecordsController` |  | - |
| 23 | Maternity, Obstetrics & Gynae | TYPED | `PregnancyRecordsController` | slice | - |
| 24 | Paediatrics, Neonatology & NICU | TYPED | `PaediatricsController`, `V53000` | #288 growth z-scores (clinic-imported reference data) | - |
| 25 | Dental | TYPED | `SpecialtyPackController`, `V55000`, `DentalRecordsController` | #286 (specialty pack) | - |
| 26 | Ophthalmology | TYPED | `SpecialtyPackController`, `V55000`, `OphthalmologyRecordsController` | #286 (specialty pack) | - |
| 27 | ENT | TYPED | `SpecialtyPackController`, `V55000`, `EntRecordsController` | #286 (specialty pack) | - |
| 28 | Oncology | TYPED | `OncologyReferenceController`, `V53010`, `OncologyRegimensController` | #288 TNM/CTCAE/ICD-O reference sets | - |
| 29 | Nephrology | REGISTER | `NephrologyFormsController` |  | #266 |
| 30 | Cardiology | TYPED | `SpecialtyPackController`, `V55000`, `CardiologyFormsController` | #286 (specialty pack) | - |
| 31 | Neurology | TYPED | `SpecialtyPackController`, `V55000`, `NeurologyFormsController` | #286 (specialty pack) | - |
| 32 | Behavioural Health | TYPED | `BehaviouralHealthController`, `V58320` | #286 (standards pack) | - |
| 33 | Rehabilitation (Physio) | TYPED | `RehabilitationController`, `V58330` | #286 (standards pack) | - |
| 34 | Clinical Nutrition | TYPED | `ClinicalNutritionController`, `V58340` | #286 (standards pack) | - |
| 35 | Dermatology & Wound Care | TYPED | `DermatologyWoundCareController`, `V58350` | #286 (standards pack) | - |
| 36 | Fertility & IVF | TYPED | `FertilityIvfController`, `V58360` | #286 (standards pack) | - |
| 37 | Sports/Pain/Integrative | TYPED | `SportsPainIntegrativeController`, `V58370` | #286 (standards pack) | - |
| 38 | Transplant | TYPED | `TransplantManagementController`, `V58380` | #286 (standards pack) | - |
| 39 | Home Health & Palliative | TYPED | `HomeHealthPalliativeController`, `V58390` | #286 (standards pack) | - |
| 40 | Occupational Health | TYPED | `OccupationalHealthController`, `V58400` | #286 (standards pack) | - |
| 41 | Forensic & Medico-Legal | TYPED | `ForensicMedicoLegalController`, `V58410` | #286 (standards pack) | - |
| 42 | Vertical Disease Programmes | TYPED | `HivProgramRecordsController`, `TbDotsRecordsController` | slice | #250 |
| 43 | Immunisation (EPI) & Cold Chain | TYPED | `PaediatricsController`, `V53000` | slice: #288 EPI schedule; cold chain is a `modules_c` register only | #250 |
| 44 | CHW Mobile | TYPED | `ChwMobileController`, `V58440` | #286 (standards pack) | - |
| 45 | Disease Surveillance | TYPED | `PublicHealthAlertsController` |  | #250 |
| 46 | Patient Portal & Mobile App | TYPED | `PortalController` |  | - |
| 47 | Telehealth & RPM | TYPED | `RemoteConsultsController` | slice | #251 |
| 48 | Patient CRM & Communications | TYPED | `MessagesController`, `ContactOptOutsController` |  | #252 |
| 49 | Contact Centre & Tele-Triage | TYPED | `ContactCentreController`, `V58490` | #286 (standards pack) | - |
| 50 | Tariff, Price List & Packages | TYPED | `TariffPricesController`, `PricingController` |  | - |
| 51 | Billing & Revenue Cycle | TYPED | `InvoicesController`, `CreditNotesController`, `V40300` | #248 credit notes | #249 |
| 52 | Insurance, Payers & Claims | TYPED | `ClaimsController`, `V40400`, `InsurancePoliciesController` | #248, #242 | - |
| 53 | Cashier, POS & Digital Payments | TYPED | `CashierShiftsController`, `PaymentsController` |  | #252 |
| 54 | Clinical Coding & CDI | TYPED | `ClinicalCodingCdiController`, `V58540` | #286 (standards pack) | - |
| 55 | General Ledger & Accounting | TYPED | `GeneralLedgerController` | #243 (minimal GL) | - |
| 56 | Budgeting, Treasury & Fixed Assets | TYPED | `BudgetingTreasuryAssetsController`, `V58560` | #286 (standards pack) | - |
| 57 | Charity, Donor & Grant | TYPED | `CharityDonorGrantsController`, `V58570` | #286 (standards pack) | - |
| 58 | Inventory, Procurement & Supply | REGISTER | `ModulesCController`, `InventoryItemsController` |  | - |
| 59 | Biomedical Asset & Equipment | REGISTER | `ModulesCController` |  | - |
| 60 | CSSD | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 61 | Housekeeping | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 62 | Dietary & Food Services | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 63 | Linen & Laundry | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 64 | Medical Waste | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 65 | Mortuary | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 66 | Patient Transport (Porter) | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 67 | Ambulance & Fleet | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 68 | Visitor & Security | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 69 | Facility Preparedness / Utilities | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 70 | HR, Credentialing & Rostering | TYPED | `StaffEmployeesController`, `StaffCredentialsController`, `StaffShiftsController` |  | - |
| 71 | Payroll & Benefits | TYPED | `PayslipsController` |  | - |
| 72 | Staff Learning (LMS) | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 73 | Academic & Medical Education | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 74 | Secure Clinical Communication | TYPED | `SecureCommsController` |  | - |
| 75 | Infection Prevention & Control | TYPED | `OperationsPackController`, `V54000` | #289 (operations pack) | - |
| 76 | Incident, Risk & Quality | TYPED | `QualityController` |  | - |
| 77 | Committees, Policies, Document Control | TYPED | `PolicyController`, `V52000` | #286 (governance pack) | - |
| 78 | Medico-Legal & Release of Information | TYPED | `RoiController`, `V52020` | #286 (governance pack) | - |
| 79 | Health Information Management | TYPED | `HimController`, `V52030` | #286 (governance pack) | - |
| 80 | Patient Relations, Social Work, Chaplaincy | TYPED | `SocialWorkController`, `V52040` | #286 (governance pack) | - |
| 81 | Clinical Trials & Research (CTMS) | TYPED | `PharmacyIngestController`, `DeidExportsController` | slice | - |
| 82 | Analytics, BI & Population Health | TYPED | `PopulationController` | #286 (governance pack) | - |
| 83 | Data Warehouse & Master Data | TYPED | `MasterDataController`, `V52090` | #286 (governance pack) | - |
| 84 | AI Services Layer | TYPED | `AiServicesController` | governance only | #251 |
| 85 | Multi-Tenant Admin & Subscription | TYPED | `ControlPlaneController`, `SubscriptionPaymentController` | slice | #292 |
| 86 | Interoperability & API Gateway | TYPED | `InteropPartnersController`, `GatewayController` | slice | #294; #253 |
| 87 | Security, Privacy & Compliance | TYPED | `PermissionMap`, `AccessReviewController` | slice (#241, #248) | #232; #292 |
| 88 | Offline Sync & Edge Resilience | TYPED | `SyncController`, `SyncReviewController` |  | #239 |
| 89 | Developer Marketplace & White-Label | TYPED | `ApiKeysController`, `WebhooksController` | slice; no marketplace or white-label | - |
| 90 | Terminology Service | TYPED | `TerminologyController` | #237 | - |
| 91 | Form Builder & Workflow/Rules Engine | TYPED | `FormsController`, `WorkflowRulesController` | slice | - |
| 92 | Notification & Messaging Engine | TYPED | `NotificationsController`, `NotificationTemplatesController` | slice; no delivery provider | #230; #252 |
| 93 | Document, Print & Verification | TYPED | `DocServicesController`, `V52010`, `DocumentTemplatesController` | #286 (governance pack) | - |
| 94 | Localisation & Regional Compliance | OUT | - | frontend-only | - |
| 95 | Observability, Backup & DR | TYPED | `HEALTHCHECK.md` | actuator health; DR is runbook-level | - |
| 96 | Long-Term Care | TYPED | `LongTermCareController`, `V52050` | #286 (governance pack) | - |
| 97 | School Health | TYPED | `SchoolHealthController`, `V52060` | #286 (governance pack) | - |
| 98 | Correctional Health | TYPED | `CorrectionalHealthController`, `V52070` | #286 (governance pack) | - |
| 99 | Pharmacovigilance & Device Vigilance | TYPED | `VigilanceController`, `V52080` | #286 (governance pack) | - |
| 100 | Clinical Photography & Media | REGISTER | `RegistersController` | `registers` key clinical_media | #251 |

## Not covered by any typed code (main or queued PR)
- 20 Emergency, 22 Theatre: records and form registers only; no ESI/ASA/Aldrete rules (none existed in TS).
- 58 Inventory/Procurement, 59 Biomedical equipment: `modules_c` registers only.
- 89: no plugin marketplace or white-label.
- 94: frontend localisation, out of scope for Java.
