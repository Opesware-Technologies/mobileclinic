-- Payroll runs and draft adjustments (industry pattern: SAP/Workday/ADP pay runs). A RUN groups the payslips of one pay period for one facility (or the whole tenant when
-- facility_id is null). HR prepares and submits the run; a DIFFERENT person (admin or accountant) approves, rejects (back to draft with a reason) or releases payment for the
-- whole run as one atomic action. A payslip that is not in a run is "off-cycle" and keeps the individual payslip workflow of V60410.
--
-- Adjustments: while a payslip is DRAFT, HR adds or removes typed adjustment lines (earning or deduction, amount, reason). Earning adjustments are added to gross and the statutory
-- deductions are recomputed; deduction adjustments are taken from net after statutory deductions. The statutory treatment per adjustment type is NOT validated against current
-- law (verification required, docs/CLINICAL_REVIEW_TODO.md). Amounts become immutable from SUBMITTED on (the V12100 freeze applied from creation; it now applies from submission,
-- and the base salary, allowances, period, employee and payment method stay immutable from creation). A paid payslip is never edited: corrections go in a later run as a
-- 'reversal' or 'correction' adjustment that names the paid payslip.

CREATE TABLE workforce.payroll_run (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    run_number         varchar(40)  NOT NULL,
    facility_id        varchar(64),
    period_month       char(7)      NOT NULL CHECK (period_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    status             varchar(10)  NOT NULL CHECK (status IN ('draft', 'submitted', 'approved', 'paid')),
    prepared_by_actor  varchar(120) NOT NULL,
    prepared_at        timestamptz  NOT NULL,
    submitted_by_actor varchar(120),
    submitted_at       timestamptz,
    approved_by_actor  varchar(120),
    approved_at        timestamptz,
    paid_by_actor      varchar(120),
    paid_at            timestamptz,
    rejection_reason   varchar(500),
    rejected_by_actor  varchar(120),
    rejected_at        timestamptz,
    -- totals frozen at submission (what the approver approves); null while draft (the API shows live totals then)
    headcount          integer      CHECK (headcount >= 0),
    gross_total_xaf    bigint,
    employee_deductions_total_xaf bigint,
    employer_contributions_total_xaf bigint,
    net_total_xaf      bigint,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT payroll_run_status_consistent CHECK (
            (status = 'draft') = (submitted_by_actor IS NULL)
        AND (status IN ('draft', 'submitted')) = (approved_by_actor IS NULL)
        AND (status = 'paid') = (paid_by_actor IS NOT NULL)
        AND (status = 'draft') = (headcount IS NULL)
        AND (headcount IS NULL) = (gross_total_xaf IS NULL) AND (headcount IS NULL) = (net_total_xaf IS NULL)
        AND (headcount IS NULL) = (employee_deductions_total_xaf IS NULL) AND (headcount IS NULL) = (employer_contributions_total_xaf IS NULL)),
    -- maker-checker: the preparer and the submitter can neither approve nor pay the run
    CONSTRAINT payroll_run_approver_not_preparer CHECK (approved_by_actor IS NULL OR (approved_by_actor <> prepared_by_actor AND approved_by_actor <> submitted_by_actor)),
    CONSTRAINT payroll_run_payer_not_preparer CHECK (paid_by_actor IS NULL OR (paid_by_actor <> prepared_by_actor AND paid_by_actor <> submitted_by_actor)),
    CONSTRAINT payroll_run_rejection_has_reason CHECK (rejected_by_actor IS NULL OR (rejection_reason IS NOT NULL AND btrim(rejection_reason) <> '' AND rejected_at IS NOT NULL AND rejected_by_actor <> prepared_by_actor))
);
CREATE UNIQUE INDEX payroll_run_number_uq ON workforce.payroll_run (tenant_id, run_number);
-- one run per facility (or tenant-wide) and period
CREATE UNIQUE INDEX payroll_run_period_uq ON workforce.payroll_run (tenant_id, coalesce(facility_id, ''), period_month);
CREATE INDEX payroll_run_tenant_list ON workforce.payroll_run (tenant_id, prepared_at DESC, id DESC);

ALTER TABLE workforce.payslip ADD COLUMN run_id varchar(120);
ALTER TABLE workforce.payslip ADD COLUMN adjustment_earnings_xaf   bigint NOT NULL DEFAULT 0 CHECK (adjustment_earnings_xaf >= 0);
ALTER TABLE workforce.payslip ADD COLUMN adjustment_deductions_xaf bigint NOT NULL DEFAULT 0 CHECK (adjustment_deductions_xaf >= 0);
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_run_fk FOREIGN KEY (tenant_id, run_id) REFERENCES workforce.payroll_run (tenant_id, id);
CREATE INDEX payslip_tenant_run ON workforce.payslip (tenant_id, run_id);
ALTER TABLE workforce.payslip DROP CONSTRAINT payslip_gross_consistent;
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_gross_consistent CHECK (
    gross_salary_xaf = base_salary_xaf + on_call_allowance_xaf + clinical_risk_allowance_xaf + transport_housing_allowance_xaf + adjustment_earnings_xaf);

CREATE TABLE workforce.payroll_adjustment (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    payslip_id         varchar(120) NOT NULL,
    kind               varchar(10)  NOT NULL CHECK (kind IN ('earning', 'deduction')),
    adjustment_type    varchar(20)  NOT NULL CHECK (adjustment_type IN ('bonus', 'overtime', 'allowance', 'advance_recovery', 'loan_repayment', 'correction', 'reversal', 'other')),
    amount_xaf         bigint       NOT NULL CHECK (amount_xaf > 0),
    reason             varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    related_payslip_id varchar(120),
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    removed_by_actor   varchar(120),
    removed_at         timestamptz,
    removal_reason     varchar(500),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, payslip_id) REFERENCES workforce.payslip (tenant_id, id),
    FOREIGN KEY (tenant_id, related_payslip_id) REFERENCES workforce.payslip (tenant_id, id),
    CONSTRAINT payroll_adjustment_kind_matches_type CHECK (
            (adjustment_type NOT IN ('bonus', 'overtime', 'allowance') OR kind = 'earning')
        AND (adjustment_type NOT IN ('advance_recovery', 'loan_repayment') OR kind = 'deduction')),
    CONSTRAINT payroll_adjustment_reversal_names_payslip CHECK (adjustment_type <> 'reversal' OR related_payslip_id IS NOT NULL),
    CONSTRAINT payroll_adjustment_removal_complete CHECK ((removed_by_actor IS NULL) = (removed_at IS NULL) AND (removed_by_actor IS NULL OR (removal_reason IS NOT NULL AND btrim(removal_reason) <> '')))
);
CREATE INDEX payroll_adjustment_tenant_payslip ON workforce.payroll_adjustment (tenant_id, payslip_id, created_at);

