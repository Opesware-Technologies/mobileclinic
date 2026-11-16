-- Module 84 AI services governance (D1621-D1624). Governance only: no model, no inference. Both tables are insert-only (no UPDATE/DELETE grant + sealing trigger).
CREATE TABLE analytics_ai.ai_services_decision (
    decision_id       uuid         PRIMARY KEY,
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id       varchar(64),
    suggestion_ref    varchar(200) NOT NULL,
    decision          varchar(10)  NOT NULL CHECK (decision IN ('ACCEPT', 'EDIT', 'REJECT')),
    edited_text       varchar(4000),
    reason            varchar(1000),
    signoff_reference varchar(300) NOT NULL,
    decided_by        varchar(120) NOT NULL,
    idempotency_key   varchar(120) NOT NULL,
    request_hash      varchar(64)  NOT NULL,
    created_at        timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ai_services_decision_edit_text CHECK ((decision = 'EDIT') = (edited_text IS NOT NULL AND length(btrim(edited_text)) > 0)),
    CONSTRAINT ai_services_decision_reject_reason CHECK (decision <> 'REJECT' OR (reason IS NOT NULL AND length(btrim(reason)) > 0))
);
CREATE UNIQUE INDEX ai_services_decision_idem ON analytics_ai.ai_services_decision (tenant_id, idempotency_key);
CREATE INDEX ai_services_decision_time ON analytics_ai.ai_services_decision (tenant_id, created_at DESC, decision_id DESC);
CREATE INDEX ai_services_decision_ref ON analytics_ai.ai_services_decision (tenant_id, suggestion_ref, created_at DESC);

CREATE TABLE analytics_ai.ai_services_monitoring (
    record_id       uuid         PRIMARY KEY,
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id     varchar(64),
    model_name      varchar(120) NOT NULL,
    model_version   varchar(60),
    metric_name     varchar(80)  NOT NULL,
    metric_value    numeric(18,6) NOT NULL,
    sample_size     int CHECK (sample_size IS NULL OR sample_size >= 0),
    period_start    date         NOT NULL,
    period_end      date         NOT NULL,
    notes           varchar(1000),
    recorded_by     varchar(120) NOT NULL,
    idempotency_key varchar(120) NOT NULL,
    request_hash    varchar(64)  NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ai_services_monitoring_period CHECK (period_end >= period_start)
);
CREATE UNIQUE INDEX ai_services_monitoring_idem ON analytics_ai.ai_services_monitoring (tenant_id, idempotency_key);
CREATE INDEX ai_services_monitoring_time ON analytics_ai.ai_services_monitoring (tenant_id, created_at DESC, record_id DESC);

SELECT platform.enable_tenant_rls('analytics_ai.ai_services_decision');
SELECT platform.enable_tenant_rls('analytics_ai.ai_services_monitoring');
GRANT SELECT, INSERT ON analytics_ai.ai_services_decision TO opes_app;
GRANT SELECT, INSERT ON analytics_ai.ai_services_monitoring TO opes_app;

CREATE FUNCTION analytics_ai.ai_services_seal() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% rows are insert-only', TG_TABLE_NAME USING ERRCODE = 'insufficient_privilege';
END
$$;
CREATE TRIGGER ai_services_decision_seal BEFORE UPDATE OR DELETE ON analytics_ai.ai_services_decision FOR EACH ROW EXECUTE FUNCTION analytics_ai.ai_services_seal();
CREATE TRIGGER ai_services_monitoring_seal BEFORE UPDATE OR DELETE ON analytics_ai.ai_services_monitoring FOR EACH ROW EXECUTE FUNCTION analytics_ai.ai_services_seal();
