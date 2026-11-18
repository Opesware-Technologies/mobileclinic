-- Tenant-first list indexes for the G1 flow tables (TenantListIndexTest, D581): every tenant table with a list-order column or a patient_id
-- gets an index that starts with tenant_id. Additive only; no data change.
CREATE INDEX visit_type_created_idx ON outpatient_clinical.visit_type (tenant_id, created_at DESC, code DESC);
CREATE INDEX service_point_created_idx ON outpatient_clinical.service_point (tenant_id, created_at DESC, code DESC);
CREATE INDEX appointment_created_idx ON outpatient_clinical.appointment (tenant_id, facility_id, created_at DESC, id DESC);
CREATE INDEX appointment_waitlist_patient_idx ON outpatient_clinical.appointment_waitlist (tenant_id, patient_id, created_at DESC, id DESC);
