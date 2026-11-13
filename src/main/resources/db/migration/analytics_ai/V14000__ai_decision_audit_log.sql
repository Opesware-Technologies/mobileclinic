-- Every AI request and the human decision on it. Stores hashes, never raw or scrubbed text.
CREATE TABLE analytics_ai.ai_decision_audit_log (
    audit_id        uuid         PRIMARY KEY,
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id     varchar(64),
    actor_id        varchar(120) NOT NULL,
    model           varchar(120) NOT NULL,
    request_hash    varchar(64)  NOT NULL,
    redaction_count int          NOT NULL,
    response_hash   varchar(64),
    human_decision  varchar(30)  NOT NULL DEFAULT 'PENDING_HUMAN_REVIEW',
    decided_by      varchar(120),
    decided_at      timestamptz,
    created_at      timestamptz  NOT NULL DEFAULT now()
);
SELECT platform.enable_tenant_rls('analytics_ai.ai_decision_audit_log');
GRANT SELECT, INSERT ON analytics_ai.ai_decision_audit_log TO opes_app;
GRANT UPDATE (human_decision, decided_by, decided_at) ON analytics_ai.ai_decision_audit_log TO opes_app;
