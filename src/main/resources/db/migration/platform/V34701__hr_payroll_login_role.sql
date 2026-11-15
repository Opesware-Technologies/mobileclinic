-- HR / payroll login role (D831): staff who maintain the clinic's salary configuration (grades, pay components, pay period) without being a clinic administrator.
-- Widens the allowed set of platform.user_memberships.login_roles (V33000) by exactly this one; nothing is removed, no existing row changes.
ALTER TABLE platform.user_memberships DROP CONSTRAINT IF EXISTS user_memberships_login_roles_check;
ALTER TABLE platform.user_memberships
    ADD CONSTRAINT user_memberships_login_roles_check
    CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin',
                                'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer', 'hr_payroll']::text[]);
