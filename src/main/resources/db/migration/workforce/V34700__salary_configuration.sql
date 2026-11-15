-- Clinic salary configuration as DATA (D830-D839). A clinic sets its own grades/scales, each employee's pay components and its own pay-period settings.
-- NOTHING is seeded: no grade, amount or rate exists until the clinic enters it. Pay history is insert-only (a correction is a new version; the current one is the latest
-- effective on a date); the application role has no UPDATE or DELETE on the versioned tables. Money is whole XAF (bigint). Every table is tenant-isolated by RLS.

CREATE TABLE workforce.pay_scale (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              varchar(64)  NOT NULL,
    grade_code      varchar(40)  NOT NULL CHECK (grade_code ~ '^[A-Z0-9][A-Z0-9_.-]{0,39}$'),
    label           varchar(120),
    effective_from  date         NOT NULL,
    base_salary_xaf bigint       NOT NULL CHECK (base_salary_xaf >= 0 AND base_salary_xaf <= 9999999999),
    version_no      integer      NOT NULL CHECK (version_no >= 1),
    created_at      timestamptz  NOT NULL,
    created_by      varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, grade_code, version_no)
);
CREATE INDEX pay_scale_lookup ON workforce.pay_scale (tenant_id, grade_code, effective_from DESC, version_no DESC);

CREATE TABLE workforce.employee_pay_config (
    tenant_id                  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                         varchar(64)  NOT NULL,
    employee_id                varchar(120) NOT NULL,
    version_no                 integer      NOT NULL CHECK (version_no >= 1),
    effective_from             date         NOT NULL,
    grade_code                 varchar(40)  CHECK (grade_code IS NULL OR grade_code ~ '^[A-Z0-9][A-Z0-9_.-]{0,39}$'),
    base_salary_xaf            bigint       CHECK (base_salary_xaf IS NULL OR (base_salary_xaf >= 0 AND base_salary_xaf <= 9999999999)),
    on_call_allowance_xaf      bigint       NOT NULL DEFAULT 0 CHECK (on_call_allowance_xaf BETWEEN 0 AND 9999999999),
    clinical_risk_allowance_xaf bigint      NOT NULL DEFAULT 0 CHECK (clinical_risk_allowance_xaf BETWEEN 0 AND 9999999999),
    transport_housing_allowance_xaf bigint  NOT NULL DEFAULT 0 CHECK (transport_housing_allowance_xaf BETWEEN 0 AND 9999999999),
    other_allowances_xaf       bigint       NOT NULL DEFAULT 0 CHECK (other_allowances_xaf BETWEEN 0 AND 9999999999),
    bonus_xaf                  bigint       NOT NULL DEFAULT 0 CHECK (bonus_xaf BETWEEN 0 AND 9999999999),
    fixed_deductions_xaf       bigint       NOT NULL DEFAULT 0 CHECK (fixed_deductions_xaf BETWEEN 0 AND 9999999999),
    overtime_rate_per_hour_xaf bigint       NOT NULL DEFAULT 0 CHECK (overtime_rate_per_hour_xaf BETWEEN 0 AND 9999999999),
    note                       varchar(500),
    created_at                 timestamptz  NOT NULL,
    created_by                 varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id),
    UNIQUE (tenant_id, employee_id, version_no),
    CONSTRAINT pay_config_has_base_or_grade CHECK (grade_code IS NOT NULL OR base_salary_xaf IS NOT NULL)
);
CREATE INDEX employee_pay_config_lookup ON workforce.employee_pay_config (tenant_id, employee_id, effective_from DESC, version_no DESC);

CREATE TABLE workforce.pay_period_settings (
    tenant_id              varchar(64)  PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    period_type            varchar(10)  NOT NULL CHECK (period_type IN ('monthly')),
    pay_day_of_month       smallint     CHECK (pay_day_of_month IS NULL OR pay_day_of_month BETWEEN 1 AND 31),
    default_payment_method varchar(100) CHECK (default_payment_method IS NULL OR btrim(default_payment_method) <> ''),
    updated_at             timestamptz  NOT NULL,
    updated_by             varchar(120) NOT NULL,
    version                bigint       NOT NULL DEFAULT 1
);

-- which login subject is this employee: lets an employee read their OWN pay configuration (and nobody else's)
CREATE TABLE workforce.employee_login_link (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    employee_id varchar(120) NOT NULL,
    subject_id  varchar(120) NOT NULL CHECK (btrim(subject_id) <> ''),
    linked_at   timestamptz  NOT NULL,
    linked_by   varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, employee_id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id),
    UNIQUE (tenant_id, subject_id)
);

-- what a generated payslip used: the pay-configuration version and the statutory set (the amounts themselves are on the payslip, frozen)
CREATE TABLE workforce.payslip_pay_source (
    tenant_id                  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    payslip_id                 varchar(120) NOT NULL,
    pay_config_id              varchar(64)  NOT NULL,
    pay_config_version         integer      NOT NULL,
    pay_config_effective_from  date         NOT NULL,
    grade_code                 varchar(40),
    base_from_scale            boolean      NOT NULL,
    statutory_set_id           bigint       NOT NULL,
    other_allowances_xaf       bigint       NOT NULL,
    bonus_xaf                  bigint       NOT NULL,
    fixed_deductions_xaf       bigint       NOT NULL,
    overtime_rate_per_hour_xaf bigint       NOT NULL,
    created_at                 timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, payslip_id),
    FOREIGN KEY (tenant_id, payslip_id) REFERENCES workforce.payslip (tenant_id, id)
);

-- tenant-first time indexes (TenantListIndexTest): the rule every tenant table listed by time must meet
CREATE INDEX pay_scale_tenant_created ON workforce.pay_scale (tenant_id, created_at DESC, id DESC);
CREATE INDEX employee_pay_config_tenant_created ON workforce.employee_pay_config (tenant_id, created_at DESC, id DESC);
CREATE INDEX payslip_pay_source_tenant_created ON workforce.payslip_pay_source (tenant_id, created_at DESC, payslip_id DESC);

SELECT platform.enable_tenant_rls('workforce.pay_scale');
SELECT platform.enable_tenant_rls('workforce.employee_pay_config');
SELECT platform.enable_tenant_rls('workforce.pay_period_settings');
SELECT platform.enable_tenant_rls('workforce.employee_login_link');
SELECT platform.enable_tenant_rls('workforce.payslip_pay_source');
GRANT SELECT, INSERT ON workforce.pay_scale TO opes_app;               -- insert-only history
GRANT SELECT, INSERT ON workforce.employee_pay_config TO opes_app;     -- insert-only history
GRANT SELECT, INSERT, UPDATE ON workforce.pay_period_settings TO opes_app;
GRANT SELECT, INSERT, UPDATE ON workforce.employee_login_link TO opes_app;
GRANT SELECT, INSERT ON workforce.payslip_pay_source TO opes_app;      -- a payslip's source never changes
