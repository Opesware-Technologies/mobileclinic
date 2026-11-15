-- D300 (9B DB performance): invoice and payment pages order by (issued_at|paid_at DESC, id DESC); add the unfiltered tenant page and the id tie-break.
CREATE INDEX IF NOT EXISTS invoice_page_idx ON revenue_cycle.invoice (tenant_id, issued_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS invoice_status_page_idx ON revenue_cycle.invoice (tenant_id, status, issued_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS invoice_patient_page_idx ON revenue_cycle.invoice (tenant_id, patient_id, issued_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS payment_page_idx ON revenue_cycle.payment (tenant_id, paid_at DESC, id DESC);
