-- PRN (as-needed) doses given on demand: a PRN order may have no scheduled task, so the administration row is created when the nurse gives the dose.
-- A high-alert PRN dose still needs the independent second check BEFORE that row exists, so its one-time witness token is bound to the ORDER
-- (and the giver) instead of a task. Exactly one of task_id / order_id is set; existing rows keep their task_id.
ALTER TABLE orders_medication.emar_witness_token
    ALTER COLUMN task_id DROP NOT NULL,
    ADD COLUMN order_id varchar(120),
    ADD CONSTRAINT emar_witness_token_order_fk FOREIGN KEY (tenant_id, order_id) REFERENCES orders_medication.emar_order (tenant_id, id),
    ADD CONSTRAINT emar_witness_token_target CHECK (num_nonnulls(task_id, order_id) = 1);
CREATE INDEX emar_witness_token_order_idx ON orders_medication.emar_witness_token (tenant_id, order_id, created_at DESC) WHERE order_id IS NOT NULL;

-- last given dose per order (PRN minimum interval, "last given" on the rounds screen)
CREATE INDEX emar_admin_order_given_idx ON orders_medication.emar_administration (tenant_id, order_id, administered_at DESC) WHERE status = 'given';
