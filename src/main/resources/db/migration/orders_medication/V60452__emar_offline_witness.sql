-- Owner decision (2026-11-19): an offline high-alert dose keeps its double check. The second checker types their PIN on the giver's device at the
-- bedside; the server verifies it at sync. witnessed_at = the bedside time of that check; second_check_method distinguishes it.
ALTER TABLE orders_medication.emar_administration ADD COLUMN witnessed_at timestamptz;
ALTER TABLE orders_medication.emar_administration DROP CONSTRAINT emar_administration_second_check_method_check;
ALTER TABLE orders_medication.emar_administration ADD CONSTRAINT emar_administration_second_check_method_check CHECK (second_check_method IN ('witness_pin', 'witness_pin_offline'));
