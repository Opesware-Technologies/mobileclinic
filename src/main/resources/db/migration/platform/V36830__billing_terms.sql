-- W4/W5 (D1120-D1129): platform billing terms per signed contract. NOTHING here is a value: grace period and what happens after it are admin-configured per tenant
-- (NULL = UNCONFIGURED, and an unconfigured term never restricts anyone). Same narrow-role pattern as V1070/V34600: the tables belong to the platform role,
-- SECURITY DEFINER functions start with cp_guard(); the application role may only ask about ITS OWN tenant's standing (billing_standing()).
CREATE TABLE platform.tenant_billing_terms (
    tenant_id          varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    contract_reference varchar(120),
    grace_days         int          CHECK (grace_days IS NULL OR grace_days >= 0),
    after_grace_action varchar(12)  CHECK (after_grace_action IS NULL OR after_grace_action IN ('notify_only', 'read_only')),
    overdue_since      timestamptz,
    version            bigint       NOT NULL DEFAULT 1,
    updated_at         timestamptz  NOT NULL,
    updated_by         varchar(120) NOT NULL
);
CREATE TABLE platform.tenant_billing_terms_history (
    id                 bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id          varchar(64)  NOT NULL,
    change_kind        varchar(10)  NOT NULL CHECK (change_kind IN ('terms', 'overdue')),
    contract_reference varchar(120),
    grace_days         int,
    after_grace_action varchar(12),
    overdue_since      timestamptz,
    reason             varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    changed_by         varchar(120) NOT NULL,
    changed_at         timestamptz  NOT NULL
);
CREATE INDEX tenant_billing_terms_history_idx ON platform.tenant_billing_terms_history (tenant_id, changed_at DESC, id DESC);
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['tenant_billing_terms', 'tenant_billing_terms_history'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY platform_admin_only ON platform.%I AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = ''opes_platform_admin'') WITH CHECK (current_user = ''opes_platform_admin'')', t);
    END LOOP;
END
$$;
GRANT SELECT, INSERT, UPDATE ON platform.tenant_billing_terms TO opes_platform_admin;
GRANT SELECT, INSERT ON platform.tenant_billing_terms_history TO opes_platform_admin;   -- append-only
GRANT USAGE ON SEQUENCE platform.tenant_billing_terms_history_id_seq TO opes_platform_admin;

CREATE FUNCTION platform.cp_get_billing_terms(p_tenant text)
    RETURNS TABLE (contract_reference text, grace_days int, after_grace_action text, overdue_since timestamptz, version bigint, updated_at timestamptz, updated_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT b.contract_reference::text, b.grace_days, b.after_grace_action::text, b.overdue_since, b.version, b.updated_at, b.updated_by::text
                 FROM platform.tenant_billing_terms b WHERE b.tenant_id = p_tenant;
END
$$;

-- Returns the new version, -1 = no such tenant, -2 = version conflict (p_expected 0 = "never set").
CREATE FUNCTION platform.cp_set_billing_terms(p_tenant text, p_contract text, p_grace int, p_action text, p_expected bigint, p_reason text, p_now timestamptz) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); cur bigint; nv bigint;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.tenants t WHERE t.tenant_id = p_tenant) THEN RETURN -1; END IF;
    SELECT b.version INTO cur FROM platform.tenant_billing_terms b WHERE b.tenant_id = p_tenant FOR UPDATE;
    IF NOT FOUND THEN
        IF p_expected <> 0 THEN RETURN -2; END IF;
        INSERT INTO platform.tenant_billing_terms (tenant_id, contract_reference, grace_days, after_grace_action, version, updated_at, updated_by) VALUES (p_tenant, p_contract, p_grace, p_action, 1, p_now, a);
        nv := 1;
    ELSE
        IF cur <> p_expected THEN RETURN -2; END IF;
        nv := cur + 1;
        UPDATE platform.tenant_billing_terms SET contract_reference = p_contract, grace_days = p_grace, after_grace_action = p_action, version = nv, updated_at = p_now, updated_by = a WHERE tenant_id = p_tenant;
    END IF;
    INSERT INTO platform.tenant_billing_terms_history (tenant_id, change_kind, contract_reference, grace_days, after_grace_action, reason, changed_by, changed_at) VALUES (p_tenant, 'terms', p_contract, p_grace, p_action, p_reason, a, p_now);
    RETURN nv;
END
$$;

-- Marks (or clears, p_since NULL) the date from which the tenant's platform invoice is overdue. Returns the new version, -1 = no such tenant.
CREATE FUNCTION platform.cp_set_billing_overdue(p_tenant text, p_since timestamptz, p_reason text, p_now timestamptz) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); nv bigint;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.tenants t WHERE t.tenant_id = p_tenant) THEN RETURN -1; END IF;
    INSERT INTO platform.tenant_billing_terms (tenant_id, overdue_since, version, updated_at, updated_by) VALUES (p_tenant, p_since, 1, p_now, a)
        ON CONFLICT (tenant_id) DO UPDATE SET overdue_since = EXCLUDED.overdue_since, version = platform.tenant_billing_terms.version + 1, updated_at = p_now, updated_by = a
        RETURNING version INTO nv;
    INSERT INTO platform.tenant_billing_terms_history (tenant_id, change_kind, overdue_since, reason, changed_by, changed_at) VALUES (p_tenant, 'overdue', p_since, p_reason, a, p_now);
    RETURN nv;
END
$$;

-- The tenant bound to the CURRENT transaction only (no argument): the facts the server needs to decide the standing. No row = nothing configured.
CREATE FUNCTION platform.billing_standing() RETURNS TABLE (grace_days int, after_grace_action text, overdue_since timestamptz)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog AS $$
    SELECT b.grace_days, b.after_grace_action::text, b.overdue_since FROM platform.tenant_billing_terms b WHERE b.tenant_id = NULLIF(current_setting('app.tenant_id', true), '')
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_get_billing_terms(text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_billing_terms(text, text, int, text, bigint, text, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_set_billing_overdue(text, timestamptz, text, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.billing_standing() OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_get_billing_terms(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_billing_terms(text, text, int, text, bigint, text, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_set_billing_overdue(text, timestamptz, text, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.billing_standing() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_get_billing_terms(text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_billing_terms(text, text, int, text, bigint, text, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_set_billing_overdue(text, timestamptz, text, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.billing_standing() TO opes_app;
