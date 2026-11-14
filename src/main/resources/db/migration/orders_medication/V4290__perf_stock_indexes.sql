-- D300 (9B DB performance): the FEFO page orders by (expiry_date, id) and the name page by (lower(name), id); the existing index had neither the id tie-break nor the name order.
CREATE INDEX IF NOT EXISTS stock_lot_fefo_page_idx ON orders_medication.stock_lot (tenant_id, expiry_date, id);
CREATE INDEX IF NOT EXISTS stock_lot_name_page_idx ON orders_medication.stock_lot (tenant_id, lower(name), id);
