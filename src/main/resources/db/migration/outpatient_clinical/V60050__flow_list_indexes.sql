-- Tenant-first list indexes on the creation-time order column (TenantListIndexTest).
CREATE INDEX IF NOT EXISTS appointment_created_idx ON outpatient_clinical.appointment (tenant_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS appointment_waitlist_patient_idx ON outpatient_clinical.appointment_waitlist (tenant_id, patient_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS service_point_created_idx ON outpatient_clinical.service_point (tenant_id, created_at DESC, code DESC);
CREATE INDEX IF NOT EXISTS visit_type_created_idx ON outpatient_clinical.visit_type (tenant_id, created_at DESC, code DESC);
