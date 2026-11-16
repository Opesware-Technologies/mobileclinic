-- G1 (D1300-D1314): tenant-first list-order indexes required by TenantListIndexTest for the new tables.
CREATE INDEX appointment_created_idx ON outpatient_clinical.appointment (tenant_id, created_at DESC, id DESC);
CREATE INDEX appointment_waitlist_patient_idx ON outpatient_clinical.appointment_waitlist (tenant_id, patient_id, created_at DESC, id DESC);
CREATE INDEX external_physician_created_idx ON outpatient_clinical.external_physician (tenant_id, created_at DESC, id DESC);
CREATE INDEX service_point_created_idx ON outpatient_clinical.service_point (tenant_id, created_at DESC, code DESC);
CREATE INDEX visit_type_created_idx ON outpatient_clinical.visit_type (tenant_id, created_at DESC, code DESC);
