-- Statutory payroll parameters as DATA (D800). Law is not a price, but it must not be a code literal either: each set is versioned by an effective date, inserted
-- (never edited) by the platform admin through the control plane, and every insert is audited by the application (CONFIG_UPDATED on the platform chain).
-- The seed row carries the values ported unchanged from the TypeScript engine (CameroonPayroll, BR-017). They are marked 'unconfirmed': a payroll expert must confirm
-- them (docs/CLINICAL_REVIEW_TODO.md). Same narrow-role pattern as V1070: no grant to opes_app, SECURITY DEFINER functions, fail closed without a verified platform actor.
-- Global reference data (law), not tenant data: the application role reads it only through statutory_params_effective(), which returns one document.

CREATE TABLE platform.statutory_parameter_set (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code           varchar(40)  NOT NULL CHECK (code ~ '^[a-z][a-z0-9_]{1,39}$'),
    effective_from date         NOT NULL,
    params         jsonb        NOT NULL CHECK (jsonb_typeof(params) = 'object'),
    status         varchar(12)  NOT NULL CHECK (status IN ('unconfirmed', 'confirmed')),
    source_note    varchar(500) NOT NULL CHECK (btrim(source_note) <> ''),
    created_at     timestamptz  NOT NULL DEFAULT now(),
    created_by     varchar(120) NOT NULL,
    UNIQUE (code, effective_from)
);

ALTER TABLE platform.statutory_parameter_set ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.statutory_parameter_set FORCE ROW LEVEL SECURITY;
CREATE POLICY platform_admin_only ON platform.statutory_parameter_set AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = 'opes_platform_admin') WITH CHECK (current_user = 'opes_platform_admin');
GRANT SELECT, INSERT ON platform.statutory_parameter_set TO opes_platform_admin;   -- insert-only: a correction is a new set with a later effective date
GRANT USAGE ON SEQUENCE platform.statutory_parameter_set_id_seq TO opes_platform_admin;

-- The seed runs as the migration owner (bypasses the policy); it is the only place the ported values live now.
INSERT INTO platform.statutory_parameter_set (code, effective_from, params, status, source_note, created_by) VALUES
 ('cm_payroll', DATE '2000-01-01', '{
   "pensionCeilingXaf": 750000,
   "employeePvidRate": 0.042,
   "employerFamilyAllowanceRate": 0.07,
   "employerPvidRate": 0.042,
   "employerWorkInjuryRate": 0.0175,
   "irppAbatementRate": 0.7,
   "irppMonthlyAllowanceXaf": 41667,
   "irppMinGrossXaf": 62000,
   "irppBrackets": [
     {"fromXaf": 0,      "upToXaf": 166667, "baseXaf": 0,     "rate": 0.1},
     {"fromXaf": 166667, "upToXaf": 250000, "baseXaf": 16667, "rate": 0.15},
     {"fromXaf": 250000, "upToXaf": 416667, "baseXaf": 29167, "rate": 0.25},
     {"fromXaf": 416667, "upToXaf": null,   "baseXaf": 70834, "rate": 0.35}],
   "cacRateOnIrpp": 0.1,
   "creditFoncierRate": 0.01,
   "ravDefaultXaf": 750,
   "ravTiers": [{"minGrossXaf": 300000, "amountXaf": 4550}, {"minGrossXaf": 100000, "amountXaf": 1950}],
   "tdlDefaultXaf": 750,
   "tdlTiers": [{"minGrossXaf": 300000, "amountXaf": 1500}]
 }'::jsonb, 'unconfirmed', 'Ported unchanged from the TypeScript calculateCameroonPayroll (simplified); NOT validated against the current statute. A payroll expert must confirm.', 'migration:V34600');

-- Application role: the parameter document in force on a date (latest effective_from <= date). No row = not configured (the caller fails closed).
CREATE FUNCTION platform.statutory_params_effective(p_code text, p_on date) RETURNS TABLE (set_id bigint, effective_from date, status text, params text)
    LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
    SELECT s.id, s.effective_from, s.status::text, s.params::text FROM platform.statutory_parameter_set s
    WHERE s.code = p_code AND s.effective_from <= p_on ORDER BY s.effective_from DESC LIMIT 1
$$;

CREATE FUNCTION platform.cp_list_statutory_sets(p_code text) RETURNS TABLE (set_id bigint, code text, effective_from date, status text, params text, source_note text, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT s.id, s.code::text, s.effective_from, s.status::text, s.params::text, s.source_note::text, s.created_at, s.created_by::text FROM platform.statutory_parameter_set s
                 WHERE p_code IS NULL OR s.code = p_code ORDER BY s.code, s.effective_from DESC;
END
$$;

CREATE FUNCTION platform.cp_add_statutory_set(p_code text, p_from date, p_params text, p_status text, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    INSERT INTO platform.statutory_parameter_set (code, effective_from, params, status, source_note, created_by) VALUES (p_code, p_from, p_params::jsonb, p_status, p_note, a) RETURNING id INTO n;
    RETURN n;
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.statutory_params_effective(text, date) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_statutory_sets(text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_add_statutory_set(text, date, text, text, text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.statutory_params_effective(text, date) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_statutory_sets(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_add_statutory_set(text, date, text, text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.statutory_params_effective(text, date) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_statutory_sets(text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_add_statutory_set(text, date, text, text, text) TO opes_app;
