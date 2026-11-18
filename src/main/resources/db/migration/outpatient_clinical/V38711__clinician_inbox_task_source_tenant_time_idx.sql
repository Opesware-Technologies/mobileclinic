-- Tenant-first time index for the inbox rule source map (TenantListIndexTest; never by growing LEGACY).
CREATE INDEX clinician_inbox_task_source_tenant_time_idx ON outpatient_clinical.clinician_inbox_task_source (tenant_id, created_at DESC, source_id DESC);
