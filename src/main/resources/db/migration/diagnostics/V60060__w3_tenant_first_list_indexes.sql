-- W3 (TenantListIndexTest): tenant-first list index for the clinic lab reference-data table added in V36410.
CREATE INDEX IF NOT EXISTS lab_test_reference_tenant_created_idx ON diagnostics.lab_test_reference (tenant_id, created_at DESC, id DESC);
