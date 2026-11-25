-- "My achievements" share snapshots (mobile, flag api.mobile_practitioner). A staff member freezes the COUNTS of their own recorded work for one period
-- into a snapshot with a signed public code (QR on the shared image -> https://medicabria.com/verify/achievement/<code>). The snapshot holds only what the
-- image shows: display name, role/department labels, optional staff number and organisation name (each opt-in), the period and aggregate counts by metric
-- key, and the templated thank-you message. Never patient names, ids, encounter dates or clinical values. Revocable by its owner only; never deleted.
CREATE TABLE workforce.achievement_share (
    tenant_id          varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120)  NOT NULL,
    code               varchar(32)   NOT NULL CHECK (code ~ '^[A-Z2-7]{20}$'),
    actor_id           varchar(120)  NOT NULL,
    display_name       varchar(200)  NOT NULL CHECK (btrim(display_name) <> ''),
    name_verified      boolean       NOT NULL,
    role_label         varchar(120),
    department         varchar(120),
    staff_number       varchar(40),
    organisation_name  varchar(200),
    period             varchar(10)   NOT NULL CHECK (period IN ('week', 'month', 'quarter', 'year')),
    period_from        timestamptz   NOT NULL,
    period_to          timestamptz   NOT NULL,
    zone               varchar(64)   NOT NULL,
    metrics            jsonb         NOT NULL CHECK (jsonb_typeof(metrics) = 'array' AND jsonb_array_length(metrics) BETWEEN 1 AND 6),
    message_en         varchar(500)  NOT NULL,
    message_fr         varchar(500)  NOT NULL,
    created_at         timestamptz   NOT NULL,
    revoked_at         timestamptz,
    version            bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT achievement_share_period_order CHECK (period_to > period_from)
);
CREATE UNIQUE INDEX achievement_share_code_uq ON workforce.achievement_share (code);
CREATE INDEX achievement_share_owner_idx ON workforce.achievement_share (tenant_id, actor_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('workforce.achievement_share');
GRANT SELECT, INSERT, UPDATE ON workforce.achievement_share TO opes_app;

-- only revocation may change a snapshot, once
CREATE FUNCTION workforce.achievement_share_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.revoked_at IS NOT NULL THEN RAISE EXCEPTION 'revoked achievement share is final'; END IF;
    IF (NEW.tenant_id, NEW.id, NEW.code, NEW.actor_id, NEW.display_name, NEW.name_verified, NEW.role_label, NEW.department, NEW.staff_number, NEW.organisation_name,
        NEW.period, NEW.period_from, NEW.period_to, NEW.zone, NEW.metrics, NEW.message_en, NEW.message_fr, NEW.created_at)
       IS DISTINCT FROM (OLD.tenant_id, OLD.id, OLD.code, OLD.actor_id, OLD.display_name, OLD.name_verified, OLD.role_label, OLD.department, OLD.staff_number,
        OLD.organisation_name, OLD.period, OLD.period_from, OLD.period_to, OLD.zone, OLD.metrics, OLD.message_en, OLD.message_fr, OLD.created_at)
    THEN RAISE EXCEPTION 'achievement share snapshot is immutable (only revocation is allowed)'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER achievement_share_guard BEFORE UPDATE ON workforce.achievement_share FOR EACH ROW EXECUTE FUNCTION workforce.achievement_share_guard();

-- The public verification path (same pattern as governance V60350/V60351): a NOLOGIN, NOBYPASSRLS role with column-level SELECT on the snapshot
-- fields only and a SELECT policy that admits only the row of the one code being checked in this transaction; a SECURITY DEFINER function owned by
-- it returns those fields for one code. The role can never enumerate snapshots, tenants or anything else.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_achievement_verifier') THEN
        CREATE ROLE opes_achievement_verifier NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;
GRANT USAGE ON SCHEMA workforce, platform TO opes_achievement_verifier;
GRANT SELECT (code, display_name, name_verified, role_label, department, staff_number, organisation_name, period, period_from, period_to, zone, metrics,
              message_en, message_fr, created_at, revoked_at) ON workforce.achievement_share TO opes_achievement_verifier;
CREATE POLICY achievement_verifier_read ON workforce.achievement_share AS PERMISSIVE FOR SELECT TO opes_achievement_verifier
    USING (code = nullif(current_setting('opes.achievement_code', true), ''));

CREATE FUNCTION workforce.verify_achievement_share(p_code text)
    RETURNS TABLE (display_name text, name_verified boolean, role_label text, department text, staff_number text, organisation_name text, period text,
                   period_from timestamptz, period_to timestamptz, zone text, metrics jsonb, message_en text, message_fr text, created_at timestamptz, revoked boolean)
    LANGUAGE plpgsql VOLATILE SECURITY DEFINER SET search_path = pg_catalog
AS $$
BEGIN
    IF p_code IS NULL OR p_code !~ '^[A-Z2-7]{20}$' THEN RETURN; END IF;
    PERFORM set_config('opes.achievement_code', p_code, true);
    RETURN QUERY
    SELECT s.display_name::text, s.name_verified, s.role_label::text, s.department::text, s.staff_number::text, s.organisation_name::text, s.period::text,
           s.period_from, s.period_to, s.zone::text, s.metrics, s.message_en::text, s.message_fr::text, s.created_at, s.revoked_at IS NOT NULL
      FROM workforce.achievement_share s WHERE s.code = p_code LIMIT 1;
    PERFORM set_config('opes.achievement_code', '', true);
END
$$;
GRANT opes_achievement_verifier TO CURRENT_USER;
GRANT CREATE ON SCHEMA workforce TO opes_achievement_verifier;
ALTER FUNCTION workforce.verify_achievement_share(text) OWNER TO opes_achievement_verifier;
REVOKE CREATE ON SCHEMA workforce FROM opes_achievement_verifier;
REVOKE ALL ON FUNCTION workforce.verify_achievement_share(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION workforce.verify_achievement_share(text) TO opes_app;
