-- Pass 3C-2: typed public-health advisories (expand step; JSON scaffold table from V8000 untouched).
-- Source: TypeScript PublicHealthAlert (types/index.ts:526-535), createPublicHealthAlert (offlineSqlEngine.ts:3609-3630).

CREATE TABLE public_health.alert (
    tenant_id         varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                varchar(120) NOT NULL,
    facility_id       varchar(64),
    title             varchar(300) NOT NULL CHECK (btrim(title) <> ''),
    category          varchar(20)  NOT NULL CHECK (category IN ('epidemic', 'vaccination', 'ministry_notice')),
    severity          varchar(10)  NOT NULL CHECK (severity IN ('low', 'medium', 'high', 'critical')),
    published_date    date         NOT NULL,
    description       text         NOT NULL CHECK (btrim(description) <> ''),
    region            varchar(120),
    action_required   text,
    published_by_actor varchar(120) NOT NULL,
    published_at      timestamptz  NOT NULL,
    version           bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE INDEX alert_published_idx ON public_health.alert (tenant_id, published_at DESC);

SELECT platform.enable_tenant_rls('public_health.alert');
GRANT SELECT, INSERT ON public_health.alert TO opes_app;               -- advisories are published once (TypeScript had no edit)
