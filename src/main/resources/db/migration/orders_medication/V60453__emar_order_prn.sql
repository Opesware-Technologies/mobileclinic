-- PRN (as-needed) flag and the prescriber's minimum interval between doses, as written on the order. No default interval is invented:
-- prn_min_interval_minutes is NULL unless the prescriber set it.
ALTER TABLE orders_medication.emar_order
    ADD COLUMN prn boolean NOT NULL DEFAULT false,
    ADD COLUMN prn_min_interval_minutes int CHECK (prn_min_interval_minutes IS NULL OR prn_min_interval_minutes BETWEEN 1 AND 10080),
    ADD CONSTRAINT emar_order_prn_interval CHECK (prn OR prn_min_interval_minutes IS NULL);
