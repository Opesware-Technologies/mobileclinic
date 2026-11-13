-- =============================================================================
-- OPES platform module, Flyway block 1000-1999.
-- Creates the 15 module schemas, the non-owner application role and the RLS
-- helper used by every module migration. Owner (migration) role runs this file.
-- =============================================================================

CREATE SCHEMA IF NOT EXISTS platform;
CREATE SCHEMA IF NOT EXISTS patient_access;
CREATE SCHEMA IF NOT EXISTS outpatient_clinical;
CREATE SCHEMA IF NOT EXISTS orders_medication;
CREATE SCHEMA IF NOT EXISTS diagnostics;
CREATE SCHEMA IF NOT EXISTS inpatient_acute;
CREATE SCHEMA IF NOT EXISTS specialties;
CREATE SCHEMA IF NOT EXISTS public_health;
CREATE SCHEMA IF NOT EXISTS patient_engagement;
CREATE SCHEMA IF NOT EXISTS revenue_cycle;
CREATE SCHEMA IF NOT EXISTS hospital_operations;
CREATE SCHEMA IF NOT EXISTS workforce;
CREATE SCHEMA IF NOT EXISTS governance;
CREATE SCHEMA IF NOT EXISTS research_ctms;
CREATE SCHEMA IF NOT EXISTS analytics_ai;

-- Application group role: never owner, never superuser, never BYPASSRLS.
-- Operations grants membership to the real login role (see infra/terraform).
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_app') THEN
        CREATE ROLE opes_app NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA platform, patient_access, outpatient_clinical, orders_medication,
    diagnostics, inpatient_acute, specialties, public_health, patient_engagement,
    revenue_cycle, hospital_operations, workforce, governance, research_ctms,
    analytics_ai TO opes_app;

-- Verified tenant for the current transaction. NULL when unset => no row matches
-- (fail closed). Set per transaction with set_config('app.tenant_id', x, true).
CREATE OR REPLACE FUNCTION platform.current_tenant_id() RETURNS text
    LANGUAGE sql STABLE
AS $$ SELECT NULLIF(current_setting('app.tenant_id', true), '') $$;

GRANT EXECUTE ON FUNCTION platform.current_tenant_id() TO opes_app;

-- Standard tenant isolation: RLS enabled AND forced, one policy with BOTH
-- USING and WITH CHECK on tenant_id. Applies to PUBLIC so the owner role (FORCE) is
-- bound too: migrations touching tenant data must set app.tenant_id first.
-- Only the owner role may call this.
CREATE OR REPLACE FUNCTION platform.enable_tenant_rls(target regclass) RETURNS void
    LANGUAGE plpgsql
AS $$
BEGIN
    EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', target);
    EXECUTE format('ALTER TABLE %s FORCE ROW LEVEL SECURITY', target);
    EXECUTE format('DROP POLICY IF EXISTS tenant_isolation ON %s', target);
    EXECUTE format(
        'CREATE POLICY tenant_isolation ON %s AS PERMISSIVE FOR ALL '
        'USING (tenant_id = platform.current_tenant_id()) '
        'WITH CHECK (tenant_id = platform.current_tenant_id())', target);
END
$$;

REVOKE ALL ON FUNCTION platform.enable_tenant_rls(regclass) FROM PUBLIC;
