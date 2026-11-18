-- Module 52: internal claims register modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse. Claim: status (active|cancelled|draft|entered-in-error), type (institutional|oral|pharmacy|professional|vision),
-- use (claim|preauthorization|predetermination), priority (stat|normal|deferred), diagnosis[], item[], total (Money, currency ISO 4217 'XAF'). ClaimResponse: status, outcome (queued|complete|error|partial),
-- disposition, payment.amount, item[].adjudication. Payer connectors stay interfaces; only a deterministic mock adapter exists. Claim content is frozen once submitted; responses are insert-only.
CREATE TABLE revenue_cycle.claim (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    claim_number  varchar(60)  NOT NULL,
    patient_id    varchar(120) NOT NULL,
    invoice_id    varchar(120),
    fhir_status   varchar(20)  NOT NULL CHECK (fhir_status IN ('active', 'cancelled', 'draft', 'entered-in-error')),
    claim_type    varchar(15)  NOT NULL CHECK (claim_type IN ('institutional', 'oral', 'pharmacy', 'professional', 'vision')),
    claim_use     varchar(20)  NOT NULL CHECK (claim_use IN ('claim', 'preauthorization', 'predetermination')),
    priority      varchar(10)  NOT NULL CHECK (priority IN ('stat', 'normal', 'deferred')),
    insurer_name  varchar(200) NOT NULL CHECK (btrim(insurer_name) <> ''),
    policy_id     varchar(120),
    total_xaf     bigint       NOT NULL CHECK (total_xaf >= 0),
    diagnoses     jsonb        NOT NULL,
    items         jsonb        NOT NULL,
    created_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id)
);
CREATE UNIQUE INDEX claim_number_uq ON revenue_cycle.claim (tenant_id, claim_number);
CREATE INDEX claim_list_idx ON revenue_cycle.claim (tenant_id, created_at DESC, id DESC);
CREATE INDEX claim_patient_idx ON revenue_cycle.claim (tenant_id, patient_id, created_at DESC);
CREATE TABLE revenue_cycle.claim_response (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    claim_id      varchar(120) NOT NULL,
    fhir_status   varchar(20)  NOT NULL CHECK (fhir_status IN ('active', 'cancelled', 'draft', 'entered-in-error')),
    outcome       varchar(10)  NOT NULL CHECK (outcome IN ('queued', 'complete', 'error', 'partial')),
    disposition   varchar(500),
    payment_xaf   bigint       NOT NULL CHECK (payment_xaf >= 0),
    adjudication  jsonb        NOT NULL,
    source        varchar(40)  NOT NULL,
    recorded_by   varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, claim_id) REFERENCES revenue_cycle.claim (tenant_id, id)
);
CREATE INDEX claim_response_claim_idx ON revenue_cycle.claim_response (tenant_id, claim_id, created_at DESC);
CREATE FUNCTION revenue_cycle.claim_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'claims are never deleted' USING ERRCODE = '23514'; END IF;
    IF OLD.fhir_status <> 'draft' AND (to_jsonb(OLD) - ARRAY['fhir_status', 'version']) IS DISTINCT FROM (to_jsonb(NEW) - ARRAY['fhir_status', 'version']) THEN
        RAISE EXCEPTION 'a submitted claim is frozen' USING ERRCODE = '23514';
    END IF;
    IF OLD.fhir_status IN ('cancelled', 'entered-in-error') THEN RAISE EXCEPTION 'a closed claim is final' USING ERRCODE = '23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER claim_guard BEFORE UPDATE OR DELETE ON revenue_cycle.claim FOR EACH ROW EXECUTE FUNCTION revenue_cycle.claim_guard();
SELECT platform.enable_tenant_rls('revenue_cycle.claim');
SELECT platform.enable_tenant_rls('revenue_cycle.claim_response');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.claim TO opes_app;
GRANT SELECT, INSERT ON revenue_cycle.claim_response TO opes_app;
