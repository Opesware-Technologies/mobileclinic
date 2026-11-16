-- G1 modules 8, 9, 10 (D1330-D1345). BUILD from the blueprint: typed records and clinic-authored catalogues ONLY.
-- Nothing here defines a dose, a price, a clinical rule, an order-set content or a threshold: every catalogue starts EMPTY and every setting starts UNSET (no row).
-- Catalogue changes keep every earlier version (append-only revision tables); every write is audited by the service.

-- ---- clinic settings (module 8 and 9), UNSET by default ----
CREATE TABLE orders_medication.ordering_setting (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    key        varchar(60)  NOT NULL CHECK (key IN ('verbal_order_cosign_hours', 'refill_request_expiry_days')),
    value_int  integer      NOT NULL CHECK (value_int > 0),
    set_by     varchar(120) NOT NULL,
    updated_at timestamptz  NOT NULL,
    version    bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, key)
);
CREATE TABLE orders_medication.ordering_setting_revision (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    key        varchar(60)  NOT NULL,
    revision   integer      NOT NULL CHECK (revision >= 1),
    value_int  integer      NOT NULL,
    set_by     varchar(120) NOT NULL,
    set_at     timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, key, revision)
);

-- ---- module 8: order-set catalogue (clinic authored, empty) ----
CREATE TABLE orders_medication.order_set (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64)  NOT NULL,
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    description varchar(1000) NOT NULL DEFAULT '',
    status      varchar(10)  NOT NULL CHECK (status IN ('draft', 'active', 'retired')),
    items       jsonb        NOT NULL DEFAULT '[]'::jsonb,        -- [{kind, reference, label, note}] free clinic text; validated by the service
    content_rev integer      NOT NULL DEFAULT 1,                  -- bumped by every content edit; the earlier content is kept in order_set_revision
    created_by  varchar(120) NOT NULL,
    updated_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX order_set_page_idx ON orders_medication.order_set (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE TABLE orders_medication.order_set_revision (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    order_set_id varchar(120) NOT NULL,
    content_rev integer      NOT NULL CHECK (content_rev >= 1),
    name        varchar(200) NOT NULL,
    items       jsonb        NOT NULL,
    changed_by  varchar(120) NOT NULL,
    changed_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, order_set_id, content_rev),
    FOREIGN KEY (tenant_id, order_set_id) REFERENCES orders_medication.order_set (tenant_id, id)
);

-- ---- module 8: verbal / telephone order with co-signature ----
CREATE TABLE orders_medication.verbal_order (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64)  NOT NULL,
    patient_id    varchar(120) NOT NULL,
    encounter_id  varchar(120),
    channel       varchar(10)  NOT NULL CHECK (channel IN ('verbal', 'telephone')),
    order_text    varchar(2000) NOT NULL CHECK (btrim(order_text) <> ''),
    prescriber_id varchar(120) NOT NULL,                          -- the prescriber who gave the order (must co-sign)
    recorded_by   varchar(120) NOT NULL,                          -- the clinician who received and wrote it down
    read_back     boolean      NOT NULL,                          -- the receiver read the order back to the prescriber
    state         varchar(10)  NOT NULL CHECK (state IN ('recorded', 'cosigned', 'rejected')),
    decided_by    varchar(120),
    decided_at    timestamptz,
    reject_reason varchar(500),
    created_at    timestamptz  NOT NULL,
    updated_at    timestamptz  NOT NULL,
    version       bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (state = 'recorded' OR (decided_by IS NOT NULL AND decided_at IS NOT NULL)),
    CHECK (state <> 'cosigned' OR decided_by = prescriber_id),
    CHECK (state <> 'cosigned' OR decided_by <> recorded_by),
    CHECK (state <> 'rejected' OR btrim(coalesce(reject_reason, '')) <> '')
);
CREATE INDEX verbal_order_page_idx ON orders_medication.verbal_order (tenant_id, facility_id, state, created_at DESC, id DESC);
CREATE INDEX verbal_order_patient_idx ON orders_medication.verbal_order (tenant_id, patient_id, created_at DESC, id DESC);

