# PARITY AUDIT: zero-feature-loss check of the TypeScript app against the Java API (Pass 10D, 2026-11-14)

Question answered: for every screen and every persisted entity of the TypeScript app, what does the Java API (`openapi/opes-v1.json`, 288 operations on 219 paths) already do, and what would be lost on cut-over? Every row below was checked in code (file paths are given); `docs/CHECKLIST_GAP_REPORT.md` and `docs/inventory/*` were used as a map only, and the corrections found are listed in section 6.

## 1. Method and legend

* Screens: every `src/**/*.tsx` file except tests (66 components; `App.tsx`, `main.tsx` and `AuthContext.tsx` are the shell). Tab ids come from `src/App.tsx`; engine reads/writes from `docs/inventory/SCREENS.md` re-checked against `grep offlineDb` in each component.
* Entities: every key of the offline engine state (`src/db/offlineSqlEngine.ts` `DatabaseState`, `wave1Engine.ts`, `wave2Engine.ts`), the `localStorage` keys found by `grep -rn localStorage src` (two of them are NOT engine state and were missing from the inventory), and `server.ts` routes.
* Java side: Flyway tables (`grep "CREATE TABLE" src/main/resources/db/migration`), controllers, `openapi/opes-v1.json`, `EntitySyncHandler` implementations (18) and the 20 admin importers (`*Migration*Controller`).
* Status: **full** = every read/write the TS entity or screen performs has a Java counterpart (a frontend switch may still be flag-OFF); **partial** = some do, the rest is listed; **missing** = nothing in Java. "Missing" is a fact about parity, not a promise to build: where the TS has no logic to port, nothing may be invented (HARD RULE).
* Module # = checklist module of `OPES_Health_Platform_...md` (Part 1).

## 2. Screens (66)

Totals: full 36, partial 22, missing 8.

