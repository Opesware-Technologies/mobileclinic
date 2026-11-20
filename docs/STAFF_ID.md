# Staff IDs and staff profiles

## Staff ID
- Format `<PREFIX>-<6+ digits>`, e.g. `PHARM-000123`. Issued by the database (BEFORE INSERT trigger `workforce.staff_id_assign`, V60580) on every insert path; existing rows were backfilled oldest-first per tenant.
- Prefix = role code at issuance -> per-tenant override (`workforce.staff_id_prefix`, `PUT /api/v1/workforce/staff-id-prefixes/{roleCode}`) else built-in defaults:
  pharmacist PHARM, nurse/triage_nurse NURS, clinician DOC, lab_technician LAB, radiographer RAD, cashier CASH, accountant ACC, hr_payroll HR, admin ADM, anything else STF.
  When no role code is given at onboarding it is derived from the HR job title (Senior Clinician/Medical Director -> clinician, Triage Nurse -> triage_nurse, Ward Matron -> nurse, Head Pharmacist -> pharmacist, Lab Scientist -> lab_technician, Billing & Cashier -> cashier, Community Agent -> STF).
- Number: per-tenant, per-prefix counter (`workforce.sequence_counter`, name `staff_id`). Never reused; gaps allowed. Unique index `(tenant_id, staff_id)`.
- **Immutable.** Industry practice: identifiers must not encode data that can change after issuance. If a person changes department or role, the original staff ID is kept,
  the change is appended to `workforce.staff_assignment_history` (GET `/staff-profiles/{id}/assignment-history`, HR/admin) and the CURRENT department is shown as a separate field.
  A prefix change applies only to IDs issued afterwards.

## Login by staff ID (native-auth broker)
- Port `com.opeshealth.workforce.application.StaffIdDirectory#resolve(String tenantId, String staffId) -> Optional<StaffLogin(tenantId, staffId, keycloakSubject)>` (bean `JdbcStaffIdDirectory`).
  Staff IDs are unique **per tenant** and sequential, so a staff-ID login always needs the clinic's tenant code as a hint (native sign-in `/start` field `tenant`);
  without it nothing is resolved and the pair (tenant, staff ID) is never ambiguous.
  Pre-auth read through ONE `SECURITY DEFINER` function `workforce.staff_login_subject(tenant, staffId)` that returns only the linked subject. It is owned by the NOLOGIN,
  NOBYPASSRLS role `opes_staff_id_resolver` (column-level SELECT on the columns it reads, policies `staff_id_resolver_lookup` restricted TO that role and to the pair the
  function sets for the call). No policy opens `staff_employee` / `employee_login_link` to `opes_app` before a tenant is bound (the earlier `staff_id_auth_lookup` policy is gone).
  Empty for unknown, unlinked, offboarded IDs or a missing/other tenant.
- Linking a login (`PUT /api/v1/workforce/pay-configurations/employees/{id}/login-link`) emits outbox event `workforce.staff_login.linked` {employeeId, staffId, subjectId, keycloakAttribute}.
  The repo has no Keycloak admin client yet, so the user attribute `staffId` is set by the identity sync consuming that event or manually — see `docs/deploy/keycloak-changes/feat-staff-id-profile.md`.

## Profile visibility (minimum necessary)
| Field | Self | HR/admin (facility scope) | Colleague (same facility) |
|---|---|---|---|
| name, photo, department, specialty, staff ID, job title | yes | yes | yes (card) |
| about, education, work history, languages, years | yes (edit) | yes | no |
| date of birth, licence number/body/expiry | yes (read) | yes (edit) | no |
Out-of-scope or offboarded people answer 404. Licence expiry reminders go to admin/hr_payroll via staff notifications (source `license_expiry`) once a clinic sets
`PUT /staff-profile-settings {licenseReminderDays}` (no default window is bundled).
