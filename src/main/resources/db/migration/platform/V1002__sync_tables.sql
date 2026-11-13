-- Offline sync store (server side of the sync protocol; see docs/SYNC_PROTOCOL.md)
CREATE TABLE platform.sync_records (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id varchar(64),
    entity      varchar(80)  NOT NULL,
    record_id   varchar(120) NOT NULL,
    version     bigint       NOT NULL,
    payload     jsonb        NOT NULL,
    deleted     boolean      NOT NULL DEFAULT false,
    server_seq  bigint GENERATED ALWAYS AS IDENTITY,
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, entity, record_id)
);
CREATE INDEX sync_records_seq_idx ON platform.sync_records (tenant_id, server_seq);

CREATE TABLE platform.sync_ops (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    op_id      varchar(128) NOT NULL,
    result     jsonb        NOT NULL,
    created_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, op_id)
);

CREATE TABLE platform.sync_review_queue (
    review_id      uuid         PRIMARY KEY,
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id    varchar(64),
    entity         varchar(80)  NOT NULL,
    record_id      varchar(120) NOT NULL,
    client_version bigint       NOT NULL,
    server_version bigint       NOT NULL,
    payload        jsonb        NOT NULL,
    reason         varchar(200) NOT NULL,
    status         varchar(20)  NOT NULL DEFAULT 'pending',
    created_at     timestamptz  NOT NULL DEFAULT now()
);

SELECT platform.enable_tenant_rls('platform.sync_records');
SELECT platform.enable_tenant_rls('platform.sync_ops');
SELECT platform.enable_tenant_rls('platform.sync_review_queue');

GRANT SELECT, INSERT, UPDATE ON platform.sync_records TO opes_app;
GRANT SELECT, INSERT ON platform.sync_ops TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.sync_review_queue TO opes_app;
