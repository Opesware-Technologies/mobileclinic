-- Care workflow automation (D370-D389): role worklists (triage, doctor, pharmacy, lab, imaging, admission, cashier), idempotent event consumption and the inpatient bed-day ledger.
-- Source of the flow: the clinic's real paper workflow (owner requirement). The TypeScript engine has no worklists, no automatic billing and no bed-day rule: see docs/WORKFLOW_AUTOMATION_MAP.md.

CREATE TABLE hospital_operations.worklist_item (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64),
    queue        varchar(12)  NOT NULL CHECK (queue IN ('triage', 'doctor', 'pharmacy', 'lab', 'imaging', 'admission', 'cashier')),
    dedupe_key   varchar(200) NOT NULL CHECK (btrim(dedupe_key) <> ''),     -- replay guard: one item per business fact
    patient_id   varchar(120) NOT NULL,
    patient_name varchar(200) NOT NULL DEFAULT '',
    ref_type     varchar(40)  NOT NULL,
    ref_id       varchar(120) NOT NULL,
    title        varchar(400) NOT NULL,
    priority     varchar(10)  NOT NULL DEFAULT 'routine' CHECK (priority IN ('routine', 'urgent', 'stat')),
    quantity     integer      CHECK (quantity IS NULL OR quantity > 0),
    detail       jsonb        NOT NULL DEFAULT '{}'::jsonb,
    status       varchar(10)  NOT NULL DEFAULT 'open' CHECK (status IN ('open', 'done', 'cancelled')),
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    completed_at timestamptz,
    completed_by_actor varchar(120),
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT worklist_done_consistent CHECK ((status = 'open') = (completed_at IS NULL))
);
CREATE UNIQUE INDEX worklist_item_dedupe_uq ON hospital_operations.worklist_item (tenant_id, dedupe_key);
CREATE INDEX worklist_item_queue_idx ON hospital_operations.worklist_item (tenant_id, queue, status, created_at, id);
CREATE INDEX worklist_item_patient_idx ON hospital_operations.worklist_item (tenant_id, patient_id, queue, status);

-- Idempotent consumption of other modules' outbox events + a consumer offset per event type.
CREATE TABLE hospital_operations.processed_event (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    consumer     varchar(80)  NOT NULL,
    event_id     varchar(64)  NOT NULL,
    processed_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, consumer, event_id)
);
CREATE TABLE hospital_operations.consumer_offset (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    consumer      varchar(80)  NOT NULL,
    last_at       timestamptz  NOT NULL,
    last_event_id varchar(64)  NOT NULL,
    PRIMARY KEY (tenant_id, consumer)
);

-- One row per admission: what the nightly bed-day job needs (ward category chooses the clinic's bed catalogue item). next_night = first night not yet charged.
CREATE TABLE hospital_operations.inpatient_stay (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    admission_id  varchar(120) NOT NULL,
    facility_id   varchar(64),
    patient_id    varchar(120) NOT NULL,
    ward_category varchar(20)  NOT NULL DEFAULT '',
    admit_date    date         NOT NULL,
    discharge_date date,
    next_night    date         NOT NULL,
    PRIMARY KEY (tenant_id, admission_id)
);
CREATE INDEX inpatient_stay_due_idx ON hospital_operations.inpatient_stay (tenant_id, next_night);

-- Replay guard of the nightly job: a night of an admission can be charged once. The charge itself carries the same key in revenue_cycle.charge_posting.
CREATE TABLE hospital_operations.bed_day_charge (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    admission_id varchar(120) NOT NULL,
    night_date   date         NOT NULL,
    charged_at   timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, admission_id, night_date),
    FOREIGN KEY (tenant_id, admission_id) REFERENCES hospital_operations.inpatient_stay (tenant_id, admission_id)
);

-- Doctor-originated administrations (treatment / procedure / service / medication given) and the admission request: the facts the charge and the admission worklist are derived from.
CREATE TABLE hospital_operations.administration (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64),
    patient_id   varchar(120) NOT NULL,
    kind         varchar(10)  NOT NULL CHECK (kind IN ('treatment', 'procedure', 'service', 'medication')),
    item_ref     varchar(200) NOT NULL CHECK (btrim(item_ref) <> ''),
    description  varchar(300) NOT NULL,
    quantity     integer      NOT NULL CHECK (quantity > 0),
    administered_by_actor varchar(120) NOT NULL,
    administered_at timestamptz NOT NULL,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX administration_patient_idx ON hospital_operations.administration (tenant_id, patient_id, administered_at DESC);

SELECT platform.enable_tenant_rls('hospital_operations.worklist_item');
SELECT platform.enable_tenant_rls('hospital_operations.processed_event');
SELECT platform.enable_tenant_rls('hospital_operations.consumer_offset');
SELECT platform.enable_tenant_rls('hospital_operations.inpatient_stay');
SELECT platform.enable_tenant_rls('hospital_operations.bed_day_charge');
SELECT platform.enable_tenant_rls('hospital_operations.administration');
GRANT SELECT, INSERT, UPDATE ON hospital_operations.worklist_item TO opes_app;       -- status/completion only; never deleted
GRANT SELECT, INSERT ON hospital_operations.processed_event TO opes_app;
GRANT SELECT, INSERT, UPDATE ON hospital_operations.consumer_offset TO opes_app;
GRANT SELECT, INSERT, UPDATE ON hospital_operations.inpatient_stay TO opes_app;
GRANT SELECT, INSERT ON hospital_operations.bed_day_charge TO opes_app;              -- financial trail: append-only
GRANT SELECT, INSERT ON hospital_operations.administration TO opes_app;              -- append-only
