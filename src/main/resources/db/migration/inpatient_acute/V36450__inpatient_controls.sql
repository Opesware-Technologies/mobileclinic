-- W3 (D1062-D1068): inpatient bed controls. Every table: tenant_id first, forced RLS. Nothing clinical or operational is seeded: no ward, bed, capacity or census exists until the clinic enters it.

-- Signed ward and bed census (D1063): the server snapshots the facility's wards (capacity) and bed labels at the moment a named person signs; admission is refused while no signed census exists or it no longer matches.
CREATE TABLE inpatient_acute.census_signoff (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(64)  NOT NULL,
    facility_id     varchar(64)  NOT NULL,
    reference       varchar(300) NOT NULL CHECK (btrim(reference) <> ''),
    snapshot        jsonb        NOT NULL,
    snapshot_hash   varchar(64)  NOT NULL,
    signed_by_actor varchar(120) NOT NULL,
    signed_at       timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX census_signoff_idx ON inpatient_acute.census_signoff (tenant_id, facility_id, signed_at DESC);

-- A transfer keeps the SAME admission (D1065): this is its linked history.
CREATE TABLE inpatient_acute.bed_transfer (
    tenant_id             varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                    varchar(64)  NOT NULL,
    admission_id          varchar(120) NOT NULL,
    facility_id           varchar(64),
    from_ward_id          varchar(120) NOT NULL,
    from_bed_id           varchar(120) NOT NULL,
    to_ward_id            varchar(120) NOT NULL,
    to_bed_id             varchar(120) NOT NULL,
    reason                varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    transferred_by_actor  varchar(120) NOT NULL,
    transferred_at        timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, admission_id) REFERENCES inpatient_acute.admission (tenant_id, id)
);
CREATE INDEX bed_transfer_adm_idx ON inpatient_acute.bed_transfer (tenant_id, admission_id, transferred_at);

-- Temporary reservation (D1066): ALWAYS has an expiry; expiry, cancellation and use are recorded.
CREATE TABLE inpatient_acute.bed_reservation (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(64)  NOT NULL,
    facility_id        varchar(64),
    bed_id             varchar(120) NOT NULL,
    patient_id         varchar(120) NOT NULL,
    reason             varchar(500),
    reserved_by_actor  varchar(120) NOT NULL,
    reserved_at        timestamptz  NOT NULL,
    expires_at         timestamptz  NOT NULL,
    status             varchar(10)  NOT NULL CHECK (status IN ('active', 'consumed', 'expired', 'cancelled')),
    closed_at          timestamptz,
    closed_by_actor    varchar(120),
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, bed_id) REFERENCES inpatient_acute.bed (tenant_id, id),
    CHECK (expires_at > reserved_at),
    CHECK ((status = 'active') = (closed_at IS NULL))
);
CREATE UNIQUE INDEX bed_reservation_active_uq ON inpatient_acute.bed_reservation (tenant_id, bed_id) WHERE status = 'active';
CREATE INDEX bed_reservation_expiry_idx ON inpatient_acute.bed_reservation (tenant_id, expires_at) WHERE status = 'active';

-- Structured, signed discharge summary (D1067).
CREATE TABLE inpatient_acute.discharge_summary (
    tenant_id                 varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    admission_id              varchar(120) NOT NULL,
    facility_id               varchar(64),
    diagnosis                 text         NOT NULL CHECK (btrim(diagnosis) <> ''),
    course                    text         NOT NULL CHECK (btrim(course) <> ''),
    medication_reconciliation text         NOT NULL CHECK (btrim(medication_reconciliation) <> ''),
    procedures                text         NOT NULL CHECK (btrim(procedures) <> ''),
    condition                 text         NOT NULL CHECK (btrim(condition) <> ''),
    follow_up                 text         NOT NULL CHECK (btrim(follow_up) <> ''),
    referrals                 text         NOT NULL CHECK (btrim(referrals) <> ''),
    alerts                    text         NOT NULL CHECK (btrim(alerts) <> ''),
    signed_by_actor           varchar(120) NOT NULL,
    signed_at                 timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, admission_id),
    FOREIGN KEY (tenant_id, admission_id) REFERENCES inpatient_acute.admission (tenant_id, id)
);

-- Facility policy (owner baseline item 11): how many ACTIVE admissions one patient may hold at once. Absent row = 1. Historical readmissions are always allowed; there is no lifetime limit.
CREATE TABLE inpatient_acute.admission_policy (
    tenant_id   varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64) NOT NULL,
    max_active_per_patient integer NOT NULL CHECK (max_active_per_patient >= 1),
    set_by      varchar(120) NOT NULL,
    set_at      timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, facility_id)
);
SELECT platform.enable_tenant_rls('inpatient_acute.admission_policy');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.admission_policy TO opes_app;
SELECT platform.enable_tenant_rls('inpatient_acute.census_signoff');
SELECT platform.enable_tenant_rls('inpatient_acute.bed_transfer');
SELECT platform.enable_tenant_rls('inpatient_acute.bed_reservation');
SELECT platform.enable_tenant_rls('inpatient_acute.discharge_summary');
GRANT SELECT, INSERT ON inpatient_acute.census_signoff TO opes_app;          -- append-only: a new signature supersedes, nothing is edited
GRANT SELECT, INSERT ON inpatient_acute.bed_transfer TO opes_app;            -- append-only history
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.bed_reservation TO opes_app; -- status changes only (expiry, cancellation, use)
GRANT SELECT, INSERT ON inpatient_acute.discharge_summary TO opes_app;       -- signed: never edited
