# Role migration plan (checklist module 87)

Status: the catalogue, the `PermissionChecker` port and the `LegacyRoleAdapter` exist in the platform kernel (D140-D144). **No module has been switched.**
Every module still checks `ctx.roles()` against its own placeholder set; `RoleCatalogueTest.placeholderRoleChecksGiveIdenticalAnswersThroughTheCatalogue`
proves that `LegacyRoleAdapter.requireRole(checker, ctx, SET)` returns the same answer as today for every possible token role set.

## What the TypeScript defines (and what is ported)

| Source | Content | Where it lives now |
| --- | --- | --- |
| `INITIAL_RBAC_ROLES` (`src/db/enterpriseFacilityData.ts`) | 6 roles x 7 permissions: `super_admin`, `facility_director`, `senior_doctor`, `triage_nurse`, `pharmacist`, `cashier` | `platform.roles` / `platform.role_permissions` (per tenant, seeded on first use) |
| `ROLE_DEFAULT_PERMISSIONS` (`src/middleware/auth.ts`) | server permissions per login role (`RESEARCH_DEID_EXPORT`, `CLINICAL_PHI_EXPORT`, `ROTATE_STUDY_SALT`, `FHIR_INGEST`) | `RoleCatalogueDefaults.SERVER_PERMISSIONS` (fixed, not editable, as in the TypeScript) |
| `hasClinicalPhiExportPrivilege` role map | `saas_admin` to `super_admin`, `admin` to `facility_director`, `clinician` to `senior_doctor` (or `triage_nurse` if `clinicianRole` = nurse) | `RoleCatalogueDefaults.MATRIX_ROLE_OF_JWT_ROLE` |
| `toggleRbacPermission` | admin flips one permission of one role | `PUT /api/v1/platform/roles/{role}/permissions/{code}` (explicit true/false, audited, escalation-checked) |
| `src/types` `Permission` (`view_clinical`, `edit_billing`, ...) | declared type, **not used by any check or data** | not ported (dead definition) |

The staff `role` titles (Medical Director, Triage Nurse, Head Pharmacist, Lab Scientist, Billing & Cashier, Ward Matron, Community Agent) are job titles
in the HR record, not permissions; they are not mapped automatically.

## How a module switches (one line)

```java
// before
requireRole(ctx, WRITE_ROLES);                       // ctx.roles() against Set.of("admin")
// after, behaviour identical
LegacyRoleAdapter.requireRole(permissionChecker, ctx, WRITE_ROLES);
// later, when the owner has decided, a real permission
permissionChecker.require(ctx, "manage_hr");
```

Order of work: (1) switch the module to the adapter (no behaviour change, per-module PR with the existing tests unchanged); (2) once the owner has
decided the mapping below, replace the set by catalogue permissions in a separate, reviewed PR (this *does* change behaviour and needs clinical/finance review).

## Placeholder checks found in `src/main/java`

"Today" is the token role set; the right-hand column is the proposed catalogue permission and the decision it needs. Nothing in the right-hand column is
applied. TypeScript role names refer to the 6 matrix roles.

