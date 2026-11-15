-- G1 module 7 Referral & Care Coordination (D1310-D1314). External physician directory (clinic authored, never seeded), outbound referral with the
-- blueprint closed loop (created -> sent -> accepted -> seen -> counter-referred -> closed), counter-referral text back to the sending facility.
-- Referral/counter-referral wording is clinician-authored free text; the platform supplies NO letter template or clinical wording.
CREATE TABLE outpatient_clinical.external_physician (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    display_name varchar(200) NOT NULL CHECK (btrim(display_name) <> ''),
    specialty    varchar(120),
    organisation varchar(200),
    phone        varchar(60),
    email        varchar(200),
    active       boolean      NOT NULL DEFAULT true,
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX external_physician_name_idx ON outpatient_clinical.external_physician (tenant_id, lower(display_name), id);
CREATE TABLE outpatient_clinical.referral (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    sending_facility_id varchar(64) NOT NULL,
    patient_id    varchar(120) NOT NULL,
    external_physician_id varchar(120),
    destination_facility_name varchar(200),
    care_level    varchar(10) CHECK (care_level IS NULL OR care_level IN ('primary', 'secondary', 'tertiary')),
    reason_text   varchar(2000) NOT NULL CHECK (btrim(reason_text) <> ''),
    transport_required boolean NOT NULL DEFAULT false,
    transport_details varchar(1000),
    status        varchar(16)  NOT NULL CHECK (status IN ('created', 'sent', 'accepted', 'seen', 'counter_referred', 'closed')),
    counter_summary varchar(4000),
    counter_by    varchar(120),
    counter_at    timestamptz,
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, external_physician_id) REFERENCES outpatient_clinical.external_physician (tenant_id, id),
    CHECK (external_physician_id IS NOT NULL OR destination_facility_name IS NOT NULL),
    CHECK ((status IN ('counter_referred', 'closed')) = (counter_summary IS NOT NULL))
);
CREATE INDEX referral_page_idx ON outpatient_clinical.referral (tenant_id, created_at DESC, id DESC);
CREATE INDEX referral_patient_idx ON outpatient_clinical.referral (tenant_id, patient_id, created_at DESC);
CREATE INDEX referral_open_idx ON outpatient_clinical.referral (tenant_id, status, created_at, id) WHERE status <> 'closed';
CREATE TABLE outpatient_clinical.referral_event (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    referral_id  varchar(120) NOT NULL,
    seq          integer      NOT NULL,
    from_status  varchar(16),
    to_status    varchar(16)  NOT NULL,
    actor_id     varchar(120) NOT NULL,
    at           timestamptz  NOT NULL,
    note         varchar(500),
    PRIMARY KEY (tenant_id, referral_id, seq),
    FOREIGN KEY (tenant_id, referral_id) REFERENCES outpatient_clinical.referral (tenant_id, id)
);
SELECT platform.enable_tenant_rls('outpatient_clinical.external_physician');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral');
SELECT platform.enable_tenant_rls('outpatient_clinical.referral_event');
GRANT SELECT, INSERT, UPDATE ON outpatient_clinical.external_physician, outpatient_clinical.referral TO opes_app;   -- never deleted
GRANT SELECT, INSERT ON outpatient_clinical.referral_event TO opes_app;   -- append-only closed-loop trail
