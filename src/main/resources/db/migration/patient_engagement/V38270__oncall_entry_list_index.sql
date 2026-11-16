-- Module 74: on-call list is ordered by starts_at DESC, id DESC; tenant-first keyset index (TenantListIndexTest).
CREATE INDEX IF NOT EXISTS oncall_entry_list_idx ON patient_engagement.oncall_entry (tenant_id, starts_at DESC, id DESC);
