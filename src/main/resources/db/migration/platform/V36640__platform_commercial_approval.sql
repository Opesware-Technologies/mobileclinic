-- W5 PR2c (D1100-D1119): maker-checker for everything the platform charges or contracts, plus the two commercial structures the policy names that had no home yet.
--   * platform.cp_change      : a PROPOSAL (catalogue price, per-tenant override, plan fee, trial campaign, contract terms). Only an approved proposal is applied.
--   * cp_trial_campaign       : free-trial eligibility, dates, duration, credit and conversion terms, per campaign or per clinic (insert-only versions).
--   * cp_contract_terms       : billing cycle, grace period and what happens after it, per signed contract (insert-only versions, per tenant).
-- NOTHING is seeded and no value is invented: the tables start empty (UNCONFIGURED). Same narrow-role pattern as V1070/V34800/V34600: no grant to opes_app, SECURITY DEFINER
-- functions that start with cp_guard(), fail closed without a verified platform actor. Uses platform.approval_guard() from V36601 (maker <> checker, edits refused, decisions final).
-- The direct writers cp_add_price_item, cp_add_tenant_price_override and cp_set_plan_fee are REVOKED from the application role: a catalogue price, an override or a plan fee can only
-- be written through the cp_apply_* functions, which check that a draft proposal by a DIFFERENT person exists for exactly that change.
-- Rows written before this migration keep approval_id NULL (entered before approval existed; shown as such, not hidden, not deleted).

CREATE TABLE platform.cp_change (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind          varchar(20)  NOT NULL CHECK (kind IN ('catalogue_item', 'tenant_override', 'plan_fee', 'trial_campaign', 'contract_terms')),
    subject_key   varchar(160) NOT NULL CHECK (btrim(subject_key) <> ''),
    payload       jsonb        NOT NULL,
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL DEFAULT now(),
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    CONSTRAINT cp_change_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT cp_change_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE INDEX cp_change_status_idx ON platform.cp_change (status, made_at DESC, id DESC);
CREATE TRIGGER cp_change_guard BEFORE INSERT OR UPDATE OR DELETE ON platform.cp_change FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();

ALTER TABLE platform.cp_price_item ADD COLUMN approval_id bigint REFERENCES platform.cp_change (id);
ALTER TABLE platform.cp_tenant_price_override ADD COLUMN approval_id bigint REFERENCES platform.cp_change (id);
ALTER TABLE platform.cp_plans ADD COLUMN monthly_fee_approval_id bigint REFERENCES platform.cp_change (id);

CREATE TABLE platform.cp_trial_campaign (
    id               bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code             varchar(60)  NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_.:-]{0,59}$'),
    tenant_id        varchar(64)  REFERENCES platform.tenants (tenant_id),      -- NULL = open to any clinic that meets the eligibility text; set = for that clinic only
    effective_from   date         NOT NULL,
    active           boolean      NOT NULL,                                     -- false retires the campaign from that date
    label            varchar(120),
    starts_on        date,
    ends_on          date,
    duration_days    integer      CHECK (duration_days IS NULL OR duration_days BETWEEN 1 AND 3660),
    credit_xaf       bigint       CHECK (credit_xaf IS NULL OR credit_xaf >= 0),
    eligibility      varchar(500),
    conversion_terms varchar(1000),
    note             varchar(300),
    approval_id      bigint       NOT NULL REFERENCES platform.cp_change (id),
    created_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       varchar(120) NOT NULL,
    CONSTRAINT cp_trial_campaign_dates CHECK (starts_on IS NULL OR ends_on IS NULL OR ends_on >= starts_on),
    UNIQUE (code, effective_from)
);

