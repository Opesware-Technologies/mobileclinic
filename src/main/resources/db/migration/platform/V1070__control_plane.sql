-- Platform CONTROL PLANE (checklist module 85): tenant registry profile, subscriptions/plans, facility provisioning, time-boxed impersonation sessions.
-- Sources (TypeScript): TenantHospital / TenantSubscriptionPlan / TenantSubscriptionStatus (types/index.ts:766-809), offlineSqlEngine
-- impersonateTenant / getPlatformMetrics / toggleFacilityStatus / provisionNewFacilityWithSchemaAndAdmin.
--
-- A control plane is cross-tenant, so it must NOT weaken tenant RLS. Same narrow-role pattern as V1004:
--   * a dedicated NOLOGIN role opes_platform_admin (NOBYPASSRLS) that owns SECURITY DEFINER functions;
--   * the cp_* tables have NO grant to opes_app and one policy that matches only while running AS that role (current_user), so the
--     application role can neither read nor write them directly, and no business table is opened;
--   * platform.tenants / platform.facilities get SELECT/INSERT policies for that role only (the tenants themselves stay FORCE-RLS for everyone else);
--   * every function additionally refuses to run unless the application set the transaction-local app.platform_actor (it does so only after
--     its platform_admin role check), so a missed application-layer gate fails closed.
-- Billing amounts are whole XAF (bigint). No plan price is defined here: cp_plans.monthly_fee_xaf is NULL until the owner configures it.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_platform_admin') THEN
        CREATE ROLE opes_platform_admin NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;
GRANT USAGE ON SCHEMA platform TO opes_platform_admin;

-- Plan catalogue. The five TypeScript plan names are kept; prices are owner decisions (NULL = not configured, provisioning then needs an explicit fee).
CREATE TABLE platform.cp_plans (
    plan_id         varchar(40)  PRIMARY KEY CHECK (plan_id ~ '^[a-z0-9-]{3,40}$'),
    display_name    varchar(120) NOT NULL CHECK (btrim(display_name) <> ''),
    monthly_fee_xaf bigint       CHECK (monthly_fee_xaf IS NULL OR monthly_fee_xaf >= 0),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    updated_by      varchar(120)
);
INSERT INTO platform.cp_plans (plan_id, display_name) VALUES
    ('enterprise-health-system', 'Enterprise Health System'),
    ('regional-network-tier', 'Regional Network Tier'),
    ('district-hospital-tier', 'District Hospital Tier'),
    ('standard-clinic-tier', 'Standard Clinic Tier'),
    ('mobile-outreach-free', 'Mobile Outreach Free');

-- Registry profile of a tenant (TenantHospital identity fields). Measured/simulated values (activeStaff, syncHealth, edgeStorageMb, ...) are not stored.
CREATE TABLE platform.cp_tenant_profiles (
    tenant_id      varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    legal_entity   varchar(200) NOT NULL CHECK (btrim(legal_entity) <> ''),
    minsante_code  varchar(40)  NOT NULL CHECK (btrim(minsante_code) <> ''),
    category       varchar(40)  NOT NULL CHECK (category IN ('National Referral', 'Regional Hospital', 'District Hospital', 'Sub-Divisional (CMA)',
                                                          'Integrated Health Centre (CSI)', 'Mobile Outreach Fleet', 'Faith-Based Mission')),
    region         varchar(80)  NOT NULL,
    district       varchar(80)  NOT NULL,
    address        varchar(300) NOT NULL,
    director_name  varchar(120),
    director_email varchar(200),
    director_phone varchar(40),
    admin_email    varchar(200) NOT NULL CHECK (btrim(admin_email) <> ''),
    admin_name     varchar(120) NOT NULL CHECK (btrim(admin_name) <> ''),
    bed_capacity   int          NOT NULL CHECK (bed_capacity >= 0),
    active_modules text[]       NOT NULL DEFAULT '{}',
    created_by     varchar(120) NOT NULL,
    created_at     timestamptz  NOT NULL
);
CREATE UNIQUE INDEX cp_profiles_code_uq ON platform.cp_tenant_profiles (lower(minsante_code));

