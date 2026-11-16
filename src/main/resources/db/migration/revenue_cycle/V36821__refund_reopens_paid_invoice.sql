-- W4 (D1116): a paid invoice may drop back to partial/unpaid ONLY when an approved refund exists for it (the refund is approved first, then the balance is reopened). The rest of the guard is unchanged.
CREATE OR REPLACE FUNCTION revenue_cycle.invoice_snapshot_guard() RETURNS trigger LANGUAGE plpgsql AS $$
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
        IF OLD.status = 'paid' AND NEW.status NOT IN ('paid', 'void') AND NOT EXISTS (SELECT 1 FROM revenue_cycle.refund r WHERE r.tenant_id = NEW.tenant_id AND r.invoice_id = NEW.id AND r.status = 'approved') THEN RAISE EXCEPTION 'a paid invoice cannot be reopened' USING ERRCODE = '23514'; END IF;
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
