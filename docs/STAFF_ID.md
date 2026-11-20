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
- Port `com.opeshealth.workforce.application.StaffIdDirectory#resolve(String) -> Optional<StaffLogin(tenantId, staffId, keycloakSubject)>` (bean `JdbcStaffIdDirectory`).
  Pre-auth read through SELECT-only RLS policies `staff_id_auth_lookup` matching the transaction-local GUC `app.staff_id_lookup` (same pattern as `user_membership_auth_lookup`).
  Empty for unknown, unlinked, offboarded or ambiguous (two tenants) IDs.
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