| TS screen / component | Tab id(s) | Module # | Java endpoint(s) | Status | What is missing |
|---|---|---|---|---|---|
| AuditLogModule | audit, system | 87 | `governance/audit-log-entries` GET + `/verifications` POST, `governance/platform-audit-entries` | full | LOGIN/LOGOUT, GENERATE_DOCUMENT, PHI-read and API-key admin events are not yet in the chain (policy / identity-provider owned) |
| CameraBarcodeScannerModal | (modal) | 1 | `patient-access/patients` GET | full | camera decoding is client-only |
| ClinicalIntakeWizard | intake | 1, 5, 18 | `patient-access/patients` POST, `outpatient-clinical/preconsults` POST, `encounters` POST, `decision-support/alerts` POST, `inpatient-acute/{wards,beds,admissions}` | full | none on the API side; switched with resumable server steps (D228) |
| ClinicianCommunication | comm | 74, 48 | `patient-engagement/messages` GET/POST, `notifications` GET/POST | full | attachments, group threads, read receipts (not in TS) |
| DoctorConsultation | consult | 5, 8, 12 | `outpatient-clinical/{encounters,preconsults,decision-support/alerts}`, `diagnostics/lab-orders` POST, `orders-medication/stock-lots` GET, `revenue-cycle/invoices` POST | full | prescriptions stay embedded in the encounter (standalone aggregate undecided, D84) |
| DocumentTemplates | templates | 93 | none | partial | `generatedDocuments` save/list = `governance/generated-documents` (D593); delete is a void (retention); PDF generation stays client-side; no public verification service |
| EmergencyBroadcastBanner | (banner) | 20, 45 | none | missing | emergency broadcast (code type, acknowledgements, checklist, history) lives in localStorage + BroadcastChannel (`src/services/emergencyBroadcastService.ts`); no entity, endpoint or audit |
| EncounterSlipModal | (modal) | 5 | presentation of `encounters` GET data | full | presentation only |
| ExportCategoryAnalyticsChart | (chart) | 81 | `research-ctms/deid-exports` (counts + checksum only) | partial | category datasets (AI training, drug betterment, epidemiological surveillance, clinical medicine research) are TS-only shapes; no Java export for them |
| FacilityManagementHub | admin-hub, facility-settings, hr-management, payroll, pricing-ledger, rbac | 50, 55, 70, 71, 85, 87 | `revenue-cycle/{tariff-prices,journal-entries}`, `workforce/{staff-employees,payslips}`, `platform/roles` | partial | `facilityAccount` = `hospital-operations/facility-account` GET/PUT (D591); RBAC toggling is replaced by the role catalogue |
| FacilityOverview | facility | 18, 45, 59 | `inpatient-acute/{wards,beds}`, `outpatient-clinical/{encounters,preconsults}`, `public-health/public-health-alerts`, `workforce/staff-shifts` | full | reads only; switched (D151-D153) |
| FieldCoverageMap | (map) | 45, 82 | `hospital-operations/{resources,bookings}` (van dispatch, D227) | partial | `getCoverageClusters` is a TS reporting helper with no Java (no read model) |
| FollowUpTracker | followups, followup | 7, 48 | `outpatient-clinical/follow-ups` GET, `/status`, `/bulk`, `/escalate-to-consult`; `patient-engagement/notifications` POST | full | none |
| HospitalAcuteCareAndJavaHub | acute-java-hub | 17, 19-24 | none (static overview, no engine calls) | missing | the wave-2 entities it fronts (ED bays, ICU/NICU flowsheets, theatre cases, blood bank units, clinician inbox) have no Java table |
| HospitalRevenueHub | billing | 51, 53, 85 | `revenue-cycle/{invoices,payments,cashier-shifts}` | partial | `recordGatewayLog` (payment gateways) and `recordPlatformSubscription` (platform subscription payments) have no Java |
| InpatientWardManager | ipd | 18, 19 | `inpatient-acute/{wards,beds,admissions,nursing-notes}` incl. `/discharge`, `/clean`; `revenue-cycle/invoices` POST | full | transfers / bed reservation are not in TS |
| InsuranceVerifier | insurance | 52 | `patient-access/insurance-policies` (+`/verify`), `revenue-cycle/{payer-conventions,letters-of-guarantee}` | full | claim submission is not in TS |
| IntegrationGateway | gateway | 86 | none | partial | `generateFhirBundle` = `outpatient-clinical/fhir-bundle` (D592, golden-vector tested); external MPI search/import, gateway nodes and `runMockInteropTest` are mock data in the TS (no logic to port, slice 14) |
| LabImagingWorkflow | (sub-component) | 12, 14 | `diagnostics/radiology-studies` GET | full | none |
| LabManagementDashboard | lab | 12, 14 | `diagnostics/lab-orders` (+`/specimen`, `/results`, `/cancel`), `diagnostics/radiology-studies` (+`/complete`) | full | none |
| LoginView | (login) | 87 | `platform/identity/{me,token-exchange}`, `platform/user-memberships` | partial | `login`, remember-me, biometrics are replaced by the identity bridge; claim publication needs live credentials (owner option A/B/C) |
| MinistryExportHub | (export) | 45 | reads: `patient-access/patients`, `outpatient-clinical/*`, `specialties/*`, `orders-medication/stock-lots` | full | file generation is client-side |
| MobileAppSimulator | mobile | 44 | `outpatient-clinical/preconsults` POST, `sync/push` | partial | no CHW module (44 is NONE); demo simulator by design |
| OutreachReports | outreach, reports, dhis2 | 45, 82 | reads: `outpatient-clinical/*`, `orders-medication/stock-lots` | partial | no aggregation read model; DHIS2 export is client-side |
| PatientDirectory | directory | 1 | `patient-access/{patients,duplicate-candidates,merge-requests}`, `outpatient-clinical/follow-ups/bulk` | partial | `deletePatients` (Java archives, never deletes), merge execution (owner decision), `getAgeBracketStats` (no read model) |
| PatientHistoryPdfModal | (modal) | 5 | presentation of `encounters`/`follow-ups` GET | full | presentation only |
| PatientOverview | (modal) | 5 | `outpatient-clinical/{encounters,follow-ups,preconsults}` | full | reads; switched (D151) |
| PatientPortal | portal, patient-portal | 46 | `patient-access/patients`, `outpatient-clinical/preconsults` POST, `patient-engagement/notifications` | partial | patient-to-account link not built (portal lists any patient by name substring, WF-17); `recordGatewayLog` / patient `recordPayment` flow has no gateway |
| PatientQRCodeModal | (modal) | 1 | none needed | full | presentation only |
| PatientVitalsTrend | (chart) | 5 | `outpatient-clinical/encounters` GET (vitals inside) | partial | no vitals-history endpoint: the TS `getPatientHistoricalVitals` returns hard-coded demo series per patient id (no logic to port, slice 14); vitals stay readable through encounters/preconsults |
| PaymentGatewayManager | (modal) | 53 | `revenue-cycle/invoices/{id}/payments` POST only | missing | gateway configs, gateway API logs, `pingGateway` (MTN MoMo / Orange Money): need provider contracts; TS ping is random and must not be ported |
| PharmacyDataEngineView | pharmacy-data-engine | 81, 86, 84 | `research-ctms/{licensing-agreements,pipelines,scrubbing-logs,deid-exports}`, `analytics-ai/ner-scrub-requests` | partial | pharmacy dispensation ingest (`pharmacyRecords`), FHIR R4 ingest and dead letters (BR-021), study-salt rotation, zero-PHI isolation toggle: no Java |
| PharmacyInventory | pharmacy | 16 | `orders-medication/stock-lots` GET/POST (receive), `/movements`, `stock-summaries`, `stock-shortfalls` | full | manual `decrementInventory` = `POST stock-lots/{id}/decrements` (D590) |
| PharmacyLabelModal | (modal) | 9 | none needed | full | presentation only |
| PlatformMultipliersHub | form-builder, notifications, terminology, platform-multipliers | 76, 90, 91, 92 | `governance/{forms,form-submissions,terminology-concepts,workflow-rules,change-requests}`, `patient-engagement/{notification-templates,notifications}` | full | a rule execution engine does not exist in TS (rules are only recorded/toggled) |
| PrescriptionHelper | (modal) | 9 | none (BR-008 dosing is a Java domain class, no endpoint) | partial | no standalone prescription/medication-order aggregate (`orders-medication/prescriptions` and `medication-orders` are the generic document scaffold) |
| PrivacyExposureMap | (map) | 81 | none | partial | presentation over TS-side records (`pharmacyRecords`, encounters); no Java read model |
| PublicHealthAlerts | alerts | 45 | `public-health/public-health-alerts` GET/POST | full | none |
| QRScannerModal | (modal) | 1 | `patient-access/patients` GET | full | none |
| RemoteConsult | telehealth | 47 | `outpatient-clinical/remote-consults` (+`/status`), `encounters` POST | full | video / waiting room are not in TS |
| ResourcePlanner | scheduling | 2, 59, 70 | `hospital-operations/{resources,bookings}` (+`/cancel`), `workforce/staff-shifts` | full | none |
| RestockManifestModal | (modal) | 16 | `orders-medication/stock-lots` POST | full | presentation over receive |
| SaasPlatformAdmin | platform-admin | 85 | `platform/control-plane/{tenants,plans,metrics,impersonations,api-flags,pricing-settings}`, `research-ctms/licensing-agreements` (+signature, cash-payouts, in-kind-claims) | partial | `deleteTenantHospital`, `toggleFacilityStatus`, `provisionNewFacilityWithSchemaAndAdmin` (Java provisions a tenant only), `getOmniscientMasterRecords`, distribution partners |
| SaasProgressAuditor | audsaas | 85 | none (D229: left offline, no count API) | missing | cross-module counts/aggregates API; its fabricated counters are recorded in D229 |
| ScrubbingLogPanel | (panel) | 84, 87 | `research-ctms/scrubbing-logs` GET/POST | full | none |
| Sidebar | (shell) | 87 | `platform/roles`, `platform/api-flags` | full | client navigation; roles from the catalogue |
| SmartInventoryDashboard | (panel) | 16, 88 | `orders-medication/stock-lots`, `sync/pull` | partial | `getSyncQueue` view is the client queue; restock = receive |
| SpecializedClinics | clinics | 23, 42 | `specialties/{pregnancy-records,hiv-program-records}` | partial | **TB DOTS records (`TbDotsRecord`, localStorage `mobileemr_tb_dots_v1`) have no Java table, endpoint or importer** |
| SyncHealthMonitor | (panel) | 88 | `sync/push`, `sync/pull`, `platform/sync-review` | partial | `markItemStatus` acts on the client queue; server review queue is a separate screen-less API |
| SyncQueueDashboard | sync | 88 | `sync/push`, `sync/pull`, `platform/sync-review` (+`/resolution`) | partial | `exportSqlDump` / `exportJson` / `resolveSyncConflict` / demo conflict simulation are offline-engine tooling (not ported by design); full-tenant export is specification only (D354) |
| SystemAdminHub | system, audit | 87 | `governance/audit-log-entries`, per-module `.../migrations` importers | partial | `importJson` full restore is replaced by the per-module importers (section 4); no Java export of a whole tenant |
| SystemRecoveryModule | (modal) | 95 | none (`docs/BACKUP_RESTORE_REHEARSAL.md`) | missing | browser snapshots / `simulateCloudRecovery` are demo features, intentionally not ported |
| TelehealthHistory | (sub-component) | 47 | `outpatient-clinical/remote-consults` GET | full | none |
| TopBar | (shell) | 88 | `sync/pull` (pending count is client) | partial | same export/import tooling as SystemAdminHub |
| TriageStation | triage | 3, 5 | `outpatient-clinical/{preconsults,decision-support/alerts}`, `patient-access/patients` | full | none |
| TriggerEmergencyModal | (modal) | 20, 45 | none | missing | same emergency-broadcast gap as EmergencyBroadcastBanner (`logActivity` only) |
| VitalsTrendChart | (chart) | 5 | `outpatient-clinical/encounters` GET | partial | no vitals-history endpoint (client trend) |
| ApiAccessAdmin | (admin) | 86, 89 | `platform/{api-clients,api-keys,api-usage,webhooks/*}` | full | Java-first screen, no TS predecessor |
| ApiAuthBanner | (banner) | 87 | n/a (reacts to 401/403 from any API) | full | Java-first |
| ClinicNumberSettings | (admin) | 1 | `patient-access/numbering/{id}` | full | Java-first |
| DataImportAdmin | (admin) | 88 | every `.../migrations` importer (section 4) | full | Java-first; mandatory dry run |
| DeidExportAdmin | (admin) | 81 | `research-ctms/deid-exports` | full | Java-first; release DISABLED by policy |
| GoLiveDashboard | (admin) | 95 | generated launch blockers (no API) | full | Java-first |
| PatientDuplicatesPanel | (admin) | 1 | `patient-access/{duplicate-candidates,merge-requests}` | full | merge execution is an owner decision |
| PharmacyStockApiPanel | (admin) | 16 | `orders-medication/stock-*` | full | Java-first |
| TenantFlagsPanel | (admin) | 85 | `platform/control-plane/tenants/{id}/api-flags` | full | Java-first |

