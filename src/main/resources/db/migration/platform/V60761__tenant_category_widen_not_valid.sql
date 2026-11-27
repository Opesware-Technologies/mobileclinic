-- Fix the DB/web mismatch: cp_tenant_profiles.category (V1070) rejected 'Clinic', 'Pharmacy', 'Laboratory', 'Imaging Centre' although the web offers them,
-- so provisioning a pharmacy failed server-side. Adds those and 'Diagnostic Centre' (D1); every existing value is kept. NOT VALID here, VALIDATE in V60762
-- (short lock now, the scan in its own migration). The category stays the regulatory classification; the facility TYPE drives the workspace.
ALTER TABLE platform.cp_tenant_profiles DROP CONSTRAINT IF EXISTS cp_tenant_profiles_category_check;
ALTER TABLE platform.cp_tenant_profiles ADD CONSTRAINT cp_tenant_profiles_category_check
    CHECK (category IN ('National Referral', 'Regional Hospital', 'District Hospital', 'Sub-Divisional (CMA)', 'Integrated Health Centre (CSI)', 'Mobile Outreach Fleet',
                        'Faith-Based Mission', 'Clinic', 'Pharmacy', 'Laboratory', 'Imaging Centre', 'Diagnostic Centre')) NOT VALID;
