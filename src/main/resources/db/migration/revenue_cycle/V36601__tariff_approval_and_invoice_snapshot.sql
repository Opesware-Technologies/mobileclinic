-- W5 PR2a (D1080-D1089): maker-checker for clinic tariffs, per-line tariff provenance, and an immutable pricing snapshot on every finalised invoice.
-- NOTHING is seeded and no price is invented. Existing tariffs stay as they are (approval_id NULL = entered before approval existed; the snapshot says so).

-- 1. Generic maker-checker guard, reused by every approval table (clinic tariffs here; pay and platform approvals in later migrations).
--    The table must have: status, maker, checker, decided_at, decision_note, applied_ref. Everything else is frozen once the row exists.
CREATE FUNCTION platform.approval_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE frozen text[] := ARRAY['status', 'checker', 'decided_at', 'decision_note', 'applied_ref'];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'approval records are never deleted' USING ERRCODE = '23514';
    ELSIF TG_OP = 'INSERT' THEN
        IF NEW.status <> 'draft' OR NEW.checker IS NOT NULL OR NEW.decided_at IS NOT NULL THEN
            RAISE EXCEPTION 'a change starts as a draft with no decision' USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;
    IF (to_jsonb(OLD) - frozen) IS DISTINCT FROM (to_jsonb(NEW) - frozen) THEN
        RAISE EXCEPTION 'a proposed change cannot be edited; withdraw it and propose a new one' USING ERRCODE = '23514';
    END IF;
    IF OLD.status <> 'draft' THEN
        RAISE EXCEPTION 'a decided change is final' USING ERRCODE = '23514';
    END IF;
    IF NEW.status NOT IN ('approved', 'rejected') THEN
        RAISE EXCEPTION 'a draft can only be approved or rejected' USING ERRCODE = '23514';
    END IF;
    IF NEW.checker IS NULL OR NEW.decided_at IS NULL THEN
        RAISE EXCEPTION 'a decision records who decided and when' USING ERRCODE = '23514';
    END IF;
    IF NEW.checker = NEW.maker THEN
        RAISE EXCEPTION 'the person who proposed a change cannot decide it (maker-checker)' USING ERRCODE = '23514';
    END IF;
    IF NEW.status = 'rejected' AND (NEW.decision_note IS NULL OR btrim(NEW.decision_note) = '') THEN
        RAISE EXCEPTION 'a rejection needs a reason' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;

