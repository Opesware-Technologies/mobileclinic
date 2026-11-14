-- Pass 3E-2: typed staff records and payslips (expand step; JSON scaffold table from V12000 untouched).
-- Source: TypeScript StaffEmployee/PayrollSlipRecord (types/index.ts:715-733, 1589-1621), staff CRUD (offlineSqlEngine.ts:3934-3975), generateEmployeePayslip
-- (offlineSqlEngine.ts:6035-6088, wave1Engine.ts:181-222). Personnel data: reads and writes are admin-only. Money is whole XAF (bigint).

CREATE TABLE workforce.sequence_counter (
    tenant_id  varchar(64) NOT NULL REFERENCES platform.tenants (tenant_id),
    name       varchar(40) NOT NULL,
    scope      varchar(20) NOT NULL,
    next_value bigint      NOT NULL CHECK (next_value >= 0),
    PRIMARY KEY (tenant_id, name, scope)
);

CREATE TABLE workforce.staff_employee (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    employee_number    varchar(40)  NOT NULL,
    full_name          varchar(200) NOT NULL CHECK (btrim(full_name) <> ''),
    role               varchar(30)  NOT NULL CHECK (role IN ('Medical Director', 'Senior Clinician', 'Triage Nurse', 'Head Pharmacist', 'Lab Scientist', 'Billing & Cashier', 'Ward Matron', 'Community Agent')),
    system_app_role    varchar(10)  NOT NULL CHECK (system_app_role IN ('clinician', 'admin')),
    department         varchar(30)  NOT NULL CHECK (department IN ('Clinical OPD', 'Inpatient IPD', 'Pharmacy', 'Laboratory', 'Revenue & Administration', 'Outreach Van')),
    contract_type      varchar(30)  NOT NULL CHECK (contract_type IN ('Permanent (CDI)', 'Fixed-Term (CDD)', 'Ministry Civil Servant', 'Community Volunteer')),
    onmc_license_number varchar(80) NOT NULL,
    license_expiry_date date,
    hire_date          date         NOT NULL,
    phone              varchar(60)  NOT NULL,
    email              varchar(200) NOT NULL,
    status             varchar(12)  NOT NULL CHECK (status IN ('onboarding', 'active', 'leave', 'appraisal', 'offboarded')),
    emergency_contact  varchar(300),
    last_appraisal_score integer CHECK (last_appraisal_score BETWEEN 0 AND 100),
    annual_leave_days_remaining integer NOT NULL CHECK (annual_leave_days_remaining >= 0),
    assigned_ward      varchar(120),
    cnps_matricule     varchar(60),                       -- real social-security number; TypeScript fabricated one on every payslip
    created_by_actor   varchar(120) NOT NULL,
    created_at         timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX staff_number_uq ON workforce.staff_employee (tenant_id, employee_number);

CREATE TABLE workforce.payslip (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    payslip_number     varchar(40)  NOT NULL,
    employee_id        varchar(120) NOT NULL,
    employee_number    varchar(40)  NOT NULL,
    employee_name      varchar(200) NOT NULL,
    role               varchar(30)  NOT NULL,
    department         varchar(30)  NOT NULL,
    contract_type      varchar(30)  NOT NULL,
    cnps_matricule     varchar(60),
    period_month       char(7)      NOT NULL CHECK (period_month ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    base_salary_xaf    bigint       NOT NULL CHECK (base_salary_xaf >= 0),
    on_call_allowance_xaf bigint    NOT NULL CHECK (on_call_allowance_xaf >= 0),
    clinical_risk_allowance_xaf bigint NOT NULL CHECK (clinical_risk_allowance_xaf >= 0),
    transport_housing_allowance_xaf bigint NOT NULL CHECK (transport_housing_allowance_xaf >= 0),
    gross_salary_xaf   bigint       NOT NULL,
    cnps_pvid_employee_xaf bigint   NOT NULL,
    irpp_tax_xaf       bigint       NOT NULL,
    cac_surtax_xaf     bigint       NOT NULL,
    credit_foncier_employee_xaf bigint NOT NULL,
    rav_tax_xaf        bigint       NOT NULL,
    tdl_tax_xaf        bigint       NOT NULL,
    total_employee_deductions_xaf bigint NOT NULL,
    cnps_family_allowance_employer_xaf bigint NOT NULL,
    cnps_pvid_employer_xaf bigint   NOT NULL,
    cnps_work_injury_employer_xaf bigint NOT NULL,
    total_employer_cnps_xaf bigint  NOT NULL,
    net_payable_xaf    bigint       NOT NULL CHECK (net_payable_xaf >= 0),
    payment_method     varchar(100) NOT NULL CHECK (btrim(payment_method) <> ''),
    dipe_declared      boolean      NOT NULL DEFAULT false,
    status             varchar(10)  NOT NULL CHECK (status IN ('draft', 'approved', 'paid')),
    generated_by_actor varchar(120) NOT NULL,
    approved_by_actor  varchar(120),
    paid_at            timestamptz,
    generated_at       timestamptz  NOT NULL,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id),
    CONSTRAINT payslip_gross_consistent CHECK (gross_salary_xaf = base_salary_xaf + on_call_allowance_xaf + clinical_risk_allowance_xaf + transport_housing_allowance_xaf),
    CONSTRAINT payslip_deductions_consistent CHECK (total_employee_deductions_xaf = cnps_pvid_employee_xaf + irpp_tax_xaf + cac_surtax_xaf + credit_foncier_employee_xaf + rav_tax_xaf + tdl_tax_xaf),
    CONSTRAINT payslip_status_consistent CHECK ((status = 'draft') = (approved_by_actor IS NULL) AND (status = 'paid') = (paid_at IS NOT NULL)),
    CONSTRAINT payslip_separation_of_duties CHECK (approved_by_actor IS NULL OR approved_by_actor <> generated_by_actor),
    CONSTRAINT payslip_dipe_after_approval CHECK (NOT dipe_declared OR status <> 'draft')
);
CREATE UNIQUE INDEX payslip_number_uq ON workforce.payslip (tenant_id, payslip_number);
-- one payslip per employee and month (TypeScript allowed paying the same month twice)
CREATE UNIQUE INDEX payslip_employee_period_uq ON workforce.payslip (tenant_id, employee_id, period_month);

SELECT platform.enable_tenant_rls('workforce.sequence_counter');
SELECT platform.enable_tenant_rls('workforce.staff_employee');
SELECT platform.enable_tenant_rls('workforce.payslip');
GRANT SELECT, INSERT, UPDATE ON workforce.sequence_counter TO opes_app;
GRANT SELECT, INSERT, UPDATE ON workforce.staff_employee TO opes_app;          -- no DELETE: leavers are offboarded, never removed
GRANT SELECT, INSERT, UPDATE ON workforce.payslip TO opes_app;                 -- status/DIPE only; amounts are never rewritten (see trigger)

-- amounts on a payslip are frozen once generated: only status, approval, payment and DIPE fields may change
CREATE FUNCTION workforce.payslip_amounts_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.base_salary_xaf, NEW.on_call_allowance_xaf, NEW.clinical_risk_allowance_xaf, NEW.transport_housing_allowance_xaf, NEW.gross_salary_xaf, NEW.cnps_pvid_employee_xaf, NEW.irpp_tax_xaf, NEW.cac_surtax_xaf,
        NEW.credit_foncier_employee_xaf, NEW.rav_tax_xaf, NEW.tdl_tax_xaf, NEW.total_employee_deductions_xaf, NEW.cnps_family_allowance_employer_xaf, NEW.cnps_pvid_employer_xaf, NEW.cnps_work_injury_employer_xaf,
        NEW.total_employer_cnps_xaf, NEW.net_payable_xaf, NEW.period_month, NEW.employee_id, NEW.payment_method)
       IS DISTINCT FROM
       (OLD.base_salary_xaf, OLD.on_call_allowance_xaf, OLD.clinical_risk_allowance_xaf, OLD.transport_housing_allowance_xaf, OLD.gross_salary_xaf, OLD.cnps_pvid_employee_xaf, OLD.irpp_tax_xaf, OLD.cac_surtax_xaf,
        OLD.credit_foncier_employee_xaf, OLD.rav_tax_xaf, OLD.tdl_tax_xaf, OLD.total_employee_deductions_xaf, OLD.cnps_family_allowance_employer_xaf, OLD.cnps_pvid_employer_xaf, OLD.cnps_work_injury_employer_xaf,
        OLD.total_employer_cnps_xaf, OLD.net_payable_xaf, OLD.period_month, OLD.employee_id, OLD.payment_method) THEN
        RAISE EXCEPTION 'payslip amounts are immutable';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER payslip_amounts_frozen BEFORE UPDATE ON workforce.payslip FOR EACH ROW EXECUTE FUNCTION workforce.payslip_amounts_frozen();
