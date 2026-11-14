-- Pass 5i: typed tariff price list (checklist 50) and general-ledger journal (checklist 55).
-- Source: TypeScript TariffPriceItem / AccountingJournalEntry (types/index.ts:736-763), getTariffPricing / updateTariffPrice / recordJournalEntry (offlineSqlEngine.ts:3974-4036). Money is whole XAF (bigint).

CREATE TABLE revenue_cycle.tariff_price (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    category             varchar(20)  NOT NULL CHECK (category IN ('consultation', 'laboratory', 'pharmacy', 'inpatient_bed', 'procedure')),
    minsante_tariff_code varchar(60)  NOT NULL CHECK (btrim(minsante_tariff_code) <> ''),
    name                 varchar(300) NOT NULL CHECK (btrim(name) <> ''),
    standard_price_xaf   bigint       NOT NULL CHECK (standard_price_xaf >= 0),
    cnps_co_pay_pct      integer      NOT NULL CHECK (cnps_co_pay_pct BETWEEN 0 AND 100),
    subsidized_price_xaf bigint       NOT NULL CHECK (subsidized_price_xaf >= 0),
    ledger_account_code  varchar(20)  NOT NULL CHECK (btrim(ledger_account_code) <> ''),
    ledger_account_name  varchar(200) NOT NULL CHECK (btrim(ledger_account_name) <> ''),
    is_tax_exempt        boolean      NOT NULL,
    last_modified_at     timestamptz  NOT NULL,
    last_modified_by_actor varchar(120) NOT NULL,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX tariff_code_uq ON revenue_cycle.tariff_price (tenant_id, minsante_tariff_code);

-- Append-only double-entry journal: debit and credit accounts, one amount. Corrections are new entries, never edits.
CREATE TABLE revenue_cycle.accounting_journal_entry (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    entry_date           timestamptz  NOT NULL,
    voucher_number       varchar(30)  NOT NULL,
    transaction_type     varchar(20)  NOT NULL CHECK (transaction_type IN ('patient_billing', 'momo_collection', 'tariff_adjustment', 'cnps_subsidy')),
    account_debit_code   varchar(20)  NOT NULL CHECK (btrim(account_debit_code) <> ''),
    account_debit_name   varchar(200) NOT NULL CHECK (btrim(account_debit_name) <> ''),
    account_credit_code  varchar(20)  NOT NULL CHECK (btrim(account_credit_code) <> ''),
    account_credit_name  varchar(200) NOT NULL CHECK (btrim(account_credit_name) <> ''),
    amount_xaf           bigint       NOT NULL CHECK (amount_xaf > 0),
    reference_id         varchar(200) NOT NULL CHECK (btrim(reference_id) <> ''),
    description          text         NOT NULL CHECK (btrim(description) <> ''),
    recorded_by_actor    varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT journal_distinct_accounts CHECK (account_debit_code <> account_credit_code)
);
CREATE UNIQUE INDEX journal_voucher_uq ON revenue_cycle.accounting_journal_entry (tenant_id, voucher_number);
CREATE INDEX journal_date_idx ON revenue_cycle.accounting_journal_entry (tenant_id, entry_date DESC, id DESC);

SELECT platform.enable_tenant_rls('revenue_cycle.tariff_price');
SELECT platform.enable_tenant_rls('revenue_cycle.accounting_journal_entry');
GRANT SELECT, INSERT, UPDATE ON revenue_cycle.tariff_price TO opes_app;       -- prices change; every price change also writes a journal entry
GRANT SELECT, INSERT ON revenue_cycle.accounting_journal_entry TO opes_app;   -- append-only ledger