CREATE TABLE platform.cp_contract_terms (
    id                bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    effective_from    date         NOT NULL,
    active            boolean      NOT NULL,
    billing_cycle     varchar(10)  CHECK (billing_cycle IS NULL OR billing_cycle IN ('monthly', 'quarterly', 'annual')),
    grace_period_days integer      CHECK (grace_period_days IS NULL OR grace_period_days BETWEEN 0 AND 365),
    -- What happens after the grace period. Every value leaves emergency care and access to existing records untouched: that safety rule lives in code, not in this term.
    post_grace_action varchar(30)  CHECK (post_grace_action IS NULL OR post_grace_action IN ('notify_only', 'restrict_new_registrations', 'suspend_non_emergency')),
    note              varchar(300),
    approval_id       bigint       NOT NULL REFERENCES platform.cp_change (id),
    created_at        timestamptz  NOT NULL DEFAULT now(),
    created_by        varchar(120) NOT NULL,
    UNIQUE (tenant_id, effective_from)
);
CREATE INDEX cp_contract_terms_tenant_idx ON platform.cp_contract_terms (tenant_id, effective_from DESC, id DESC);
CREATE INDEX cp_trial_campaign_tenant_idx ON platform.cp_trial_campaign (tenant_id, created_at DESC, id DESC);

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['cp_change', 'cp_trial_campaign', 'cp_contract_terms'] LOOP
        EXECUTE format('ALTER TABLE platform.%I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE platform.%I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('CREATE POLICY platform_admin_only ON platform.%I AS PERMISSIVE FOR ALL TO opes_platform_admin USING (current_user = ''opes_platform_admin'') WITH CHECK (current_user = ''opes_platform_admin'')', t);
        EXECUTE format('GRANT SELECT, INSERT ON platform.%I TO opes_platform_admin', t);
    END LOOP;
END
$$;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON platform.cp_change TO opes_platform_admin;
GRANT USAGE ON SEQUENCE platform.cp_change_id_seq, platform.cp_trial_campaign_id_seq, platform.cp_contract_terms_id_seq TO opes_platform_admin;

-- ---- proposals --------------------------------------------------------------------------------------------------------------------
CREATE FUNCTION platform.cp_propose_change(p_kind text, p_subject text, p_payload jsonb) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    INSERT INTO platform.cp_change (kind, subject_key, payload, maker) VALUES (p_kind, p_subject, p_payload, a) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_list_changes(p_id bigint, p_status text, p_limit int, p_lock boolean)
    RETURNS TABLE (id bigint, kind text, subject_key text, payload text, status text, maker text, made_at timestamptz, checker text, decided_at timestamptz, decision_note text, applied_ref text)
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    IF p_lock AND p_id IS NOT NULL THEN
        PERFORM 1 FROM platform.cp_change c WHERE c.id = p_id FOR UPDATE;
    END IF;
    RETURN QUERY SELECT c.id, c.kind::text, c.subject_key::text, c.payload::text, c.status::text, c.maker::text, c.made_at, c.checker::text, c.decided_at, c.decision_note::text, c.applied_ref::text
                 FROM platform.cp_change c WHERE (p_id IS NULL OR c.id = p_id) AND (p_status IS NULL OR c.status = p_status) ORDER BY c.made_at DESC, c.id DESC LIMIT greatest(1, least(coalesce(p_limit, 50), 200));
END
$$;

CREATE FUNCTION platform.cp_decide_change(p_id bigint, p_status text, p_note text, p_applied text) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n int;
BEGIN
    UPDATE platform.cp_change SET status = p_status, checker = a, decided_at = now(), decision_note = p_note, applied_ref = p_applied WHERE id = p_id AND status = 'draft';
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

-- Used by every cp_apply_* function: the change must be a DRAFT of this kind by somebody OTHER than the caller (the decision is recorded right after, in the same transaction).
CREATE FUNCTION platform.cp_require_draft(p_change bigint, p_kind text) RETURNS void
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard();
BEGIN
    IF NOT EXISTS (SELECT 1 FROM platform.cp_change c WHERE c.id = p_change AND c.kind = p_kind AND c.status = 'draft' AND c.maker <> a) THEN
        RAISE EXCEPTION 'no draft % proposal by another person with this id: nothing is applied without a second person''s approval', p_kind USING ERRCODE = '42501';
    END IF;
END
$$;

-- ---- appliers (the only way into the live price tables) ----------------------------------------------------------------------------------
CREATE FUNCTION platform.cp_apply_price_item(p_change bigint, p_kind text, p_code text, p_unit text, p_amount bigint, p_currency text, p_from date, p_active boolean, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    PERFORM platform.cp_require_draft(p_change, 'catalogue_item');
    INSERT INTO platform.cp_price_item (kind, code, unit, amount, currency, effective_from, active, note, created_by, approval_id) VALUES (p_kind, p_code, p_unit, p_amount, p_currency, p_from, p_active, p_note, a, p_change) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_apply_tenant_price_override(p_change bigint, p_tenant text, p_kind text, p_code text, p_unit text, p_amount bigint, p_currency text, p_from date, p_active boolean, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    PERFORM platform.cp_require_draft(p_change, 'tenant_override');
    INSERT INTO platform.cp_tenant_price_override (tenant_id, kind, code, unit, amount, currency, effective_from, active, note, created_by, approval_id) VALUES (p_tenant, p_kind, p_code, p_unit, p_amount, p_currency, p_from, p_active, p_note, a, p_change) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_apply_plan_fee(p_change bigint, p_plan text, p_fee bigint) RETURNS int
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n int;
BEGIN
    PERFORM platform.cp_require_draft(p_change, 'plan_fee');
    UPDATE platform.cp_plans SET monthly_fee_xaf = p_fee, monthly_fee_approval_id = p_change, updated_at = now(), updated_by = a WHERE plan_id = p_plan;
    GET DIAGNOSTICS n = ROW_COUNT;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_apply_trial_campaign(p_change bigint, p_code text, p_tenant text, p_from date, p_active boolean, p_label text, p_starts date, p_ends date, p_days int, p_credit bigint, p_elig text, p_conv text, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    PERFORM platform.cp_require_draft(p_change, 'trial_campaign');
    INSERT INTO platform.cp_trial_campaign (code, tenant_id, effective_from, active, label, starts_on, ends_on, duration_days, credit_xaf, eligibility, conversion_terms, note, approval_id, created_by)
        VALUES (p_code, p_tenant, p_from, p_active, p_label, p_starts, p_ends, p_days, p_credit, p_elig, p_conv, p_note, p_change, a) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_apply_contract_terms(p_change bigint, p_tenant text, p_from date, p_active boolean, p_cycle text, p_grace int, p_action text, p_note text) RETURNS bigint
    LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
DECLARE a text := platform.cp_guard(); n bigint;
BEGIN
    PERFORM platform.cp_require_draft(p_change, 'contract_terms');
    INSERT INTO platform.cp_contract_terms (tenant_id, effective_from, active, billing_cycle, grace_period_days, post_grace_action, note, approval_id, created_by) VALUES (p_tenant, p_from, p_active, p_cycle, p_grace, p_action, p_note, p_change, a) RETURNING id INTO n;
    RETURN n;
END
$$;

CREATE FUNCTION platform.cp_list_trial_campaigns() RETURNS TABLE (id bigint, code text, tenant_id text, effective_from date, active boolean, label text, starts_on date, ends_on date, duration_days int, credit_xaf bigint, eligibility text, conversion_terms text, note text, approval_id bigint, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT c.id, c.code::text, c.tenant_id::text, c.effective_from, c.active, c.label::text, c.starts_on, c.ends_on, c.duration_days, c.credit_xaf, c.eligibility::text, c.conversion_terms::text, c.note::text, c.approval_id, c.created_at, c.created_by::text
                 FROM platform.cp_trial_campaign c ORDER BY c.code, c.effective_from;
END
$$;

CREATE FUNCTION platform.cp_list_contract_terms(p_tenant text) RETURNS TABLE (id bigint, tenant_id text, effective_from date, active boolean, billing_cycle text, grace_period_days int, post_grace_action text, note text, approval_id bigint, created_at timestamptz, created_by text)
    LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = pg_catalog, platform AS $$
BEGIN
    PERFORM platform.cp_guard();
    RETURN QUERY SELECT c.id, c.tenant_id::text, c.effective_from, c.active, c.billing_cycle::text, c.grace_period_days, c.post_grace_action::text, c.note::text, c.approval_id, c.created_at, c.created_by::text
                 FROM platform.cp_contract_terms c WHERE p_tenant IS NULL OR c.tenant_id = p_tenant ORDER BY c.tenant_id, c.effective_from;
END
$$;

GRANT CREATE ON SCHEMA platform TO opes_platform_admin;
ALTER FUNCTION platform.cp_propose_change(text, text, jsonb) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_changes(bigint, text, int, boolean) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_decide_change(bigint, text, text, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_require_draft(bigint, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_apply_price_item(bigint, text, text, text, bigint, text, date, boolean, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_apply_tenant_price_override(bigint, text, text, text, text, bigint, text, date, boolean, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_apply_plan_fee(bigint, text, bigint) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_apply_trial_campaign(bigint, text, text, date, boolean, text, date, date, int, bigint, text, text, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_apply_contract_terms(bigint, text, date, boolean, text, int, text, text) OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_trial_campaigns() OWNER TO opes_platform_admin;
ALTER FUNCTION platform.cp_list_contract_terms(text) OWNER TO opes_platform_admin;
REVOKE CREATE ON SCHEMA platform FROM opes_platform_admin;
REVOKE ALL ON FUNCTION platform.cp_propose_change(text, text, jsonb) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_changes(bigint, text, int, boolean) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_decide_change(bigint, text, text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_require_draft(bigint, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_apply_price_item(bigint, text, text, text, bigint, text, date, boolean, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_apply_tenant_price_override(bigint, text, text, text, text, bigint, text, date, boolean, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_apply_plan_fee(bigint, text, bigint) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_apply_trial_campaign(bigint, text, text, date, boolean, text, date, date, int, bigint, text, text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_apply_contract_terms(bigint, text, date, boolean, text, int, text, text) FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_trial_campaigns() FROM PUBLIC;
REVOKE ALL ON FUNCTION platform.cp_list_contract_terms(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION platform.cp_propose_change(text, text, jsonb) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_changes(bigint, text, int, boolean) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_decide_change(bigint, text, text, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_apply_price_item(bigint, text, text, text, bigint, text, date, boolean, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_apply_tenant_price_override(bigint, text, text, text, text, bigint, text, date, boolean, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_apply_plan_fee(bigint, text, bigint) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_apply_trial_campaign(bigint, text, text, date, boolean, text, date, date, int, bigint, text, text, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_apply_contract_terms(bigint, text, date, boolean, text, int, text, text) TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_trial_campaigns() TO opes_app;
GRANT EXECUTE ON FUNCTION platform.cp_list_contract_terms(text) TO opes_app;

-- the direct writers are closed to the application role: a price or a plan fee can no longer be written without a second person
REVOKE EXECUTE ON FUNCTION platform.cp_add_price_item(text, text, text, bigint, text, date, boolean, text) FROM opes_app;
REVOKE EXECUTE ON FUNCTION platform.cp_add_tenant_price_override(text, text, text, text, bigint, text, date, boolean, text) FROM opes_app;
REVOKE EXECUTE ON FUNCTION platform.cp_set_plan_fee(text, bigint) FROM opes_app;
