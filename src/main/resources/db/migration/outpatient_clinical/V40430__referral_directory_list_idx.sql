-- Tenant-first list index for the referral directory (TenantListIndexTest).
CREATE INDEX IF NOT EXISTS referral_directory_tenant_created_idx ON outpatient_clinical.referral_directory (tenant_id, created_at DESC, id DESC);