-- One subscription per tenant. Statuses are the TypeScript set plus 'deprovisioned' (replaces the TypeScript hard delete: the registry row is kept, final).
CREATE TABLE platform.cp_subscriptions (
    tenant_id       varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    plan_id         varchar(40)  NOT NULL REFERENCES platform.cp_plans (plan_id),
    status          varchar(14)  NOT NULL CHECK (status IN ('active', 'suspended', 'pending', 'trial', 'past_due', 'deprovisioned')),
    monthly_fee_xaf bigint       NOT NULL CHECK (monthly_fee_xaf >= 0),
    currency        char(3)      NOT NULL DEFAULT 'XAF' CHECK (currency = 'XAF'),
    billing_cycle   varchar(7)   NOT NULL CHECK (billing_cycle IN ('monthly', 'annual')),
    updated_at      timestamptz  NOT NULL,
    updated_by      varchar(120) NOT NULL
);

-- Impersonation sessions: reason required, time-boxed (database enforces expiry after start and a hard 8 hour ceiling), never extended, ended once.
CREATE TABLE platform.cp_impersonation_sessions (
    session_id       uuid         PRIMARY KEY,
    admin_actor      varchar(120) NOT NULL CHECK (btrim(admin_actor) <> ''),
    target_tenant_id varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    reason           varchar(500) NOT NULL CHECK (length(btrim(reason)) >= 10),
    started_at       timestamptz  NOT NULL,
    expires_at       timestamptz  NOT NULL,
    ended_at         timestamptz,
    CONSTRAINT cp_imp_expiry CHECK (expires_at > started_at AND expires_at <= started_at + interval '8 hours')
);
CREATE INDEX cp_imp_target_idx ON platform.cp_impersonation_sessions (target_tenant_id, started_at);

CREATE FUNCTION platform.cp_imp_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.session_id <> OLD.session_id OR NEW.admin_actor <> OLD.admin_actor OR NEW.target_tenant_id <> OLD.target_tenant_id OR NEW.reason <> OLD.reason
       OR NEW.started_at <> OLD.started_at OR NEW.expires_at <> OLD.expires_at THEN
        RAISE EXCEPTION 'impersonation session identity, reason and expiry are immutable';
    END IF;
    IF OLD.ended_at IS NOT NULL AND NEW.ended_at IS DISTINCT FROM OLD.ended_at THEN
        RAISE EXCEPTION 'impersonation session already ended';
    END IF;
    RETURN NEW;
END
$$;
CREATE TRIGGER cp_imp_guard BEFORE UPDATE ON platform.cp_impersonation_sessions FOR EACH ROW EXECUTE FUNCTION platform.cp_imp_guard();
CREATE FUNCTION platform.cp_imp_no_delete() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'impersonation sessions are never deleted'; END $$;
CREATE TRIGGER cp_imp_no_delete BEFORE DELETE ON platform.cp_impersonation_sessions FOR EACH ROW EXECUTE FUNCTION platform.cp_imp_no_delete();

-- RLS: enabled + forced on every control-plane table; the only policy matches only while running as the platform role (not the literal true).
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['cp_plans', 'cp_tenant_profiles', 'cp_subscriptions', 'cp_impersonation_sessions'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY platform_admin_only ON platform.%I AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = ''opes_platform_admin'') WITH CHECK (current_user = ''opes_platform_admin'')', t);
    END LOOP;
END
$$;
GRANT SELECT, UPDATE ON platform.cp_plans TO opes_platform_admin;
GRANT SELECT, INSERT, UPDATE ON platform.cp_tenant_profiles TO opes_platform_admin;
GRANT SELECT, INSERT, UPDATE ON platform.cp_subscriptions TO opes_platform_admin;
GRANT SELECT, INSERT, UPDATE ON platform.cp_impersonation_sessions TO opes_platform_admin;