## 3. Persisted entities (65 rows: 62 engine collections incl. wave 1/2, plus localStorage entities outside the engine)

Totals: full 41, partial 8, missing 16. The four client session scalars (`lastSyncTimestamp`, `isSimulatedOffline`, `currentUser`, `rememberMeEmail`) are not entities. "Importer" = admin dry-run/real-run endpoint or sync handler that carries the TS shape into the typed table.

| TS entity (state key) | TS type | Module # | Java table / endpoint(s) | Importer | Status | What is missing / notes |
|---|---|---|---|---|---|---|
| patients | Patient | 1 | `patient_access.patient` (V2100); `patient-access/patients` | `patient-access/migrations` + sync `patient` | full |  |
| policies | PatientInsurancePolicy | 1, 52 | `patient_access.insurance_policy` (V2200); `insurance-policies` | same importer + sync `insurance_policy` | full |  |
| verificationLogs | InsuranceVerificationLog | 52 | `patient_access.insurance_verification`; `insurance-policies/{id}/verifications` | same importer + sync `insurance_verification` | full | TS seed has none (0 records in fixture) |
| preconsults | PreconsultRecord | 3, 5 | `outpatient_clinical.preconsult` (V3100); `preconsults` | `outpatient-clinical/migrations` + sync `preconsult` | full |  |
| vitals | TriageVitalsRecord | 5 | `outpatient_clinical.triage_vitals` | outpatient importer | full | no standalone endpoint (vitals travel with preconsults/encounters) |
| encounters | ClinicalEncounter | 5 | `outpatient_clinical.encounter` (+lab test, prescription children); `encounters` | outpatient importer + sync `encounter` | full |  |
| followups | FollowUpRecord | 7 | `outpatient_clinical.follow_up`; `follow-ups` | outpatient importer + sync `follow_up` | full | seed rows fu-2/fu-3 reference encounters that are not in the seed (TS referential defect, rejected correctly) |
| inventory | InventoryItem | 16, 58 | `orders_medication.stock_lot` (V4100); `stock-lots` | `orders-medication/migrations` + sync `stock_receipt` | partial | non-drug supplies only in the generic `hospital-operations/inventory-items` scaffold |
| changelog | SyncQueueItem | 88 | `platform.sync_ops` / `sync_records`; `sync/push`, `sync/pull` | none (client queue is transient) | partial | client queue content is intentionally not imported; unsynced items must be pushed before cut-over |
| syncAuditLogs | SyncAuditLog | 88 | `platform.sync_ops` | none | partial | client sync history is not imported (server records its own) |
| generatedDocuments | GeneratedDocument | 93 | `governance.generated_document` (V34595); `governance/generated-documents` | none (new documents only) | full | D593; TS delete = void |
| invoices | BillingInvoice | 51 | `revenue_cycle.invoice` (+lines) (V10100); `invoices` | `revenue-cycle/migrations` + sync `invoice` | full |  |
| payments | PaymentTransaction | 53 | `revenue_cycle.payment`; `invoices/{id}/payments`, `payments` | same importer + sync `payment` | full |  |
| wards | Ward | 18 | `inpatient_acute.ward` (V6100); `wards` | `inpatient-acute/migrations` | full | wards carry the facility id: run the importer with that facility |
| beds | Bed | 18 | `inpatient_acute.bed`; `beds` | inpatient importer | full |  |
| admissions | InpatientAdmission | 18 | `inpatient_acute.admission`; `admissions` | inpatient importer + sync `admission` | full |  |
| nursingNotes | NursingNote | 19 | `inpatient_acute.nursing_note` | inpatient importer + sync `nursing_note` | full |  |
| pregnancyRecords | PregnancyRecord | 23 | `specialties.pregnancy_record` (V7100) | `specialties/migrations` + sync `pregnancy_record` | full | seed preg-2 references patient p-108 that is not in the seed (rejected correctly) |
| hivRecords | HIVProgramRecord | 42 | `specialties.hiv_program_record` | specialties importer + sync `hiv_program_record` | full |  |
| radiologyStudies | RadiologyStudy | 14 | `diagnostics.radiology_study` (V5100) | `diagnostics/migrations` + sync `radiology_study` | full |  |
| labOrders | LabOrderRequest | 12 | `diagnostics.lab_order` (+results, notes) | diagnostics importer + sync `lab_order` | full | TS seed has none |
| messages | ChatMessage | 74 | `patient_engagement.chat_message` (V9100) | `patient-engagement/migrations/chat-messages` + sync `chat_message` | full |  |
| smsLogs | SmsLog | 48 | `patient_engagement.sms_log` | `patient-engagement/migrations` | full |  |
| alerts | PublicHealthAlert | 45 | `public_health.alert` (V8100) | `public-health/migrations` | full |  |
| remoteConsults | RemoteConsultRequest | 47 | `outpatient_clinical.remote_consult` (V3200) | `outpatient-clinical/migrations/remote-consults` | full |  |
| auditLogs | AuditLogEntry | 87 | `governance.audit_entry` hash chain (V15200) | `governance/migrations/audit-entries` (chained importer marker) | full | TS seed has none |
| resources | HospitalResource | 2, 59 | `hospital_operations.resource` (V11100) | `hospital-operations/migrations` | full |  |
| bookings | ResourceBooking | 2 | `hospital_operations.booking` | hospital-operations importer + sync `resource_booking` | full |  |
| shifts | StaffShift | 70 | `workforce.shift` | `workforce/migrations/staff-shifts` | full |  |
| platformSubscriptions | PlatformSubscription | 85 | none (Java `cp_subscriptions` is the tenant plan, not the MoMo payment record) | none | missing | subscription payment records; deliberately no importer |
| gatewayConfigs | PaymentGatewayConfig | 53 | none | none | missing | provider contracts and secrets store first |
| gatewayLogs | GatewayApiLog | 53 | none | none | missing | same |
| facilityAccount | FacilityAccountProfile | 85, 93 | `hospital_operations.facility_account` (V34590); `hospital-operations/facility-account` | none (singleton, entered by the tenant admin) | full | D591; the TS demo default is not seeded |
| staffEmployees | StaffEmployee | 70 | `workforce.staff_employee` (V12100) | `workforce/migrations` | full |  |
| tariffPrices | TariffPriceItem | 50 | `revenue_cycle.tariff_price` (V10300) | `revenue-cycle/tariff-migrations` | full |  |
| accountingJournal | AccountingJournalEntry | 55 | `revenue_cycle.accounting_journal_entry` (append-only) | tariff-migrations importer | full |  |
| rbacRoles | RbacRoleMatrixItem | 87 | `platform.roles` / `role_permissions` (catalogue) | none (catalogue is seeded; mapping in `docs/ROLE_MIGRATION_PLAN.md`) | partial | legacy matrix is not imported: roles are owner-mapped |
| tenantHospitals | TenantHospital | 85 | `platform.tenants` + `cp_tenant_profiles` (control plane) | none (D461) | partial | provisioning, not data import; delete/status toggle absent |
| globalAuditLogs | PlatformGlobalAuditEntry | 85, 87 | `platform.audit_log_entries` platform chain | `governance/migrations/audit-entries` rejects them ("no tenant home") | partial | platform-wide entries are not importable by design; the chain starts empty |
| pharmacyRecords | IngestedPharmacyRecord | 81, 86 | none | none | missing | dispensation ingest has no Java |
| licensingAgreements | FacilityDataLicensingAgreement | 81, 85 | `research_ctms.licensing_agreements` + ledger (V13000) | `research-ctms/migrations` | full | TS seed `legalContractHash` values are placeholders: signed seed agreements are rejected as "seal mismatch" (never re-sealed, D46) |
| deidentificationPipelines | DeidentificationPipelineConfig | 81 | `research_ctms.deid_pipeline` | research importer | full |  |
| scrubbingLogs | ScrubbingAuditLogEntry | 84, 87 | `research_ctms.scrubbing_log` | research importer | full |  |
| studyProtocolSalts | StudyProtocolSaltRecord | 81 | `research_ctms.study_protocol_salts` (V13000) typed table, **no Java consumer** | none (D460: deferred) | partial | typed table exists but nothing reads it; an importer would only create dormant copies of secrets |
| fhirDeadLetters | FhirDeadLetterEntry | 86 | none | none | missing | BR-021 FHIR ingest / dead-letter replay |
| zeroPhiClientIsolation | boolean | 87 | none | none | missing | client privacy toggle |
| payerConventions | PayerConvention | 52 | `revenue_cycle.payer_convention` (V10200) | `revenue-cycle/migrations/cash` | full |  |
| lettersOfGuarantee | LetterOfGuarantee | 52 | `revenue_cycle.letter_of_guarantee` | cash importer | full | 2 of 3 seed letters rejected: free-text `diagnosisCode` is longer than the 40-character column (finding F1) |
| cashierShifts | CashierShiftRecord | 53 | `revenue_cycle.cashier_shift` | cash importer | full | open shifts are rejected by design (close in the legacy app first) |
| payrollSlips | PayrollSlipRecord | 71 | `workforce.payslip` (V12100) | `workforce/migrations` | full | paid/approved slips are rejected by design: only drafts are imported (no approver/payment date in TS) |
| terminologyConcepts | TerminologyConcept | 90 | `governance.terminology_concept` (V15100) | `governance/migrations` | full |  |
| versionedForms | VersionedFormTemplate | 91 | `governance.form_template` + versions | governance importer (as `formTemplates`) | full |  |
| formSubmissions | FormSubmissionRecord | 91 | `governance.form_submission` (sealed) | `governance/migrations/form-submissions` + sync `form_submission` | full | all 3 seed submissions rejected: label longer than 20 chars (fsub-01) and TS verification hash is not the server seal (finding F2) |
| workflowRules | WorkflowRuleRecord | 91 | `governance.workflow_rule` | governance importer | full | registry only (no engine in TS) |
| notificationTemplates | BilingualNotificationTemplate | 92 | `patient_engagement.notification_template` | `patient-engagement/migrations` | full |  |
| changeRequests | ChangeRequestRecord | 76 | `governance.change_request` | governance importer | full |  |
| clinicianInboxTasks | ClinicianInboxTask | 6 | none | none | missing | seed only; task creation undefined in TS |
| emergencyBays | EmergencyBayRecord | 20 | none | none | missing | seed only |
| icuNicuFlowsheets | IcuNicuFlowsheetRecord | 21, 24 | none | none | missing | seed only |
| surgicalTheatreCases | SurgicalTheatreCaseRecord | 22 | none | none | missing | seed only |
| bloodBankUnits | BloodBankUnitRecord | 17 | none | none | missing | seed only; CLINICAL-RISK |
| users | UserAccount | 87 | `platform.user_memberships` + role catalogue | none | partial | identity replaced by Keycloak/Firebase bridge (owner option A/B/C); passwords never imported |
| (localStorage) tbRecords | TbDotsRecord | 42 | none | none | missing | `mobileemr_tb_dots_v1`: patientId, enrollmentDate, phase, geneXpertStatus, adherencePct, status. NOT in the engine state, so the inventory and CHECKLIST_GAP_REPORT missed it (finding F3) |
| (localStorage) emergency broadcasts | EmergencyBroadcast | 20, 45 | none | none | missing | `mobileemr_active_emergency_broadcast`, `mobileemr_emergency_broadcast_history` (finding F4) |
| (localStorage) snapshots / session | DB snapshots, auth session | 95, 87 | none | none | missing | demo features / replaced by identity (not entities) |

