-- D300 (9B DB performance): the outbox is read per tenant in (occurred_at, event_id) order (webhook feed, event-type cursor readers, relay of unpublished rows).
-- outbox_unpublished_idx (occurred_at) has no tenant_id, so RLS filtered other tenants' rows after the scan; the cursor reads had NO usable index and scanned the whole table.
CREATE INDEX IF NOT EXISTS outbox_tenant_feed_idx ON platform.outbox_events (tenant_id, occurred_at, event_id);
CREATE INDEX IF NOT EXISTS outbox_tenant_type_feed_idx ON platform.outbox_events (tenant_id, event_type, occurred_at, event_id);
CREATE INDEX IF NOT EXISTS outbox_tenant_unpublished_idx ON platform.outbox_events (tenant_id, occurred_at) WHERE published_at IS NULL;
-- webhook pick-up orders due rows by (next_attempt_at, id)
CREATE INDEX IF NOT EXISTS webhook_deliveries_due_page_idx ON platform.webhook_deliveries (tenant_id, next_attempt_at, id) WHERE status IN ('pending', 'retrying');
