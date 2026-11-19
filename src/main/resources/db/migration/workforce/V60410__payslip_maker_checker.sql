-- Payroll segregation of duties (SOX/COSO-style maker-checker). The preparer (generated_by_actor) prepares and submits; a DIFFERENT person approves; a DIFFERENT person than the
-- preparer releases payment. Status machine: draft -> submitted -> approved -> paid, and submitted -> draft on rejection (with a reason). Amounts stay frozen (V12100 trigger).
-- The table keeps forced RLS from V12100 (platform.enable_tenant_rls); the opes_app grants are unchanged (SELECT, INSERT, UPDATE; no DELETE).

ALTER TABLE workforce.payslip ADD COLUMN submitted_by_actor varchar(120);
ALTER TABLE workforce.payslip ADD COLUMN submitted_at       timestamptz;
ALTER TABLE workforce.payslip ADD COLUMN approved_at        timestamptz;
ALTER TABLE workforce.payslip ADD COLUMN paid_by_actor      varchar(120);
ALTER TABLE workforce.payslip ADD COLUMN rejection_reason   varchar(500);
ALTER TABLE workforce.payslip ADD COLUMN rejected_by_actor  varchar(120);
ALTER TABLE workforce.payslip ADD COLUMN rejected_at        timestamptz;

ALTER TABLE workforce.payslip DROP CONSTRAINT payslip_status_check;
ALTER TABLE workforce.payslip DROP CONSTRAINT payslip_status_consistent;
ALTER TABLE workforce.payslip DROP CONSTRAINT payslip_dipe_after_approval;

ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_status_check CHECK (status IN ('draft', 'submitted', 'approved', 'paid'));
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_status_consistent CHECK (
        (status IN ('draft', 'submitted')) = (approved_by_actor IS NULL)
    AND (status = 'paid') = (paid_at IS NOT NULL)
    AND (status <> 'submitted' OR (submitted_by_actor IS NOT NULL AND submitted_at IS NOT NULL)));
-- rows approved/paid before this migration have no approved_at / paid_by_actor (legacy, admin-only path); every new transition stamps them
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_payer_not_preparer CHECK (paid_by_actor IS NULL OR paid_by_actor <> generated_by_actor);
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_rejection_has_reason CHECK (rejected_by_actor IS NULL OR (rejection_reason IS NOT NULL AND btrim(rejection_reason) <> '' AND rejected_at IS NOT NULL));
ALTER TABLE workforce.payslip ADD CONSTRAINT payslip_dipe_after_approval CHECK (NOT dipe_declared OR status IN ('approved', 'paid'));

CREATE INDEX payslip_tenant_status_generated ON workforce.payslip (tenant_id, status, generated_at DESC, id DESC);
