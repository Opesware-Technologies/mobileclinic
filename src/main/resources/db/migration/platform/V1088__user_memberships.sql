-- User memberships (identity bridge, threat T12 / D232): the AUTHORITATIVE record linking an external identity (Firebase uid) to exactly one
-- tenant, a facility scope and a status. The claim set published into the token (tenant_id, allowed_facility_ids, roles) is derived from this
-- table plus platform.role_assignment_events, never from client input. One subject belongs to ONE tenant (a unique index that spans tenants:
-- the token carries a single tenant_id). Nothing is hard deleted: a membership is suspended, and every change is an append-only event.
CREATE TABLE platform.user_memberships (
    tenant_id    varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    subject_id   varchar(120) NOT NULL CHECK (length(btrim(subject_id)) > 0),
    display_name varchar(160),
    status       varchar(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'suspended')),
    facility_ids text[]       NOT NULL DEFAULT '{}',
    version      bigint       NOT NULL DEFAULT 1,
    created_at   timestamptz  NOT NULL,
    created_by   varchar(120) NOT NULL,
    updated_at   timestamptz  NOT NULL,
    updated_by   varchar(120) NOT NULL,
    PRIMARY KEY (tenant_id, subject_id)
);
-- Global (not tenant-scoped) on purpose: RLS hides other tenants' rows but an index still enforces uniqueness across them.
CREATE UNIQUE INDEX user_membership_subject_unique ON platform.user_memberships (subject_id);

CREATE TABLE platform.user_membership_events (
    seq         bigint GENERATED ALWAYS AS IDENTITY,
    event_id    uuid         PRIMARY KEY,
    tenant_id   varchar(64)  NOT NULL,
    subject_id  varchar(120) NOT NULL,
    action      varchar(16)  NOT NULL CHECK (action IN ('create', 'suspend', 'reactivate', 'set_facilities', 'rename', 'claims_publish')),
    detail      text,
    actor_id    varchar(120) NOT NULL,
    reason      varchar(500),
    occurred_at timestamptz  NOT NULL,
    FOREIGN KEY (tenant_id, subject_id) REFERENCES platform.user_memberships (tenant_id, subject_id)
);
CREATE INDEX user_membership_events_idx ON platform.user_membership_events (tenant_id, subject_id, seq);

CREATE FUNCTION platform.user_membership_events_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'membership history is append-only (% on %)', TG_OP, TG_TABLE_NAME;
END
$$;
CREATE TRIGGER user_membership_events_immutable BEFORE UPDATE OR DELETE ON platform.user_membership_events FOR EACH ROW EXECUTE FUNCTION platform.user_membership_events_immutable();

SELECT platform.enable_tenant_rls('platform.user_memberships');
SELECT platform.enable_tenant_rls('platform.user_membership_events');

GRANT SELECT, INSERT, UPDATE (display_name, status, facility_ids, version, updated_at, updated_by) ON platform.user_memberships TO opes_app;
GRANT SELECT, INSERT ON platform.user_membership_events TO opes_app;
