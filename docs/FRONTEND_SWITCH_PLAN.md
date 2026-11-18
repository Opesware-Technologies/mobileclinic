# Frontend switch plan (Pass 4D)

Mechanism (done): `configureApiRuntime` (no-op without `VITE_OPES_API_BASE_URL`) -> `useApiFlag(module)` reads `GET /api/v1/platform/api-flags` (default OFF on any error) -> a per-screen DataSource hook picks offline or typed client. Pattern to copy: `src/api/patientDataSource.ts` + `PatientDirectory.tsx`.

Rules for every later slice: flag OFF = old code path untouched; flag ON = typed client; a failed write is shown and never falls back to offlineDb; reads may show the offline copy only with a visible banner; creates reuse the Idempotency-Key when the same form is retried; never recompute server-owned values (triage score, critical flags, invoice and payslip amounts, clinic numbers) in the client; enable a flag only after the browser export was imported with the module migration.

## Switched (this PR)
| Screen | File | offlineDb calls replaced | Client |
|---|---|---|---|
| Patient directory list + registration | `src/components/PatientDirectory.tsx` | `getPatients`, `createPatient` | `patientAccessApi` (`listPatients`, `registerPatient`) |
| Clinic-number settings (new, API mode, admin) | `src/components/ClinicNumberSettings.tsx` | none (engine hardcodes `MC-2026-0nn`) | `getNumbering`, `updateNumbering` |
| Triage station: pre-consult queue + record triage (outpatient_clinical, D85) | `src/components/TriageStation.tsx` | `getPreconsultQueue`, `createPreconsult` | `outpatientApi` (`listWaitingPreconsults`, `recordTriage`); still offline: patient list/search/registration, live score preview |
| Encounter recording incl. prescriptions, lab tests, follow-up (D85-D87) | `src/components/DoctorConsultation.tsx` | `getPreconsultQueue`, `createEncounter` | `recordEncounter`; refused in API mode: auto-invoice, LIS dispatch; still offline: patients, inventory |
| Follow-up list / status (D85, D87) | `src/components/FollowUpTracker.tsx` | `getFollowUps`, `updateFollowUpStatus` | `listFollowUps`, `updateFollowUpStatus`; SMS reminder and tele-consult refused in API mode |
| Bulk follow-up campaign (D88) | `src/components/PatientDirectory.tsx` | `bulkAssignFollowUp` | `bulkAssignFollowUps` (no Idempotency-Key in the typed contract) |
| Pharmacy stock list, add stock, quick restock, smart dashboard restock, summary, shortfalls, movements | `src/components/PharmacyInventory.tsx`, `SmartInventoryDashboard.tsx`, `PharmacyStockApiPanel.tsx` (new, API mode) | `getInventory`, `restockInventory`; `decrementInventory` refused in API mode (server deducts on dispense) | `pharmacyStockApi` via `usePharmacyStockSource` (flag `orders_medication`) |
| Lab orders, specimen steps, results, cancel (API only), radiology order + report | `src/components/LabManagementDashboard.tsx` | `getLabOrders`, `createLabOrder`, `updateSpecimenStatus`, `recordLabResult`, `getRadiologyStudies`, `orderRadiology`, `updateRadiologyStudy` | `diagnosticsApi` via `useDiagnosticsSource` (flag `diagnostics`) |
| Radiology queue (read) | `src/components/LabImagingWorkflow.tsx` | `getRadiologyStudies` | `listRadiologyStudies` |

Pass 5F notes: still offline in these screens: `getPatients` (patient picker; API mode uses a typed Patient ID), `getSyncQueue` tile in the smart dashboard, label/manifest printing. Not yet switched: `DoctorConsultation.tsx` (`getInventory`, `createLabOrder`), `OutreachReports.tsx`, `MinistryExportHub.tsx`, `PharmacyDataEngineView.tsx`. See D90-D94.

Still offline inside PatientDirectory: `getEncounters`, `getFollowUps`, `getPreconsultQueue`, `getPatientHistoricalVitals`, `getAgeBracketStats` (outpatient slice); `deletePatients` is refused in API mode (see D61); bulk follow-up now uses the outpatient client when that flag is ON (D88).

## Switched (Pass 5H, flags default OFF; helpers in `src/api/moduleSource.ts`)
| Screen | File | Client / flag | Notes |
|---|---|---|---|
| Pregnancy / HIV programme lists + enrol | `SpecializedClinics.tsx` | `specialtiesApi` / `api.specialties` | HIV only fetched on the HIV tab, no offline HIV copy on a failed read, nothing logged. TB DOTS stays local. |
| Public health alerts list + publish | `PublicHealthAlerts.tsx` | `publicHealthApi` / `api.public_health` | Protocol acknowledgement (offline audit log) refused visibly in API mode. |
| Staff chat + SMS log | `ClinicianCommunication.tsx` | `engagementApi` / `api.patient_engagement` | Server stamps the sender. Free-text SMS refused (no contract; use template dispatch). SMS log = notification log (status `queued`). |
| Notification templates + dispatch | `PlatformMultipliersHub.tsx` (notifications tab) | `engagementApi` / `api.patient_engagement` | Shows "queued (not yet delivered)", never "delivered". |
| Forms + submissions, terminology, workflow rules, change requests | `PlatformMultipliersHub.tsx` | `governanceApi` / `api.governance` | CRs are submitted as `pending_approval`; no fabricated approver, tenant or snapshot (offline code stamps `approved_deployed`). |
| Resources + bookings | `ResourcePlanner.tsx` | `hospitalOperationsApi` / `api.hospital_operations` | 409 shown as "Double booking refused"; retry reuses key and slot. Shifts stay offline and are refused in API mode. |
| Staff directory | `FacilityManagementHub.tsx` (HR tab) | `workforceApi` / `api.workforce` | Payroll, RBAC, tariffs, journal stay offline. Offboarding delete path unchanged offline. |

