-- Mobile practitioner (flag api.mobile_practitioner, default OFF): shift handover in SBAR form (Situation, Background, Assessment, Recommendation; WHO Patient
-- Safety Solution 3 "communication during patient hand-overs") and the minimal structured progress note a doctor writes and signs on mobile.
-- Patient name and clinic number are SNAPSHOTS taken at write time (lists show name + second identifier, never a raw id). Never deleted; an acknowledged
-- handover and a signed note are final (trigger).
CREATE TABLE outpatient_clinical.shift_handover (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    facility_id     varchar(64),
    patient_id      varchar(120) NOT NULL,
    patient_name    varchar(200) NOT NULL,
    clinic_number   varchar(64),
    situation       varchar(2000) NOT NULL CHECK (btrim(situation) <> ''),
    background      varchar(2000) NOT NULL CHECK (btrim(background) <> ''),
    assessment      varchar(2000) NOT NULL CHECK (btrim(assessment) <> ''),
    recommendation  varchar(2000) NOT NULL CHECK (btrim(recommendation) <> ''),
    written_by      varchar(120) NOT NULL,
    written_at      timestamptz  NOT NULL,
    acknowledged_by varchar(120),
    acknowledged_at timestamptz,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT handover_ack_complete CHECK ((acknowledged_by IS NULL) = (acknowledged_at IS NULL)),
    CONSTRAINT handover_ack_by_other CHECK (acknowledged_by IS NULL OR acknowledged_by <> written_by),
    CONSTRAINT handover_ack_after_write CHECK (acknowledged_at IS NULL OR acknowledged_at >= written_at)
);
CREATE INDEX shift_handover_list_idx ON outpatient_clinical.shift_handover (tenant_id, facility_id, written_at DESC, id DESC);
CREATE INDEX shift_handover_patient_idx ON outpatient_clinical.shift_handover (tenant_id, patient_id, written_at DESC, id DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.shift_handover');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.shift_handover TO opes_app;

CREATE TABLE outpatient_clinical.progress_note (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    patient_id    varchar(120) NOT NULL,
    patient_name  varchar(200) NOT NULL,
    clinic_number varchar(64),
    template      varchar(20)  NOT NULL CHECK (template IN ('soap', 'ward_round', 'procedure', 'free')),
    subjective    varchar(4000),
    objective     varchar(4000),
    assessment    varchar(4000),
    plan          varchar(4000),
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'signed')),
    author        varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    signed_at     timestamptz,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT progress_note_has_text CHECK (coalesce(btrim(subjective), '') <> '' OR coalesce(btrim(objective), '') <> '' OR coalesce(btrim(assessment), '') <> '' OR coalesce(btrim(plan), '') <> ''),
    CONSTRAINT progress_note_signed_complete CHECK ((status = 'signed') = (signed_at IS NOT NULL))
);
CREATE INDEX progress_note_patient_idx ON outpatient_clinical.progress_note (tenant_id, patient_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.progress_note');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.progress_note TO opes_app;

-- final records: an acknowledged handover and a signed note can never change again
CREATE FUNCTION outpatient_clinical.shift_handover_final() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.acknowledged_at IS NOT NULL THEN RAISE EXCEPTION 'acknowledged handover is final'; END IF;
    RETURN NEW;
END $$;
CREATE FUNCTION outpatient_clinical.progress_note_final() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = 'signed' THEN RAISE EXCEPTION 'signed progress note is final'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER shift_handover_final BEFORE UPDATE ON outpatient_clinical.shift_handover FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.shift_handover_final();
CREATE TRIGGER progress_note_final BEFORE UPDATE ON outpatient_clinical.progress_note FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.progress_note_final();