-- The registry itself: the platform role may list and create tenants and facilities (never update or delete); opes_app is unchanged.
GRANT SELECT, INSERT ON platform.tenants TO opes_platform_admin;
GRANT SELECT, INSERT ON platform.facilities TO opes_platform_admin;
CREATE POLICY platform_admin_registry_read ON platform.tenants AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_registry_insert ON platform.tenants AS PERMISSIVE FOR INSERT TO opes_platform_admin WITH CHECK (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_registry_read ON platform.facilities AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_registry_insert ON platform.facilities AS PERMISSIVE FOR INSERT TO opes_platform_admin WITH CHECK (current_user = 'opes_platform_admin');

-- ---------------------------------------------------------------------------------------------------------------------------------------
-- SECURITY DEFINER functions (owned by opes_platform_admin below). Each starts with the fail-closed actor guard.
CREATE FUNCTION platform.cp_guard() RETURNS text LANGUAGE plpgsql STABLE SET search_path = pg_catalog AS $$
DECLARE a text := NULLIF(current_setting('app.platform_actor', true), '');
BEGIN
    IF a IS NULL THEN RAISE EXCEPTION 'control plane call without a verified platform actor' USING ERRCODE = '42501'; END IF;
    RETURN a;
END
$$;

CREATE FUNCTION platform.cp_list_plans() RETURNS TABLE (plan_id text, display_name text, monthly_fee_xaf bigint)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT p.plan_id::text, p.display_name::text, p.monthly_fee_xaf FROM platform.cp_plans p ORDER BY p.plan_id;
END
$$;

CREATE FUNCTION platform.cp_set_plan_fee(p_plan text, p_fee bigint) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE n int;
BEGIN
    UPDATE platform.cp_plans SET monthly_fee_xaf = p_fee, updated_at = now(), updated_by = platform.cp_guard() WHERE plan_id = p_plan;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

-- tenant + subscription + profile as one row
CREATE FUNCTION platform.cp_tenant_rows(p_tenant text, p_after text, p_limit int)
    RETURNS TABLE (tenant_id text, display_name text, is_demo boolean, created_at timestamptz, plan_id text, status text, monthly_fee_xaf bigint, billing_cycle text,
                   legal_entity text, minsante_code text, category text, region text, district text, address text, bed_capacity int, active_modules text[], facility_ids text[])
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY
    SELECT t.tenant_id::text, t.display_name::text, t.is_demo, t.created_at, s.plan_id::text, s.status::text, s.monthly_fee_xaf, s.billing_cycle::text,
           p.legal_entity::text, p.minsante_code::text, p.category::text, p.region::text, p.district::text, p.address::text, p.bed_capacity, p.active_modules,
           ARRAY(SELECT f.facility_id::text FROM platform.facilities f WHERE f.tenant_id = t.tenant_id ORDER BY f.facility_id)
    FROM platform.tenants t
    LEFT JOIN platform.cp_subscriptions s ON s.tenant_id = t.tenant_id
    LEFT JOIN platform.cp_tenant_profiles p ON p.tenant_id = t.tenant_id
    WHERE (p_tenant IS NULL OR t.tenant_id = p_tenant) AND (p_after IS NULL OR t.tenant_id > p_after)
    ORDER BY t.tenant_id LIMIT p_limit;
END
$$;

CREATE FUNCTION platform.cp_provision(p_tenant text, p_display text, p_is_demo boolean, p_facility text, p_facility_name text, p_facility_level text,
        p_legal text, p_code text, p_category text, p_region text, p_district text, p_address text, p_dir_name text, p_dir_email text, p_dir_phone text,
        p_admin_email text, p_admin_name text, p_beds int, p_modules text[], p_plan text, p_status text, p_fee bigint, p_cycle text, p_now timestamptz) RETURNS void
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard();
BEGIN
    INSERT INTO platform.tenants (tenant_id, display_name, is_demo, ai_enabled, created_at) VALUES (p_tenant, p_display, p_is_demo, false, p_now);
    INSERT INTO platform.facilities (tenant_id, facility_id, display_name, facility_level, created_at) VALUES (p_tenant, p_facility, p_facility_name, p_facility_level, p_now);
    INSERT INTO platform.cp_tenant_profiles (tenant_id, legal_entity, minsante_code, category, region, district, address, director_name, director_email, director_phone,
        admin_email, admin_name, bed_capacity, active_modules, created_by, created_at)
    VALUES (p_tenant, p_legal, p_code, p_category, p_region, p_district, p_address, p_dir_name, p_dir_email, p_dir_phone, p_admin_email, p_admin_name, p_beds, p_modules, a, p_now);
    INSERT INTO platform.cp_subscriptions (tenant_id, plan_id, status, monthly_fee_xaf, billing_cycle, updated_at, updated_by) VALUES (p_tenant, p_plan, p_status, p_fee, p_cycle, p_now, a);
END
$$;

-- Returns the previous status (NULL = no such subscription); a deprovisioned tenant is final.
CREATE FUNCTION platform.cp_update_subscription(p_tenant text, p_plan text, p_status text, p_fee bigint, p_cycle text, p_now timestamptz) RETURNS text
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); prev text;
BEGIN
    SELECT s.status INTO prev FROM platform.cp_subscriptions s WHERE s.tenant_id = p_tenant FOR UPDATE;
    IF prev IS NULL THEN RETURN NULL; END IF;
    IF prev = 'deprovisioned' THEN RAISE EXCEPTION 'tenant is deprovisioned' USING ERRCODE = 'P0001'; END IF;
    UPDATE platform.cp_subscriptions SET plan_id = COALESCE(p_plan, plan_id), status = COALESCE(p_status, status), monthly_fee_xaf = COALESCE(p_fee, monthly_fee_xaf),
        billing_cycle = COALESCE(p_cycle, billing_cycle), updated_at = p_now, updated_by = a WHERE tenant_id = p_tenant;
    RETURN prev;
