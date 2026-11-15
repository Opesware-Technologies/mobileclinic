-- Slice 14 (D580-D581): tenant-first index for the per-patient filter of the clinician inbox list (JdbcInboxRepository.list: tenant_id = ? and patient_id = ?
-- ... order by created_at desc, id desc). Found by TenantListIndexTest; every other table of the 56 new modules, desk roles and pricing already has a
-- tenant-first index for its list order and its patient filter. New migration, applied files untouched.
CREATE INDEX IF NOT EXISTS perf_clinician_inbox_task_patient_idx ON outpatient_clinical.clinician_inbox_task (tenant_id, patient_id, created_at DESC, id DESC);
