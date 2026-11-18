-- Module 51: credit note / void of an invoice. Standard accounting practice (and IAS 1 / IFRS faithful representation; OHADA SYSCOHADA revised 2017 prohibits erasing entries): an issued invoice is NEVER edited
-- or deleted; a linked credit-note document with a reason reverses it, in whole (kind 'void') or in part (kind 'credit'). Maker-checker via platform.approval_guard() (the maker cannot approve),
-- a frozen JSON snapshot of the invoice at proposal time, and on approval a reversing journal entry through the existing journal API (applied_ref = journal entry id).
CREATE TABLE revenue_cycle.credit_note (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    facility_id   varchar(64),
    invoice_id    varchar(120) NOT NULL,
    note_number   varchar(60)  NOT NULL,
    kind          varchar(6)   NOT NULL CHECK (kind IN ('credit', 'void')),
    amount_xaf    bigint       NOT NULL CHECK (amount_xaf > 0),
    reason        varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    debit_code    varchar(40)  NOT NULL,
    debit_name    varchar(160) NOT NULL,
    credit_code   varchar(40)  NOT NULL,
    credit_name   varchar(160) NOT NULL,
    invoice_snapshot jsonb     NOT NULL,
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL,
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES revenue_cycle.invoice (tenant_id, id),
    CONSTRAINT credit_note_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT credit_note_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE UNIQUE INDEX credit_note_number_uq ON revenue_cycle.credit_note (tenant_id, note_number);
CREATE INDEX credit_note_invoice_idx ON revenue_cycle.credit_note (tenant_id, invoice_id, made_at, id);
CREATE INDEX credit_note_list_idx ON revenue_cycle.credit_note (tenant_id, made_at DESC, id DESC);
CREATE TRIGGER credit_note_guard BEFORE INSERT OR UPDATE OR DELETE ON revenue_cycle.credit_note FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('revenue_cycle.credit_note');
GRANT SELECT, INSERT ON revenue_cycle.credit_note TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON revenue_cycle.credit_note TO opes_app;
