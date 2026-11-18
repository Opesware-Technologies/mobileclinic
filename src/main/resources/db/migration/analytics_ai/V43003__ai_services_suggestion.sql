-- Module 84 AI suggestions: the scrubbed model output awaiting a clinician decision in analytics_ai.ai_services_decision (suggestion_ref = suggestion_id).
-- The input text is never stored (hash only). Insert-only; the decision is a separate insert-only row.
CREATE TABLE analytics_ai.ai_services_suggestion (
    suggestion_id    uuid          PRIMARY KEY,
    tenant_id        varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    facility_id      varchar(64),
    purpose          varchar(80)   NOT NULL,
    model_name       varchar(120)  NOT NULL,
    adapter          varchar(20)   NOT NULL,
    input_hash       varchar(64)   NOT NULL,
    redaction_count  int           NOT NULL CHECK (redaction_count >= 0),
    suggestion_text  varchar(8000) NOT NULL,
    requested_by     varchar(120)  NOT NULL,
    idempotency_key  varchar(120)  NOT NULL,
    request_hash     varchar(64)   NOT NULL,
    created_at       timestamptz   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ai_services_suggestion_idem ON analytics_ai.ai_services_suggestion (tenant_id, idempotency_key);
CREATE INDEX ai_services_suggestion_time ON analytics_ai.ai_services_suggestion (tenant_id, created_at DESC, suggestion_id DESC);
SELECT platform.enable_tenant_rls('analytics_ai.ai_services_suggestion');
GRANT SELECT, INSERT ON analytics_ai.ai_services_suggestion TO opes_app;
CREATE TRIGGER ai_services_suggestion_seal BEFORE UPDATE OR DELETE ON analytics_ai.ai_services_suggestion FOR EACH ROW EXECUTE FUNCTION analytics_ai.ai_services_seal();
