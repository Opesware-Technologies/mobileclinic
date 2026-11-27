-- D6 (owner): new login role pharmacy_assistant (counter sales and stock under a pharmacist's supervision; no clinical verification, no controlled drugs).
-- Widens the allowed set of platform.user_memberships.login_roles (last set by V60420) by exactly this one; nothing is removed, no row changes.
-- The Keycloak realm role is added by the operator (docs/deploy/keycloak-changes/feat-workspaces.md). No endpoint grants it anything beyond the
-- self-service workspace read until the owner decides its per-endpoint grants.
ALTER TABLE platform.user_memberships DROP CONSTRAINT IF EXISTS user_memberships_login_roles_check;
ALTER TABLE platform.user_memberships
    ADD CONSTRAINT user_memberships_login_roles_check
    CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin',
                                'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer', 'hr_payroll', 'accountant', 'pharmacy_assistant']::text[]);
