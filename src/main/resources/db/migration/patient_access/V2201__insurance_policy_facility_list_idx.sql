-- Facility-wide policy list: tenant-first keyset index (tenant_id, facility_id, created_at DESC, id DESC).
CREATE INDEX insurance_policy_facility_list_idx ON patient_access.insurance_policy (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX insurance_policy_tenant_list_idx ON patient_access.insurance_policy (tenant_id, created_at DESC, id DESC);
