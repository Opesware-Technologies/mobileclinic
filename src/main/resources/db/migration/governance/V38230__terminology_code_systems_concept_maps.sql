-- Module 90 (D1630-D1639): code systems, concept search index, versioned concept maps with maker-checker element review.
-- NO licensed terminology content is seeded or shipped (no ICD / SNOMED / LOINC): tenants register their own systems and concepts. Flag: api.governance (default OFF).
CREATE TABLE governance.code_system (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id         varchar(120) NOT NULL,
    name       varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    uri        varchar(300) NOT NULL CHECK (btrim(uri) <> ''),
    version    varchar(60)  NOT NULL CHECK (btrim(version) <> ''),
    status     varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'active', 'retired')),
    created_at timestamptz  NOT NULL,
    created_by varchar(120) NOT NULL,
    row_version bigint      NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT code_system_uri_version UNIQUE (tenant_id, uri, version)
);
CREATE INDEX code_system_tenant_created ON governance.code_system (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('governance.code_system');
GRANT SELECT, INSERT ON governance.code_system TO opes_app;
GRANT UPDATE (status, row_version) ON governance.code_system TO opes_app;

CREATE TABLE governance.code_concept (
    tenant_id      varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    code_system_id varchar(120) NOT NULL,
    code           varchar(120) NOT NULL CHECK (btrim(code) <> ''),
    display        varchar(500) NOT NULL CHECK (btrim(display) <> ''),
    code_lc        varchar(120) NOT NULL,
    display_lc     varchar(500) NOT NULL,
    created_at     timestamptz  NOT NULL,
    created_by     varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, code_system_id, code),
    FOREIGN KEY (tenant_id, code_system_id) REFERENCES governance.code_system (tenant_id, id)
);
-- tenant-first prefix indexes (case-insensitive via the stored lower-case columns)
CREATE INDEX code_concept_display_prefix ON governance.code_concept (tenant_id, display_lc text_pattern_ops, code_system_id, code);
CREATE INDEX code_concept_code_prefix ON governance.code_concept (tenant_id, code_lc text_pattern_ops, code_system_id);
SELECT platform.enable_tenant_rls('governance.code_concept');
GRANT SELECT, INSERT ON governance.code_concept TO opes_app;

CREATE TABLE governance.concept_map (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    name             varchar(200) NOT NULL CHECK (btrim(name) <> ''),
    map_version      integer      NOT NULL CHECK (map_version >= 1),
    source_system_id varchar(120) NOT NULL,
    target_system_id varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    created_by       varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT concept_map_name_version UNIQUE (tenant_id, name, map_version),
    FOREIGN KEY (tenant_id, source_system_id) REFERENCES governance.code_system (tenant_id, id),
    FOREIGN KEY (tenant_id, target_system_id) REFERENCES governance.code_system (tenant_id, id)
);
CREATE INDEX concept_map_tenant_created ON governance.concept_map (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('governance.concept_map');
GRANT SELECT, INSERT ON governance.concept_map TO opes_app;

-- Each element is a maker-checker proposal (platform.approval_guard, V36601): draft -> approved|rejected by a different person; decided rows are final and never deleted.
CREATE TABLE governance.concept_map_element (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id            varchar(120) NOT NULL,
    concept_map_id varchar(120) NOT NULL,
    source_code   varchar(120) NOT NULL CHECK (btrim(source_code) <> ''),
    target_code   varchar(120) NOT NULL CHECK (btrim(target_code) <> ''),
    status        varchar(10)  NOT NULL DEFAULT 'draft' CHECK (status IN ('draft', 'approved', 'rejected')),
    maker         varchar(120) NOT NULL,
    made_at       timestamptz  NOT NULL,
    checker       varchar(120),
    decided_at    timestamptz,
    decision_note varchar(500),
    applied_ref   varchar(120),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, concept_map_id) REFERENCES governance.concept_map (tenant_id, id),
    CONSTRAINT concept_map_element_decided CHECK ((status = 'draft') = (checker IS NULL) AND (status = 'draft') = (decided_at IS NULL)),
    CONSTRAINT concept_map_element_maker_checker CHECK (checker IS NULL OR checker <> maker)
);
CREATE INDEX concept_map_element_map ON governance.concept_map_element (tenant_id, concept_map_id, made_at DESC, id DESC);
CREATE INDEX concept_map_element_source ON governance.concept_map_element (tenant_id, concept_map_id, source_code);
CREATE TRIGGER concept_map_element_guard BEFORE INSERT OR UPDATE OR DELETE ON governance.concept_map_element FOR EACH ROW EXECUTE FUNCTION platform.approval_guard();
SELECT platform.enable_tenant_rls('governance.concept_map_element');
GRANT SELECT, INSERT ON governance.concept_map_element TO opes_app;
GRANT UPDATE (status, checker, decided_at, decision_note, applied_ref) ON governance.concept_map_element TO opes_app;
