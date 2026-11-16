-- Tenant-first list index for the high-alert drug list (TenantListIndexTest).
CREATE INDEX IF NOT EXISTS emar_high_alert_tenant_created_idx ON orders_medication.emar_high_alert (tenant_id, created_at DESC);
