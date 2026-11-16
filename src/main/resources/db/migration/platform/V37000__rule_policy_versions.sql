-- D1200-D1210: every clinical/commercial rule is versioned, audited, admin-editable DATA (owner provisional approval 2026-11-15: "make rules configurable").
-- One generic table for all rule families. A version is a PROPOSAL (maker) until a DIFFERENT admin approves it (checker); the platform.approval_guard() trigger
-- (V36601) refuses maker = checker, edits of a proposal and any change of a decided row, and refuses deletes, so the history of every version is retained.
-- NOTHING is seeded here: the default policy (version 0, "legacy-ported, owner-provisional") is the exact legacy-ported value set that the application falls back to
-- until a tenant has an approved, effective version. No value in this file is a clinical or commercial number.
CREATE TABLE platform.rule_policy_version (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(64)  NOT NULL,
    family            varchar(40)  NOT NULL CHECK (family ~ '^[a-z][a-z0-9_]{2,39}$'),
    version_no        integer      NOT NULL CHECK (version_no >= 1),
    label             varchar(200) NOT NULL CHECK (btrim(label) <> ''),
    signoff_reference varchar(300) NOT NULL CHECK (btrim(signoff_reference) <> ''),
    effective_from    timestamptz  NOT NULL,
    params            jsonb        NOT NULL CHECK (jsonb_typeof(params) = 'object'),
    status            varchar(12)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker             varchar(120) NOT NULL,
    proposed_at       timestamptz  NOT NULL,
    checker           varchar(120),
    decided_at        timestamptz,
    decision_note     text,
    applied_ref       varchar(64),
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, family, version_no)
);
CREATE INDEX rule_policy_version_effective ON platform.rule_policy_version (tenant_id, family, status, effective_from DESC, version_no DESC);
CREATE TRIGGER rule_policy_version_guard BEFORE INSERT OR UPDATE OR DELETE ON platform.rule_policy_version FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('platform.rule_policy_version');
GRANT SELECT, INSERT ON platform.rule_policy_version TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON platform.rule_policy_version TO opes_app;
