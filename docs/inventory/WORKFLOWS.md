# WORKFLOWS (multi-step flows the app supports today)

Notation: **Actor** = role/sub-role that triggers the step in the UI (no server enforcement unless stated). `E:n` = `src/db/offlineSqlEngine.ts`, line n. Each persisted mutation also writes a sync-queue entry (`logChange`, E:2392) and/or an audit entry (`logActivity`, E:3680).

## WF-01 Field outreach intake -> triage -> consult -> dispensing -> follow-up (core outpatient flow)
1. Register or find patient (PatientDirectory / ClinicalIntakeWizard / MobileAppSimulator; `createPatient` E:1392, `searchPatients` E:1357, external MPI import `importMpiPatientToLocal` E:2835). Actor: clinician (nurse/doctor).
2. Triage (TriageStation): capture vitals + pain + symptoms -> `createPreconsult` E:1545; acuity from BR-001; CDS alerts BR-002 shown; patient appears in `getPreconsultQueue` E:1516 ordered by acuity in UI.
3. Consultation (DoctorConsultation): select from queue -> history, vitals trend (`getPatientHistoricalVitals` E:1596 returns HARD-CODED demo series by patient id), diagnosis, orders, prescriptions (PrescriptionHelper BR-008).
4. Save encounter -> `createEncounter` E:2212 (BR-006): inventory decrement (BR-007), auto follow-up if requested, removal from queue.
5. Encounter slip / PDF (EncounterSlipModal, PatientHistoryPdfModal, DocumentTemplates -> `saveGeneratedDocument` E:2795).
6. Follow-up tracking (FollowUpTracker): statuses `pending -> contacted -> resolved | requires_visit` via `updateFollowUpStatus` E:2338; bulk assign `bulkAssignFollowUp` E:1454; SMS log `logSms` E:3586.
Statuses/timestamps: preconsult.createdAt, encounter.date (date only), follow-up due date. Responsible role is stored only as free-text names (`clinicianName`, `clinicianRole`).

## WF-02 Lab order -> specimen -> result -> (cancel)
1. Order (`createLabOrder` E:3777): status `pending`, specimen `pending_collection`.
2. Specimen status changes (`updateSpecimenStatus` E:3816): collected / received / processing -> order `in_progress` with collectedAt/receivedAt.
3. Result entry (`recordLabResult` E:3856): results[] (UI-supplied flags), interpretation, performedBy, verifiedBy -> `completed`; critical results only flagged in the audit text.
4. Cancel (`cancelLabOrder` E:3892) with reason. Screens: LabManagementDashboard, LabImagingWorkflow. See BR-012.

## WF-03 Radiology order -> report
`orderRadiology` E:3540 (status `ordered`) -> `updateRadiologyStudy` E:3553 (findings+interpretation, `completed`). BR-013.

## WF-04 Inpatient: admit -> care -> discharge -> bed cleaning
1. Admit (InpatientWardManager, `admitPatient` E:3420): bed -> occupied.
2. Nursing notes (`addNursingNote` E:3405); wave-2 acute screens (HospitalAcuteCareAndJavaHub): clinician inbox sign-off, ED bays, ICU/NICU flowsheets with NEWS2, theatre cases, blood bank units (wave2Engine; mostly seed-data display + `calculateNews2Score`, `signClinicianInboxTaskRecord`).
3. Discharge (`dischargePatient` E:3448) with summary -> bed `cleaning`.
4. Housekeeping `markBedClean` E:3480 -> `available`. BR-011. Missing: transfers, bed history, discharge clearance (checklist module 18).

## WF-05 Billing: invoice -> payment (cash / mobile money gateway)
1. `createInvoice` E:3282 (HospitalRevenueHub); 2. `recordPayment` E:3291 updates balance/status (`partial`, `paid`); 3. Gateway configuration and test pings (PaymentGatewayManager: `updatePaymentGateway` E:3337, `pingGateway` E:3363, `recordGatewayLog` E:3352; **simulated**, no real MTN/Orange API); 4. Journal entries (`recordJournalEntry` E:4024), tariffs (`updateTariffPrice` E:3981). BR-010.

## WF-06 Insurance: policy -> verification -> prise en charge (PEC)
1. `createInsurancePolicy` E:3158; 2. `verifyInsurancePolicy` E:3174 (InsuranceVerifier; logs `InsuranceVerificationLog`, simulated result); 3. Payer convention (`createPayerConvention` E:5897) -> `issueLetterOfGuarantee` E:5922 -> `consumePriseEnChargeAmount` E:5943 (status `active -> exhausted`). BR-015. No claim submission/ER A response/payment reconciliation exists (checklist module 52 gap).

## WF-07 Cashier shift
`openCashierShift` E:5967 -> (collections never linked, BR-016) -> `closeCashierShift` E:6002 with counted cash + supervisor sign-off -> `closed_balanced | closed_variance`.

## WF-08 Payroll
StaffEmployee CRUD (`createStaffEmployee` E:3941, `updateStaffEmployee`, `deleteStaffEmployee` E:3965) -> `generateEmployeePayslip` E:6039 (BR-017) -> payslip `approved`, `dipeDeclared:true`.

