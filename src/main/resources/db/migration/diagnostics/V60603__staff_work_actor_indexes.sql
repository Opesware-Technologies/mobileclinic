-- "My achievements": per-actor period counts of the caller's own work (read-only port, counts only).
CREATE INDEX IF NOT EXISTS lab_order_requester_idx ON diagnostics.lab_order (tenant_id, requested_by_actor, requested_at);
CREATE INDEX IF NOT EXISTS lab_order_verifier_idx ON diagnostics.lab_order (tenant_id, verified_by_actor, completed_at) WHERE verified_by_actor IS NOT NULL;
