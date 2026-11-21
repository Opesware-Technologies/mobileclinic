-- "My achievements": per-actor period counts of the caller's own work (read-only port, counts only).
CREATE INDEX IF NOT EXISTS triage_vitals_actor_idx ON outpatient_clinical.triage_vitals (tenant_id, recorded_by, recorded_at);
CREATE INDEX IF NOT EXISTS encounter_actor_idx ON outpatient_clinical.encounter (tenant_id, clinician_actor_id, created_at);