Not switched in this pass: `MinistryExportHub`, `FacilityOverview` (reads), `AuditLogModule` (governance audit log), `PlatformMultipliersHub` form editing of existing versions beyond adding a field. The patient picker on these screens still reads offline patients (patients slice owns it).

## Switched (Pass 5G)
| Screen | File | offlineDb calls replaced (API mode only) | Client / flag |
|---|---|---|---|
| Wards/beds board, admit, discharge, nursing notes, mark bed clean | `InpatientWardManager.tsx` | `getWards`, `getBeds`, `getAdmissions`, `admitPatient`, `dischargePatient`, `markBedClean`, `getNursingNotes`, `addNursingNote` | `inpatientApi` / `api.inpatient_acute` via `useInpatientSource`. Discharge auto-billing refused (D96). |
| Invoices, record payment, cashier shift open/close | `HospitalRevenueHub.tsx` | `getInvoices`, `createInvoice`, `getPayments`, `recordPayment`, `getCashierShifts`, `openCashierShift`, `closeCashierShift` | `revenueCycleApi` / `api.revenue_cycle` via `useRevenueSource('billing')`. Gateway logs, USSD simulation and SaaS subscriptions stay offline/refused (D97). |
| Payer conventions, letters of guarantee (PEC) | `InsuranceVerifier.tsx` | `getPayerConventions`, `getLettersOfGuarantee`, `issueLetterOfGuarantee` | `revenueCycleApi` via `useRevenueSource('payer')`. Policies and verification logs stay offline. |
| Payroll tab (payslips list + generate) | `FacilityManagementHub.tsx` | `getPayrollSlips`, `generateEmployeePayslip` | `workforceApi` / `api.workforce` via `usePayrollSource` (D98). HR/staff, RBAC, tariffs, journal stay offline. |

Still offline in those screens: `getPatients` (API patient list only when `api.patient_access` is also ON), `getInsurancePolicies`, `getPlatformSubscriptions`, `recordGatewayLog`, `createInvoice` from `ClinicalIntakeWizard`/`TriggerEmergencyModal`/`DoctorConsultation`/`PaymentGatewayManager`/`PatientPortal`, wards/beds reads in `FacilityOverview`.

## Candidate screens per module (next slices)
| Module / flag | Client | Screen (file) | offlineDb calls to replace |
|---|---|---|---|
| patient_access | `patientAccessApi` | `TriageStation.tsx` | `getPatients`, `searchPatients`, `createPatient` |
| | | `ClinicalIntakeWizard.tsx` | `getPatients`, `searchPatients`, `createPatient` |
| | | `PatientPortal.tsx` | `getPatients`, `createPatient` |
| | | `QRScannerModal.tsx`, `CameraBarcodeScannerModal.tsx` | `getPatients` |
| | | `InsuranceVerifier.tsx` | `getInsurancePolicies`, `createInsurancePolicy`, `verifyInsurancePolicy`, `getInsuranceVerificationLogs` |
| | | `SystemAdminHub.tsx`, `TopBar.tsx` | `exportJson` feeds `migrateBrowserExport` (dry run first) |
| outpatient_clinical | `outpatientApi` | `TriageStation.tsx`, `MobileAppSimulator.tsx`, `PatientPortal.tsx` | `createPreconsult`, `getPreconsultQueue`, `calculateAutomatedTriageScore` (server owns the score), `evaluateCdsRules` (-> `evaluateClinicalAlerts`) |
| | | `DoctorConsultation.tsx`, `ClinicalIntakeWizard.tsx`, `RemoteConsult.tsx` | `createEncounter`, `getEncounters` |
| | | `FollowUpTracker.tsx`, `PatientDirectory.tsx` | `getFollowUps`, `updateFollowUpStatus`, `bulkAssignFollowUp` |
| | | `PatientOverview.tsx`, `OutreachReports.tsx`, `FacilityOverview.tsx` | `getEncounters`, `getFollowUps`, `getPreconsultQueue` |
| orders_medication (stock) | `pharmacyStockApi` | `PharmacyInventory.tsx`, `SmartInventoryDashboard.tsx` | `getInventory`, `restockInventory` (-> `receiveStock`), `decrementInventory` (server decrements on dispense; no client call) |
| | | `DoctorConsultation.tsx`, `OutreachReports.tsx`, `MinistryExportHub.tsx` | `getInventory` (read) |
| diagnostics | `diagnosticsApi` | `LabManagementDashboard.tsx` | `getLabOrders`, `createLabOrder`, `updateSpecimenStatus`, `recordLabResult`, `getRadiologyStudies`, `orderRadiology`, `updateRadiologyStudy` |
| | | `LabImagingWorkflow.tsx` | `getRadiologyStudies` |
| | | `DoctorConsultation.tsx` | `createLabOrder` |
| inpatient_acute | `inpatientApi` | `InpatientWardManager.tsx` | `getWards`, `getBeds`, `getAdmissions`, `admitPatient`, `dischargePatient`, `markBedClean`, `getNursingNotes`, `addNursingNote` |
| | | `ClinicalIntakeWizard.tsx`, `TriggerEmergencyModal.tsx`, `FacilityOverview.tsx` | `getWards`, `getBeds`, `admitPatient` |
| revenue_cycle | `revenueCycleApi` | `HospitalRevenueHub.tsx` | `getInvoices`, `createInvoice`, `getPayments`, `recordPayment`, `getCashierShifts`, `openCashierShift`, `closeCashierShift` |
| | | `InsuranceVerifier.tsx` | `getPayerConventions`, `getLettersOfGuarantee`, `issueLetterOfGuarantee` |
| | | `PaymentGatewayManager.tsx`, `PatientPortal.tsx` | `getInvoices`, `recordPayment` (gateway logs stay offline: no server module) |
| | | `InpatientWardManager.tsx`, `DoctorConsultation.tsx` | `createInvoice` |
| specialties | `specialtiesApi` | `SpecializedClinics.tsx` | `getPregnancyRecords`, `enrollPregnancy`, `getHivRecords`, `enrollHivProgram` |
| | | `MinistryExportHub.tsx` | `getPregnancyRecords`, `getHivRecords` (read) |
| public_health | `publicHealthApi` | `PublicHealthAlerts.tsx` | `getPublicHealthAlerts`, `createPublicHealthAlert` |
| | | `FacilityOverview.tsx` | `getPublicHealthAlerts` (read) |
| patient_engagement | `engagementApi` | `ClinicianCommunication.tsx` | `getMessages`, `sendMessage`, `getSmsLogs`, `logSms` |
| | | `PlatformMultipliersHub.tsx` | `getNotificationTemplates`, `dispatchNotificationFromTemplate` |
| governance | `governanceApi` | `PlatformMultipliersHub.tsx` | `getVersionedForms`, `saveNewFormVersion`, `submitVersionedForm`, `getFormSubmissions`, `getTerminologyConcepts`, `addTerminologyConcept`, `getWorkflowRules`, `toggleWorkflowRule`, `getChangeRequests`, `createChangeRequest` |
| | | `AuditLogModule.tsx` | `getSystemAuditLogs` (read), `logActivity` (server audits automatically) |
| workforce | `workforceApi` | `FacilityManagementHub.tsx` | `getStaffEmployees`, `createStaffEmployee`, `updateStaffEmployee`, `getPayrollSlips`, `generateEmployeePayslip` (RBAC matrix, tariffs, journal, facility account stay offline) |
| hospital_operations | `hospitalOperationsApi` | `ResourcePlanner.tsx`, `FieldCoverageMap.tsx` | `getResources`, `getBookings`, `bookResource` (shifts: `createShift`/`getStaffShifts` wait for a typed staff-shifts contract) |

