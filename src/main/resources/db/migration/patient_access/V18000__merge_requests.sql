-- D180-D184: merge REQUEST records for duplicate patients. Records only: nothing here merges or moves data.
-- Both tables are insert-only (no UPDATE/DELETE grant); the status is derived (no decision row = pending_review).
CREATE TABLE patient_access.merge_request (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id             varchar(120) NOT NULL,
    facility_id    varchar(64),
    patient_a_id   varchar(120) NOT NULL,
    patient_b_id   varchar(120) NOT NULL,
    matched_fields text[]       NOT NULL,
    reason         varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    requested_by   varchar(120) NOT NULL,
    requested_at   timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT merge_request_ordered CHECK (patient_a_id < patient_b_id),
    CONSTRAINT merge_request_matched CHECK (cardinality(matched_fields) > 0),
    FOREIGN KEY (tenant_id, patient_a_id) REFERENCES patient_access.patient (tenant_id, id),
    FOREIGN KEY (tenant_id, patient_b_id) REFERENCES patient_access.patient (tenant_id, id)
);
CREATE UNIQUE INDEX merge_request_pair_uq ON patient_access.merge_request (tenant_id, patient_a_id, patient_b_id);

CREATE TABLE patient_access.merge_request_decision (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    request_id varchar(120) NOT NULL,
    decision   varchar(10)  NOT NULL CHECK (decision IN ('approved', 'rejected')),
    decided_by varchar(120) NOT NULL,
    decided_at timestamptz  NOT NULL DEFAULT now(),
    note       varchar(500) NOT NULL CHECK (btrim(note) <> ''),
    PRIMARY KEY (tenant_id, request_id),
    FOREIGN KEY (tenant_id, request_id) REFERENCES patient_access.merge_request (tenant_id, id)
);

-- Separation of duties enforced in the database as well as in the service.
CREATE FUNCTION patient_access.merge_decision_sod() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM patient_access.merge_request r WHERE r.tenant_id = NEW.tenant_id AND r.id = NEW.request_id AND r.requested_by = NEW.decided_by) THEN
        RAISE EXCEPTION 'requester cannot decide their own merge request' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER merge_decision_sod BEFORE INSERT ON patient_access.merge_request_decision FOR EACH ROW EXECUTE FUNCTION patient_access.merge_decision_sod();

SELECT platform.enable_tenant_rls('patient_access.merge_request');
SELECT platform.enable_tenant_rls('patient_access.merge_request_decision');
GRANT SELECT, INSERT ON patient_access.merge_request TO opes_app;
GRANT SELECT, INSERT ON patient_access.merge_request_decision TO opes_app;
