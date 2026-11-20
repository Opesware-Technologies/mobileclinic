-- TenantListIndexTest: tenant-first patient index for outpatient_clinical.result_acknowledgement (per-patient lookups).
CREATE INDEX IF NOT EXISTS result_ack_patient_idx ON outpatient_clinical.result_acknowledgement (tenant_id, patient_id);