Not switchable yet (no typed server contract): orders/prescriptions/dispensations, staff shifts, inventory items, remote consults, MPI/FHIR gateway, sync queue and snapshots, SaaS tenant admin, research/de-identification pipelines, payment gateways, platform subscriptions.

Suggested order: patients elsewhere (TriageStation, wizard, portal) -> outpatient -> pharmacy stock -> diagnostics -> inpatient -> revenue -> the rest. Each slice: one hook like `usePatientDirectorySource`, tests for flag OFF / ON / error-without-fallback.

Pass 7B-3 (D193-D194): new `ApiAccessAdmin` screen (sidebar 'API Keys & Webhooks', tab `api-access`) over `src/api/apiAccessApi.ts`: API clients (create/revoke), keys (issue/rotate/revoke, scope = product + read/write) behind `api.keys`; webhook subscriptions (create with Idempotency-Key, rotate secret), deliveries (redeliver) behind `api.webhooks`. Full key / signing secret shown ONCE in a copy dialog, held only in component state. No offline equivalent existed: flags OFF => notice only.
Pass 7B-2 (D191-D192): `SaasPlatformAdmin` -> control plane `/api/v1/platform/control-plane` behind `api.platform_admin` (typed `src/api/controlPlaneApi.ts`): tenant registry + metrics + plans reads, status change via subscription PUT, provisioning (no password; server plan required), soft de-provisioning with required reason, reason-required time-boxed impersonation with visible expiry and End button (no token exists or is stored). Licensing hub writes (license type, compensation model, signing, in-kind claim, cash payout) are refused visibly in API mode. Observatory, platform audit tab and licensing reads stay offline. NOTE: `api.platform_admin`, `api.keys`, `api.webhooks` are not yet reported by `GET /api/v1/platform/api-flags` (ApiFlagsController.MODULES), so these screens stay OFF in real use until a backend change adds them (D192).
Pass 7B-2 (D191-D192): `SaasPlatformAdmin` -> control plane `/api/v1/platform/control-plane` behind `api.platform_admin` (typed `src/api/controlPlaneApi.ts`): tenant registry + metrics + plans reads, status change via subscription PUT, provisioning (no password; server plan required), soft de-provisioning with required reason, reason-required time-boxed impersonation with visible expiry and End button (no token exists or is stored). Licensing hub writes (license type, compensation model, signing, in-kind claim, cash payout) are refused visibly in API mode. Observatory, platform audit tab and licensing reads stay offline. NOTE: `api.platform_admin`, `api.keys`, `api.webhooks` are not yet reported by `GET /api/v1/platform/api-flags` (ApiFlagsController.MODULES), so these screens stay OFF in real use until a backend change adds them (D192).
Pass 7B-3 (D193-D194): new `ApiAccessAdmin` screen (sidebar 'API Keys & Webhooks', tab `api-access`) over `src/api/apiAccessApi.ts`: API clients (create/revoke), keys (issue/rotate/revoke, scope = product + read/write) behind `api.keys`; webhook subscriptions (create with Idempotency-Key, rotate secret), deliveries (redeliver) behind `api.webhooks`. Full key / signing secret shown ONCE in a copy dialog, held only in component state. No offline equivalent existed: flags OFF => notice only.