## 4. TS-data import path, verified end to end

Test: `src/test/java/com/opeshealth/e2e/ImportParityE2eTest.java` (PostgreSQL as the NOBYPASSRLS app role, real security mode, two tenants). Input: `src/test/resources/parity/ts-seed-export.json`, produced by the TypeScript engine itself (`src/db/__tests__/tsSeedExport.test.ts`, run with `UPDATE_GOLDEN=1` to regenerate; the vitest test fails when the TS collections or record shapes change, the Java test fails when an importer stops accepting them). The seed is the synthetic demo data already in the repository; no real data is used.

The test sends the seed through **all 20 importers over HTTP**, dry run first and then the real run, and checks per entity: source count equals the fixture, `source = imported + skippedExisting + rejected`, checksum match and `reconciled`, dry run writes nothing and never imports more than the real run, re-run imports nothing and skips exactly what was imported, key fields read back from the typed tables (patient name and clinic number, invoice total, stock lot name and batch), tenant B gets 404 and no rows, a non-admin gets 403, and the expected per-entity outcome below.

| Importer | Entity | Fixture source | Imported | Rejected | Why rejected |
|---|---|---|---|---|---|
| per-module | `patients` | 7 | 7 | 0 |  |
| per-module | `policies` | 4 | 4 | 0 |  |
| per-module | `verificationLogs` | 0 | 0 | 0 |  |
| per-module | `preconsults` | 3 | 3 | 0 |  |
| per-module | `vitals` | 2 | 2 | 0 |  |
| per-module | `encounters` | 1 | 1 | 0 |  |
| per-module | `followups` | 3 | 1 | 2 | seed references encounters prev-enc, prev-enc-2 that the seed lacks |
| per-module | `remoteConsults` | 5 | 5 | 0 |  |
| per-module | `inventory` | 7 | 7 | 0 |  |
| per-module | `labOrders` | 0 | 0 | 0 |  |
| per-module | `radiologyStudies` | 3 | 3 | 0 |  |
| per-module | `wards` | 4 | 4 | 0 |  |
| per-module | `beds` | 18 | 18 | 0 |  |
| per-module | `admissions` | 5 | 5 | 0 |  |
| per-module | `nursingNotes` | 3 | 3 | 0 |  |
| per-module | `pregnancyRecords` | 2 | 1 | 1 | seed references patient p-108 that the seed lacks |
| per-module | `hivRecords` | 2 | 2 | 0 |  |
| per-module | `alerts` | 3 | 3 | 0 |  |
| per-module | `chatMessages` | 2 | 2 | 0 |  |
| per-module | `notificationTemplates` | 34 | 34 | 0 |  |
| per-module | `smsLogs` | 1 | 1 | 0 |  |
| per-module | `resources` | 3 | 3 | 0 |  |
| per-module | `resourceBookings` | 1 | 1 | 0 |  |
| per-module | `staffShifts` | 2 | 2 | 0 |  |
| per-module | `staffEmployees` | 7 | 7 | 0 |  |
| per-module | `payrollSlips` | 7 | 0 | 7 | paid/approved slips need approver + payment date (only drafts import) |
| per-module | `invoices` | 4 | 4 | 0 |  |
| per-module | `payments` | 3 | 3 | 0 |  |
| per-module | `tariffPrices` | 7 | 7 | 0 |  |
| per-module | `accountingJournal` | 4 | 4 | 0 |  |
| per-module | `payerConventions` | 4 | 4 | 0 |  |
| per-module | `lettersOfGuarantee` | 3 | 1 | 2 | diagnosisCode longer than 40 characters (F1) |
| per-module | `cashierShifts` | 2 | 1 | 1 | open shift (close it in the legacy app first) |
| per-module | `terminologyConcepts` | 8 | 8 | 0 |  |
| per-module | `formTemplates` | 6 | 6 | 0 |  |
| per-module | `workflowRules` | 4 | 4 | 0 |  |
| per-module | `changeRequests` | 1 | 1 | 0 |  |
| per-module | `formSubmissions` | 3 | 0 | 3 | label longer than 20 characters; TS hash is not the server seal (F2) |
| per-module | `auditLogs` | 0 | 0 | 0 |  |
| per-module | `globalAuditLogs` | 8 | 0 | 8 | platform-wide entries have no tenant home |
| per-module | `licensingAgreements` | 6 | 0 | 6 | belong to facilities th-*, not fac-1; per-facility run then rejects signed ones as seal mismatch (F2) |
| per-module | `scrubbingLogs` | 3 | 3 | 0 |  |
| per-module | `deidentificationPipelines` | 3 | 3 | 0 |  |

