-- D7 (owner): per-type subscription plans move to the server. Adds cp_plans.facility_type and the seven per-type plans the web hard-codes in
-- src/platform/pricing.ts (same ids, plus diagnostic_centre). NO price is shipped: monthly_fee_xaf stays NULL until the platform owner sets it
-- (PUT /platform/control-plane/plans/{id}/price); entitlements rows carry no limits and no modules (unchanged behaviour).
ALTER TABLE platform.cp_plans ADD COLUMN facility_type varchar(30)
    CHECK (facility_type IS NULL OR facility_type IN ('hospital', 'health_centre', 'clinic', 'pharmacy', 'laboratory', 'imaging_centre', 'diagnostic_centre'));
-- cp_* tables are forced and readable only AS opes_platform_admin; lift FORCE for this seed only, in this transaction.
ALTER TABLE platform.cp_plans NO FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.cp_plan_entitlements NO FORCE ROW LEVEL SECURITY;
INSERT INTO platform.cp_plans (plan_id, display_name, facility_type) VALUES
    ('plan-health-centre', 'Health centre plan', 'health_centre'),
    ('plan-pharmacy', 'Pharmacy plan', 'pharmacy'),
    ('plan-laboratory', 'Laboratory plan', 'laboratory'),
    ('plan-imaging-centre', 'Imaging centre plan', 'imaging_centre'),
    ('plan-diagnostic-centre', 'Diagnostic centre plan', 'diagnostic_centre'),
    ('plan-clinic', 'Clinic plan', 'clinic'),
    ('plan-hospital', 'Hospital plan', 'hospital')
ON CONFLICT (plan_id) DO UPDATE SET facility_type = excluded.facility_type;
INSERT INTO platform.cp_plan_entitlements (plan_id)
SELECT plan_id FROM platform.cp_plans WHERE facility_type IS NOT NULL ON CONFLICT (plan_id) DO NOTHING;
ALTER TABLE platform.cp_plans FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.cp_plan_entitlements FORCE ROW LEVEL SECURITY;