Pass 7A (D150): `AuditLogModule.tsx` switched behind `api.governance`: reads `/governance/audit-log-entries`, chain verification via `POST /audit-log-entries/verifications` (server SHA-256); failed read = banner + offline copy; failed verification = visible error, no local hash, no offline audit write. Still NOT switched (no work in 7A): PatientOverview, OutreachReports, FacilityOverview reads, RemoteConsult (needs a typed client), MinistryExportHub, DoctorConsultation inventory/lab order, ClinicalIntakeWizard createInvoice, emergency modal, PaymentGatewayManager, PatientPortal.

Pass 7A-2 (D151-D153), read-only: `PatientOverview` encounters + follow-ups and `OutreachReports` encounters/follow-ups/waiting queue behind `api.outpatient_clinical`; `FacilityOverview` ward/bed board behind `api.inpatient_acute` (`src/api/overviewReadSource.ts`). Failed read = banner + offline copy. Still offline there: PatientOverview triage history (API exposes only the waiting queue), OutreachReports patients/inventory/current user, FacilityOverview encounters/shifts/alerts/queue.

Pass 7A-3 (D154-D156): `DoctorConsultation` "Send to Central LIS" creates the lab order through `api.diagnostics` (same category/specimen map and urgency rule, Idempotency-Key reused, error shown, no offline fallback); formulary list reads server stock lots only when BOTH `api.outpatient_clinical` and `api.orders_medication` are ON. `RemoteConsult` list/create/status behind `api.outpatient_clinical` via the new typed `src/api/remoteConsultApi.ts`; "commit to encounter" is refused visibly in API mode.

Pass 7A-4 (D157-D159): `MinistryExportHub` encounters/waiting queue (`api.outpatient_clinical`) and DHIS2 ANC/HIV cohort counts (`api.specialties`) read from the server, banner + offline copy on failure. `PaymentGatewayManager` (toggle/scope/config save/USSD test) and `PatientPortal` invoice pay are REFUSED visibly when `api.revenue_cycle` is ON (no gateway API). createInvoice: `ClinicalIntakeWizard` and `TriggerEmergencyModal` contain no createInvoice call (nothing to switch); DoctorConsultation auto-billing already refuses visibly in API mode. Not switched: PatientPortal lookup/self-intake/follow-up confirm/refill (patient-facing, needs a patient-auth decision), MinistryExportHub patients/inventory/vitals.
Pass 7B-1 (D190): `FacilityManagementHub` RBAC tab -> role catalogue `/api/v1/platform/roles` (typed `src/api/roleCatalogueApi.ts`), switched with `api.workforce` (the role catalogue is kernel and has no flag of its own). Toggle sends an explicit `{allowed}`; escalation refusals are shown verbatim; append-only permission history shown; failed read = banner + offline matrix read-only (no writes).
Pass 7B-2 (D191-D192): `SaasPlatformAdmin` -> control plane `/api/v1/platform/control-plane` behind `api.platform_admin` (typed `src/api/controlPlaneApi.ts`): tenant registry + metrics + plans reads, status change via subscription PUT, provisioning (no password; server plan required), soft de-provisioning with required reason, reason-required time-boxed impersonation with visible expiry and End button (no token exists or is stored). Licensing hub writes (license type, compensation model, signing, in-kind claim, cash payout) are refused visibly in API mode. Observatory, platform audit tab and licensing reads stay offline. NOTE: `api.platform_admin`, `api.keys`, `api.webhooks` are not yet reported by `GET /api/v1/platform/api-flags` (ApiFlagsController.MODULES), so these screens stay OFF in real use until a backend change adds them (D192).

Pass 7D-6 (D228): `ClinicalIntakeWizard` behind `api.outpatient_clinical` (+ `api.inpatient_acute` for beds/admission): ordered server steps triage -> encounter -> optional admission, each with its own Idempotency-Key; a failure reports what was already saved and the retry resumes at the failed step (never repeats a completed one). Required in API mode: signed-in clinician, chief complaint, exam notes, primary diagnosis, symptom duration. Walk-in registration refused in API mode (use Patient Directory). Patient picker stays offline (patients slice).
Pass 7C-1 (D195-D197): new `DataImportAdmin` screen (sidebar 'Legacy Data Import', tab `data-import`) over `src/api/migrationApi.ts` for the 11 admin importers (`run*Migration`). Mandatory dry run bound to module+facility+data, full reconciliation report (counts, rejections with reasons, checksums, warnings), real run with a reused Idempotency-Key, per-module flag table. Sync review queue: NOT switched, the API has only `/api/v1/sync/push` and `/sync/pull` (no review-queue endpoints); SyncHealthMonitor/SyncQueueDashboard unchanged.
Pass 7C-2 (D198-D199): new `DeidExportAdmin` screen (sidebar 'Research De-identified Exports', tab `deid-exports`) over `src/api/deidExportApi.ts` behind `api.research_ctms`: live pipelines, job list/detail, request with Idempotency-Key. Shows counts (records, source, removed by k-anonymity, per facility), SHA-256, size, PHI attestation, certificate and excluded (no consent) facilities; no download/release (none exists). The legacy export in PharmacyDataEngineView is unchanged.
Pass 7D-1 (D220-D221): `PatientDirectory` gains `PatientDuplicatesPanel` behind `api.patient_access` (renders nothing when OFF): server exact-match duplicate candidates, merge requests (Idempotency-Key, reason required), admin decision with a required note. No merge execution exists; the panel says so on every approval.
## Audit 7D-2 (D222-D224): components still calling offlineDb (generated from the code on main, 2026-11-14)

Columns: component | offlineDb calls | typed API/source imported | flags used | offlineDb methods still called. A component listed with flags/API is PARTIALLY switched: the listed offlineDb methods remain on the offline path (on purpose: no API, other slice, or flag-OFF branch).

