-- Tenant-first list index for the interop partner endpoints (TenantListIndexTest).
CREATE INDEX interop_partner_endpoint_tenant_created_idx ON research_ctms.interop_partner_endpoint (tenant_id, created_at DESC, id DESC);
