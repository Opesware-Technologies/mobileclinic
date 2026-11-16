-- Module 78 Medico-Legal & Release of Information: request workflow, redactions, disclosure accounting.
-- Basis (verification required, from memory): HIPAA Privacy Rule 45 CFR 164.528 (accounting of disclosures), 164.514(h) (verification), 164.508 (authorization), 164.502(b) (minimum necessary).
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No retention period or turnaround time is built in; the accounting query takes any period.
CREATE TABLE governance.roi_request (
    tenant_id         varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120)  NOT NULL,
    facility_id       varchar(64)   NOT NULL,
    patient_id        varchar(120)  NOT NULL,
    requester_name    varchar(200)  NOT NULL CHECK (btrim(requester_name) <> ''),
    requester_kind    varchar(30)   NOT NULL CHECK (requester_kind IN ('patient', 'representative', 'insurer', 'court', 'authority', 'other')),
    purpose           varchar(1000) NOT NULL CHECK (btrim(purpose) <> ''),
    status            varchar(20)   NOT NULL CHECK (status IN ('requested', 'authority_checked', 'approved', 'released', 'denied')),
    authority_basis   varchar(1000),
    authority_checked_by varchar(120),
    authority_checked_at timestamptz,
    decided_by        varchar(120),
    decided_at        timestamptz,
    denial_reason     varchar(1000),
    released_by       varchar(120),
    released_at       timestamptz,
    created_by        varchar(120)  NOT NULL,
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    version           bigint        NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CHECK (status IN ('requested') OR status = 'denied' OR authority_basis IS NOT NULL),
    CHECK ((status = 'denied') = (denial_reason IS NOT NULL)),
    CHECK ((status = 'released') = (released_at IS NOT NULL))
);
CREATE INDEX roi_request_page_idx ON governance.roi_request (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX roi_request_patient_idx ON governance.roi_request (tenant_id, patient_id, created_at DESC);

CREATE TABLE governance.roi_redaction (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    request_id  varchar(120) NOT NULL,
    item_ref    varchar(200) NOT NULL CHECK (btrim(item_ref) <> ''),
    reason      varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, request_id) REFERENCES governance.roi_request (tenant_id, id)
);
CREATE INDEX roi_redaction_request_idx ON governance.roi_redaction (tenant_id, request_id, created_at, id);

-- insert-only accounting of disclosures: one row per release
CREATE TABLE governance.roi_disclosure (
    tenant_id         varchar(64)   NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120)  NOT NULL,
    facility_id       varchar(64)   NOT NULL,
    patient_id        varchar(120)  NOT NULL,
    request_id        varchar(120)  NOT NULL,
    disclosed_at      timestamptz   NOT NULL,
    recipient_name    varchar(200)  NOT NULL CHECK (btrim(recipient_name) <> ''),
    recipient_address varchar(500),
    description       varchar(1000) NOT NULL CHECK (btrim(description) <> ''),
    purpose           varchar(1000) NOT NULL,
    disclosed_by      varchar(120)  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, request_id) REFERENCES governance.roi_request (tenant_id, id)
);
CREATE UNIQUE INDEX roi_disclosure_request_idx ON governance.roi_disclosure (tenant_id, request_id);
CREATE INDEX roi_disclosure_patient_idx ON governance.roi_disclosure (tenant_id, patient_id, disclosed_at DESC, id DESC);

SELECT platform.enable_tenant_rls('governance.roi_request');
SELECT platform.enable_tenant_rls('governance.roi_redaction');
SELECT platform.enable_tenant_rls('governance.roi_disclosure');
GRANT SELECT, INSERT, UPDATE ON governance.roi_request TO opes_app;    -- denied, never deleted
GRANT SELECT, INSERT ON governance.roi_redaction TO opes_app;          -- append-only
GRANT SELECT, INSERT ON governance.roi_disclosure TO opes_app;         -- append-only accounting
