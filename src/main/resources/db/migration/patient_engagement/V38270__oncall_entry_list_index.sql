-- Module 74: tenant-first keyset index on the list-order column (TenantListIndexTest): (tenant_id, recorded_at DESC, id DESC).
CREATE INDEX IF NOT EXISTS oncall_entry_recorded_idx ON patient_engagement.oncall_entry (tenant_id, recorded_at DESC, id DESC);
