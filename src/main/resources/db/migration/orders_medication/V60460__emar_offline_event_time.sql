-- C-05 / C-06: offline-originated eMAR writes. administered_at is the CLINICAL EVENT time captured on the device (givenAt / recordedAt);
-- received_at is when the server accepted the write. Device clock skew (server receive time minus the device's own clock at send) is stored and
-- flagged beyond a configurable tolerance. Columns are set while the task is still 'scheduled' (the immutability trigger is unchanged).
ALTER TABLE orders_medication.emar_administration
    ADD COLUMN received_at timestamptz,
    ADD COLUMN recorded_offline boolean NOT NULL DEFAULT false,
    ADD COLUMN device_clock_skew_seconds bigint,
    ADD COLUMN clock_skew_flagged boolean NOT NULL DEFAULT false;

-- C-06: a queued write the server refused that the nurse resolved on the device (documented elsewhere / not given). Never deleted;
-- the staff notification producer tells the facility's supervisors (admin) so the record is reconciled.
CREATE TABLE orders_medication.emar_offline_review (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    task_id         varchar(120),
    facility_id     varchar(64),
    patient_id      varchar(120),
    write_kind      varchar(40)  NOT NULL,
    idempotency_key varchar(200) NOT NULL,
    error_status    int,
    error_detail    varchar(500),
    resolution      varchar(40)  NOT NULL CHECK (resolution IN ('documented_elsewhere', 'not_given', 'entered_in_error', 'other')),
    note            varchar(500),
    event_at        timestamptz,
    reported_by     varchar(120) NOT NULL,
    reported_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT emar_offline_review_note CHECK (resolution <> 'other' OR (note IS NOT NULL AND btrim(note) <> '')),
    UNIQUE (tenant_id, reported_by, idempotency_key)
);
CREATE INDEX emar_offline_review_at_idx ON orders_medication.emar_offline_review (tenant_id, reported_at, id);
CREATE INDEX emar_offline_review_patient_idx ON orders_medication.emar_offline_review (tenant_id, patient_id, reported_at DESC, id DESC);
SELECT platform.enable_tenant_rls('orders_medication.emar_offline_review');
GRANT SELECT, INSERT ON orders_medication.emar_offline_review TO opes_app;
