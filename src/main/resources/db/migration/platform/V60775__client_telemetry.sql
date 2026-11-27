-- Client telemetry (feat/audit-trail): facts the app reports about ITSELF on the caller's own registered device. source = 'client' (self-reported,
-- unverified) and deliberately NOT part of the hash-chained audit trail. Strict shape: codes, ids and versions only, no free text. The one security-relevant
-- event, screenshot_detected, is ALSO written to the audit chain as CHAT_SCREENSHOT_DETECTED by the service.
CREATE TABLE platform.client_telemetry (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              uuid         NOT NULL,
    source          varchar(10)  NOT NULL DEFAULT 'client' CHECK (source = 'client'),
    actor_id        varchar(120) NOT NULL,
    device_id       varchar(128) NOT NULL CHECK (device_id ~ '^[A-Za-z0-9._:-]{1,128}$'),
    event_type      varchar(30)  NOT NULL CHECK (event_type IN ('push_opened', 'ota_applied', 'app_version', 'screenshot_detected')),
    app_version     varchar(40)  NOT NULL CHECK (app_version ~ '^[A-Za-z0-9.+_-]{1,40}$'),
    platform        varchar(10)  CHECK (platform IN ('ios', 'android')),
    update_id       varchar(64)  CHECK (update_id ~ '^[A-Za-z0-9-]{1,64}$'),
    runtime_version varchar(40)  CHECK (runtime_version ~ '^[A-Za-z0-9.+_-]{1,40}$'),
    channel         varchar(40)  CHECK (channel ~ '^[a-z0-9_.-]{1,40}$'),
    message_key     varchar(80)  CHECK (message_key ~ '^[a-z][a-z0-9_.]{0,79}$'),
    screen          varchar(80)  CHECK (screen ~ '^[a-z0-9_./-]{1,80}$'),
    conversation_id varchar(120) CHECK (conversation_id ~ '^[A-Za-z0-9_:-]{1,120}$'),
    client_time     timestamptz,
    received_at     timestamptz  NOT NULL,
    idempotency_key varchar(200) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT client_telemetry_ota_ck CHECK (event_type <> 'ota_applied' OR (update_id IS NOT NULL AND runtime_version IS NOT NULL AND channel IS NOT NULL)),
    CONSTRAINT client_telemetry_screen_ck CHECK (event_type <> 'screenshot_detected' OR screen IS NOT NULL)
);
CREATE UNIQUE INDEX client_telemetry_idem_uq ON platform.client_telemetry (tenant_id, actor_id, idempotency_key);
CREATE INDEX client_telemetry_actor_idx ON platform.client_telemetry (tenant_id, actor_id, received_at DESC);
CREATE FUNCTION platform.client_telemetry_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'platform.client_telemetry is append-only' USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER client_telemetry_no_update_delete BEFORE UPDATE OR DELETE ON platform.client_telemetry FOR EACH ROW EXECUTE FUNCTION platform.client_telemetry_immutable();
SELECT platform.enable_tenant_rls('platform.client_telemetry');
GRANT SELECT, INSERT ON platform.client_telemetry TO opes_app;