END
$$;

CREATE FUNCTION platform.cp_metrics() RETURNS TABLE (total_tenants bigint, active_tenants bigint, trial_tenants bigint, past_due_tenants bigint, total_beds bigint, total_mrr_xaf numeric)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY
    SELECT count(*), count(*) FILTER (WHERE s.status = 'active'), count(*) FILTER (WHERE s.status = 'trial'), count(*) FILTER (WHERE s.status = 'past_due'),
           COALESCE(sum(p.bed_capacity), 0)::bigint, COALESCE(sum(s.monthly_fee_xaf), 0)::numeric
    FROM platform.cp_subscriptions s LEFT JOIN platform.cp_tenant_profiles p ON p.tenant_id = s.tenant_id
    WHERE s.status <> 'deprovisioned';
END
$$;

CREATE FUNCTION platform.cp_start_impersonation(p_session uuid, p_tenant text, p_reason text, p_started timestamptz, p_expires timestamptz) RETURNS boolean
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard();
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.cp_subscriptions s WHERE s.tenant_id = p_tenant AND s.status <> 'deprovisioned') THEN RETURN false; END IF;
    INSERT INTO platform.cp_impersonation_sessions (session_id, admin_actor, target_tenant_id, reason, started_at, expires_at) VALUES (p_session, a, p_tenant, p_reason, p_started, p_expires);
    RETURN true;
END
$$;

CREATE FUNCTION platform.cp_get_impersonation(p_session uuid)
    RETURNS TABLE (session_id uuid, admin_actor text, target_tenant_id text, reason text, started_at timestamptz, expires_at timestamptz, ended_at timestamptz)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT i.session_id, i.admin_actor::text, i.target_tenant_id::text, i.reason::text, i.started_at, i.expires_at, i.ended_at
                 FROM platform.cp_impersonation_sessions i WHERE i.session_id = p_session;
END
$$;

CREATE FUNCTION platform.cp_end_impersonation(p_session uuid, p_at timestamptz) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE n int;
BEGIN
    PERFORM platform.cp_guard();
    UPDATE platform.cp_impersonation_sessions SET ended_at = p_at WHERE session_id = p_session AND ended_at IS NULL;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

-- Ownership: the definer role must own the functions (V1004 pattern: CREATE on the schema only for these statements).
GRANT opes_platform_admin TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_plans() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_plan_fee(text, bigint) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_tenant_rows(text, text, int) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_provision(text, text, boolean, text, text, text, text, text, text, text, text, text, text, text, text, text, text, int, text[], text, text, bigint, text, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_update_subscription(text, text, text, bigint, text, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_metrics() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_start_impersonation(uuid, text, text, timestamptz, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_get_impersonation(uuid) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_end_impersonation(uuid, timestamptz) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;

REVOKE ALL ON FUNCTION platform.cp_guard() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_guard() TO opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_list_plans() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_plan_fee(text, bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_tenant_rows(text, text, int) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_provision(text, text, boolean, text, text, text, text, text, text, text, text, text, text, text, text, text, text, int, text[], text, text, bigint, text, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_update_subscription(text, text, text, bigint, text, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_metrics() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_start_impersonation(uuid, text, text, timestamptz, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_get_impersonation(uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_end_impersonation(uuid, timestamptz) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_list_plans() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_plan_fee(text, bigint) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_tenant_rows(text, text, int) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_provision(text, text, boolean, text, text, text, text, text, text, text, text, text, text, text, text, text, text, int, text[], text, text, bigint, text, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_update_subscription(text, text, text, bigint, text, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_metrics() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_start_impersonation(uuid, text, text, timestamptz, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_get_impersonation(uuid) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_end_impersonation(uuid, timestamptz) TO opes_app;
