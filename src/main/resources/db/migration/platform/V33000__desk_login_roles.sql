-- Desk login roles (D760): the smallest set of staff login roles that let a triage nurse, pharmacist, cashier, lab technician and radiographer sign in to their OWN desk.
-- Widens the allowed set of platform.user_memberships.login_roles (V1230) by exactly these five; nothing is removed, no existing row changes.
ALTER TABLE platform.user_memberships DROP CONSTRAINT IF EXISTS user_memberships_login_roles_check;
ALTER TABLE platform.user_memberships
    ADD CONSTRAINT user_memberships_login_roles_check
    CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin',
                                'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer']::text[]);
