-- "My achievements": per-actor period counts of the caller's own work (read-only port, counts only).
CREATE INDEX IF NOT EXISTS payment_recorder_idx ON revenue_cycle.payment (tenant_id, recorded_by_actor, paid_at);
