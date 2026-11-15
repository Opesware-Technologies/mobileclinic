-- W1 (D1010): NEWS2 escalation response levels and responders are clinic data. The table starts EMPTY (UNSET): no response time, responder or level is defined here.
CREATE TABLE inpatient_acute.news2_escalation_level (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    trigger_code      varchar(30)  NOT NULL CHECK (trigger_code IN ('LOW', 'RED_SINGLE_PARAMETER', 'MEDIUM', 'HIGH')),
    responder         varchar(200) NOT NULL CHECK (btrim(responder) <> ''),
    response_time     varchar(200) NOT NULL CHECK (btrim(response_time) <> ''),
    signoff_reference varchar(300) NOT NULL CHECK (btrim(signoff_reference) <> ''),
    updated_by        varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, trigger_code)
);
SELECT platform.enable_tenant_rls('inpatient_acute.news2_escalation_level');
GRANT SELECT, INSERT, UPDATE ON inpatient_acute.news2_escalation_level TO opes_app;
