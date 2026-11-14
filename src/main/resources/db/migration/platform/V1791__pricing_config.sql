-- Configurable SaaS pricing (D360-D369) on top of the control plane (V1070). NOTHING here invents plan contents:
--   * cp_pricing_settings: ONE row, the allowed monthly price band (DEFAULT 5000..55000 XAF, the owner's stated range; owners change it through the
--     platform-admin API), cycle discount percentages (DEFAULT 0) and the trial length in months (DEFAULT 3, the owner's planned trial);
--   * cp_plan_entitlements: per-plan limits (max beds / active staff users / facilities) and the set of api.<module> flags the plan includes. The five
--     existing plans are seeded with NO limits (NULL = unlimited) and NO modules, so the migration changes no behaviour until the owner configures a plan;
--   * trial dates on cp_subscriptions and a 'quarterly' billing cycle.
-- Same narrow-role pattern as V1070: cp_* tables have no grant to opes_app, SECURITY DEFINER functions owned by opes_platform_admin start with cp_guard().
-- The single exception is tenant_entitlements(): a read-only function that returns ONLY the caller's own tenant's limits (platform.current_tenant_id()).
-- Money = whole XAF (bigint). No tax is modelled.

CREATE TABLE platform.cp_pricing_settings (
    singleton              boolean      PRIMARY KEY DEFAULT true CHECK (singleton),
    min_monthly_fee_xaf    bigint       NOT NULL DEFAULT 5000  CHECK (min_monthly_fee_xaf >= 0),
    max_monthly_fee_xaf    bigint       NOT NULL DEFAULT 55000,
    quarterly_discount_pct int          NOT NULL DEFAULT 0 CHECK (quarterly_discount_pct BETWEEN 0 AND 100),
    annual_discount_pct    int          NOT NULL DEFAULT 0 CHECK (annual_discount_pct BETWEEN 0 AND 100),
    trial_months           int          NOT NULL DEFAULT 3 CHECK (trial_months BETWEEN 0 AND 24),
    updated_at             timestamptz  NOT NULL DEFAULT now(),
    updated_by             varchar(120),
    CONSTRAINT cp_pricing_band_order CHECK (min_monthly_fee_xaf <= max_monthly_fee_xaf)
);
INSERT INTO platform.cp_pricing_settings (singleton) VALUES (true);

CREATE TABLE platform.cp_plan_entitlements (
    plan_id                varchar(40)  PRIMARY KEY REFERENCES platform.cp_plans (plan_id),
    max_beds               int          CHECK (max_beds IS NULL OR max_beds >= 0),
    max_active_staff_users int          CHECK (max_active_staff_users IS NULL OR max_active_staff_users >= 0),
    max_facilities         int          CHECK (max_facilities IS NULL OR max_facilities >= 0),
    api_modules            text[]       NOT NULL DEFAULT '{}',
    updated_at             timestamptz  NOT NULL DEFAULT now(),
    updated_by             varchar(120)
);
INSERT INTO platform.cp_plan_entitlements (plan_id) SELECT plan_id FROM platform.cp_plans;

-- Subscriptions: quarterly cycle and trial dates (one trial per tenant: the dates are set once and never reset).
ALTER TABLE platform.cp_subscriptions ALTER COLUMN billing_cycle TYPE varchar(9);
DO $$
DECLARE c text;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint WHERE conrelid = 'platform.cp_subscriptions'::regclass AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%billing_cycle%' LOOP
        EXECUTE format('ALTER TABLE platform.cp_subscriptions DROP CONSTRAINT %I', c);
    END LOOP;
END
$$;
ALTER TABLE platform.cp_subscriptions ADD CONSTRAINT cp_subscriptions_cycle_chk CHECK (billing_cycle IN ('monthly', 'quarterly', 'annual'));
ALTER TABLE platform.cp_subscriptions ADD COLUMN trial_started_at timestamptz;
ALTER TABLE platform.cp_subscriptions ADD COLUMN trial_ends_at timestamptz;
ALTER TABLE platform.cp_subscriptions ADD CONSTRAINT cp_subscriptions_trial_chk
    CHECK ((trial_started_at IS NULL AND trial_ends_at IS NULL) OR (trial_started_at IS NOT NULL AND trial_ends_at IS NOT NULL AND trial_ends_at > trial_started_at));

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['cp_pricing_settings', 'cp_plan_entitlements'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY platform_admin_only ON platform.%I AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = ''opes_platform_admin'') WITH CHECK (current_user = ''opes_platform_admin'')', t);
    END LOOP;
END
$$;
GRANT SELECT, UPDATE ON platform.cp_pricing_settings TO opes_platform_admin;
GRANT SELECT, INSERT, UPDATE ON platform.cp_plan_entitlements TO opes_platform_admin;

-- ---------------------------------------------------------------------------------------------------------------------------------------
CREATE FUNCTION platform.cp_get_pricing()
    RETURNS TABLE (min_fee bigint, max_fee bigint, quarterly_pct int, annual_pct int, trial_months int, updated_at timestamptz, updated_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT s.min_monthly_fee_xaf, s.max_monthly_fee_xaf, s.quarterly_discount_pct, s.annual_discount_pct, s.trial_months, s.updated_at, s.updated_by::text
                 FROM platform.cp_pricing_settings s;
END
$$;

CREATE FUNCTION platform.cp_set_pricing(p_min bigint, p_max bigint, p_quarterly int, p_annual int, p_trial int) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE n int;
BEGIN
    UPDATE platform.cp_pricing_settings SET min_monthly_fee_xaf = p_min, max_monthly_fee_xaf = p_max, quarterly_discount_pct = p_quarterly, annual_discount_pct = p_annual,
        trial_months = p_trial, updated_at = now(), updated_by = platform.cp_guard() WHERE singleton;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_list_plan_details()
    RETURNS TABLE (plan_id text, display_name text, monthly_fee_xaf bigint, max_beds int, max_active_staff_users int, max_facilities int, api_modules text[])
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT p.plan_id::text, p.display_name::text, p.monthly_fee_xaf, e.max_beds, e.max_active_staff_users, e.max_facilities, COALESCE(e.api_modules, '{}'::text[])
                 FROM platform.cp_plans p LEFT JOIN platform.cp_plan_entitlements e ON e.plan_id = p.plan_id ORDER BY p.plan_id;
END
$$;

-- Full replace of one plan's entitlements (NULL limit = unlimited). Only modules of the fixed flag list are accepted (checked here, not only in Java).
CREATE FUNCTION platform.cp_set_plan_entitlements(p_plan text, p_beds int, p_staff int, p_facilities int, p_modules text[]) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); m text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.cp_plans p WHERE p.plan_id = p_plan) THEN RETURN 0; END IF;
    FOREACH m IN ARRAY COALESCE(p_modules, '{}'::text[]) LOOP
        IF NOT (m = ANY (platform.cp_flag_modules())) THEN RAISE EXCEPTION 'flag module not allowed' USING ERRCODE = '22023'; END IF;
    END LOOP;
    INSERT INTO platform.cp_plan_entitlements (plan_id, max_beds, max_active_staff_users, max_facilities, api_modules, updated_at, updated_by)
    VALUES (p_plan, p_beds, p_staff, p_facilities, ARRAY(SELECT DISTINCT x FROM unnest(COALESCE(p_modules, '{}'::text[])) AS x ORDER BY x), now(), a)
    ON CONFLICT (plan_id) DO UPDATE SET max_beds = EXCLUDED.max_beds, max_active_staff_users = EXCLUDED.max_active_staff_users, max_facilities = EXCLUDED.max_facilities,
        api_modules = EXCLUDED.api_modules, updated_at = now(), updated_by = a;
    RETURN 1;
