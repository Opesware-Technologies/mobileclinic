-- S-06/S-07 (mobile audit wave): per-phone quotas need a stable payer identity without storing the number: payer_hash = sha256('payer|tenant|msisdn').
-- Indexes back the checks done when a collection starts: the pending collection of an invoice (one at a time), and the rolling 24-hour counts per
-- requesting account and per payer phone. Rows created before this migration have no payer_hash (they simply do not count towards the phone quota).
ALTER TABLE revenue_cycle.payment_collection ADD COLUMN payer_hash varchar(64);
CREATE INDEX payment_collection_invoice_pending_idx ON revenue_cycle.payment_collection (tenant_id, invoice_id) WHERE status = 'pending';
CREATE INDEX payment_collection_requester_idx ON revenue_cycle.payment_collection (tenant_id, requested_by, requested_at DESC);
CREATE INDEX payment_collection_payer_idx ON revenue_cycle.payment_collection (tenant_id, payer_hash, requested_at DESC) WHERE payer_hash IS NOT NULL;
