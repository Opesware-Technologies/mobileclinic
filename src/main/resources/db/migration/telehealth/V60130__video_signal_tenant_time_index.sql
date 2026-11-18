-- Tenant-first time index for telehealth.video_signal (TenantListIndexTest): supports age-based purge and audit scans by tenant.
CREATE INDEX video_signal_tenant_created ON telehealth.video_signal (tenant_id, created_at DESC, seq DESC);
