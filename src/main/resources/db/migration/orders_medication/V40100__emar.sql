-- Module 19: typed eMAR. Standards: the 'five rights' of medication administration (right patient, drug, dose, route, time; ISMP / Joint Commission NPSG.03.06.01 / WHO Medication Without Harm),
-- administration time windows per CMS 42 CFR 482.23(c)(1)-(2) and ISMP 'Timely Administration of Scheduled Medications' (2011/2023: +-60 min, time-critical +-30 min; clinic-configurable),
-- high-alert list per ISMP 'List of High-Alert Medications in Acute Care Settings' (2024), held as per-clinic DATA. Administration rows are never deleted; a decided task is immutable (trigger).
CREATE TABLE orders_medication.emar_config (
    tenant_id           varchar(64) PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    version             bigint      NOT NULL,
    window_minutes      int         NOT NULL CHECK (window_minutes BETWEEN 0 AND 720),
    time_critical_window_minutes int NOT NULL CHECK (time_critical_window_minutes BETWEEN 0 AND 720),
    updated_by          varchar(120) NOT NULL,
    updated_at          timestamptz NOT NULL
);
CREATE TABLE orders_medication.emar_high_alert (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    drug_key   varchar(120) NOT NULL CHECK (drug_key = lower(btrim(drug_key)) AND drug_key <> ''),
    label      varchar(200) NOT NULL,
    source     varchar(200) NOT NULL,
    created_by varchar(120) NOT NULL,
    created_at timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, drug_key)
);
CREATE TABLE orders_medication.emar_order (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    patient_id    varchar(120) NOT NULL,
    drug_code     varchar(120) NOT NULL CHECK (btrim(drug_code) <> ''),
    drug_name     varchar(200) NOT NULL,
    drug_class    varchar(120),
    dose_value    numeric(12,4) NOT NULL CHECK (dose_value > 0),
    dose_unit     varchar(30)  NOT NULL,
    route         varchar(40)  NOT NULL,
    time_critical boolean      NOT NULL,
    ordered_by    varchar(120) NOT NULL,
    created_at    timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX emar_order_patient_idx ON orders_medication.emar_order (tenant_id, patient_id, created_at DESC, id);
CREATE TABLE orders_medication.emar_administration (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    order_id       varchar(120) NOT NULL,
    facility_id    varchar(64),
    patient_id     varchar(120) NOT NULL,
    scheduled_at   timestamptz  NOT NULL,
    status         varchar(10)  NOT NULL DEFAULT 'scheduled' CHECK (status IN ('scheduled', 'given', 'held', 'refused', 'omitted')),
    reason_code    varchar(40),
    reason_note    varchar(500),
    administered_at timestamptz,
    administered_by varchar(120),
    second_checker varchar(120),
    within_window  boolean,
    late_reason    varchar(300),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, order_id) REFERENCES orders_medication.emar_order (tenant_id, id),
    CONSTRAINT emar_given_complete CHECK (status <> 'given' OR (administered_at IS NOT NULL AND administered_by IS NOT NULL AND within_window IS NOT NULL)),
    CONSTRAINT emar_not_given_reason CHECK (status NOT IN ('held', 'refused', 'omitted') OR (reason_code IS NOT NULL AND administered_by IS NOT NULL)),
    CONSTRAINT emar_second_checker_differs CHECK (second_checker IS NULL OR second_checker <> administered_by)
);
CREATE INDEX emar_admin_due_idx ON orders_medication.emar_administration (tenant_id, status, scheduled_at, id);
CREATE INDEX emar_admin_patient_idx ON orders_medication.emar_administration (tenant_id, patient_id, scheduled_at, id);
CREATE FUNCTION orders_medication.emar_admin_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN RAISE EXCEPTION 'administration records are never deleted' USING ERRCODE = '23514'; END IF;
    IF OLD.status <> 'scheduled' THEN RAISE EXCEPTION 'a decided administration is final' USING ERRCODE = '23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER emar_admin_guard BEFORE UPDATE OR DELETE ON orders_medication.emar_administration FOR EACH ROW EXECUTE FUNCTION orders_medication.emar_admin_guard();
SELECT platform.enable_tenant_rls('orders_medication.emar_config');
SELECT platform.enable_tenant_rls('orders_medication.emar_high_alert');
SELECT platform.enable_tenant_rls('orders_medication.emar_order');
SELECT platform.enable_tenant_rls('orders_medication.emar_administration');
GRANT SELECT, INSERT, UPDATE ON orders_medication.emar_config TO opes_app;
GRANT SELECT, INSERT, DELETE ON orders_medication.emar_high_alert TO opes_app;
GRANT SELECT, INSERT ON orders_medication.emar_order TO opes_app;
GRANT SELECT, INSERT, UPDATE ON orders_medication.emar_administration TO opes_app;
