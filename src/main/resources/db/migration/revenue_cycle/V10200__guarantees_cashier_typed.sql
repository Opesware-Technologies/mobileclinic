-- Pass 3C-3: typed payer conventions, letters of guarantee (prise en charge, PEC) with a consumption ledger, and cashier shifts with payment attribution.
-- Source: TypeScript PayerConvention/LetterOfGuarantee/CashierShiftRecord (types/index.ts:1531-1587), createPayerConvention / issueLetterOfGuarantee /
-- consumePriseEnChargeAmount / openCashierShift / closeCashierShift (offlineSqlEngine.ts:5896-6040) and wave1Engine.ts:89-180. Money is whole XAF (bigint).

CREATE TABLE revenue_cycle.payer_convention (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    convention_code      varchar(40)  NOT NULL,
    payer_name           varchar(200) NOT NULL CHECK (btrim(payer_name) <> ''),
    payer_type           varchar(30)  NOT NULL CHECK (payer_type IN ('national_social_security', 'private_insurer', 'mutuelle_de_sante', 'csu_uhc', 'ngo_sponsor')),
    negotiated_discount_pct integer   NOT NULL CHECK (negotiated_discount_pct BETWEEN 0 AND 100),
    default_co_pay_pct   integer      NOT NULL CHECK (default_co_pay_pct BETWEEN 0 AND 100),
    annual_ceiling_per_beneficiary_xaf bigint NOT NULL CHECK (annual_ceiling_per_beneficiary_xaf >= 0),
    claim_submission_channel varchar(20) NOT NULL CHECK (claim_submission_channel IN ('API_REST', 'EDI_837', 'PAPER_BORDEREAU', 'PORTAL')),
    payment_terms_days   integer      NOT NULL CHECK (payment_terms_days >= 0),
    valid_from           date         NOT NULL,
    valid_until          date         NOT NULL,
    status               varchar(10)  NOT NULL CHECK (status IN ('active', 'pending', 'suspended', 'expired')),
    contact_person       varchar(200),
    contact_phone        varchar(60),
    created_by_actor     varchar(120) NOT NULL,
    created_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT convention_validity CHECK (valid_from <= valid_until)
);
CREATE UNIQUE INDEX convention_code_uq ON revenue_cycle.payer_convention (tenant_id, convention_code);

CREATE TABLE revenue_cycle.letter_of_guarantee (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    pec_number         varchar(40)  NOT NULL,
    patient_id         varchar(120) NOT NULL,
    patient_name       varchar(200) NOT NULL,
    convention_id      varchar(120) NOT NULL,
    payer_name         varchar(200) NOT NULL,
    coverage_pct       integer      NOT NULL CHECK (coverage_pct BETWEEN 0 AND 100),
    ceiling_amount_xaf bigint       NOT NULL CHECK (ceiling_amount_xaf >= 0),
    consumed_amount_xaf bigint      NOT NULL DEFAULT 0 CHECK (consumed_amount_xaf >= 0),
    covered_services   jsonb        NOT NULL CHECK (jsonb_typeof(covered_services) = 'array'),
    issued_at          date         NOT NULL,
    expires_at         date         NOT NULL,
    authorized_by_actor varchar(120) NOT NULL,
    diagnosis_code     varchar(40),
    status             varchar(10)  NOT NULL CHECK (status IN ('active', 'exhausted', 'expired', 'revoked')),
    notes              text,
    version            bigint       NOT NULL DEFAULT 1,
    created_at         timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, convention_id) REFERENCES revenue_cycle.payer_convention (tenant_id, id),
    CONSTRAINT pec_consumed_le_ceiling CHECK (consumed_amount_xaf <= ceiling_amount_xaf),
    CONSTRAINT pec_dates CHECK (issued_at <= expires_at),
    CONSTRAINT pec_exhausted_consistent CHECK (status <> 'exhausted' OR consumed_amount_xaf = ceiling_amount_xaf)
);
CREATE UNIQUE INDEX pec_number_uq ON revenue_cycle.letter_of_guarantee (tenant_id, pec_number);
CREATE INDEX pec_patient_idx ON revenue_cycle.letter_of_guarantee (tenant_id, patient_id, issued_at DESC);

