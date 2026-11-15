# Frontend wiring status (server path behind a per-tenant flag)

Pattern: flag ON (`GET /api/v1/platform/api-flags`, default OFF on any error) uses the typed client in `src/api/`; flag OFF keeps the offline/browser behaviour untouched. Writes never fall back to the offline store. Source of truth for per-component offline calls: the generated table in `docs/FRONTEND_SWITCH_PLAN.md` (`scripts/audit-offline-calls.py`). Audited on origin/main `ee14fcd`.

## Wired (server path behind a flag)
| Area | Screen | Flag | Notes |
|---|---|---|---|
| Patients | PatientDirectory (+ duplicates panel) | patient_access | Patient pickers elsewhere still offline |
| Outpatient | TriageStation, DoctorConsultation (encounter, lab send), FollowUpTracker, MobileAppSimulator, ClinicalIntakeWizard, RemoteConsult, TelehealthHistory, PatientOverview/OutreachReports reads | outpatient_clinical (+ inpatient_acute, diagnostics) | |
| Pharmacy stock | PharmacyInventory, SmartInventoryDashboard restock, stock panel (summary, shortfalls, movements) | orders_medication | |
| Pharmacy prescriptions + FEFO | PharmacyInventory: prescription-order lifecycle, FEFO recommendation, stock dispense, lot status | orders_medication | Draft PR #206 (this pass) |
| Lab / radiology | LabManagementDashboard, LabImagingWorkflow | diagnostics | |
| Inpatient | InpatientWardManager, FacilityOverview board (read) | inpatient_acute | |
| Billing / cashier | HospitalRevenueHub (invoices, payments, cashier shifts), InsuranceVerifier (payer conventions, guarantee letters), desk queues and catalogue (workflowApi) | revenue_cycle | Gateway screens refuse visibly in API mode |
| Public health / registers | PublicHealthAlerts, SpecializedClinics, RegisterModuleScreen (39 modules), ClinicalFormsScreen (17 modules), MinistryExportHub (partial) | public_health, specialties, per-module | |
| Other | AuditLogModule, ClinicianCommunication, PlatformMultipliersHub, ResourcePlanner, FieldCoverageMap, FacilityManagementHub (staff, payroll, roles), SaasPlatformAdmin, ApiAccessAdmin, DataImportAdmin, DeidExportAdmin, GoLiveDashboard | governance, patient_engagement, hospital_operations, workforce, platform_admin | |

## Not wired (still offline only, or refused in API mode)
| Screen | Why / needed |
|---|---|
| Billing money rules UI: tariff change maker-checker (`tariff-changes` approve/reject), tariff prices, invoice line price override (`invoices/{id}/lines/{position}/price`), pricing settings / readiness / import / export, journal entries, catalogue items admin | Endpoints exist; no screen calls them except desk catalogue and price book reads. Next PR (revenue_cycle) |
| PaymentGatewayManager, PatientPortal payment | Endpoints `payment-gateways`, `gateway-logs` exist; screens refuse in API mode today. Needs a patient-auth decision for the portal |
| HospitalRevenueHub: insurance policies, platform subscriptions, gateway logs; InsuranceVerifier policies and verification logs | Offline only |
| PatientPortal (lookup, self-intake, refill, follow-up confirm) | Patient-facing, needs patient auth decision |
| Patient pickers in TriageStation, ClinicalIntakeWizard, DoctorConsultation, QR/camera scanners, MinistryExportHub (patients, inventory, vitals), OutreachReports (patients, inventory) | Patients slice |
| TB DOTS (SpecializedClinics), staff shifts, vitals history (PatientVitalsTrend, VitalsTrendChart), DocumentTemplates, TriggerEmergencyModal | No typed contract or dead read |
| IntegrationGateway (FHIR/MPI), SyncQueueDashboard, SyncHealthMonitor, SystemRecoveryModule, SystemAdminHub export, SaasProgressAuditor, PharmacyDataEngineView | No server contract, or offline by design |
| Prescription creation from DoctorConsultation as a prescription-order | The consult still records prescriptions inside the encounter; the standalone order is created in the pharmacy panel for now |
