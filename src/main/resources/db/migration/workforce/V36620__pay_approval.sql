-- W5 PR2b (D1090-D1099): maker-checker for pay scales and employee pay configurations. A proposal is data in workforce.pay_change; only an APPROVED proposal is applied (inserted as a
-- new version into pay_scale / employee_pay_config with the approval id). A payslip reads only versions that carry an approval id, and the database refuses a payslip source that
-- points at an unapproved configuration. Versions entered before this migration have no approval id and therefore pay nothing until a second person approves them again
-- (fail closed; nothing is invented and nothing is deleted). Uses platform.approval_guard() from V36601.

CREATE TABLE workforce.pay_change (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    kind          varchar(10)  NOT NULL CHECK (kind IN ('scale', 'config')),
    subject_key   varchar(120) NOT NULL CHECK (btrim(subject_key) <> ''),   -- grade code (scale) or employee id (config)
    payload       jsonb        NOT NULL,
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL,
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT pay_change_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT pay_change_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE INDEX pay_change_tenant_made ON workforce.pay_change (tenant_id, made_at DESC, id DESC);
CREATE INDEX pay_change_tenant_status ON workforce.pay_change (tenant_id, status, made_at DESC);
CREATE TRIGGER pay_change_guard BEFORE INSERT OR UPDATE OR DELETE ON workforce.pay_change FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('workforce.pay_change');
GRANT SELECT, INSERT ON workforce.pay_change TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON workforce.pay_change TO opes_app;

ALTER TABLE workforce.pay_scale ADD COLUMN approval_id varchar(120);
ALTER TABLE workforce.employee_pay_config ADD COLUMN approval_id varchar(120);
ALTER TABLE workforce.payslip_pay_source ADD COLUMN pay_config_approval_id varchar(120);

-- A payslip can only be generated from an approved configuration: the database stamps the approval id and refuses anything else (the payslip insert rolls back with it).
CREATE FUNCTION workforce.payslip_source_approved() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE a varchar(120);
BEGIN
    SELECT c.approval_id INTO a FROM workforce.employee_pay_config c WHERE c.tenant_id = NEW.tenant_id AND c.id = NEW.pay_config_id;
    IF a IS NULL THEN
        RAISE EXCEPTION 'a payslip cannot be generated from an unapproved pay configuration' USING ERRCODE = '23514';
    END IF;
    NEW.pay_config_approval_id := a;
    RETURN NEW;
END $$;
CREATE TRIGGER payslip_source_approved BEFORE INSERT ON workforce.payslip_pay_source FOR EACH ROW EXECUTE FUNCTION workforce.payslip_source_approved();
