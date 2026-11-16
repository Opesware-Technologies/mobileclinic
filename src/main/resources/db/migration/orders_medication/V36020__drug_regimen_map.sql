-- W1 (D1012): which dosing regimen applies to which DRUG IDENTIFIER (stock item id / catalogue code) is clinic data, empty by default (UNSET).
-- A drug is never matched by a piece of its name.
CREATE TABLE orders_medication.drug_regimen_map (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    drug_id           varchar(120) NOT NULL,
    regimen           varchar(40)  NOT NULL CHECK (regimen IN ('ARTEMETHER_LUMEFANTRINE', 'PARACETAMOL', 'AMOXICILLIN', 'ORS', 'METFORMIN', 'AMLODIPINE', 'SALBUTAMOL', 'GENERIC')),
    signoff_reference varchar(300) NOT NULL CHECK (btrim(signoff_reference) <> ''),
    updated_by        varchar(120) NOT NULL,
    updated_at        timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, drug_id)
);
SELECT platform.enable_tenant_rls('orders_medication.drug_regimen_map');
GRANT SELECT, INSERT, UPDATE ON orders_medication.drug_regimen_map TO opes_app;
