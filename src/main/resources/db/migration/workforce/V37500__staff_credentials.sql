-- G3 module 70 (BUILDING, D1390): staff licence and credential register. Greenfield from the blueprint; no licence types, validity periods or alert windows are bundled
-- (kind is free text per clinic; the expiry alert window is a request parameter, never a stored default). Append-only: no DELETE grant, a credential is revoked, never removed.
CREATE TABLE workforce.staff_credential (
    tenant_id   varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id          varchar(120) NOT NULL,
    facility_id varchar(64),
    staff_id    varchar(120) NOT NULL CHECK (btrim(staff_id) <> ''),
    kind        varchar(80)  NOT NULL CHECK (btrim(kind) <> ''),
    number      varchar(120) NOT NULL CHECK (btrim(number) <> ''),
    issuer      varchar(200) NOT NULL CHECK (btrim(issuer) <> ''),
    issued_on   date         NOT NULL,
    expires_on  date,
    status      varchar(10)  NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'suspended', 'revoked')),
    note        varchar(500),
    created_by  varchar(120) NOT NULL,
    created_at  timestamptz  NOT NULL,
    updated_at  timestamptz  NOT NULL,
    version     bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT staff_credential_dates CHECK (expires_on IS NULL OR expires_on >= issued_on),
    CONSTRAINT staff_credential_unique UNIQUE (tenant_id, staff_id, kind, number)
);
CREATE INDEX staff_credential_expiry_idx ON workforce.staff_credential (tenant_id, expires_on, id) WHERE status = 'active' AND expires_on IS NOT NULL;
CREATE INDEX staff_credential_staff_idx ON workforce.staff_credential (tenant_id, staff_id, id);
SELECT platform.enable_tenant_rls('workforce.staff_credential');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_credential TO opes_app;

-- identity of the credential is frozen; only status, expiry (renewal) and note change
CREATE FUNCTION workforce.staff_credential_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.staff_id, NEW.kind, NEW.number, NEW.issuer, NEW.issued_on, NEW.facility_id, NEW.created_by, NEW.created_at)
       IS DISTINCT FROM (OLD.staff_id, OLD.kind, OLD.number, OLD.issuer, OLD.issued_on, OLD.facility_id, OLD.created_by, OLD.created_at) THEN
        RAISE EXCEPTION 'credential identity is immutable';
    END IF;
    IF OLD.status = 'revoked' THEN RAISE EXCEPTION 'a revoked credential cannot change'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER staff_credential_frozen BEFORE UPDATE ON workforce.staff_credential FOR EACH ROW EXECUTE FUNCTION workforce.staff_credential_frozen();
