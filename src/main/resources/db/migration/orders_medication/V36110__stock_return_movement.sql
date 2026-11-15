-- W1 (D1022): a prescription return is the ONLY way dispensed stock is reversed. It is an audited, append-only ledger movement of kind 'return' (positive), so the ledger keeps
-- the dispense it reverses. Stock is never edited in place.
ALTER TABLE orders_medication.stock_movement DROP CONSTRAINT stock_movement_kind_check;
ALTER TABLE orders_medication.stock_movement DROP CONSTRAINT stock_movement_sign;
ALTER TABLE orders_medication.stock_movement ADD CONSTRAINT stock_movement_kind_check CHECK (kind IN ('receipt', 'dispense', 'return'));
ALTER TABLE orders_medication.stock_movement ADD CONSTRAINT stock_movement_sign CHECK ((kind IN ('receipt', 'return') AND quantity > 0) OR (kind = 'dispense' AND quantity < 0));
-- one return per lot and reference, as for dispenses
CREATE UNIQUE INDEX stock_movement_return_once ON orders_medication.stock_movement (tenant_id, lot_id, reference) WHERE kind = 'return';