## WF-09 Resource booking and staff shifts (ResourcePlanner)
`bookResource` E:3209: id `book-<timestamp>`, status always `confirmed`; **no double-booking/conflict check, no availability check**. `createShift` E:3225.

## WF-10 Remote consult (RemoteConsult)
`createRemoteConsultRequest` E:3636 `queued` -> `updateRemoteConsultStatus` E:3648 `active -> completed | canceled`. Pushes sidebar badge for queued/active count (Sidebar.tsx:60).

## WF-11 Public health alert and emergency broadcast
`createPublicHealthAlert` E:3609 (PublicHealthAlerts); EmergencyBroadcastBanner + TriggerEmergencyModal use `emergencyBroadcastService` (src/services/emergencyBroadcastService.ts, 339 lines) and `audioAlarmService`; initiator label differs for admin/doctor.

## WF-12 Research export / de-identification (server + client)
1. Licensing agreement: `updateFacilityLicensingAgreement` E:4839 -> `signFacilityLicensingAgreement` E:4893 (status `active`, hash stub).
2. Step-up MFA: server `issueStepUpMfaToken` (auth.ts) ; UI session in PharmacyDataEngineView.
3. Exports: `/api/exports/generate|preview-stream|jobs|jobs/:id|jobs/:id/download|privacy-audit|fhir-bundle` (server.ts:270-690); `exportResearchClinicalDataset` E:5173; k-anonymity default 5 (clinicalDeidentifierService.ts:3225, 3703); salt per study protocol (`getStudyProtocolSalt` E:5110, `rotateStudySalt` E:5133, server `/api/admin/rotate-study-salt`).
4. Pipelines `/api/pipelines`, `executeBatchDeidentificationPipeline` E:5583; scrubbing logs `/api/scrubbing-logs`; NER scrub `/api/exports/scrub-notes-ner` (server.ts:744; the one GenAI call, key from env).
5. Compensation: `claimInKindCompensation` / `claimCashCompensationPayout` (BR-020).
6. Pharmacy FHIR ingest: `/api/fhir/ingest` (token auth) -> dead letters `/api/fhir/dead-letters` (server.ts:929-958) -> replay/dismiss (BR-021).
Full server endpoint list (18): health, stepup (234), exports x7, pipelines x2, licensing x2 (718,726), scrub-notes-ner, fhir/ingest, dead-letters x2, scrubbing-logs x2.

## WF-13 Platform administration (SaaS)
Tenants: `createTenantHospital` E:4076, `updateTenantHospital`, `deleteTenantHospital`, `toggleFacilityStatus` E:4207, `provisionNewFacilityWithSchemaAndAdmin` E:4234 (simulated), `impersonateTenant` E:4124, `recordPlatformSubscription` E:3320, metrics `getPlatformMetrics` E:4147, global audit `recordGlobalAuditLog` E:4182, omniscient records view `getOmniscientMasterRecords` E:4326 (cross-tenant patient view in the browser - must NOT be ported as-is).

## WF-14 Platform multipliers (forms, rules, terminology, notifications, change requests)
`saveNewFormVersion` E:6124 (buildNextFormVersion) -> `submitVersionedForm` E:6199 (locks version; BR-022); `toggleWorkflowRule` E:6241 (rules only toggled, **no rule engine executes them**); `dispatchNotificationFromTemplate` E:6263 (renders bilingual template, no real send); `addTerminologyConcept` E:6098; `createChangeRequest` E:6308.

## WF-15 Offline sync and recovery
Queue (changelog) -> `syncItem`/`syncBatch` E:2448 (fake, BR-019) -> `purgeSyncedItems`; conflicts `simulateSyncConflict` E:2560 / `resolveSyncConflict` E:2571 (demo only); snapshots `createSnapshot` E:3706 (last 10, localStorage `mobileemr_snapshots`) / `restoreFromSnapshot` E:3729; `simulateCloudRecovery` E:3748; SQL/JSON export-import `exportSqlDump` E:2616, `exportJson` E:2770, `importJson` E:2775; SyncQueueDashboard, SyncHealthMonitor, SystemRecoveryModule.

## WF-16 Authentication
Demo login (BR-018) / biometric WebAuthn mock (`loginWithBiometrics` E:2058, `addBiometricCredential` E:2076, `src/services/biometricService.ts`) / Firebase client (`src/lib/firebase.ts`, AuthContext.tsx) -> role redirect (App.tsx:110-122) -> logout.

## WF-17 Patient portal
PatientPortal (1091 lines, PatientPortal.tsx:150-170): the "patient" types a search key and the portal returns the FIRST patient whose clinic number, phone digits or full name *contains* the key - **no identity verification or authentication; partial-name match can expose another patient's encounters, follow-ups, policies and invoices (PatientPortal.tsx:87, 358, 650-653)**. Reads the same local store. Tab `portal`/`patient-portal`. Privacy defect to fix in Pass 3 (patient_engagement): portal must be bound to the authenticated patient account.
