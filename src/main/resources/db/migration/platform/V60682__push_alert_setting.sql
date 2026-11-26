-- Alerting standard (wave 6): tenant push alerting setting. EMERGENCY pushes may use the iOS "critical" interruption level ONLY when this switch is on AND the
-- shipped iOS build carries Apple's critical-alerts entitlement (server configuration opes.push.ios-critical-entitlement, default false). No row = off.
CREATE TABLE platform.push_alert_setting (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    ios_critical_alerts  boolean      NOT NULL,
    updated_by           varchar(120) NOT NULL,
    updated_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id)
);
SELECT platform.enable_tenant_rls('platform.push_alert_setting');
GRANT SELECT, INSERT, UPDATE ON platform.push_alert_setting TO opes_app;
