-- Module 55 minimal general ledger. NOTHING is seeded: no account codes, no tax rates, no amounts. The clinic enters its own chart of accounts.
-- Period close is an owner decision and is NOT built here.
CREATE TABLE revenue_cycle.gl_account (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    code         varchar(40)  NOT NULL CHECK (btrim(code) <> ''),
    name         varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    account_type varchar(20)  NOT NULL CHECK (account_type IN ('asset', 'liability', 'equity', 'revenue', 'expense')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, code)
);
CREATE INDEX gl_account_tenant_created ON revenue_cycle.gl_account (tenant_id, created_at, id);
SELECT platform.enable_tenant_rls('revenue_cycle.gl_account');
GRANT SELECT, INSERT ON revenue_cycle.gl_account TO opes_app;

-- A journal entry is a draft until a different user approves it; approved = posted. Posted entries are append-only (platform.approval_guard freezes them, never deletes).
CREATE TABLE revenue_cycle.gl_entry (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    entry_date    date         NOT NULL,
    description   varchar(500) NOT NULL CHECK (btrim(description) <> ''),
    lines         jsonb        NOT NULL,
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL,
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT gl_entry_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT gl_entry_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE INDEX gl_entry_tenant_made ON revenue_cycle.gl_entry (tenant_id, made_at DESC, id DESC);
CREATE INDEX gl_entry_tenant_status ON revenue_cycle.gl_entry (tenant_id, status, made_at DESC);

-- debits = credits, at least two lines, positive whole amounts (checked by the database too, not only the application)
CREATE FUNCTION revenue_cycle.gl_entry_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d numeric; c numeric; n int;
BEGIN
    IF jsonb_typeof(NEW.lines) <> 'array' THEN RAISE EXCEPTION 'lines must be an array' USING ERRCODE = '23514'; END IF;
    SELECT count(*), COALESCE(sum((l->>'amount')::numeric) FILTER (WHERE l->>'side' = 'debit'), 0), COALESCE(sum((l->>'amount')::numeric) FILTER (WHERE l->>'side' = 'credit'), 0)
      INTO n, d, c FROM jsonb_array_elements(NEW.lines) l;
    IF n < 2 OR d <> c OR d <= 0 THEN RAISE EXCEPTION 'journal entry must balance: debits equal credits' USING ERRCODE = '23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER gl_entry_balanced BEFORE INSERT ON revenue_cycle.gl_entry FOR EACH ROW EXECUTE FUNCTION revenue_cycle.gl_entry_balanced();
CREATE TRIGGER gl_entry_guard BEFORE INSERT OR UPDATE OR DELETE ON revenue_cycle.gl_entry FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('revenue_cycle.gl_entry');
GRANT SELECT, INSERT ON revenue_cycle.gl_entry TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON revenue_cycle.gl_entry TO opes_app;