END
$$;

-- Trial dates are set once (never reset): returns 1 when set, 0 when the tenant already has trial dates or has no subscription.
CREATE FUNCTION platform.cp_set_trial(p_tenant text, p_start timestamptz, p_end timestamptz) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE n int;
BEGIN
    PERFORM platform.cp_guard();
    UPDATE platform.cp_subscriptions SET trial_started_at = p_start, trial_ends_at = p_end WHERE tenant_id = p_tenant AND trial_ends_at IS NULL;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_get_trial(p_tenant text) RETURNS TABLE (status text, trial_started_at timestamptz, trial_ends_at timestamptz)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT s.status::text, s.trial_started_at, s.trial_ends_at FROM platform.cp_subscriptions s WHERE s.tenant_id = p_tenant;
END
$$;

-- For the application role: ONLY the calling tenant's own limits (its plan's entitlements). No row = no subscription or no plan limits configured.
CREATE FUNCTION platform.tenant_entitlements() RETURNS TABLE (max_beds bigint, max_active_staff_users bigint, max_facilities bigint)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
    SELECT e.max_beds::bigint, e.max_active_staff_users::bigint, e.max_facilities::bigint
    FROM platform.cp_subscriptions s JOIN platform.cp_plan_entitlements e ON e.plan_id = s.plan_id
    WHERE s.tenant_id = platform.current_tenant_id() AND s.status <> 'deprovisioned'
$$;

GRANT EXECUTE ON FUNCTION platform.current_tenant_id() TO opes_platform_admin;
GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_get_pricing() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_pricing(bigint, bigint, int, int, int) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_plan_details() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_plan_entitlements(text, int, int, int, text[]) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_trial(text, timestamptz, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_get_trial(text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.tenant_entitlements() OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;

REVOKE ALL ON FUNCTION platform.cp_get_pricing() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_pricing(bigint, bigint, int, int, int) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_plan_details() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_plan_entitlements(text, int, int, int, text[]) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_trial(text, timestamptz, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_get_trial(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.tenant_entitlements() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_get_pricing() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_pricing(bigint, bigint, int, int, int) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_plan_details() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_plan_entitlements(text, int, int, int, text[]) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_trial(text, timestamptz, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_get_trial(text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.tenant_entitlements() TO opes_app;