-- 2. Clinic tariff changes: a proposal is data, not a price. Only an approved proposal is applied to tariff_price (by the application, in the same transaction).
CREATE TABLE revenue_cycle.tariff_change (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    op            varchar(10)  NOT NULL CHECK (op IN ('create', 'update', 'retire')),
    tariff_id     varchar(120),
    tariff_code   varchar(60)  NOT NULL CHECK (btrim(tariff_code) <> ''),
    base_version  bigint,
    proposed      jsonb        NOT NULL,
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL,
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT tariff_change_target CHECK ((op = 'create') = (tariff_id IS NULL)),
    CONSTRAINT tariff_change_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT tariff_change_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE INDEX tariff_change_tenant_made ON revenue_cycle.tariff_change (tenant_id, made_at DESC, id DESC);
CREATE INDEX tariff_change_tenant_status ON revenue_cycle.tariff_change (tenant_id, status, made_at DESC);
CREATE TRIGGER tariff_change_guard BEFORE INSERT OR UPDATE OR DELETE ON revenue_cycle.tariff_change FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('revenue_cycle.tariff_change');
GRANT SELECT, INSERT ON revenue_cycle.tariff_change TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON revenue_cycle.tariff_change TO opes_app;

-- which approved change produced the tariff row as it is now, and retirement (a retired tariff is never used to price a charge)
ALTER TABLE revenue_cycle.tariff_price ADD COLUMN approval_id varchar(120);
ALTER TABLE revenue_cycle.tariff_price ADD COLUMN retired_at timestamptz;

-- 3. Which tariff version, and which approval, priced each charge line (insert-only; the line itself stays untouched).
CREATE TABLE revenue_cycle.invoice_line_tariff_ref (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    invoice_id    varchar(120) NOT NULL,
    position      smallint     NOT NULL,
    tariff_id     varchar(120) NOT NULL,
    tariff_version bigint      NOT NULL,
    approval_id   varchar(120),
    standard_price_xaf bigint  NOT NULL,
    tax_exempt    boolean      NOT NULL,
    PRIMARY KEY (tenant_id, invoice_id, position),
    FOREIGN KEY (tenant_id, invoice_id, position) REFERENCES revenue_cycle.invoice_line (tenant_id, invoice_id, position)
);
SELECT platform.enable_tenant_rls('revenue_cycle.invoice_line_tariff_ref');
GRANT SELECT, INSERT ON revenue_cycle.invoice_line_tariff_ref TO opes_app;

-- 4. The invoice pricing snapshot. Built by the database at the moment an invoice is finalised (paid or void) from the frozen lines, the line provenance and the
--    clinic's pricing settings at that moment; write-once, and a finalised invoice's amounts can no longer change.
ALTER TABLE revenue_cycle.invoice ADD COLUMN pricing_snapshot jsonb;
ALTER TABLE revenue_cycle.invoice ADD COLUMN snapshot_at timestamptz;

CREATE FUNCTION revenue_cycle.build_invoice_snapshot(p_tenant text, p_invoice text) RETURNS jsonb LANGUAGE sql STABLE AS $$
    SELECT jsonb_build_object(
        'schemaVersion', 1,
        'currency', jsonb_build_object('code', s.currency_code, 'symbol', s.currency_symbol, 'decimals', s.currency_decimals, 'configured', s.currency_code IS NOT NULL, 'amountUnit', 'whole XAF'),
        'tax', jsonb_build_object('label', s.tax_label, 'defaultRateBp', s.default_tax_rate_bp, 'taxXaf', i.tax, 'subtotalXaf', i.subtotal,
                                  'basis', CASE WHEN s.default_tax_rate_bp IS NULL THEN 'AMOUNT_SUPPLIED_RATE_UNCONFIGURED' ELSE 'AMOUNT_SUPPLIED_RATE_AT_FINALISATION' END),
        'discount', jsonb_build_object('discountXaf', i.discount, 'basis', 'AMOUNT_SUPPLIED'),
        'totals', jsonb_build_object('subtotalXaf', i.subtotal, 'taxXaf', i.tax, 'discountXaf', i.discount, 'totalXaf', i.total_amount),
        'lines', COALESCE((SELECT jsonb_agg(jsonb_build_object(
                    'position', l.position, 'description', l.description, 'category', l.category, 'quantity', l.quantity, 'unitPriceXaf', l.unit_price, 'totalXaf', l.total,
                    'priceSource', CASE WHEN r.tariff_id IS NOT NULL THEN 'TARIFF' WHEN l.unpriced THEN 'UNPRICED' WHEN pr.position IS NOT NULL THEN 'CASHIER_PRICED' ELSE 'SUPPLIED' END,
                    'tariffCode', l.tariff_code, 'tariffId', r.tariff_id, 'tariffVersion', r.tariff_version, 'tariffApprovalId', r.approval_id,
                    'tariffStandardPriceXaf', r.standard_price_xaf, 'taxExempt', r.tax_exempt) ORDER BY l.position)
                  FROM revenue_cycle.invoice_line l
                  LEFT JOIN revenue_cycle.invoice_line_tariff_ref r ON r.tenant_id = l.tenant_id AND r.invoice_id = l.invoice_id AND r.position = l.position
                  LEFT JOIN revenue_cycle.invoice_line_pricing pr ON pr.tenant_id = l.tenant_id AND pr.invoice_id = l.invoice_id AND pr.position = l.position
                  WHERE l.tenant_id = i.tenant_id AND l.invoice_id = i.id), '[]'::jsonb),
        'approvalRefs', COALESCE((SELECT jsonb_agg(DISTINCT r.approval_id) FROM revenue_cycle.invoice_line_tariff_ref r WHERE r.tenant_id = i.tenant_id AND r.invoice_id = i.id AND r.approval_id IS NOT NULL), '[]'::jsonb),
        'unapprovedTariffLines', (SELECT count(*) FROM revenue_cycle.invoice_line_tariff_ref r WHERE r.tenant_id = i.tenant_id AND r.invoice_id = i.id AND r.approval_id IS NULL),
        'unpricedLines', (SELECT count(*) FROM revenue_cycle.invoice_line l WHERE l.tenant_id = i.tenant_id AND l.invoice_id = i.id AND l.unpriced))
    FROM revenue_cycle.invoice i LEFT JOIN revenue_cycle.pricing_settings s ON s.tenant_id = i.tenant_id
    WHERE i.tenant_id = p_tenant AND i.id = p_invoice
$$;

REVOKE ALL ON FUNCTION revenue_cycle.build_invoice_snapshot(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION revenue_cycle.build_invoice_snapshot(text, text) TO opes_app;   -- the snapshot trigger runs as the caller

CREATE FUNCTION revenue_cycle.invoice_snapshot_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status IN ('paid', 'void') THEN RAISE EXCEPTION 'a finalised invoice cannot be deleted' USING ERRCODE = '23514'; END IF;
        RETURN OLD;
    END IF;
    IF OLD.status IN ('paid', 'void') THEN
        -- finalised: amounts are frozen; the snapshot may only be written once, and only if the invoice was finalised without one (a legacy row)
        IF (OLD.subtotal, OLD.tax, OLD.discount, OLD.total_amount, OLD.patient_id, OLD.invoice_number, OLD.issued_at) IS DISTINCT FROM (NEW.subtotal, NEW.tax, NEW.discount, NEW.total_amount, NEW.patient_id, NEW.invoice_number, NEW.issued_at) THEN
            RAISE EXCEPTION 'a finalised invoice cannot change its amounts' USING ERRCODE = '23514';
        END IF;
        IF OLD.pricing_snapshot IS NOT NULL AND (OLD.pricing_snapshot, OLD.snapshot_at) IS DISTINCT FROM (NEW.pricing_snapshot, NEW.snapshot_at) THEN
            RAISE EXCEPTION 'the pricing snapshot of a finalised invoice is immutable' USING ERRCODE = '23514';
        END IF;
        IF OLD.status = 'void' AND NEW.status <> 'void' THEN RAISE EXCEPTION 'a void invoice stays void' USING ERRCODE = '23514'; END IF;
        IF OLD.status = 'paid' AND NEW.status NOT IN ('paid', 'void') THEN RAISE EXCEPTION 'a paid invoice cannot be reopened' USING ERRCODE = '23514'; END IF;
    ELSE
        -- still open: the snapshot is not set by hand
        IF NEW.pricing_snapshot IS DISTINCT FROM OLD.pricing_snapshot AND NEW.status NOT IN ('paid', 'void') THEN
            RAISE EXCEPTION 'the pricing snapshot is written when the invoice is finalised' USING ERRCODE = '23514';
        END IF;
    END IF;
    -- finalising (or a legacy finalised row without a snapshot): the database builds it, whatever the caller sent
    IF NEW.status IN ('paid', 'void') AND (OLD.status NOT IN ('paid', 'void') OR OLD.pricing_snapshot IS NULL) THEN
        NEW.pricing_snapshot := revenue_cycle.build_invoice_snapshot(NEW.tenant_id, NEW.id);
        NEW.snapshot_at := now();
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER invoice_snapshot_guard BEFORE UPDATE OR DELETE ON revenue_cycle.invoice FOR EACH ROW EXECUTE FUNCTION revenue_cycle.invoice_snapshot_guard();
