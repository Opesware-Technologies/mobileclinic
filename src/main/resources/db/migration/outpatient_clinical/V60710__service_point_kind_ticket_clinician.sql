-- Queue routing by what a stop is for, not by its display name: a service point carries a kind (NULL = not classified yet, the
-- behaviour before), and a ticket routed to a consultation room may name the clinician who will see the patient.
ALTER TABLE outpatient_clinical.service_point
    ADD COLUMN IF NOT EXISTS kind varchar(20)
        CHECK (kind IS NULL OR kind IN ('registration', 'triage', 'consultation', 'nursing', 'laboratory', 'imaging', 'pharmacy', 'cashier', 'procedure', 'other'));
ALTER TABLE outpatient_clinical.queue_ticket
    ADD COLUMN IF NOT EXISTS assigned_clinician_id varchar(120) CHECK (assigned_clinician_id IS NULL OR btrim(assigned_clinician_id) <> '');
CREATE INDEX IF NOT EXISTS queue_ticket_clinician_idx ON outpatient_clinical.queue_ticket (tenant_id, assigned_clinician_id, status, checked_in_at)
    WHERE assigned_clinician_id IS NOT NULL;