Every rejection is a Java rule or a defect of the TS seed, reported per record by the importer; none is silent. Per-record reasons are in the test output (`PARITY-ROW` lines).

**Entities with NO importer** (listed in section 3): see the Importer column. Of those, the ones with a typed Java table are only `studyProtocolSalts` (no Java consumer, secret material: D460, not built), `tenantHospitals` and `rbacRoles` and `users` (control plane / catalogue / identity: provisioning or owner mapping, not data import: D461) and `globalAuditLogs` (no tenant home). Every collection that has a typed table with a consumer already has an importer, so no new importer was added (D462). `grep` evidence: every `EntityRun("...")` name in `src/main/java` appears in the table above.

## 5. server.ts (Express) routes

| TS route | Java | Status |
|---|---|---|
| `POST /api/exports/{generate,jobs}`, `GET /api/exports/jobs/:id[/download]` | `research-ctms/deid-exports` (release DISABLED by policy) | partial: download/stream preview not exposed; counts + checksum only |
| `POST /api/exports/privacy-audit` | none | missing |
| `POST /api/exports/fhir-bundle`, `POST /api/fhir/ingest`, dead-letter routes | none | missing (BR-021) |
| `GET/POST /api/pipelines` | `research-ctms/pipelines` | full |
| `GET/POST /api/licensing-agreements` (+sign, payouts) | `research-ctms/licensing-agreements` | full |
| `POST /api/exports/scrub-notes-ner` | `analytics-ai/ner-scrub-requests` | full (fails closed without a model) |
| `GET/POST /api/scrubbing-logs` | `research-ctms/scrubbing-logs` | full |
| `GET /api/health` | actuator health probes | full |

