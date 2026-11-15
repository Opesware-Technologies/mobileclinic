-- Platform price catalogue (D850-D869): EVERYTHING the platform charges is data. NO price, rate, discount or tax value is defined here; the tables start EMPTY
-- (an item with no row is UNPRICED and is flagged, never defaulted). The existing plan fee (cp_plans), the price band, cycle discounts and trial length
-- (cp_pricing_settings, V1791) are unchanged and stay the place for those values.
--   * cp_price_item          : the catalogue (kind, code, unit, amount, currency, effective_from, active). Insert-only: a change is a new row with a later
--                              effective date; 'active = false' withdraws the item from that date.
--   * cp_tenant_price_override: a custom price for ONE tenant (same shape plus a mandatory reason). The override beats the catalogue.
--   * cp_tenant_item         : what a tenant uses (add-on, support tier, storage GB, SMS count, a discount assigned to it ...). Insert-only, quantity 0 ends the use.
-- Same narrow-role pattern as V1070/V34600: no grant to opes_app, SECURITY DEFINER functions that start with cp_guard(), fail closed without a verified platform actor.
-- Amounts are whole units of the row's currency (bigint); percentages are basis points (100 = 1 %).

CREATE TABLE platform.cp_price_item (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind           varchar(20)  NOT NULL CHECK (kind IN ('plan', 'module', 'addon', 'storage', 'data', 'api_metering', 'support', 'licence', 'research_licence', 'messaging', 'discount', 'tax')),
    code           varchar(60)  NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_.:-]{0,59}$'),
    unit           varchar(12)  NOT NULL CHECK (unit IN ('per_month', 'per_year', 'once', 'per_unit', 'per_1000', 'percent_bp')),
    amount         bigint       NOT NULL CHECK (amount >= 0),
    currency       char(3)      NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    effective_from date         NOT NULL,
    active         boolean      NOT NULL,
    note           varchar(300),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(120) NOT NULL,
    CONSTRAINT cp_price_item_pct CHECK ((unit = 'percent_bp') = (kind IN ('discount', 'tax')) AND (unit <> 'percent_bp' OR amount <= 10000)),
    UNIQUE (kind, code, effective_from)
);

CREATE TABLE platform.cp_tenant_price_override (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    kind           varchar(20)  NOT NULL CHECK (kind IN ('plan', 'module', 'addon', 'storage', 'data', 'api_metering', 'support', 'licence', 'research_licence', 'messaging', 'discount', 'tax')),
    code           varchar(60)  NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_.:-]{0,59}$'),
    unit           varchar(12)  NOT NULL CHECK (unit IN ('per_month', 'per_year', 'once', 'per_unit', 'per_1000', 'percent_bp')),
    amount         bigint       NOT NULL CHECK (amount >= 0),
    currency       char(3)      NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    effective_from date         NOT NULL,
    active         boolean      NOT NULL,
    note           varchar(300) NOT NULL CHECK (btrim(note) <> ''),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(120) NOT NULL,
    CONSTRAINT cp_price_override_pct CHECK ((unit = 'percent_bp') = (kind IN ('discount', 'tax')) AND (unit <> 'percent_bp' OR amount <= 10000)),
    UNIQUE (tenant_id, kind, code, effective_from)
);

CREATE TABLE platform.cp_tenant_item (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    kind           varchar(20)  NOT NULL CHECK (kind IN ('module', 'addon', 'storage', 'data', 'support', 'licence', 'research_licence', 'messaging', 'discount')),
    code           varchar(60)  NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_.:-]{0,59}$'),
    quantity       bigint       NOT NULL CHECK (quantity >= 0),
    effective_from date         NOT NULL,
    note           varchar(300),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(120) NOT NULL,
    UNIQUE (tenant_id, kind, code, effective_from)
);

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['cp_price_item', 'cp_tenant_price_override', 'cp_tenant_item'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY platform_admin_only ON platform.%I AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = ''opes_platform_admin'') WITH CHECK (current_user = ''opes_platform_admin'')', t);
        EXECUTE format('GRANT SELECT, INSERT ON platform.%I TO opes_platform_admin', t);   -- insert-only: no UPDATE, no DELETE
    END LOOP;
