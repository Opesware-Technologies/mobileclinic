-- Mobile practitioner app: Expo push tokens per (user, device). Tenant RLS (forced); every query is also filtered by the verified actor, so a user only
-- ever sees or removes their own registrations. Sending goes through a port whose default adapter sends nothing. Flag api.mobile_practitioner (default OFF).
CREATE TABLE platform.push_device (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    actor_id      varchar(120) NOT NULL,
    device_id     varchar(128) NOT NULL CHECK (device_id ~ '^[A-Za-z0-9._:-]{1,128}$'),
    platform      varchar(10)  NOT NULL CHECK (platform IN ('ios', 'android')),
    push_token    varchar(255) NOT NULL CHECK (push_token ~ '^Expo(nent)?PushToken\[[A-Za-z0-9_-]{10,200}\]$'),
    app_version   varchar(40),
    registered_at timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, actor_id, device_id)
);
SELECT platform.enable_tenant_rls('platform.push_device');
GRANT SELECT, INSERT, UPDATE, DELETE ON platform.push_device TO opes_app;
