-- W3 (TenantListIndexTest): tenant-first per-patient index for bed reservations added in V36450.
CREATE INDEX IF NOT EXISTS bed_reservation_tenant_patient_idx ON inpatient_acute.bed_reservation (tenant_id, patient_id, reserved_at DESC, id DESC);