## 6. Verification of docs/CHECKLIST_GAP_REPORT.md

The 100-module status counts (DONE 9, PART 32, SCAF 2, NONE 56, OUT 1) were re-derived from the module rows and are unchanged: none of the corrections below moves a module between statuses. Stale or wrong cells found and fixed in the report: module 7 (remote consults are typed and imported, not "in flight"), module 42 (TB DOTS DOES exist in TS, `SpecializedClinics.tsx` `TbDotsRecord`), module 20/45 (emergency broadcast is TS logic with no Java), module 70 (shifts are typed, V12100 era D45), module 81 (pipelines, licensing and scrubbing are typed, not generic blobs), module 85 (a control plane exists: `platform/control-plane/*`). `docs/CONVERSION_STATUS.md` said "about 197 paths / 264 operations"; the contract has 219 paths and 288 operations.

## 7. Findings (nothing here was fixed by changing clinical or financial behaviour)

* **F1 (data loss on import, finance):** TS `LetterOfGuarantee.diagnosisCode` holds free text ("I10 - Essential Hypertension & CPN Follow-up"); the Java column is 40 characters, so 2 of 3 seed letters are rejected. Owner decision: widen the column or map to a code. Rejected, never truncated.
* **F2 (seal parity):** TS verification hashes for form submissions and licensing agreements are not the server SHA-256 seal, so signed/locked seed records are rejected ("seal mismatch") and are never re-sealed (D46, D210). Real exports need the owner's decision on re-sealing versus importing as unverified history. The seed `lockedVersionLabel` of fsub-01 also exceeds 20 characters.
* **F3 (feature loss):** TB DOTS enrolment records exist only in `localStorage` (`mobileemr_tb_dots_v1`); no Java table, endpoint or importer. The record shape is fully specified by TS (typed fields only; no clinical rule), so it can be ported once the owner confirms the programme module scope.
* **F4 (feature loss):** emergency broadcast (code type, acknowledgements, checklist, history) has no persistence beyond one browser; no Java entity, API or audit entry.
* **F5 (TS seed integrity, not a Java defect):** the seed references patients `p-108`, encounters `prev-enc`/`prev-enc-2` that it does not contain; the importers reject these rows with "unknown ..." reasons (correct behaviour).
* **F6:** `PharmacyInventory.decrementInventory` (manual stock write-off) and a vitals-history read have no endpoint; stock only leaves through the dispense consumer.
* **F7:** `payrollSlips` paid/approved, open `cashierShifts`, `globalAuditLogs` and cross-facility `licensingAgreements` are rejected by design (documented in each importer); a cut-over runbook must account for them (run per facility, close shifts first, drafts only for payroll).
