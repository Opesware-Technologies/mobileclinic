-- Pharmacy audit (section 6, standalone pharmacy): a stock receipt may name its supplier and delivery note, the unit cost and the selling price (whole XAF).
-- The lot keeps the values of the LATEST receipt that gave them (null = never recorded, never defaulted); every receipt also keeps its delivery note on its
-- ledger movement (stock_movement.reference) and the supplier in the movement reason. All columns are optional: existing lots and clients are unchanged.
ALTER TABLE orders_medication.stock_lot
    ADD COLUMN supplier_name      varchar(200),
    ADD COLUMN supplier_reference varchar(120),
    ADD COLUMN unit_cost_xaf      bigint CHECK (unit_cost_xaf >= 0),
    ADD COLUMN selling_price_xaf  bigint CHECK (selling_price_xaf >= 0);

-- Retail categories of a community pharmacy, appended to the original seven (additive: no existing value changes meaning).
-- The column CHECKs were created inline (auto-named), so they are found by their definition.
DO $$
DECLARE c record;
BEGIN
    FOR c IN SELECT conrelid::regclass AS tbl, conname FROM pg_constraint
             WHERE contype = 'c' AND conrelid IN ('orders_medication.stock_lot'::regclass, 'orders_medication.stock_count_line'::regclass)
               AND pg_get_constraintdef(oid) LIKE '%antihypertensive%'
    LOOP
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', c.tbl, c.conname);
    END LOOP;
END $$;
ALTER TABLE orders_medication.stock_lot ADD CONSTRAINT stock_lot_category_ck CHECK (category IN ('antibiotic', 'analgesic', 'antimalarial', 'antidiabetic', 'antihypertensive', 'respiratory', 'supplies',
    'parapharmacy', 'vitamins', 'hygiene', 'baby_care', 'medical_device', 'other'));
ALTER TABLE orders_medication.stock_count_line ADD CONSTRAINT stock_count_line_category_ck CHECK (category IN ('antibiotic', 'analgesic', 'antimalarial', 'antidiabetic', 'antihypertensive', 'respiratory', 'supplies',
    'parapharmacy', 'vitamins', 'hygiene', 'baby_care', 'medical_device', 'other'));
