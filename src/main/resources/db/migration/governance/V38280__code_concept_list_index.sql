-- Module 90: tenant-first list-order index on governance.code_concept (TenantListIndexTest); the table is keyed by (code_system_id, code), not id.
CREATE INDEX IF NOT EXISTS code_concept_created_idx ON governance.code_concept (tenant_id, created_at DESC, code_system_id, code);
