-- G4 module 85 (D1450-D1452): the platform's record of a clinic's subscription payment (TypeScript recordPlatformSubscription / getPlatformSubscriptions).
-- The amount is PAYER-ENTERED DATA, never a price: no amount, plan or provider list is seeded or hardcoded; the table starts empty. Insert-only (a payment is corrected by a reversing
-- record, never edited). Same narrow-role pattern as V1070/V36640: no grant to opes_app, SECURITY DEFINER functions starting with cp_guard(), forced RLS for the platform role only.
-- idempotency_key makes a retried POST return the original row (UNIQUE per tenant).

CREATE TABLE platform.cp_subscription_payment (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    hospital_name   varchar(160) NOT NULL CHECK (btrim(hospital_name) <> ''),
    plan_name       varchar(120) NOT NULL CHECK (btrim(plan_name) <> ''),
    amount          bigint       NOT NULL CHECK (amount >= 0),
    currency        varchar(3)   NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    provider        varchar(60)  NOT NULL CHECK (btrim(provider) <> ''),
    idempotency_key varchar(80)  NOT NULL CHECK (btrim(idempotency_key) <> ''),
    recorded_at     timestamptz  NOT NULL DEFAULT now(),
    recorded_by     varchar(120) NOT NULL,
    UNIQUE (tenant_id, idempotency_key)
);
CREATE INDEX cp_subscription_payment_tenant_idx ON platform.cp_subscription_payment (tenant_id, recorded_at DESC, id DESC);
CREATE INDEX cp_subscription_payment_recent_idx ON platform.cp_subscription_payment (recorded_at DESC, id DESC);

ALTER TABLE platform.cp_subscription_payment ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.cp_subscription_payment FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_admin_only ON platform.cp_subscription_payment AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');
GRANT SELECT, INSERT ON platform.cp_subscription_payment TO opes_platform_admin;
GRANT USAGE ON SEQUENCE platform.cp_subscription_payment_id_seq TO opes_platform_admin;

-- Returns the stored row id and whether this call created it; a retry with the same (tenant, key) returns the original row's id (the caller compares the fields to detect key reuse with a different body).
CREATE FUNCTION platform.cp_record_subscription_payment(p_tenant text, p_hospital text, p_plan text, p_amount bigint, p_currency text, p_provider text, p_key text) RETURNS TABLE (id bigint, created boolean)
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint; c boolean := true;
BEGIN
    INSERT INTO platform.cp_subscription_payment (tenant_id, hospital_name, plan_name, amount, currency, provider, idempotency_key, recorded_by)
    VALUES (p_tenant, p_hospital, p_plan, p_amount, p_currency, p_provider, p_key, a)
    ON CONFLICT (tenant_id, idempotency_key) DO NOTHING RETURNING platform.cp_subscription_payment.id INTO n;
    IF n IS NULL THEN
        c := false;
        SELECT s.id INTO n FROM platform.cp_subscription_payment s WHERE s.tenant_id = p_tenant AND s.idempotency_key = p_key;
    END IF;
    RETURN QUERY SELECT n, c;
END
$$;

-- Newest first (TypeScript order); p_tenant NULL = every tenant. Bounded.
CREATE FUNCTION platform.cp_list_subscription_payments(p_tenant text, p_id bigint, p_limit int)
    RETURNS TABLE (id bigint, tenant_id text, hospital_name text, plan_name text, amount bigint, currency text, provider text, idempotency_key text, recorded_at timestamptz, recorded_by text)
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT s.id, s.tenant_id::text, s.hospital_name::text, s.plan_name::text, s.amount, s.currency::text, s.provider::text, s.idempotency_key::text, s.recorded_at, s.recorded_by::text
                 FROM platform.cp_subscription_payment s WHERE (p_tenant IS NULL OR s.tenant_id = p_tenant) AND (p_id IS NULL OR s.id = p_id)
                 ORDER BY s.recorded_at DESC, s.id DESC LIMIT greatest(1, least(coalesce(p_limit, 50), 200));
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_record_subscription_payment(text, text, text, bigint, text, text, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_subscription_payments(text, bigint, int) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_record_subscription_payment(text, text, text, bigint, text, text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_subscription_payments(text, bigint, int) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_record_subscription_payment(text, text, text, bigint, text, text, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_subscription_payments(text, bigint, int) TO opes_app;
