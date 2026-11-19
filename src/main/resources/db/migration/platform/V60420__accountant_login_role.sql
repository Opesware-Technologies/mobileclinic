-- Accountant login role: KeycloakJwtConverter.KNOWN_ROLES and the Keycloak realm (config/keycloak/opes-realm-export.json) already carry `accountant`,
-- but the allowed set of platform.user_memberships.login_roles (V33000, widened by V34701) did not, so a membership with that role was refused by
-- user_memberships_login_roles_check and (claim-source=membership) an accountant could never receive the role.
-- Widens the set by exactly this one; nothing is removed, no existing row changes.
ALTER TABLE platform.user_memberships DROP CONSTRAINT IF EXISTS user_memberships_login_roles_check;
ALTER TABLE platform.user_memberships
    ADD CONSTRAINT user_memberships_login_roles_check
    CHECK (login_roles <@ ARRAY['saas_admin', 'research_officer', 'admin', 'clinician', 'patient', 'fhir_partner', 'platform_admin',
                                'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer', 'hr_payroll', 'accountant']::text[]);
