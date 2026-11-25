-- "My achievements": per-actor period counts of the caller's own work (read-only port, counts only).
CREATE INDEX IF NOT EXISTS emar_administration_actor_idx ON orders_medication.emar_administration (tenant_id, administered_by, administered_at) WHERE administered_by IS NOT NULL;
CREATE INDEX IF NOT EXISTS rx_dispensing_actor_idx ON orders_medication.rx_dispensing (tenant_id, actor, occurred_at);
