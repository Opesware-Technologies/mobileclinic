-- D1580: tenant-facing read of the calling tenant's OWN platform subscription (GET /api/v1/platform/my-subscription).
-- Same narrow pattern as tenant_entitlements() (V1791): SECURITY DEFINER, returns only platform.current_tenant_id()'s row. No table grant is added;
-- cp_* tables stay unreadable by opes_app. Nothing is invented: NULL stays NULL and the API reports it as UNCONFIGURED.
CREATE FUNCTION platform.tenant_subscription() RETURNS TABLE (plan_id text, plan_name text, status text, billing_cycle text, monthly_fee_xaf bigint,
        trial_started_at timestamptz, trial_ends_at timestamptz, max_beds int, max_active_staff_users int, max_facilities int, api_modules text[])
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
    SELECT s.plan_id::text, p.display_name::text, s.status::text, s.billing_cycle::text, s.monthly_fee_xaf, s.trial_started_at, s.trial_ends_at,
           e.max_beds, e.max_active_staff_users, e.max_facilities, e.api_modules
    FROM platform.cp_subscriptions s JOIN platform.cp_plans p ON p.plan_id = s.plan_id LEFT JOIN platform.cp_plan_entitlements e ON e.plan_id = s.plan_id
    WHERE s.tenant_id = platform.current_tenant_id()
$$;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.tenant_subscription() OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.tenant_subscription() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.tenant_subscription() TO opes_app;