| Module | Constant | Today | Proposed TypeScript role / permission | Owner decision |
| --- | --- | --- | --- | --- |
| patient_access `PatientService` | READ_ROLES / WRITE_ROLES / ADMIN_ROLES | admin,clinician,saas_admin / admin,clinician / admin | read: any clinical role; write: `senior_doctor`, `triage_nurse`, `facility_director`; admin ops: `manage_hr`? | Which roles register/edit patients (cashier at front desk?) |
| outpatient_clinical `TriageService` | READ_ROLES, CLINICAL_WRITE_ROLES | admin,clinician,saas_admin / clinician | `triage_nurse` (vitals, MEWS) and `senior_doctor` (`clinical_consult`) | Can a nurse write triage? The TypeScript says triage is nursing work but the server allows only `clinician` |
| outpatient_clinical `FollowUpService`, `RemoteConsultService` | WRITE_ROLES | clinician,admin | `clinical_consult` | Should admin (facility director) conduct consults? (matrix says yes) |
| orders_medication `StockService` | READ_ROLES, WRITE_ROLES | admin,clinician,saas_admin / admin,clinician | `pharmacist` + `dispense_pharmacy` for dispensing; stock read for clinical roles | **Pharmacist role**: matrix gives `dispense_pharmacy` only to `super_admin` and `pharmacist`; today `admin` and `clinician` write stock, the matrix would remove that |
| diagnostics `LabService` | READ_ROLES, ORDER_ROLES, WORK_ROLES | admin,clinician,saas_admin / clinician / clinician,admin | order: `clinical_consult`; work (results): **no lab role exists in the catalogue** | **Lab scientist role** (job title exists in HR, no matrix role) |
| inpatient_acute `InpatientService` | READ_ROLES, WORK_ROLES, CONFIG_ROLES | admin,clinician,saas_admin / clinician,admin / admin | work: `triage_nurse` + `senior_doctor`; config: `facility_director` | **Nurse / ward matron** permissions (matrix gives `triage_nurse` zero permissions) |
| specialties `ProgramsService` | ENROL_ROLES, PREGNANCY_READ_ROLES, HIV_READ_ROLES | clinician / admin,clinician,saas_admin / admin,clinician | `clinical_consult`; HIV data is sensitive: confirm admin access | Is admin allowed to read HIV programme data? |
| public_health `AlertService` | PUBLISH_ROLES, READ_ROLES | admin / admin,clinician,saas_admin | publish: `facility_director` | Public-health officer role? |
| patient_engagement `EngagementService` | STAFF_ROLES, ADMIN_ROLES | admin,clinician / admin | staff roles / `facility_director` | none beyond the above |
| revenue_cycle `BillingService`, `CashService` | READ_ROLES, WRITE_ROLES | admin,clinician,saas_admin / admin | write: **`cashier`** (matrix role with zero permissions today) | **Cashier / billing officer role** needs real permissions (e.g. collect, refund, close cash session); the catalogue has no billing permission code yet |
| revenue_cycle `TariffLedgerService` | TARIFF_READ_ROLES, LEDGER_READ_ROLES, WRITE_ROLES | admin,clinician,saas_admin / admin,saas_admin / admin | `modify_tariffs` (facility_director, super_admin) | Maps cleanly: write = `modify_tariffs`; who may read the ledger |
| workforce `StaffService`, `ShiftService` | ROLES, READ_ROLES, MANAGE_ROLES | admin / admin,clinician / admin | `manage_hr` (facility_director, super_admin) | **HR officer role**; payroll visibility |
| hospital_operations `OperationsService` | READ_ROLES, BOOK_ROLES, MANAGE_ROLES | admin,clinician,saas_admin / admin,clinician / admin | `facility_director` for manage | ward/theatre booking roles (nurse?) |
| governance `GovernanceService`, `FormService` | READ_ROLES, CR_READ_ROLES, WRITE_ROLES, DEFINE_ROLES, SUBMIT_ROLES | admin,clinician,saas_admin / admin,saas_admin / admin / admin / clinician,admin | change control: `facility_director` / `super_admin` | none beyond the above |
| governance `AuditService` | READ_ROLES, PLATFORM_READ_ROLES | admin / saas_admin | tenant audit: `forensic_audit` (facility_director, super_admin); platform chain: `super_admin` | Maps cleanly (`forensic_audit`) |
| research_ctms `ResearchService`, `ResearchExportPolicy` | AGREEMENT_*, PIPELINE_*, RESEARCH_ROLES | admin,research_officer,saas_admin ... | server permission `RESEARCH_DEID_EXPORT` (admin, saas_admin, clinician in `auth.ts`) | **`research_officer` has no TypeScript definition**; kept as a legacy marker only |
| analytics_ai `AiNerScrubController` | USE_ROLES, READ_ROLES | admin,clinician / admin | none in TypeScript | which roles may use AI scrubbing |

## Owner decisions needed (nothing below is invented)

1. **Cashier / billing officer**: the `cashier` matrix role exists but carries no permission, and there is no billing permission code (`collect_payment`, `refund`, ...).
   Revenue-cycle writes are `admin`-only today. Owner to define the permission list and whether `admin` keeps it.
2. **Pharmacist**: matrix gives `dispense_pharmacy` to `pharmacist` and `super_admin` only; stock writes are currently `admin`/`clinician`. Switching would remove access.
3. **Nurse**: `triage_nurse` has zero permissions in the matrix. A JWT carries no `clinicianRole`, so `clinician` maps to `senior_doctor` (the TypeScript default). A claim
   or an assignment (`POST /api/v1/platform/roles/assignments/grant`, role `triage_nurse`) is needed to distinguish nurses.
4. **Lab scientist / HR officer / ward matron / community agent**: job titles in staff records with no matrix role.
5. **research_officer** (KeycloakJwtConverter) and **fhir_partner**: only in `auth.ts` / Keycloak, not in the matrix.
6. **Who may grant roles**: implemented rule (placeholder, see D142): admin only, and only a role the caller holds or whose every permission the caller holds. A
   facility director therefore cannot grant `pharmacist` or `super_admin`; only `saas_admin` + `admin` can. Confirm or relax.
7. Whether tenants may define **custom roles** (the TypeScript only toggles permissions of the 6 built-in roles; custom roles are not implemented).
8. How Keycloak should carry catalogue roles: today only the 6 login roles are accepted by `KeycloakJwtConverter`; catalogue roles are assigned in the database
   (per tenant, append-only), so no Keycloak realm change is needed.

## 8A part 2 note (D237): where roles come from with the identity bridge
In the membership-enforced modes (`opes.security.identity.claim-source=membership`, or the exchange) the login roles (`admin`, `clinician`, ...) come from `platform.user_memberships.login_roles` (`PUT /api/v1/platform/user-memberships/{subjectId}/login-roles`) instead of `realm_access.roles` or a custom claim; everything downstream is unchanged (`ctx.roles()`, `LegacyRoleAdapter`, `PermissionChecker`). Catalogue roles are still assignments keyed by the subject (`POST /api/v1/platform/roles/assignments/grant`). Owner decision 8 above ("how Keycloak should carry catalogue roles") therefore needs no realm change in any option. In Firebase claim mode (D231) the `roles` claim is filtered to the login roles, while D232 derives it from the catalogue assignments: see finding F1 in `IDENTITY_THREAT_MODEL.md` 2.5.
