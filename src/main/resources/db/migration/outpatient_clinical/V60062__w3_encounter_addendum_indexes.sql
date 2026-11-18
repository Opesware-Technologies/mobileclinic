-- W3 (TenantListIndexTest): tenant-first list and per-patient indexes for encounter addenda added in V36500.
CREATE INDEX IF NOT EXISTS encounter_addendum_tenant_created_idx ON outpatient_clinical.encounter_addendum (tenant_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS encounter_addendum_tenant_patient_idx ON outpatient_clinical.encounter_addendum (tenant_id, patient_id, created_at DESC, id DESC);
