-- Invoice line pricing (D764): a charge line that was posted UNPRICED (no clinic tariff: unit price 0, flagged) can be priced ONCE by an admin or cashier.
-- Lines stay otherwise immutable: the only UPDATE the application role may do on invoice_line is the one-way transition unpriced -> priced, enforced by a trigger.
-- Every pricing is recorded in an insert-only table (who, when, price): the primary key is also the replay/double-pricing guard.

CREATE TABLE revenue_cycle.invoice_line_pricing (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    invoice_id       varchar(120) NOT NULL,
    position         smallint     NOT NULL CHECK (position >= 0),
    facility_id      varchar(64),
    unit_price_xaf   bigint       NOT NULL CHECK (unit_price_xaf > 0),
    priced_by_actor  varchar(120) NOT NULL,
    priced_at        timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, invoice_id, position),
    FOREIGN KEY (tenant_id, invoice_id, position) REFERENCES revenue_cycle.invoice_line (tenant_id, invoice_id, position)
);

SELECT platform.enable_tenant_rls('revenue_cycle.invoice_line_pricing');
GRANT SELECT, INSERT ON revenue_cycle.invoice_line_pricing TO opes_app;          -- financial trail: never edited or deleted
GRANT UPDATE (unit_price, total, unpriced) ON revenue_cycle.invoice_line TO opes_app;

CREATE FUNCTION revenue_cycle.invoice_line_only_price() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.unpriced AND NOT NEW.unpriced AND OLD.unit_price = 0 AND NEW.unit_price > 0
       AND (OLD.tenant_id, OLD.invoice_id, OLD.position, OLD.facility_id, OLD.description, OLD.quantity, OLD.category, OLD.tariff_code, OLD.source_key)
           IS NOT DISTINCT FROM (NEW.tenant_id, NEW.invoice_id, NEW.position, NEW.facility_id, NEW.description, NEW.quantity, NEW.category, NEW.tariff_code, NEW.source_key) THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'an invoice line can only change from unpriced to priced' USING ERRCODE = '23514';
END $$;
CREATE TRIGGER invoice_line_only_price BEFORE UPDATE ON revenue_cycle.invoice_line FOR EACH ROW EXECUTE FUNCTION revenue_cycle.invoice_line_only_price();
