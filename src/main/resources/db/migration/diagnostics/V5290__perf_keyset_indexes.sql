-- D300 (9B DB performance): lab order pages order by (requested_at DESC, id DESC); add the id tie-break and the unfiltered tenant page.
CREATE INDEX IF NOT EXISTS lab_order_page_idx ON diagnostics.lab_order (tenant_id, requested_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS lab_order_status_page_idx ON diagnostics.lab_order (tenant_id, status, requested_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS lab_order_patient_page_idx ON diagnostics.lab_order (tenant_id, patient_id, requested_at DESC, id DESC);
