-- Patient portal inbox: secure messages between a patient (portal account, role patient) and the clinic. The existing secure_comms threads are staff-to-staff
-- only, so patient messages get their own table. A message belongs to the facility where the patient is registered (clinic inbox is facility-scoped). Messages are never edited or deleted; only read_at is set once (UPDATE limited to that column).
CREATE TABLE patient_engagement.portal_message (
    tenant_id     varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120)  NOT NULL,
    facility_id   varchar(64),                       -- the patient's registration facility; the clinic inbox is facility-scoped
    patient_id    varchar(120)  NOT NULL,
    direction     varchar(20)   NOT NULL CHECK (direction IN ('patient_to_clinic', 'clinic_to_patient')),
    subject       varchar(200)  NOT NULL CHECK (btrim(subject) <> ''),
    body          varchar(4000) NOT NULL CHECK (btrim(body) <> ''),
    in_reply_to   varchar(120),
    sender_actor  varchar(120)  NOT NULL,
    sent_at       timestamptz   NOT NULL,
    read_at       timestamptz,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, in_reply_to) REFERENCES patient_engagement.portal_message (tenant_id, id)
);
CREATE INDEX portal_message_patient_idx ON patient_engagement.portal_message (tenant_id, patient_id, sent_at DESC, id DESC);
CREATE INDEX portal_message_inbox_idx ON patient_engagement.portal_message (tenant_id, direction, facility_id, sent_at DESC, id DESC);
SELECT platform.enable_tenant_rls('patient_engagement.portal_message');
GRANT SELECT, INSERT ON patient_engagement.portal_message TO opes_app;
GRANT UPDATE (read_at) ON patient_engagement.portal_message TO opes_app;

-- the patient's notification list reads sms_log by patient, newest first
CREATE INDEX IF NOT EXISTS sms_log_patient_page_idx ON patient_engagement.sms_log (tenant_id, patient_id, created_at DESC, id DESC);