SELECT platform.enable_tenant_rls('workforce.payroll_run');
SELECT platform.enable_tenant_rls('workforce.payroll_adjustment');
GRANT SELECT, INSERT, UPDATE ON workforce.payroll_run TO opes_app;          -- no DELETE: a run is rejected back to draft, never removed
GRANT SELECT, INSERT, UPDATE ON workforce.payroll_adjustment TO opes_app;   -- no DELETE: removal is a recorded soft removal (who, when, why)

-- Adjustments change only while their payslip is DRAFT; an adjustment row is never rewritten except to record its removal.
CREATE FUNCTION workforce.payroll_adjustment_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE s varchar(10);
BEGIN
    SELECT status INTO s FROM workforce.payslip WHERE tenant_id = NEW.tenant_id AND id = NEW.payslip_id;
    IF s IS DISTINCT FROM 'draft' THEN
        RAISE EXCEPTION 'payroll adjustments can change only while the payslip is draft';
    END IF;
    IF TG_OP = 'UPDATE' THEN
        IF OLD.removed_by_actor IS NOT NULL THEN RAISE EXCEPTION 'a removed adjustment cannot change'; END IF;
        IF (NEW.payslip_id, NEW.kind, NEW.adjustment_type, NEW.amount_xaf, NEW.reason, NEW.related_payslip_id, NEW.created_by_actor, NEW.created_at)
           IS DISTINCT FROM (OLD.payslip_id, OLD.kind, OLD.adjustment_type, OLD.amount_xaf, OLD.reason, OLD.related_payslip_id, OLD.created_by_actor, OLD.created_at) THEN
            RAISE EXCEPTION 'an adjustment is never rewritten; remove it and add a new one';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER payroll_adjustment_guard BEFORE INSERT OR UPDATE ON workforce.payroll_adjustment FOR EACH ROW EXECUTE FUNCTION workforce.payroll_adjustment_guard();

