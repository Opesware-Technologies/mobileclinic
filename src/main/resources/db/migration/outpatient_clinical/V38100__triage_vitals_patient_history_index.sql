-- D1571: vitals-history reads one patient's triage vitals newest first with a keyset (recorded_at DESC, id DESC); tenant-first. RLS on triage_vitals is already forced (V3100); encounter is covered by encounter_patient_page_idx (V3390).
CREATE INDEX IF NOT EXISTS triage_vitals_patient_history_idx ON outpatient_clinical.triage_vitals (tenant_id, patient_id, recorded_at DESC, id DESC);
