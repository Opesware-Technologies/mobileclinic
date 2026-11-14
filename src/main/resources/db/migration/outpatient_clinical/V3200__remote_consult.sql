-- outpatient_clinical: remote (tele) consultation requests.
-- Source: TypeScript RemoteConsultRequest (src/types/index.ts), OfflineSqlEngine.createRemoteConsultRequest / updateRemoteConsultStatus.
-- Status vocabulary is exactly the TypeScript one; any status may follow any other (the TypeScript engine does not restrict transitions; see D80).
CREATE TABLE outpatient_clinical.remote_consult (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    facility_id          varchar(64),
    patient_id           varchar(120) NOT NULL,
    patient_name         varchar(200) NOT NULL,
    clinic_number        varchar(40),
    requesting_clinician varchar(200) NOT NULL,
    consultant_name      varchar(200),
    priority             varchar(10)  NOT NULL CHECK (priority IN ('routine', 'urgent', 'emergency')),
    status               varchar(10)  NOT NULL CHECK (status IN ('queued', 'active', 'completed', 'canceled')),
    reason               varchar(600) NOT NULL CHECK (btrim(reason) <> ''),
    meeting_url          varchar(500),
    consultation_type    varchar(10)  CHECK (consultation_type IN ('video', 'audio')),
    duration_minutes     integer      CHECK (duration_minutes IS NULL OR duration_minutes > 0),
    consultation_notes   varchar(4000),
    follow_up_id         varchar(120),                                -- set when the request was escalated from a follow-up
    requested_at         timestamptz  NOT NULL,
    completed_at         timestamptz,
    created_by           varchar(120) NOT NULL,
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX remote_consult_status_idx  ON outpatient_clinical.remote_consult (tenant_id, status, requested_at DESC);
CREATE INDEX remote_consult_patient_idx ON outpatient_clinical.remote_consult (tenant_id, patient_id, requested_at DESC);

SELECT platform.enable_tenant_rls('outpatient_clinical.remote_consult');
-- no DELETE: a request is canceled, never removed
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.remote_consult TO opes_app;
