-- Pass 6N (D350-D352): per-tenant usage and health for the platform administrator, scheduled audit-chain verification log.
--
-- 1. platform.audit_chain_verifications: append-only result log of the scheduled, read-only audit-chain verification (governance job, written through
--    the platform port AuditVerificationLog). Tenant-scoped RLS like every tenant table; opes_app gets SELECT + INSERT only (no UPDATE/DELETE), and a
--    trigger refuses UPDATE/DELETE/TRUNCATE even for a role that would hold the privilege. Identifiers, counts, booleans and times only (no PHI): the
--    reason is a fixed vocabulary produced by AuditService.verify.
-- 2. Two SECURITY DEFINER read functions owned by opes_platform_admin (V1070 pattern, fail closed without app.platform_actor):
--      cp_tenant_usage(tenant, from, to): counts per month per module from EXISTING metering data only:
--          'api_calls'      = platform.api_usage_events (D114) grouped by API product (NULL product = 'unattributed');
--          'domain_events'  = platform.outbox_events grouped by the module prefix of event_type (catalogue format <module>.<aggregate>.<verb>).
--        Only counts leave the function (never payload, aggregate id, key id or event id).
--      cp_tenant_health(tenant): last sync push (max platform.sync_ops.created_at), outbox unpublished count + oldest unpublished time, last
--        verification per chain.
--    The definer role gets SELECT on those tables through a policy that matches only while running AS that role; opes_app gains NO cross-tenant SELECT.

CREATE TABLE platform.audit_chain_verifications (
    verification_id  uuid         PRIMARY KEY,
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    chain            varchar(10)  NOT NULL CHECK (chain IN ('tenant', 'platform')),
    outcome          varchar(6)   NOT NULL CHECK (outcome IN ('intact', 'broken', 'error')),
    intact           boolean,
    entries_checked  bigint       CHECK (entries_checked IS NULL OR entries_checked >= 0),
    first_broken_seq bigint       CHECK (first_broken_seq IS NULL OR first_broken_seq >= 1),
    reason           varchar(80),
    verified_at      timestamptz  NOT NULL,
    CONSTRAINT acv_outcome_shape CHECK (
        (outcome = 'intact' AND intact IS TRUE AND entries_checked IS NOT NULL AND first_broken_seq IS NULL)
        OR (outcome = 'broken' AND intact IS FALSE AND entries_checked IS NOT NULL)
        OR (outcome = 'error' AND intact IS NULL))
);
CREATE INDEX acv_tenant_time_idx ON platform.audit_chain_verifications (tenant_id, verified_at DESC);
CREATE INDEX acv_tenant_chain_time_idx ON platform.audit_chain_verifications (tenant_id, chain, verified_at DESC);

CREATE FUNCTION platform.acv_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'platform.audit_chain_verifications is append-only' USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER acv_no_update_delete BEFORE UPDATE OR DELETE ON platform.audit_chain_verifications FOR EACH ROW EXECUTE FUNCTION platform.acv_immutable();
CREATE TRIGGER acv_no_truncate BEFORE TRUNCATE ON platform.audit_chain_verifications FOR EACH STATEMENT EXECUTE FUNCTION platform.acv_immutable();

SELECT platform.enable_tenant_rls('platform.audit_chain_verifications');
GRANT SELECT, INSERT ON platform.audit_chain_verifications TO opes_app;

-- Read access for the definer role only (policy bound to current_user, never the literal true).
GRANT SELECT ON platform.audit_chain_verifications TO opes_platform_admin;
GRANT SELECT ON platform.outbox_events TO opes_platform_admin;
GRANT SELECT ON platform.api_usage_events TO opes_platform_admin;
GRANT SELECT ON platform.sync_ops TO opes_platform_admin;
CREATE POLICY platform_admin_ops_read ON platform.audit_chain_verifications AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_ops_read ON platform.outbox_events AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_ops_read ON platform.api_usage_events AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');
CREATE POLICY platform_admin_ops_read ON platform.sync_ops AS PERMISSIVE FOR SELECT TO opes_platform_admin USING (current_user = 'opes_platform_admin');

-- [p_from, p_to) month starts (UTC). The caller bounds the window (max 24 months).
CREATE FUNCTION platform.cp_tenant_usage(p_tenant text, p_from timestamptz, p_to timestamptz)
    RETURNS TABLE (month text, source text, module text, n bigint)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    IF p_to <= p_from OR p_to > p_from + interval '24 months' THEN RAISE EXCEPTION 'usage window out of range' USING ERRCODE = '22023'; END IF;
    RETURN QUERY
    SELECT to_char(date_trunc('month', u.occurred_at AT TIME ZONE 'UTC'), 'YYYY-MM'), 'api_calls'::text, COALESCE(u.product_id::text, 'unattributed'), count(*)
      FROM platform.api_usage_events u
     WHERE u.tenant_id = p_tenant AND u.occurred_at >= p_from AND u.occurred_at < p_to
     GROUP BY 1, 3
    UNION ALL
    SELECT to_char(date_trunc('month', o.occurred_at AT TIME ZONE 'UTC'), 'YYYY-MM'), 'domain_events'::text, split_part(o.event_type::text, '.', 1), count(*)
      FROM platform.outbox_events o
     WHERE o.tenant_id = p_tenant AND o.occurred_at >= p_from AND o.occurred_at < p_to
     GROUP BY 1, 3
    ORDER BY 1, 2, 3;
END
$$;

CREATE FUNCTION platform.cp_tenant_health(p_tenant text)
    RETURNS TABLE (last_sync_push_at timestamptz, outbox_unpublished bigint, outbox_oldest_unpublished_at timestamptz,
                   chain text, outcome text, intact boolean, entries_checked bigint, first_broken_seq bigint, verified_at timestamptz)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE s timestamptz; ob bigint; oo timestamptz;
BEGIN
    PERFORM platform.cp_guard();
    SELECT max(x.created_at) INTO s FROM platform.sync_ops x WHERE x.tenant_id = p_tenant;
    SELECT count(*), min(o.occurred_at) INTO ob, oo FROM platform.outbox_events o WHERE o.tenant_id = p_tenant AND o.published_at IS NULL;
    RETURN QUERY
    SELECT s, ob, oo, c.chain, v.outcome::text, v.intact, v.entries_checked, v.first_broken_seq, v.verified_at
      FROM (VALUES ('tenant'), ('platform')) AS c(chain)
      LEFT JOIN LATERAL (SELECT a.outcome, a.intact, a.entries_checked, a.first_broken_seq, a.verified_at FROM platform.audit_chain_verifications a
                          WHERE a.tenant_id = p_tenant AND a.chain = c.chain ORDER BY a.verified_at DESC, a.verification_id LIMIT 1) v ON true
     ORDER BY c.chain DESC;
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_tenant_usage(text, timestamptz, timestamptz) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_tenant_health(text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_tenant_usage(text, timestamptz, timestamptz) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_tenant_health(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_tenant_usage(text, timestamptz, timestamptz) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_tenant_health(text) TO opes_app;
