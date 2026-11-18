-- Tenant-first list index for the staff credential register (TenantListIndexTest: every tenant table listed by time has one).
CREATE INDEX staff_credential_created_idx ON workforce.staff_credential (tenant_id, created_at DESC, id DESC);