CREATE TABLE revenue_cycle.pec_consumption (
    tenant_id    varchar(64)  NOT NULL,
    id           bigint GENERATED ALWAYS AS IDENTITY,
    pec_id       varchar(120) NOT NULL,
    facility_id  varchar(64),
    amount_xaf   bigint       NOT NULL CHECK (amount_xaf > 0),
    reference    varchar(200),
    consumed_by_actor varchar(120) NOT NULL,
    consumed_at  timestamptz  NOT NULL,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, pec_id) REFERENCES revenue_cycle.letter_of_guarantee (tenant_id, id)
);

CREATE TABLE revenue_cycle.cashier_shift (
    tenant_id          varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                 varchar(120) NOT NULL,
    facility_id        varchar(64),
    shift_code         varchar(40)  NOT NULL,
    cashier_actor      varchar(120) NOT NULL,
    cashier_name       varchar(200) NOT NULL,
    desk_name          varchar(120) NOT NULL CHECK (btrim(desk_name) <> ''),
    opened_at          timestamptz  NOT NULL,
    closed_at          timestamptz,
    status             varchar(20)  NOT NULL CHECK (status IN ('open', 'closed_balanced', 'closed_variance')),
    opening_float_xaf  bigint       NOT NULL CHECK (opening_float_xaf >= 0),
    cash_collected_xaf bigint       NOT NULL DEFAULT 0 CHECK (cash_collected_xaf >= 0),
    mtn_momo_collected_xaf bigint   NOT NULL DEFAULT 0 CHECK (mtn_momo_collected_xaf >= 0),
    orange_money_collected_xaf bigint NOT NULL DEFAULT 0 CHECK (orange_money_collected_xaf >= 0),
    insurance_pec_vouchers_xaf bigint NOT NULL DEFAULT 0 CHECK (insurance_pec_vouchers_xaf >= 0),
    refunds_disbursed_xaf bigint    NOT NULL DEFAULT 0 CHECK (refunds_disbursed_xaf >= 0),     -- no refund workflow exists yet (stays 0)
    expected_closing_cash_xaf bigint NOT NULL,
    counted_physical_cash_xaf bigint CHECK (counted_physical_cash_xaf >= 0),
    variance_xaf       bigint,
    supervisor_sign_off varchar(200),
    notes              text,
    version            bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT shift_expected_consistent CHECK (expected_closing_cash_xaf = opening_float_xaf + cash_collected_xaf - refunds_disbursed_xaf),
    CONSTRAINT shift_closed_consistent CHECK ((status = 'open') = (closed_at IS NULL)
        AND (status = 'open' OR (counted_physical_cash_xaf IS NOT NULL AND variance_xaf = counted_physical_cash_xaf - expected_closing_cash_xaf AND supervisor_sign_off IS NOT NULL))
        AND (status <> 'closed_balanced' OR variance_xaf = 0) AND (status <> 'closed_variance' OR variance_xaf <> 0))
);
CREATE UNIQUE INDEX shift_code_uq ON revenue_cycle.cashier_shift (tenant_id, shift_code);
-- a cashier has at most one open shift, so a payment can be attributed unambiguously (TypeScript did not check)
CREATE UNIQUE INDEX shift_one_open_per_cashier_uq ON revenue_cycle.cashier_shift (tenant_id, cashier_actor) WHERE status = 'open';

ALTER TABLE revenue_cycle.payment ADD COLUMN shift_id varchar(120);
ALTER TABLE revenue_cycle.payment ADD CONSTRAINT payment_shift_fk FOREIGN KEY (tenant_id, shift_id) REFERENCES revenue_cycle.cashier_shift (tenant_id, id);

SELECT platform.enable_tenant_rls('revenue_cycle.payer_convention');
SELECT platform.enable_tenant_rls('revenue_cycle.letter_of_guarantee');
SELECT platform.enable_tenant_rls('revenue_cycle.pec_consumption');
SELECT platform.enable_tenant_rls('revenue_cycle.cashier_shift');
GRANT SELECT, INSERT ON revenue_cycle.payer_convention TO opes_app;           -- conventions are registered once (no edit workflow existed)
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.letter_of_guarantee TO opes_app;
GRANT SELECT, INSERT ON revenue_cycle.pec_consumption TO opes_app;            -- consumption is an append-only ledger
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.cashier_shift TO opes_app;
