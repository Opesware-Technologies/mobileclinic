-- feat/rbac-tightening (owner-approved): new login role ward_nurse (ward work: eMAR, NEWS2, nursing notes, handover, inpatient; NOT the triage queue).
-- Widens the allowed set of platform.user_memberships.login_roles (last set by V60707) by exactly this one; nothing is removed, no row changes, and no
-- existing triage_nurse membership is touched. The Keycloak realm role is added by the operator (docs/deploy/keycloak-changes/feat-rbac-tightening.md).
ALTER TABLE platform.user_memberships DROP CONSTRAINT IF EXISTS user_memberships_login_roles_check;
ALTER TABLE platform.user_memberships
    ADD CONSTRAINT user_memberships_login_roles_check
    CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin',
                                'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer', 'hr_payroll', 'accountant', 'pharmacy_assistant',
                                'ward_nurse']::text[]);
