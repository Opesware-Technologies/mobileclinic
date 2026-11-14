-- =============================================================================
-- Tenant enumeration for background jobs (outbox relay, pharmacy stock consumer).
-- platform.tenants is FORCE-RLS (a session only sees its own tenant), so a scheduler cannot list tenants as opes_app.
-- Instead of BYPASSRLS (which would also open every business table) this adds the narrowest possible path:
--   * a dedicated NOLOGIN role opes_tenant_lister: NOBYPASSRLS, SELECT on ONE column (tenant_id) of ONE table, and
--     a SELECT-only policy on that table for that role only;
--   * a SECURITY DEFINER function owned by that role that returns the tenant ids, executable by opes_app only.
-- Business tables are untouched: after listing, every job still opens a tenant-bound transaction (RLS) per tenant.
-- =============================================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_tenant_lister') THEN
        CREATE ROLE opes_tenant_lister NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;

GRANT USAGE ON SCHEMA platform TO opes_tenant_lister;
GRANT SELECT (tenant_id) ON platform.tenants TO opes_tenant_lister;

DROP POLICY IF EXISTS tenant_enumeration ON platform.tenants;
CREATE POLICY tenant_enumeration ON platform.tenants AS PERMISSIVE FOR SELECT TO opes_tenant_lister USING (true);

CREATE OR REPLACE FUNCTION platform.list_tenant_ids() RETURNS SETOF text
    LANGUAGE sql STABLE SECURITY DEFINER
    SET search_path = pg_catalog
AS $$ SELECT t.tenant_id::text FROM platform.tenants t ORDER BY t.tenant_id $$;

-- ALTER FUNCTION ... OWNER needs the new owner to hold CREATE on the schema (granted only for this statement) and the migration role to be a member.
GRANT opes_tenant_lister TO CURRENT_USER;
GRANT CREATE ON SCHEMA platform TO opes_tenant_lister;
ALTER FUNCTION platform.list_tenant_ids() OWNER TO opes_tenant_lister;
REVOKE CREATE ON SCHEMA platform FROM opes_tenant_lister;

REVOKE ALL ON FUNCTION platform.list_tenant_ids() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.list_tenant_ids() TO opes_app;
