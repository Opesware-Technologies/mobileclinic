-- Sync recovery: operations the server REJECTED (sync_ops stores no payload), kept as received so an admin can retry once or discard.
-- Additive only. Forced RLS, tenant-first indexes, no DELETE grant (rows are only ever moved pending -> retried|discarded).
CREATE TABLE platform.sync_rejected_op (
    rejected_id  uuid         PRIMARY KEY,
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    op_id        varchar(128) NOT NULL,
    device_id    varchar(128),
    facility_id  varchar(64),
    entity       varchar(80)  NOT NULL,
    record_id    varchar(120) NOT NULL,
    base_version bigint       NOT NULL,
    action       varchar(20)  NOT NULL,
    payload      jsonb        NOT NULL,
    reason       varchar(300) NOT NULL,
    status       varchar(20)  NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'retried', 'discarded')),
    created_at   timestamptz  NOT NULL DEFAULT now(),
    handled_by   varchar(120),
    handled_at   timestamptz,
    handled_note varchar(500),
    retry_status varchar(20),
    retry_version bigint,
    retry_detail varchar(300),
    UNIQUE (tenant_id, op_id)
);
CREATE INDEX sync_rejected_op_page_idx ON platform.sync_rejected_op (tenant_id, created_at, rejected_id);
CREATE INDEX sync_rejected_op_status_idx ON platform.sync_rejected_op (tenant_id, status, created_at, rejected_id);
CREATE INDEX sync_rejected_op_device_idx ON platform.sync_rejected_op (tenant_id, device_id, created_at, rejected_id);

SELECT platform.enable_tenant_rls('platform.sync_rejected_op');
GRANT SELECT, INSERT, UPDATE ON platform.sync_rejected_op TO opes_app;

-- Which device and facility pushed an operation (nullable: older rows and clients that send no X-Device-Id).
ALTER TABLE platform.sync_ops ADD COLUMN IF NOT EXISTS device_id varchar(128);
ALTER TABLE platform.sync_ops ADD COLUMN IF NOT EXISTS facility_id varchar(64);
CREATE INDEX IF NOT EXISTS sync_ops_device_idx ON platform.sync_ops (tenant_id, device_id, created_at, op_id);
