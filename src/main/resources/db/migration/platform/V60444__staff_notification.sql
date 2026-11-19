-- Per-user staff notification feed (mobile practitioner app). Generic message keys and record ids only: no patient names or clinical text.
-- Tenant RLS (forced); every query is also filtered by the verified actor. Flag api.mobile_practitioner (default OFF).
CREATE TABLE platform.staff_notification (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    recipient_actor varchar(120) NOT NULL,
    facility_id     varchar(64),
    category        varchar(30)  NOT NULL CHECK (category IN ('result', 'medication', 'task', 'queue', 'system')),
    message_key     varchar(80)  NOT NULL CHECK (message_key ~ '^[a-z][a-z0-9_.]{0,79}$'),
    ref_type        varchar(40),
    ref_id          varchar(120),
    created_at      timestamptz  NOT NULL,
    read_at         timestamptz,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX staff_notification_feed_idx ON platform.staff_notification (tenant_id, recipient_actor, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('platform.staff_notification');
GRANT SELECT, INSERT, UPDATE ON platform.staff_notification TO opes_app;
