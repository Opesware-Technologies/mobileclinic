# ROLES, SUB-ROLES AND PERMISSION CHECKS (as implemented today)

Sources: `src/types/index.ts:8-34` (AppRole, UserAccount), `src/components/Sidebar.tsx:62-160` (menus), `src/App.tsx:84-122` (redirects), `src/db/offlineSqlEngine.ts:1966-1983` (PHI export privilege), `src/db/enterpriseFacilityData.ts:336+` (RBAC matrix seed), `src/middleware/auth.ts:26-34` (server permissions), `firestore.rules`.

## 1. Role model today

| Layer | Roles |
|---|---|
| Client `AppRole` | `clinician`, `admin`, `patient`, `saas_admin` |
| Clinician sub-role (`clinicianRole`) | `doctor`, `nurse` (stored on UserAccount and on each ClinicalEncounter; DoctorConsultation has a doctor/nurse toggle, DoctorConsultation.tsx:94) |
| RBAC matrix role keys (`RbacRoleMatrixItem`) | `super_admin`, `facility_director`, `senior_doctor`, `triage_nurse`, `pharmacist`, `cashier` (edited in FacilityManagementHub tab `rbac`; toggled by `toggleRbacPermission` E:4048) |
| Server `AuthenticatedActor.role` | `clinician`, `admin`, `patient`, `saas_admin`, `fhir_partner` |
| Firestore `users.role` (rules:38) | `clinician`, `admin`, `patient`, `saas_admin` |
| Demo accounts | `INITIAL_USERS` (E:~208+): doctor, nurse, admin, patient, saas_admin accounts with real-looking names/facilities -> to be replaced by neutral demo data (Decision: tenant `ten_opes_demo_sandbox`) |

Mapping used by `hasClinicalPhiExportPrivilege`: `saas_admin->super_admin`, `admin->facility_director`, `clinician(nurse)->triage_nurse`, `clinician(other)->senior_doctor`. `pharmacist` and `cashier` matrix roles are **not reachable** from any login role today (no user has them).

## 2. RBAC matrix (7 permission codes x 6 role keys; seed values)

| Permission code | super_admin | facility_director | senior_doctor | triage_nurse | pharmacist | cashier |
|---|---|---|---|---|---|---|
| manage_tenants | Y | N | N | N | N | N |
| modify_tariffs | Y | Y | N | N | N | N |
| manage_hr | Y | Y | N | N | N | N |
| forensic_audit | Y | Y | N | N | N | N |
| clinical_consult | Y | Y | Y | N | N | N |
| dispense_pharmacy | Y | N | N | N | Y | N |
| CLINICAL_PHI_EXPORT | Y | Y | N | N | N | N |

**Only `CLINICAL_PHI_EXPORT` is ever evaluated** (E:1966, and then `saas_admin`/`admin` are short-circuited to true). The other six codes are display/toggle data: **no code path checks `manage_tenants`, `modify_tariffs`, `manage_hr`, `forensic_audit`, `clinical_consult` or `dispense_pharmacy`** (grep across src/). Pass 3/5 must enforce them server-side.

## 3. Sidebar visibility by role (UI only)

Derived by script from Sidebar.tsx (see SCREENS.md §1 for the full tab table). Summary:
- **clinician** (doctor and nurse see the SAME menu; no doctor/nurse differences exist in navigation): facility, mobile, triage, intake, consult, directory, followups, telehealth, ipd, clinics, lab, pharmacy, pharmacy-data-engine, platform-admin, admin-hub, scheduling, insurance, comm, billing, reports, alerts, acute-java-hub, platform-multipliers, payroll, audsaas, templates, gateway, sync. **A clinician can open SaaS Platform Admin, Payroll, Data Engine & Licensing and Form Builder** (privilege problem).
- **admin**: acute-java-hub, pharmacy-data-engine, platform-admin, admin-hub, platform-multipliers, payroll, facility, mobile, audsaas, billing, telehealth, lab, pharmacy, ipd, reports, directory, scheduling, insurance, alerts, gateway, system, sync. No triage/consult/followups (App.tsx:89 redirects admin away from those to `facility`).
- **saas_admin**: pharmacy-data-engine, platform-admin, facility, admin-hub, mobile, audsaas, billing, gateway, system, sync. Forced to `platform-admin` whenever role changes (App.tsx:87).
- **patient**: no sidebar (`Sidebar` returns null, line 164); lands on `patient-portal`; TopBar/App render a patient-only layout (App.tsx:191).
- **fhir_partner**: no UI; server only (`/api/fhir/ingest` via `x-fhir-ingest-token`).

## 4. Enforcement reality

| Check | Where | Real enforcement? |
|---|---|---|
| Hide sidebar items by role | Sidebar.tsx | UI only |
| Tab routing | App.tsx:199-460 | **None**: any tab id rendered if `currentTab` is set; only 3 redirects (App.tsx:87-93) |
| Component-level `role ===` checks | EmergencyBroadcastBanner, TriggerEmergencyModal (admin vs doctor label), PharmacyDataEngineView (admin/saas_admin gate), LoginView (saas_admin) | Cosmetic / partial, client side |
| `hasClinicalPhiExportPrivilege` | E:1966 | Client only |
| Server permission codes | `requirePermission` server.ts:237, 729, 932, 941 | Real, but depends on header auth (non-prod) or Firebase JWT; codes: RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, ROTATE_STUDY_SALT, FHIR_INGEST |
| Firestore rules | firestore.rules | Real for the 11 collections; `/patients` facility isolation added in PR 26 |
| Facility scoping | none in client; Firestore `facilityId` only on `/patients` (after PR 26) and `/users` | Missing for 70+ entities |
| Patient access to own data | PatientPortal.tsx:150-170 | **None**: lookup by substring of name/phone/clinic number returns any patient (see WF-17) |

## 5. Gaps vs checklist Part 11/17 (input to Pass 5)

- No staff profile (licence number, experience, certifications) beyond `UserAccount.minSanteId` and `StaffEmployee` fields (see ENTITIES.md `StaffEmployee`).
- No per-user role assignment to RBAC keys (mapping is derived), no facility/department scoping, no break-glass, no delegation.
- No role-based quick actions / quick views (Part 17) - sidebar is a static list.
- Server-side `allowed_facility_ids` claim and sub-roles (nurse, pharmacist, cashier, lab_tech, radiographer, receptionist...) do not exist yet; PR 3 added Keycloak role names only.
