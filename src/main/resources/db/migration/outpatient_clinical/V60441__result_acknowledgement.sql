-- Mobile practitioner app: a clinician acknowledges a completed lab result (diagnostics.lab_order) at the version they saw. Append-only: never updated or deleted.
-- A correction raises the order version, so an earlier acknowledgement no longer covers the corrected result. Flag api.mobile_practitioner (default OFF).
CREATE TABLE outpatient_clinical.result_acknowledgement (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    lab_order_id    varchar(120) NOT NULL,
    order_version   bigint       NOT NULL CHECK (order_version >= 1),
    facility_id     varchar(64),
    patient_id      varchar(120) NOT NULL,
    acknowledged_by varchar(120) NOT NULL,
    acknowledged_at timestamptz  NOT NULL,
    note            varchar(1000),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT result_ack_once UNIQUE (tenant_id, lab_order_id, order_version, acknowledged_by)
);
CREATE INDEX result_ack_order_idx ON outpatient_clinical.result_acknowledgement (tenant_id, lab_order_id, acknowledged_at DESC);
SELECT platform.enable_tenant_rls('outpatient_clinical.result_acknowledgement');
GRANT SELECT, INSERT ON outpatient_clinical.result_acknowledgement TO opes_app;