<!-- AUDIT-TABLE:BEGIN (generated by scripts/audit-offline-calls.py; do not edit by hand) -->
| Component | offlineDb calls | API modules imported | Flags | offlineDb methods still called |
|---|---|---|---|---|
| AuditLogModule.tsx | 2 | governanceApi, moduleSource | governance | getSystemAuditLogs logActivity |
| CameraBarcodeScannerModal.tsx | 1 | - | - | getPatients |
| ClinicalIntakeWizard.tsx | 13 | apiCommon, inpatientDataSource, outpatientDataSource, overviewReadSource | - | admitPatient calculateAutomatedTriageScore createEncounter createPatient createPreconsult evaluateCdsRules getBeds getCurrentUser getPatients getWards searchPatients |
| ClinicianCommunication.tsx | 8 | apiCommon, engagementApi, moduleSource | patient_engagement | getMessages getPatients getSmsLogs logSms sendMessage |
| DataImportAdmin.tsx | 1 | apiCommon, apiRuntime, migrationApi, opesClient | - | exportJson |
| DoctorConsultation.tsx | 8 | apiCommon, diagnosticsApi, moduleSource, outpatientDataSource, pharmacyStockSource | diagnostics | createEncounter createInvoice createLabOrder evaluateCdsRules getInventory getPatients getPreconsultQueue searchPatients |
| DocumentTemplates.tsx | 13 | - | - | deleteGeneratedDocument getAdmissions getEncounters getGeneratedDocuments getInventory getLabOrders getPatientHistoricalVitals getPatients getRadiologyStudies getStaffShifts saveGeneratedDocument |
| FacilityManagementHub.tsx | 19 | apiCommon, dataSourceCommon, moduleSource, roleCatalogueApi, workforceApi, workforceDataSource | workforce | createStaffEmployee generateEmployeePayslip getAccountingJournal getFacilityAccount getPayrollSlips getRbacRoleMatrix getStaffEmployees getTariffPricing toggleRbacPermission updateFacilityAccount updateStaffEmployee updateTariffPrice |
| FacilityOverview.tsx | 6 | overviewReadSource | - | getBeds getEncounters getPreconsultQueue getPublicHealthAlerts getStaffShifts getWards |
| FieldCoverageMap.tsx | 3 | apiCommon, hospitalOperationsApi, moduleSource | hospital_operations | bookResource getCoverageClusters getResources |
| FollowUpTracker.tsx | 7 | apiCommon, outpatientDataSource | - | createRemoteConsultRequest getFollowUps getPatients logSms updateFollowUpStatus |
| HospitalRevenueHub.tsx | 13 | dataSourceCommon, patientDataSource, revenueDataSource | - | closeCashierShift createInvoice getCashierShifts getInsurancePolicies getInvoices getPatients getPayments getPlatformSubscriptions openCashierShift recordGatewayLog recordPayment recordPlatformSubscription |
| InpatientWardManager.tsx | 11 | dataSourceCommon, inpatientDataSource, patientDataSource | - | addNursingNote admitPatient createInvoice dischargePatient getAdmissions getBeds getNursingNotes getPatients getWards markBedClean |
| InsuranceVerifier.tsx | 15 | dataSourceCommon, patientDataSource, revenueDataSource | - | createInsurancePolicy getCurrentUser getInsurancePolicies getInsuranceVerificationLogs getLettersOfGuarantee getPatients getPayerConventions issueLetterOfGuarantee verifyInsurancePolicy |
| IntegrationGateway.tsx | 10 | - | - | generateFhirBundle getEncounters getGatewayNodes getMpiPatients getPatients importMpiPatientToLocal runMockInteropTest searchExternalMpi |
| LabImagingWorkflow.tsx | 2 | diagnosticsSource | - | getPatients getRadiologyStudies |
| LabManagementDashboard.tsx | 9 | apiCommon, diagnosticsSource | - | createLabOrder getLabOrders getPatients getRadiologyStudies orderRadiology recordLabResult updateRadiologyStudy updateSpecimenStatus |
| LoginView.tsx | 2 | - | - | getRememberMeUser login |
| MinistryExportHub.tsx | 10 | apiCommon, moduleSource, overviewReadSource, specialtiesApi | specialties | calculateAutomatedTriageScore getEncounters getHivRecords getInventory getPatientHistoricalVitals getPatients getPreconsultQueue getPregnancyRecords |
| MobileAppSimulator.tsx | 4 | apiCommon, outpatientDataSource | - | createPreconsult getPatients getPendingSyncCount getPreconsultQueue |
| OutreachReports.tsx | 6 | overviewReadSource | - | getCurrentUser getEncounters getFollowUps getInventory getPatients getPreconsultQueue |
| PatientDirectory.tsx | 12 | apiCommon, outpatientDataSource, patientDataSource | - | bulkAssignFollowUp createPatient deletePatients getAgeBracketStats getCurrentUser getEncounters getFollowUps getPatientHistoricalVitals getPatients getPreconsultQueue logChange |
| PatientOverview.tsx | 4 | overviewReadSource | - | calculateAutomatedTriageScore getEncounters getFollowUps getPreconsultQueue |
| PatientPortal.tsx | 10 | gatewayRefusal | - | createPatient createPreconsult getEncounters getFollowUps getPatients logSms recordGatewayLog recordPayment updateFollowUpStatus |
| PatientVitalsTrend.tsx | 1 | - | - | getPatientHistoricalVitals |
| PaymentGatewayManager.tsx | 17 | gatewayRefusal | - | getGatewayLogs getInvoices getPaymentGateways pingGateway recordGatewayLog recordPayment updatePaymentGateway |
| PharmacyDataEngineView.tsx | 77 | - | - | buildScrubbingRulesFromCategory claimCashCompensationPayout claimInKindCompensation deidentifyClinicalCohort dismissFhirDeadLetter executeBatchDeidentificationPipeline exportBatchDeidentificationResult exportPharmacyDataset exportResearchClinicalDataset exportSafeHarborClinicalDataset exportScrubbingLogsCsv exportScrubbingLogsJson generateCategoryPrivacyAudit getActiveActorName getAutomatedScrubbingParameters getCurrentUser getDeidentificationPipelines getDeidentifiedPharmacyRecords getDistributionPartners getEncounters getFacilityLicensingAgreement getFacilityLicensingAgreements getFhirDeadLetters getInKindCatalog getIngestedPharmacyRecords getPatients getScrubbingLogs getStudyProtocolSalt getTenantHospitals hasClinicalPhiExportPrivilege ingestFhirR4Bundle ingestPharmacyDispensation isZeroPhiClientIsolationEnabled recordFhirDeadLetter recordScrubbingLog replayFhirDeadLetter rotateStudySalt saveDeidentificationPipeline setZeroPhiClientIsolation signFacilityLicensingAgreement updateFacilityLicensingAgreement validateResearchExportIntegrity |
| PharmacyInventory.tsx | 4 | apiCommon, pharmacyStockSource | - | decrementInventory getInventory restockInventory |
| PlatformMultipliersHub.tsx | 14 | apiCommon, engagementApi, governanceApi, moduleSource | governance, patient_engagement | addTerminologyConcept createChangeRequest dispatchNotificationFromTemplate getChangeRequests getFacilityAccount getFormSubmissions getNotificationTemplates getPatients getTerminologyConcepts getVersionedForms getWorkflowRules saveNewFormVersion submitVersionedForm toggleWorkflowRule |
| PublicHealthAlerts.tsx | 4 | apiCommon, moduleSource, publicHealthApi | public_health | createPublicHealthAlert getPublicHealthAlerts logActivity |
| QRScannerModal.tsx | 1 | - | - | getPatients |
| RemoteConsult.tsx | 8 | moduleSource, remoteConsultApi | outpatient_clinical | createEncounter createRemoteConsultRequest getPatients getRemoteConsults updateRemoteConsultStatus |
| ResourcePlanner.tsx | 8 | apiCommon, hospitalOperationsApi, moduleSource | hospital_operations | bookResource createShift getBookings getCurrentUser getResources getStaffShifts |
| SaasPlatformAdmin.tsx | 37 | controlPlaneApi, moduleSource | platform_admin | claimCashCompensationPayout claimInKindCompensation deleteTenantHospital getDistributionPartners getFacilityLicensingAgreement getFacilityLicensingAgreements getGlobalAuditLogs getInKindCatalog getOmniscientMasterRecords getPlatformMetrics getTenantHospitals impersonateTenant provisionNewFacilityWithSchemaAndAdmin signFacilityLicensingAgreement toggleFacilityStatus updateFacilityLicensingAgreement |
| SaasProgressAuditor.tsx | 32 | - | - | getAdmissions getBeds getBookings getEncounters getFollowUps getGatewayLogs getGatewayNodes getGeneratedDocuments getHivRecords getInsurancePolicies getInventory getInvoices getLabOrders getMessages getMpiPatients getNursingNotes getPatients getPayments getPlatformSubscriptions getPreconsultQueue getPregnancyRecords getPublicHealthAlerts getRadiologyStudies getRemoteConsults getResources getSmsLogs getSnapshots getStaffShifts getSyncQueue getSystemAuditLogs getWards |
| SmartInventoryDashboard.tsx | 2 | - | - | getSyncQueue restockInventory |
| SpecializedClinics.tsx | 6 | apiCommon, moduleSource, specialtiesApi | specialties | enrollHivProgram enrollPregnancy getHivRecords getPatients getPregnancyRecords |
| SyncHealthMonitor.tsx | 3 | - | - | getSyncQueue markItemStatus |
| SyncQueueDashboard.tsx | 24 | - | - | exportJson exportSqlDump exportSyncManifestSql getAuditLogs getEncounters getFollowUps getInventory getLastSyncTimestamp getPatients getPreconsultQueue getSyncQueue isSimulatedOffline purgeSyncedItems resetDemoSyncQueue resolveSyncConflict setSimulatedOffline simulateSyncConflict syncBatch syncItem |
| SystemAdminHub.tsx | 3 | - | - | exportJson exportSqlDump importJson |
| SystemRecoveryModule.tsx | 19 | - | - | createSnapshot getAdmissions getBeds getEncounters getInsurancePolicies getInventory getInvoices getLabOrders getPatients getPayments getPlatformSubscriptions getRadiologyStudies getSnapshots getSyncQueue getWards restoreFromSnapshot simulateCloudRecovery |
| TelehealthHistory.tsx | 1 | moduleSource, remoteConsultApi | outpatient_clinical | getRemoteConsultsByPatientId |
| TopBar.tsx | 5 | - | - | exportJson exportSqlDump getPatients getPendingSyncCount importJson |
| TriageStation.test.tsx | 6 | - | - | getPatients getPreconsultQueue resetToDefault |
| TriageStation.tsx | 8 | apiCommon, outpatientDataSource | - | calculateAutomatedTriageScore createPatient createPreconsult evaluateCdsRules getPatients getPreconsultQueue searchPatients |
| TriggerEmergencyModal.tsx | 3 | - | - | getPatients getWards logActivity |
| VitalsTrendChart.tsx | 1 | - | - | getPatientHistoricalVitals |
<!-- AUDIT-TABLE:END -->

