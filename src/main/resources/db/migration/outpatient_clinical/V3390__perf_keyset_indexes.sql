-- D300 (9B DB performance): keyset pages order by (created_at DESC, id DESC) per tenant; the existing indexes ended in status/due_date/encounter_date or lacked the id tie-break.
CREATE INDEX IF NOT EXISTS preconsult_waiting_page_idx ON outpatient_clinical.preconsult (tenant_id, created_at DESC, id DESC) WHERE status = 'waiting';
CREATE INDEX IF NOT EXISTS encounter_patient_page_idx ON outpatient_clinical.encounter (tenant_id, patient_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS follow_up_page_idx ON outpatient_clinical.follow_up (tenant_id, created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS follow_up_status_page_idx ON outpatient_clinical.follow_up (tenant_id, status, created_at DESC, id DESC);
