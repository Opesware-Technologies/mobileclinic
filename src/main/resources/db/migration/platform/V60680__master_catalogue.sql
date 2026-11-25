-- Anti-duplicate master catalogue (drugs, lab tests, imaging procedures, services) curated by the platform owner, plus the per-tenant link from
-- revenue_cycle.catalogue_item to it and the proposals of unmatched facility items.
--   * platform.mc_item          : ONE platform-level list. Every tenant session may READ it (reference data, not tenant data); only a session that
--                                 carries a verified platform actor (app.platform_actor, bound by the service after the platform_admin role check,
--                                 same trust boundary as the control-plane cp_* functions) may write. Never deleted: deprecated or merged-into.
--   * platform.mc_item_history  : insert-only version log of every master change (who, when, full snapshot).
--   * platform.mc_proposal      : a facility's unmatched item proposed for addition. Tenant-isolated (tenant sees its own) + readable/decidable by
--                                 the platform actor. A decision is applied to the tenant's catalogue item lazily, inside that tenant's own session.
-- Starts EMPTY: the platform owner fills it (import / API); nothing clinical is invented here.

CREATE TABLE platform.mc_item (
    id              varchar(64)  PRIMARY KEY,
    item_type       varchar(12)  NOT NULL CHECK (item_type IN ('drug', 'lab_test', 'imaging', 'service')),
    name            varchar(300) NOT NULL CHECK (btrim(name) <> ''),
    name_key        varchar(400) NOT NULL CHECK (btrim(name_key) <> ''),
    strength        varchar(80),
    form            varchar(60),
    route           varchar(60),
    atc_code        varchar(10),
    loinc_code      varchar(20),
    specimen        varchar(80),
    unit            varchar(40),
    reference_range varchar(120),
    modality        varchar(40),
    body_part       varchar(80),
    category        varchar(80),
    synonyms        text         NOT NULL DEFAULT '',
    status          varchar(12)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'deprecated', 'merged')),
    merged_into     varchar(64)  REFERENCES platform.mc_item (id),
    version         bigint       NOT NULL DEFAULT 1,
    created_by      varchar(120) NOT NULL,
    created_at      timestamptz  NOT NULL,
    updated_by      varchar(120) NOT NULL,
    updated_at      timestamptz  NOT NULL,
    CONSTRAINT mc_item_merge_ck CHECK ((status = 'merged') = (merged_into IS NOT NULL))
);
-- the dedupe rule of the platform list itself: one live entry per type + normalised identity (name | strength | form)
CREATE UNIQUE INDEX mc_item_key_uq ON platform.mc_item (item_type, name_key) WHERE status <> 'merged';
CREATE INDEX mc_item_type_idx ON platform.mc_item (item_type, status, id);
CREATE INDEX mc_item_merged_into_idx ON platform.mc_item (merged_into) WHERE merged_into IS NOT NULL;

CREATE TABLE platform.mc_item_history (
    id       bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    item_id  varchar(64)  NOT NULL REFERENCES platform.mc_item (id),
    version  bigint       NOT NULL,
    action   varchar(20)  NOT NULL,
    actor    varchar(120) NOT NULL,
    at       timestamptz  NOT NULL,
    snapshot text         NOT NULL
);
CREATE INDEX mc_item_history_item_idx ON platform.mc_item_history (item_id, id);

CREATE TABLE platform.mc_proposal (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(64)  NOT NULL,
    item_type         varchar(12)  NOT NULL CHECK (item_type IN ('drug', 'lab_test', 'imaging', 'service')),
    proposed_name     varchar(300) NOT NULL CHECK (btrim(proposed_name) <> ''),
    detail            varchar(500),
    catalogue_item_id varchar(120),
    status            varchar(10)  NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'merged', 'rejected')),
    master_item_id    varchar(64)  REFERENCES platform.mc_item (id),
    created_by        varchar(120) NOT NULL,
    created_at        timestamptz  NOT NULL,
    decided_by        varchar(120),
    decided_at        timestamptz,
    note              varchar(300),
    applied           boolean      NOT NULL DEFAULT false,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT mc_proposal_decision_ck CHECK ((status IN ('accepted', 'merged')) = (master_item_id IS NOT NULL))
);
-- one OPEN proposal per facility item (a re-proposal while pending is a no-op)
CREATE UNIQUE INDEX mc_proposal_open_uq ON platform.mc_proposal (tenant_id, catalogue_item_id) WHERE status = 'pending' AND catalogue_item_id IS NOT NULL;
CREATE INDEX mc_proposal_status_idx ON platform.mc_proposal (status, created_at, id);
CREATE INDEX mc_proposal_master_idx ON platform.mc_proposal (master_item_id) WHERE master_item_id IS NOT NULL;
CREATE INDEX mc_proposal_unapplied_idx ON platform.mc_proposal (tenant_id) WHERE status <> 'pending' AND NOT applied;

ALTER TABLE platform.mc_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.mc_item FORCE ROW LEVEL SECURITY;
ALTER TABLE platform.mc_item_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE platform.mc_item_history FORCE ROW LEVEL SECURITY;
-- read: any tenant-bound session; write: only with a verified platform actor
CREATE POLICY mc_item_read ON platform.mc_item AS PERMISSIVE FOR SELECT TO opes_app USING (platform.current_tenant_id() IS NOT NULL);
CREATE POLICY mc_item_platform_write ON platform.mc_item AS PERMISSIVE FOR ALL TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL) WITH CHECK (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);
CREATE POLICY mc_item_history_platform ON platform.mc_item_history AS PERMISSIVE FOR ALL TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL) WITH CHECK (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);

SELECT platform.enable_tenant_rls('platform.mc_proposal');
CREATE POLICY mc_proposal_platform ON platform.mc_proposal AS PERMISSIVE FOR ALL TO opes_app
    USING (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL) WITH CHECK (NULLIF(current_setting('app.platform_actor', true), '') IS NOT NULL);

GRANT SELECT, INSERT, UPDATE ON platform.mc_item TO opes_app;           -- never deleted (deprecated / merged)
GRANT SELECT, INSERT ON platform.mc_item_history TO opes_app;           -- insert-only log
GRANT USAGE ON SEQUENCE platform.mc_item_history_id_seq TO opes_app;
GRANT SELECT, INSERT, UPDATE ON platform.mc_proposal TO opes_app;

-- tenant link: a facility item REFERENCES the master entry; unique per tenant per master item (the anti-duplicate rule for the facility list)
ALTER TABLE revenue_cycle.catalogue_item ADD COLUMN master_item_id varchar(64) REFERENCES platform.mc_item (id);
ALTER TABLE revenue_cycle.catalogue_item ADD COLUMN master_status varchar(16) NOT NULL DEFAULT 'unmatched' CHECK (master_status IN ('linked', 'unmatched', 'pending_review'));
ALTER TABLE revenue_cycle.catalogue_item ADD CONSTRAINT catalogue_item_master_link_ck CHECK ((master_status = 'linked') = (master_item_id IS NOT NULL));
CREATE UNIQUE INDEX catalogue_item_master_uq ON revenue_cycle.catalogue_item (tenant_id, master_item_id) WHERE master_item_id IS NOT NULL;
CREATE INDEX catalogue_item_master_fk_idx ON revenue_cycle.catalogue_item (master_item_id) WHERE master_item_id IS NOT NULL;
