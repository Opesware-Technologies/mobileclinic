-- G2 module 48 (BUILDING, no TypeScript): a patient's opt-out of a contact channel. Rows are never deleted: revoking an opt-out sets revoked_at (UPDATE allowed, DELETE not granted).
-- One active opt-out per (patient, channel). Honouring an opt-out at dispatch is a dispatch refusal only; no legal wording or retention period is invented here.
CREATE TABLE patient_engagement.contact_optout (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64),
    patient_id   varchar(120) NOT NULL CHECK (btrim(patient_id) <> ''),
    channel      varchar(15)  NOT NULL CHECK (channel IN ('sms', 'whatsapp', 'email', 'push', 'voice_ivr')),
    reason       varchar(300),
    recorded_by  varchar(120) NOT NULL,
    opted_out_at timestamptz  NOT NULL,
    revoked_by   varchar(120),
    revoked_at   timestamptz,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT contact_optout_revoke_consistent CHECK ((revoked_by IS NULL) = (revoked_at IS NULL))
);
CREATE UNIQUE INDEX contact_optout_active_uq ON patient_engagement.contact_optout (tenant_id, patient_id, channel) WHERE revoked_at IS NULL;
CREATE INDEX contact_optout_list_idx ON patient_engagement.contact_optout (tenant_id, opted_out_at DESC, id DESC);
SELECT platform.enable_tenant_rls('patient_engagement.contact_optout');
GRANT SELECT, INSERT, UPDATE ON patient_engagement.contact_optout TO opes_app;