-- ---- module 9: medication reconciliation ----
CREATE TABLE orders_medication.med_reconciliation (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    encounter_id varchar(120),
    context      varchar(12)  NOT NULL CHECK (context IN ('outpatient', 'admission', 'transfer', 'discharge')),
    state        varchar(10)  NOT NULL CHECK (state IN ('draft', 'completed')),
    lines        jsonb        NOT NULL DEFAULT '[]'::jsonb,       -- [{medicationName, dose, frequency, source, decision, note}] clinician-entered text
    completed_by varchar(120),
    completed_at timestamptz,
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK ((state = 'completed') = (completed_by IS NOT NULL AND completed_at IS NOT NULL))
);
CREATE INDEX med_reconciliation_page_idx ON orders_medication.med_reconciliation (tenant_id, facility_id, state, created_at DESC, id DESC);
CREATE INDEX med_reconciliation_patient_idx ON orders_medication.med_reconciliation (tenant_id, patient_id, created_at DESC, id DESC);

-- ---- module 9: refill / renewal request worklist ----
CREATE TABLE orders_medication.refill_request (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(120) NOT NULL,
    facility_id     varchar(64)  NOT NULL,
    patient_id      varchar(120) NOT NULL,
    prescription_order_id varchar(120),                           -- the earlier prescription order, when there is one
    medication_name varchar(200) NOT NULL CHECK (btrim(medication_name) <> ''),
    kind            varchar(10)  NOT NULL CHECK (kind IN ('refill', 'renewal')),
    note            varchar(500) NOT NULL DEFAULT '',
    state           varchar(10)  NOT NULL CHECK (state IN ('requested', 'approved', 'denied')),
    requested_by    varchar(120) NOT NULL,
    decided_by      varchar(120),
    decided_at      timestamptz,
    deny_reason     varchar(500),
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    version         bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (state = 'requested' OR (decided_by IS NOT NULL AND decided_at IS NOT NULL)),
    CHECK (state <> 'denied' OR btrim(coalesce(deny_reason, '')) <> '')
);
CREATE INDEX refill_request_page_idx ON orders_medication.refill_request (tenant_id, facility_id, state, created_at DESC, id DESC);
CREATE INDEX refill_request_patient_idx ON orders_medication.refill_request (tenant_id, patient_id, created_at DESC, id DESC);

-- ---- module 10: clinical decision support rule catalogue (clinic authored, empty; thresholds UNSET = null) ----
CREATE TABLE orders_medication.cds_rule (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64)  NOT NULL,
    kind        varchar(20)  NOT NULL CHECK (kind IN ('drug_drug', 'drug_allergy', 'drug_condition', 'critical_value', 'preventive_reminder')),
    name        varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    severity    varchar(10)  NOT NULL CHECK (severity IN ('info', 'warning', 'critical')),   -- a display label chosen by the clinic, not a clinical grading
    message     varchar(1000) NOT NULL DEFAULT '',
    params      jsonb        NOT NULL DEFAULT '{}'::jsonb,        -- {name: value|null}; null = UNSET
    status      varchar(10)  NOT NULL CHECK (status IN ('draft', 'active', 'retired')),
    content_rev integer      NOT NULL DEFAULT 1,
    created_by  varchar(120) NOT NULL,
    updated_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX cds_rule_page_idx ON orders_medication.cds_rule (tenant_id, facility_id, kind, status, created_at DESC, id DESC);
CREATE TABLE orders_medication.cds_rule_revision (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    rule_id     varchar(120) NOT NULL,
    content_rev integer      NOT NULL CHECK (content_rev >= 1),
    snapshot    jsonb        NOT NULL,
    changed_by  varchar(120) NOT NULL,
    changed_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, rule_id, content_rev),
    FOREIGN KEY (tenant_id, rule_id) REFERENCES orders_medication.cds_rule (tenant_id, id)
);

SELECT platform.enable_tenant_rls('orders_medication.ordering_setting');
SELECT platform.enable_tenant_rls('orders_medication.ordering_setting_revision');
SELECT platform.enable_tenant_rls('orders_medication.order_set');
SELECT platform.enable_tenant_rls('orders_medication.order_set_revision');
SELECT platform.enable_tenant_rls('orders_medication.verbal_order');
SELECT platform.enable_tenant_rls('orders_medication.med_reconciliation');
SELECT platform.enable_tenant_rls('orders_medication.refill_request');
SELECT platform.enable_tenant_rls('orders_medication.cds_rule');
SELECT platform.enable_tenant_rls('orders_medication.cds_rule_revision');
GRANT SELECT, INSERT, UPDATE ON orders_medication.ordering_setting TO opes_app;
GRANT SELECT, INSERT ON orders_medication.ordering_setting_revision TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.order_set TO opes_app;
GRANT SELECT, INSERT ON orders_medication.order_set_revision TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.verbal_order TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.med_reconciliation TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.refill_request TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.cds_rule TO opes_app;
GRANT SELECT, INSERT ON orders_medication.cds_rule_revision TO opes_app;
