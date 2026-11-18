-- Tenant-first list index for gateway nodes (TenantListIndexTest: every tenant table listed by time has one).
CREATE INDEX gateway_node_created_idx ON patient_access.gateway_node (tenant_id, created_at DESC, id DESC);