END
$$;
GRANT USAGE ON SEQUENCE platform.cp_price_item_id_seq, platform.cp_tenant_price_override_id_seq, platform.cp_tenant_item_id_seq TO opes_platform_admin;

CREATE FUNCTION platform.cp_list_price_items() RETURNS TABLE (id bigint, kind text, code text, unit text, amount bigint, currency text, effective_from date, active boolean, note text, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT p.id, p.kind::text, p.code::text, p.unit::text, p.amount, p.currency::text, p.effective_from, p.active, p.note::text, p.created_at, p.created_by::text
                 FROM platform.cp_price_item p ORDER BY p.kind, p.code, p.effective_from;
END
$$;

CREATE FUNCTION platform.cp_add_price_item(p_kind text, p_code text, p_unit text, p_amount bigint, p_currency text, p_from date, p_active boolean, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    INSERT INTO platform.cp_price_item (kind, code, unit, amount, currency, effective_from, active, note, created_by) VALUES (p_kind, p_code, p_unit, p_amount, p_currency, p_from, p_active, p_note, a) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_list_tenant_price_overrides(p_tenant text) RETURNS TABLE (id bigint, tenant_id text, kind text, code text, unit text, amount bigint, currency text, effective_from date, active boolean, note text, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT o.id, o.tenant_id::text, o.kind::text, o.code::text, o.unit::text, o.amount, o.currency::text, o.effective_from, o.active, o.note::text, o.created_at, o.created_by::text
                 FROM platform.cp_tenant_price_override o WHERE p_tenant IS NULL OR o.tenant_id = p_tenant ORDER BY o.tenant_id, o.kind, o.code, o.effective_from;
END
$$;

CREATE FUNCTION platform.cp_add_tenant_price_override(p_tenant text, p_kind text, p_code text, p_unit text, p_amount bigint, p_currency text, p_from date, p_active boolean, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    INSERT INTO platform.cp_tenant_price_override (tenant_id, kind, code, unit, amount, currency, effective_from, active, note, created_by) VALUES (p_tenant, p_kind, p_code, p_unit, p_amount, p_currency, p_from, p_active, p_note, a) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_list_tenant_items(p_tenant text) RETURNS TABLE (id bigint, tenant_id text, kind text, code text, quantity bigint, effective_from date, note text, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT i.id, i.tenant_id::text, i.kind::text, i.code::text, i.quantity, i.effective_from, i.note::text, i.created_at, i.created_by::text
                 FROM platform.cp_tenant_item i WHERE p_tenant IS NULL OR i.tenant_id = p_tenant ORDER BY i.tenant_id, i.kind, i.code, i.effective_from;
END
$$;

CREATE FUNCTION platform.cp_add_tenant_item(p_tenant text, p_kind text, p_code text, p_quantity bigint, p_from date, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    INSERT INTO platform.cp_tenant_item (tenant_id, kind, code, quantity, effective_from, note, created_by) VALUES (p_tenant, p_kind, p_code, p_quantity, p_from, p_note, a) RETURNING id INTO n;
    RETURN n;
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_price_items() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_add_price_item(text, text, text, bigint, text, date, boolean, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_tenant_price_overrides(text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_add_tenant_price_override(text, text, text, text, bigint, text, date, boolean, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_tenant_items(text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_add_tenant_item(text, text, text, bigint, date, text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_list_price_items() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_add_price_item(text, text, text, bigint, text, date, boolean, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_tenant_price_overrides(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_add_tenant_price_override(text, text, text, text, bigint, text, date, boolean, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_tenant_items(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_add_tenant_item(text, text, text, bigint, date, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_list_price_items() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_add_price_item(text, text, text, bigint, text, date, boolean, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_tenant_price_overrides(text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_add_tenant_price_override(text, text, text, text, bigint, text, date, boolean, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_tenant_items(text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_add_tenant_item(text, text, text, bigint, date, text) TO opes_app;

-- Tenant-first list indexes (TenantListIndexTest): the per-tenant lists are read newest first.
CREATE INDEX cp_tenant_price_override_tenant_idx ON platform.cp_tenant_price_override (tenant_id, created_at DESC, id DESC);
CREATE INDEX cp_tenant_item_tenant_idx ON platform.cp_tenant_item (tenant_id, created_at DESC, id DESC);
