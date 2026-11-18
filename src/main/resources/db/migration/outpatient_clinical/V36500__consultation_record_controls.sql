-- W3 (D1069-D1074): consultation record controls. Every table: tenant_id first, forced RLS, insert-only (the clinical record is never edited).

-- A recorded consultation note is SIGNED by the authenticated clinician (D1069). The encounter itself has been insert-only since V3100; this stores who signed and when under the gate.
CREATE TABLE outpatient_clinical.encounter_signature (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    encounter_id    varchar(120) NOT NULL,
    facility_id     varchar(64),
    signed_by_actor varchar(120) NOT NULL,
    signer_role     varchar(30)  NOT NULL,
    signed_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, encounter_id),
    FOREIGN KEY (tenant_id, encounter_id) REFERENCES outpatient_clinical.encounter (tenant_id, id)
);

-- Addenda and corrections (D1070): new, timestamped, attributable rows with a reason and a link to the original; the original is never touched.
CREATE TABLE outpatient_clinical.encounter_addendum (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(64)  NOT NULL,
    encounter_id   varchar(120) NOT NULL,
    facility_id    varchar(64),
    patient_id     varchar(120) NOT NULL,
    seq            integer      NOT NULL CHECK (seq >= 1),
    kind           varchar(12)  NOT NULL CHECK (kind IN ('addendum', 'correction')),
    reason         varchar(1000) NOT NULL CHECK (btrim(reason) <> ''),
    body           text         NOT NULL CHECK (btrim(body) <> ''),
    corrects_field varchar(80),
    author_actor   varchar(120) NOT NULL,
    author_role    varchar(30)  NOT NULL,
    created_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, encounter_id) REFERENCES outpatient_clinical.encounter (tenant_id, id),
    CHECK (kind = 'correction' OR corrects_field IS NULL)
);
CREATE UNIQUE INDEX encounter_addendum_seq_uq ON outpatient_clinical.encounter_addendum (tenant_id, encounter_id, seq);

-- Who viewed, added or corrected which clinical record, when (D1073). Insert-only; written in the same transaction as the access.
CREATE TABLE outpatient_clinical.record_access_log (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(64)  NOT NULL,
    occurred_at timestamptz  NOT NULL,
    actor       varchar(120) NOT NULL,
    actor_roles varchar(200) NOT NULL,
    facility_id varchar(64),
    patient_id  varchar(120) NOT NULL,
    record_type varchar(30)  NOT NULL CHECK (record_type IN ('encounter', 'encounter_list', 'encounter_addendum', 'fhir_bundle')),
    record_id   varchar(120),
    action      varchar(10)  NOT NULL CHECK (action IN ('view', 'add', 'correct')),
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX record_access_log_patient_idx ON outpatient_clinical.record_access_log (tenant_id, patient_id, occurred_at DESC, id DESC);
CREATE INDEX record_access_log_time_idx ON outpatient_clinical.record_access_log (tenant_id, occurred_at DESC, id DESC);

SELECT platform.enable_tenant_rls('outpatient_clinical.encounter_signature');
SELECT platform.enable_tenant_rls('outpatient_clinical.encounter_addendum');
SELECT platform.enable_tenant_rls('outpatient_clinical.record_access_log');
GRANT SELECT, INSERT ON outpatient_clinical.encounter_signature TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.encounter_addendum TO opes_app;
GRANT SELECT, INSERT ON outpatient_clinical.record_access_log TO opes_app;
