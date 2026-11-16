-- Module 7: typed referral objects. Modelled on HL7 FHIR R4 (4.0.1) ServiceRequest: status (draft|active|on-hold|revoked|completed|entered-in-error|unknown), intent
-- (proposal|plan|directive|order|original-order|reflex-order|filler-order|instance-order|option), priority (routine|urgent|asap|stat). The accept/decline/cancel/complete workflow is kept in
-- workflow_status and mapped to the FHIR status (requested/accepted -> active, declined/cancelled -> revoked, completed -> completed). Referrals are never deleted; a closed referral is final.
CREATE TABLE outpatient_clinical.referral_directory (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id         varchar(120) NOT NULL,
    name       varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    specialty  varchar(120),
    phone      varchar(60),
    email      varchar(200),
    address    varchar(300),
    active     boolean      NOT NULL DEFAULT true,
    created_by varchar(120) NOT NULL,
    created_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX referral_directory_list_idx ON outpatient_clinical.referral_directory (tenant_id, name, id);
CREATE TABLE outpatient_clinical.referral (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    facility_id     varchar(64),
    patient_id      varchar(120) NOT NULL,
    fhir_status     varchar(20)  NOT NULL CHECK (fhir_status IN ('draft', 'active', 'on-hold', 'revoked', 'completed', 'entered-in-error', 'unknown')),
    intent          varchar(20)  NOT NULL CHECK (intent IN ('proposal', 'plan', 'directive', 'order', 'original-order', 'reflex-order', 'filler-order', 'instance-order', 'option')),
    priority        varchar(10)  NOT NULL CHECK (priority IN ('routine', 'urgent', 'asap', 'stat')),
    workflow_status varchar(10)  NOT NULL CHECK (workflow_status IN ('requested', 'accepted', 'declined', 'cancelled', 'completed')),
    reason          varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    directory_id    varchar(120),
    recipient_name  varchar(200),
    requested_by    varchar(120) NOT NULL,
    decision_reason varchar(500),
    decided_by      varchar(120),
    decided_at      timestamptz,
    version         bigint       NOT NULL,
    created_at      timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, directory_id) REFERENCES outpatient_clinical.referral_directory (tenant_id, id),
    CONSTRAINT referral_recipient CHECK (directory_id IS NOT NULL OR recipient_name IS NOT NULL),
    CONSTRAINT referral_reason_needed CHECK (workflow_status NOT IN ('declined', 'cancelled') OR length(btrim(coalesce(decision_reason, ''))) > 0)
);
CREATE INDEX referral_patient_idx ON outpatient_clinical.referral (tenant_id, patient_id, created_at DESC, id);
CREATE INDEX referral_list_idx ON outpatient_clinical.referral (tenant_id, workflow_status, created_at DESC, id);
CREATE FUNCTION outpatient_clinical.referral_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'referrals are never deleted' USING ERRCODE = '23514'; END IF;
    IF OLD.workflow_status IN ('declined', 'cancelled', 'completed') THEN RAISE EXCEPTION 'a closed referral is final' USING ERRCODE = '23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER referral_guard BEFORE UPDATE OR DELETE ON outpatient_clinical.referral FOR EACH ROW EXECUTE FUNCTION outpatient_clinical.referral_guard();
SELECT platform.enable_tenant_rls('outpatient_clinical.referral_directory');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.referral_directory TO opes_app;
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.referral TO opes_app;
