-- Staff notification producers: one entry per (recipient, source event) via dedupe_key, and a per-source read position for the background producer.
ALTER TABLE platform.staff_notification ADD COLUMN dedupe_key varchar(200);
CREATE UNIQUE INDEX staff_notification_dedupe ON platform.staff_notification (tenant_id, recipient_actor, dedupe_key) WHERE dedupe_key IS NOT NULL;
CREATE TABLE platform.staff_notification_cursor (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    source     varchar(40)  NOT NULL CHECK (source ~ '^[a-z_]{1,40}$'),
    last_at    timestamptz  NOT NULL,
    last_id    varchar(120) NOT NULL,
    updated_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, source)
);
SELECT platform.enable_tenant_rls('platform.staff_notification_cursor');
GRANT SELECT, INSERT, UPDATE ON platform.staff_notification_cursor TO opes_app;