Findings:
- Switched in 7D-2: `TelehealthHistory` (remote consults by patient, api.outpatient_clinical).
- `TriggerEmergencyModal` reads `offlineDb.getWards()` into an unused variable; nothing to switch (dead read, left as is).
- No typed API exists for: sync queue review/purge (SyncQueueDashboard, SyncHealthMonitor, SmartInventoryDashboard sync tile), snapshots/recovery (SystemRecoveryModule), FHIR/MPI interop (IntegrationGateway), generated documents (DocumentTemplates), data-licensing/compensation (PharmacyDataEngineView, SaasPlatformAdmin licensing hub), login/remember-me (LoginView), local JSON/SQL export/import (TopBar, SystemAdminHub), coverage clusters (FieldCoverageMap), historical vitals series (PatientVitalsTrend, VitalsTrendChart).
- Typed API exists but NOT switched yet (non-trivial, write paths): ClinicalIntakeWizard (patients/preconsult/encounter/admission in one wizard), PatientPortal (patient-facing: needs patient auth), MobileAppSimulator (preconsult), FieldCoverageMap.bookResource (hospital_operations), SmartInventoryDashboard.restockInventory (orders_medication), SaasProgressAuditor (read-only counters across all modules).
- Patient pickers (`getPatients`/`searchPatients`) remain offline everywhere outside PatientDirectory: owned by the patients slice.
Pass 7D-3 (D225): correction to the 7D-2 audit: `SmartInventoryDashboard` quick restock was ALREADY switched (PharmacyInventory passes `onQuickRestock` in API mode; `offlineDb.restockInventory` there is the flag-OFF branch only). Its offline `getSyncQueue()` tile is the local sync queue (no API). Now covered by tests.
Pass 7D-4 (D226): `MobileAppSimulator` quick triage behind `api.outpatient_clinical` via `useTriageQueueSource` (POST /preconsults, Idempotency-Key reused): in API mode the form shows duration, unit, pain score and prior-medication fields and sends only entered values; queue count from the server queue. Patient picker stays offline (patients slice).
Pass 7D-5 (D227): `FieldCoverageMap` "Dispatch Mobile Van" books the van on the server behind `api.hospital_operations` (same vehicle-first rule and 6-hour window; slot + Idempotency-Key reused on retry; overlap refusal shown; no offline fallback). Coverage clusters stay offline (no API).