-- The freeze now applies from SUBMITTED on. Inputs (base, allowances, period, employee, payment method) never change. While draft, the computed amounts may be recomputed only
-- consistently: the adjustment totals equal the active adjustment lines, and net = max(0, gross - statutory deductions) - deduction adjustments.
CREATE OR REPLACE FUNCTION workforce.payslip_amounts_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE earn bigint; ded bigint;
BEGIN
    IF (NEW.base_salary_xaf, NEW.on_call_allowance_xaf, NEW.clinical_risk_allowance_xaf, NEW.transport_housing_allowance_xaf, NEW.period_month, NEW.employee_id, NEW.payment_method)
       IS DISTINCT FROM
       (OLD.base_salary_xaf, OLD.on_call_allowance_xaf, OLD.clinical_risk_allowance_xaf, OLD.transport_housing_allowance_xaf, OLD.period_month, OLD.employee_id, OLD.payment_method) THEN
        RAISE EXCEPTION 'payslip amounts are immutable';
    END IF;
    IF (NEW.gross_salary_xaf, NEW.cnps_pvid_employee_xaf, NEW.irpp_tax_xaf, NEW.cac_surtax_xaf, NEW.credit_foncier_employee_xaf, NEW.rav_tax_xaf, NEW.tdl_tax_xaf, NEW.total_employee_deductions_xaf,
        NEW.cnps_family_allowance_employer_xaf, NEW.cnps_pvid_employer_xaf, NEW.cnps_work_injury_employer_xaf, NEW.total_employer_cnps_xaf, NEW.net_payable_xaf, NEW.adjustment_earnings_xaf, NEW.adjustment_deductions_xaf)
       IS DISTINCT FROM
       (OLD.gross_salary_xaf, OLD.cnps_pvid_employee_xaf, OLD.irpp_tax_xaf, OLD.cac_surtax_xaf, OLD.credit_foncier_employee_xaf, OLD.rav_tax_xaf, OLD.tdl_tax_xaf, OLD.total_employee_deductions_xaf,
        OLD.cnps_family_allowance_employer_xaf, OLD.cnps_pvid_employer_xaf, OLD.cnps_work_injury_employer_xaf, OLD.total_employer_cnps_xaf, OLD.net_payable_xaf, OLD.adjustment_earnings_xaf, OLD.adjustment_deductions_xaf) THEN
        IF OLD.status <> 'draft' OR NEW.status <> 'draft' THEN
            RAISE EXCEPTION 'payslip amounts are immutable once submitted';
        END IF;
        SELECT coalesce(sum(amount_xaf) FILTER (WHERE kind = 'earning'), 0), coalesce(sum(amount_xaf) FILTER (WHERE kind = 'deduction'), 0) INTO earn, ded
          FROM workforce.payroll_adjustment WHERE tenant_id = NEW.tenant_id AND payslip_id = NEW.id AND removed_by_actor IS NULL;
        IF NEW.adjustment_earnings_xaf <> earn OR NEW.adjustment_deductions_xaf <> ded THEN
            RAISE EXCEPTION 'payslip adjustment totals must equal its active adjustment lines';
        END IF;
        IF NEW.net_payable_xaf <> greatest(0, NEW.gross_salary_xaf - NEW.total_employee_deductions_xaf) - NEW.adjustment_deductions_xaf THEN
            RAISE EXCEPTION 'payslip net must equal gross less statutory deductions less deduction adjustments';
        END IF;
    END IF;
    -- run membership changes only while both the payslip and its run are draft
    IF NEW.run_id IS DISTINCT FROM OLD.run_id THEN
        IF OLD.status <> 'draft' OR NEW.status <> 'draft' THEN RAISE EXCEPTION 'a payslip joins or leaves a payroll run only while draft'; END IF;
        IF NEW.run_id IS NOT NULL AND (SELECT status FROM workforce.payroll_run WHERE tenant_id = NEW.tenant_id AND id = NEW.run_id) IS DISTINCT FROM 'draft' THEN
            RAISE EXCEPTION 'a payslip joins only a draft payroll run';
        END IF;
    END IF;
    -- a payslip in a run moves only with its run: its new status must be the run's status (the run row is updated first, in the same transaction)
    IF NEW.run_id IS NOT NULL AND NEW.status IS DISTINCT FROM OLD.status
       AND (SELECT status FROM workforce.payroll_run WHERE tenant_id = NEW.tenant_id AND id = NEW.run_id) IS DISTINCT FROM NEW.status THEN
        RAISE EXCEPTION 'a payslip in a payroll run moves only together with its run';
    END IF;
    RETURN NEW;
END $$;

-- Atomicity, checked at commit: every payslip of a run has the run's status (a run never commits half-approved or half-paid).
CREATE FUNCTION workforce.payroll_run_members_consistent() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM workforce.payslip WHERE tenant_id = NEW.tenant_id AND run_id = NEW.id AND status <> NEW.status) THEN
        RAISE EXCEPTION 'every payslip of payroll run % must have the run status %', NEW.id, NEW.status;
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER payroll_run_members_consistent AFTER UPDATE ON workforce.payroll_run DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION workforce.payroll_run_members_consistent();
