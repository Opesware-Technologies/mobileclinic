-- Module 87: reviewer attestation of an access-rights review (ISO/IEC 27001:2022 Annex A control 5.18 'Access rights'; ISO/IEC 27002:2022 5.18). The attestation freezes
-- the SHA-256 of the report the reviewer saw. Append-only: UPDATE/DELETE blocked by trigger and not granted. The reviewer cannot also be the sole reviewed subject (checked in service).
CREATE TABLE governance.access_review_attestation (
    tenant_id     varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    seq           bigint       GENERATED ALWAYS AS IDENTITY,
    id            varchar(120) NOT NULL,
    reviewer_id   varchar(120) NOT NULL,
    decision      varchar(20)  NOT NULL CHECK (decision IN ('approved', 'changes_required')),
    comment       varchar(1000),
    report_hash   char(64)     NOT NULL CHECK (report_hash ~ '^[0-9a-f]{64}$'),
    subject_count int          NOT NULL CHECK (subject_count >= 0),
    assignment_count int       NOT NULL CHECK (assignment_count >= 0),
    attested_at   timestamptz  NOT NULL,
    CONSTRAINT access_review_comment_needed CHECK (decision = 'approved' OR length(btrim(coalesce(comment, ''))) > 0),
    PRIMARY KEY (tenant_id, id),
    UNIQUE (tenant_id, seq)
);
CREATE INDEX access_review_list_idx ON governance.access_review_attestation (tenant_id, seq DESC);
CREATE FUNCTION governance.access_review_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'access review attestations are append-only (% on %)', TG_OP, TG_TABLE_NAME USING ERRCODE = '23514'; END $$;
CREATE TRIGGER access_review_immutable BEFORE UPDATE OR DELETE ON governance.access_review_attestation FOR EACH ROW EXECUTE FUNCTION governance.access_review_immutable();
SELECT platform.enable_tenant_rls('governance.access_review_attestation');
GRANT SELECT, INSERT ON governance.access_review_attestation TO opes_app;