Pass 7E-2 (D262): global API auth state. `src/api/authState.ts` (re-exported from apiCommon.ts) records the last 401/403 reported by the typed client; `ApiAuthBanner` (mounted once in App) shows 'Signed out' (401, persistent until a new runtime) or 'Access refused (403)' with method + path (dismissible), EN/FR. Only API calls report, so with no runtime / flags OFF nothing changes. Screens still show their own per-action errors.
Pass 7D-7 (D229): `SaasProgressAuditor` NOT switched by decision: it audits the device's own offline engine (its purpose), and the API has no count endpoints, so server totals would need full paging of ~20 module lists on every run. Needs a server-side summary/counts endpoint first (owner/backend decision).
Pass 7E-1 (D260-D261): new read-only `GoLiveDashboard` (sidebar 'Go-live Status', tab `go-live`): every api.<module> flag for the tenant from GET /api/v1/platform/api-flags (failed read = all OFF) beside the launch blockers parsed from docs/LAUNCH_BLOCKERS.md into `src/goLive/launchBlockers.generated.ts` (regenerate: `npx tsx scripts/generate-launch-blockers.ts`; a freshness test fails when the doc changes). English/French labels.

Pass 7E-3 (D263): accessibility + French pass on DataImportAdmin, DeidExportAdmin, ApiAccessAdmin, PatientDuplicatesPanel (and GoLiveDashboard/ApiAuthBanner already EN/FR): strings via `src/i18n/adminScreens.ts` (English key, French value, English fallback), `language` passed from App/PatientDirectory, `lang` on the screen root, decorative icons aria-hidden, alerts/status as live regions, table headers scoped. No logic change; English text unchanged. Not translated: server error messages and the duplicates 'not merged' notice constant (shown verbatim).

Pass 7F-2 (D273-D274): `TenantFlagsPanel` in SaasPlatformAdmin (shown only when api.platform_admin is ON): reads one tenant's flags (GET control-plane/tenants/{id}/api-flags), sets ON/OFF (PUT) or clears to default (DELETE) ONE flag after an explicit confirmation, Idempotency-Key reused for a retried confirmation, shows the audited old -> new state (or 'idempotent replay'); 403/404 shown with their meaning.
Pass 7F-3 (D264-D266): ID-token seam `src/api/idTokenProvider.ts` (re-exported from apiCommon.ts). `VITE_OPES_API_AUTH_MODE=firebase` makes the typed client send `Authorization: Bearer <Firebase ID token>`, asked from the Firebase SDK on every request (SDK refresh, no caching by us); any other value / unset sends no Authorization header. AuthContext registers the source and passes `apiIdToken` as the runtime's getToken.

Truth pass 7G (D280-D281): the audit table above is now generated between AUDIT-TABLE markers by `python3 scripts/audit-offline-calls.py` (re-run after any switch). Status corrections since 7D-2: switched since then: MobileAppSimulator quick triage (7D-4), FieldCoverageMap van booking (7D-5), ClinicalIntakeWizard (7D-6), TelehealthHistory (7D-2), SmartInventoryDashboard restock was already switched (7D-3); not switched by decision: SaasProgressAuditor (D229), PatientPortal (patient-auth decision), sync review (no API yet); offline-only by nature: export/import JSON (TopBar, SystemAdminHub), snapshots (SystemRecoveryModule), login (LoginView). In the table, an offlineDb call in a switched component is its flag-OFF branch unless listed otherwise.

