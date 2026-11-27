-- Tenant overrides of the workspace catalogue (D2: NARROW only): per facility type a tenant may hide catalogue items, reorder home sections per role and
-- change the landing tab per role. An override can never ADD a service or an item. Forced tenant RLS. Read by the workspace endpoint; written by a later
-- admin endpoint (not in this phase), so the application gets SELECT only.
CREATE TABLE platform.workspace_override (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_type varchar(30)  NOT NULL REFERENCES platform.workspace_profile (facility_type),
    hidden_items  text[]       NOT NULL DEFAULT '{}' CHECK (array_position(hidden_items, NULL) IS NULL),
    home_order    jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(home_order) = 'object'),
    landing       jsonb        NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(landing) = 'object'),
    version       bigint       NOT NULL DEFAULT 1,
    updated_at    timestamptz  NOT NULL DEFAULT now(),
    updated_by    varchar(120),
    PRIMARY KEY (tenant_id, facility_type)
);
SELECT platform.enable_tenant_rls('platform.workspace_override');
GRANT SELECT ON platform.workspace_override TO opes_app;
