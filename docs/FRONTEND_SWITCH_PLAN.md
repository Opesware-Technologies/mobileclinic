# Frontend switch plan (Pass 4D)

Mechanism (done): `configureApiRuntime` (no-op without `VITE_OPES_API_BASE_URL`) -> `useApiFlag(module)` reads `GET /api/v1/platform/api-flags` (default OFF on any error) -> a per-screen DataSource hook picks offline or typed client. Pattern to copy: `src/api/patientDataSource.ts` + `PatientDirectory.tsx`.

Rules for every later slice: flag OFF = old code path untouched; flag ON = typed client; a failed write is shown and never falls back to offlineDb; reads may show the offline copy only with a visible banner; creates reuse the Idempotency-Key when the same form is retried; never recompute server-owned values (triage score, critical flags, invoice and payslip amounts, clinic numbers) in the client; enable a flag only after the browser export was imported with the module migration.

## Switched (this PR)
| Screen | File | offlineDb calls replaced | Client |
|---|---|---|---|
| Patient directory list + registration | `src/components/PatientDirectory.tsx` | `getPatients`, `createPatient` | `patientAccessApi` (`listPatients`, `registerPatient`) |
| Clinic-number settings (new, API mode, admin) | `src/components/ClinicNumberSettings.tsx` | none (engine hardcodes `MC-2026-0nn`) | `getNumbering`, `updateNumbering` |

Still offline inside PatientDirectory: `getEncounters`, `getFollowUps`, `getPreconsultQueue`, `getPatientHistoricalVitals`, `getAgeBracketStats` (outpatient slice); `deletePatients` and `bulkAssignFollowUp` are refused in API mode (see D61).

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
