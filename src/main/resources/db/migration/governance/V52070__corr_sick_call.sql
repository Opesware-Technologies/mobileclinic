-- Module 98 Correctional Sick-Call Requests: received -> triaged by a clinician (urgency and optional follow-up date) -> seen -> closed.
-- Basis (verification required, written from memory of the published text): UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35 and NCCHC Standards for Health Services in Jails (2018)
-- Rules are 'pending' in docs/CERTIFICATION_REGISTER.md. No response-time target is built in: the clinician types the follow-up date, and the due list uses it.
CREATE TABLE governance.corr_sick_call (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id           varchar(120) NOT NULL,
    facility_id  varchar(64)  NOT NULL,
    patient_id   varchar(120) NOT NULL,
    complaint varchar(2000) NOT NULL CHECK (btrim(complaint) <> ''),
    urgency varchar(40) CHECK (urgency IN ('routine', 'urgent', 'emergency')),
    triage_note varchar(2000),
    follow_up_by date,
    clinical_note varchar(4000),
    outcome varchar(2000),
    triage_by varchar(120),
    triage_at timestamptz,
    consultation_by varchar(120),
    consultation_at timestamptz,
    closure_by varchar(120),
    closure_at timestamptz,
    status       varchar(30)  NOT NULL CHECK (status IN ('received', 'triaged', 'seen', 'closed')),
    created_by   varchar(120) NOT NULL,
    created_at   timestamptz  NOT NULL,
    updated_at   timestamptz  NOT NULL,
    version      bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX corr_sick_call_page_idx ON governance.corr_sick_call (tenant_id, facility_id, status, created_at DESC, id DESC);
CREATE INDEX corr_sick_call_patient_idx ON governance.corr_sick_call (tenant_id, patient_id, created_at DESC);
CREATE INDEX corr_sick_call_follow_up_by_idx ON governance.corr_sick_call (tenant_id, follow_up_by) WHERE status IN ('triaged');
SELECT platform.enable_tenant_rls('governance.corr_sick_call');
GRANT SELECT, INSERT, UPDATE ON governance.corr_sick_call TO opes_app;      -- never deleted