## Switched (12c, D780-D789): generic register module screen
| Screen | File | Client / flags |
|---|---|---|
| Records, counts, history, catalogue of 39 configurable modules (sidebar "More modules") | `RegisterModuleScreen.tsx`, `RegisterCatalogue.tsx` | `registerApi` / each module's own `api.<module>` flag (registry generated from the OpenAPI spec). No offline path exists for these modules, so nothing is replaced. |

## Switched (12d, D800-D819): patient-bound clinical forms screen
| Screen | File | Client / flags |
|---|---|---|
| Patient + facility bound records, status steps, counts, blood-unit register, oncology regimens of 17 clinical modules (4 consent, 6 clinician inbox, 13 anatomic pathology, 15 procedure diagnostics, 17 blood bank, 20 emergency, 22 theatre, 24 neonatal, 25 dental, 26 ophthalmology, 27 ENT, 28 oncology, 29 nephrology, 30 cardiology, 31 neurology, 32 behavioural health, 33 rehabilitation; sidebar "Clinical modules") | `ClinicalFormsScreen.tsx`, `ClinicalRecordForm.tsx`, `ClinicalReports.tsx`, `ClinicalPatientPicker.tsx` | `clinicalApi` + the existing `patientAccessApi` / each module's own `api.<module>` flag (registry generated from the OpenAPI spec). No offline path exists for these modules, so nothing is replaced. |

Wiring pack 2: new typed clients `qualityIncidentsApi` (module 76, `api.quality_incidents`), `secureCommsApi` (module 74, `api.secure_comms`), `interopPartnersApi` (module 86, `api.interop_partners`, added to `ApiModule`). Only `InteropPartnersPanel` (inside `IntegrationGateway`) is mounted: renders nothing when the flag is OFF, so the offline gateway is unchanged. Incident reporting and secure comms have NO UI screen yet (clients + tests only; `ClinicianCommunication` stays on `api.patient_engagement`). Patient registration, outpatient, orders/stock, revenue and workforce were already switched in earlier passes (see tables above).

## Wiring pack: clinical, revenue and governance panels (feat/fe-wiring-clinical-revenue)

Each panel is an adapter (`src/api/clinicalWiringApi.ts`, `src/api/financeGovernanceApi.ts`) plus a component. Flag OFF = renders nothing and sends no request to the module. EN + FR text, labelled fields, a polite status region, assertive `role=alert` banners built from RFC 9457 problem details, Idempotency-Key on creates and If-Match on updates (GL entry tag `"<id>:<status>"`; versions elsewhere).

| Panel | Flag | Mounted in |
|---|---|---|
| ClinicalScoresPanel (GCS, qSOFA, CURB-65, SOFA, APACHE II, Cockcroft-Gault, CKD-EPI 2021) | api.outpatient_clinical (plus server gate clinical_scores) | DoctorConsultation (encounter) |
| MedicationSafetyCheckPanel | api.orders_medication | DoctorConsultation |
| MedicationSafetyDatasetsPanel (admin import and history) | api.orders_medication | SystemAdminHub |
| ReferralsPanel | api.referrals | DoctorConsultation |
| EmarPanel | api.emar | InpatientWardManager |
| PaediatricsPanel (WHO z-scores, EPI assessment) | api.neonatal | InpatientWardManager |
| OncologyPanel (TNM staging, CTCAE grading, ICD-O check) | api.oncology | InpatientWardManager |
| GeneralLedgerPanel | api.general_ledger | HospitalRevenueHub |
| ClaimsRegisterPanel / CreditNotesPanel | api.claims_register / api.credit_notes | HospitalRevenueHub |
| SubscriptionPaymentsPanel | api.platform_admin | SaasPlatformAdmin |
| AgeBracketStatsPanel | api.patient_access | SystemAdminHub |
| ESignaturePanel / AccessReviewPanel | api.e_signature / api.access_review | SystemAdminHub |
| TerminologyPanel / ServerTemplatesPanel | api.governance | SystemAdminHub |

Not wired (not on main): clinician inbox "rules" (only `clinician-inbox-tasks`, already reachable through the generic clinical-module screens), policy / ROI / chart-tracking (`committees-policies`, `medico-legal-roi`, `retention-policy` are generic register modules served by the register screens). Paediatrics and oncology reference-data imports (growth LMS, EPI schedule, TNM, CTCAE) stay admin/API-only: the panels read what is imported.

## Switched (standards packs): generic standards-assessment screen
| Screen | File | Client / flags |
|---|---|---|
| Rules (rule, standard, edition, citation), assessments from the rule's input names, score / band / flags / rule edition, review with `If-Match` (note required when flagged), admin rule parameters (`PUT rule-config`, `If-Match`) for every module exposing the standards-pack shape (sidebar "More modules" > "Standards assessments"; the module picker lists only modules whose `api.<module>` flag is ON; none ON = nothing rendered, no request) | `StandardsAssessmentScreen.tsx` | `standardsApi` + `useStandardsModules`; registry `src/api/standardsModules.generated.ts` derived from `openapi/opes-v1.json`. No offline path exists. |

The registry covers whatever packs are in the spec on the branch (none on main until PRs #286, #288, #289, #293, #295 merge). **After merging any pack PR (or any spec change), regenerate with ONE command and commit the result:**

    python3 scripts/generate-standards-modules.py

`src/api/__tests__/standardsModules.test.ts` re-derives the registry from the spec and fails the build on drift. The OpenAPI spec lists a rule's inputs by name only (no types), so the form offers number / yes-no / text per input (number first, restricted to the kinds the request schema allows) and the server stays the judge of unknown or out-of-range values. Pack families differ in field names (`ruleCode`|`instrument`, `subjectRef`|`patientId`) and in having rule-config; the generator reads these from the request schemas.
