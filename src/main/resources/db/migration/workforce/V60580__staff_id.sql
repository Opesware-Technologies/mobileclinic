-- Staff IDs (feat/staff-id-profile). Every staff record gets an immutable, tenant-unique staff ID "<PREFIX>-<6 digits>" at creation (BEFORE INSERT trigger, so every
-- insert path - onboarding, legacy import, owner SQL - is covered) and existing rows are backfilled below. The prefix is chosen from the staff member's role code AT ISSUANCE
-- (per-tenant override table workforce.staff_id_prefix, else the built-in defaults in workforce.default_staff_id_prefix). The number is a per-tenant, per-prefix counter in
-- workforce.sequence_counter (name 'staff_id', scope = prefix): never reused, gaps allowed (a rolled-back insert burns its number only if the counter row committed).
-- Industry practice: an identifier must not encode mutable data beyond issuance. A later change of department or role keeps the ORIGINAL staff ID; the change is recorded in
-- workforce.staff_assignment_history and the CURRENT department is shown separately. See docs/STAFF_ID.md.
--
-- Locking / size assumptions (Flyway runs this file in ONE transaction, so CREATE INDEX CONCURRENTLY is not possible): the backfill is one set-based UPDATE per
-- tenant (no per-row function calls) and the counters are written once per (tenant, prefix); staff_employee holds staff records only (expected well under
-- 10^5 rows in total across tenants), so the ACCESS EXCLUSIVE lock taken by ALTER ... SET NOT NULL and the unique index build lasts well under a second.
-- Larger installations: run the backfill UPDATE and the index (CONCURRENTLY) by hand in a maintenance window first; every statement below is then a no-op.

ALTER TABLE workforce.staff_employee ADD COLUMN staff_role_code varchar(40) CHECK (staff_role_code IS NULL OR staff_role_code ~ '^[a-z][a-z0-9_]{1,38}$');
ALTER TABLE workforce.staff_employee ADD COLUMN staff_id varchar(24) CHECK (staff_id IS NULL OR staff_id ~ '^[A-Z]{2,6}-[0-9]{6,}$');

CREATE TABLE workforce.staff_id_prefix (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    role_code  varchar(40)  NOT NULL CHECK (role_code ~ '^[a-z][a-z0-9_]{1,38}$'),
    prefix     varchar(6)   NOT NULL CHECK (prefix ~ '^[A-Z]{2,6}$'),
    updated_at timestamptz  NOT NULL,
    updated_by varchar(120) NOT NULL,
    version    bigint       NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, role_code)
);
CREATE INDEX staff_id_prefix_tenant_created ON workforce.staff_id_prefix (tenant_id, created_at DESC, role_code DESC);
SELECT platform.enable_tenant_rls('workforce.staff_id_prefix');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_id_prefix TO opes_app;

-- department / role changes after issuance (append-only); the staff ID itself never changes
CREATE TABLE workforce.staff_assignment_history (
    tenant_id       varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id              uuid         NOT NULL,
    employee_id     varchar(120) NOT NULL,
    staff_id        varchar(24),
    from_department varchar(30),
    to_department   varchar(30),
    from_role_code  varchar(40),
    to_role_code    varchar(40),
    changed_at      timestamptz  NOT NULL,
    changed_by      varchar(120),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, employee_id) REFERENCES workforce.staff_employee (tenant_id, id)
);
CREATE INDEX staff_assignment_history_emp ON workforce.staff_assignment_history (tenant_id, employee_id, changed_at DESC);
CREATE INDEX staff_assignment_history_tenant_created ON workforce.staff_assignment_history (tenant_id, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('workforce.staff_assignment_history');
GRANT SELECT, INSERT ON workforce.staff_assignment_history TO opes_app;

-- Built-in defaults (a tenant overrides any of them in workforce.staff_id_prefix). Unknown role codes get STF.
CREATE FUNCTION workforce.default_staff_id_prefix(role_code text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE role_code
        WHEN 'pharmacist' THEN 'PHARM' WHEN 'nurse' THEN 'NURS' WHEN 'triage_nurse' THEN 'NURS' WHEN 'clinician' THEN 'DOC'
        WHEN 'lab_technician' THEN 'LAB' WHEN 'radiographer' THEN 'RAD' WHEN 'cashier' THEN 'CASH' WHEN 'accountant' THEN 'ACC'
        WHEN 'hr_payroll' THEN 'HR' WHEN 'admin' THEN 'ADM' ELSE 'STF' END $$;

-- Role code implied by the HR job title when none was given explicitly.
CREATE FUNCTION workforce.role_code_of_title(title text) RETURNS text LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE title
        WHEN 'Medical Director' THEN 'clinician' WHEN 'Senior Clinician' THEN 'clinician' WHEN 'Triage Nurse' THEN 'triage_nurse' WHEN 'Ward Matron' THEN 'nurse'
        WHEN 'Head Pharmacist' THEN 'pharmacist' WHEN 'Lab Scientist' THEN 'lab_technician' WHEN 'Billing & Cashier' THEN 'cashier' ELSE 'staff' END $$;

-- Issues the next staff ID for a tenant and role code. Runs as the caller (RLS applies: the tenant must be the bound tenant).
CREATE FUNCTION workforce.issue_staff_id(p_tenant text, p_role_code text) RETURNS text LANGUAGE plpgsql AS $$
DECLARE
    v_prefix text;
    v_next bigint;
BEGIN
    SELECT prefix INTO v_prefix FROM workforce.staff_id_prefix WHERE tenant_id = p_tenant AND role_code = p_role_code;
    IF v_prefix IS NULL THEN v_prefix := workforce.default_staff_id_prefix(p_role_code); END IF;
    INSERT INTO workforce.sequence_counter (tenant_id, name, scope, next_value) VALUES (p_tenant, 'staff_id', v_prefix, 1) ON CONFLICT (tenant_id, name, scope) DO NOTHING;
    UPDATE workforce.sequence_counter SET next_value = next_value + 1 WHERE tenant_id = p_tenant AND name = 'staff_id' AND scope = v_prefix RETURNING next_value - 1 INTO v_next;
    RETURN v_prefix || '-' || lpad(v_next::text, 6, '0');
END $$;
REVOKE ALL ON FUNCTION workforce.default_staff_id_prefix(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION workforce.role_code_of_title(text) FROM PUBLIC;
REVOKE ALL ON FUNCTION workforce.issue_staff_id(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION workforce.default_staff_id_prefix(text) TO opes_app;
GRANT EXECUTE ON FUNCTION workforce.role_code_of_title(text) TO opes_app;
GRANT EXECUTE ON FUNCTION workforce.issue_staff_id(text, text) TO opes_app;

CREATE FUNCTION workforce.staff_id_assign() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.staff_role_code IS NULL THEN NEW.staff_role_code := workforce.role_code_of_title(NEW.role); END IF;
        IF NEW.staff_id IS NULL THEN NEW.staff_id := workforce.issue_staff_id(NEW.tenant_id, NEW.staff_role_code); END IF;
        RETURN NEW;
    END IF;
    -- UPDATE: the staff ID is immutable once issued
    IF OLD.staff_id IS NOT NULL AND NEW.staff_id IS DISTINCT FROM OLD.staff_id THEN RAISE EXCEPTION 'staff ID is immutable once issued'; END IF;
    IF NEW.staff_role_code IS NULL THEN NEW.staff_role_code := OLD.staff_role_code; END IF;
    IF OLD.staff_id IS NOT NULL AND (NEW.department IS DISTINCT FROM OLD.department OR NEW.staff_role_code IS DISTINCT FROM OLD.staff_role_code) THEN
        INSERT INTO workforce.staff_assignment_history (tenant_id, id, employee_id, staff_id, from_department, to_department, from_role_code, to_role_code, changed_at, changed_by)
        VALUES (NEW.tenant_id, gen_random_uuid(), NEW.id, NEW.staff_id, OLD.department, NEW.department, OLD.staff_role_code, NEW.staff_role_code, now(),
                NULLIF(current_setting('app.actor_id', true), ''));
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER staff_id_assign BEFORE INSERT OR UPDATE ON workforce.staff_employee FOR EACH ROW EXECUTE FUNCTION workforce.staff_id_assign();

-- Backfill: per tenant (forced RLS binds the owner too), one set-based UPDATE numbering each prefix oldest record first (the prefix table is new, so the
-- built-in defaults apply), then the counter of each (tenant, prefix) is set past the highest number issued.
DO $$
DECLARE t record;
BEGIN
    FOR t IN SELECT tenant_id FROM platform.tenants LOOP
        PERFORM set_config('app.tenant_id', t.tenant_id, true);
        UPDATE workforce.staff_employee e
           SET staff_role_code = x.rc, staff_id = x.prefix || '-' || lpad(x.n::text, 6, '0')
          FROM (SELECT id, rc, workforce.default_staff_id_prefix(rc) AS prefix,
                       row_number() OVER (PARTITION BY workforce.default_staff_id_prefix(rc) ORDER BY created_at, id) AS n
                  FROM (SELECT id, created_at, workforce.role_code_of_title(role) AS rc FROM workforce.staff_employee
                         WHERE tenant_id = t.tenant_id AND staff_id IS NULL) r) x
         WHERE e.tenant_id = t.tenant_id AND e.id = x.id;
        INSERT INTO workforce.sequence_counter (tenant_id, name, scope, next_value)
        SELECT t.tenant_id, 'staff_id', split_part(staff_id, '-', 1), max(split_part(staff_id, '-', 2)::bigint) + 1
          FROM workforce.staff_employee WHERE tenant_id = t.tenant_id AND staff_id IS NOT NULL GROUP BY split_part(staff_id, '-', 1)
        ON CONFLICT (tenant_id, name, scope) DO UPDATE SET next_value = GREATEST(workforce.sequence_counter.next_value, excluded.next_value);
    END LOOP;
    PERFORM set_config('app.tenant_id', '', true);
END $$;

ALTER TABLE workforce.staff_employee ALTER COLUMN staff_id SET NOT NULL;
ALTER TABLE workforce.staff_employee ALTER COLUMN staff_role_code SET NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS staff_employee_staff_id_uq ON workforce.staff_employee (tenant_id, staff_id);

-- Login by staff ID (native-auth broker): resolved BEFORE a tenant is known. Staff IDs are unique PER TENANT only (and sequential), so the login REQUIRES a tenant hint
-- (the clinic's tenant code typed or picked in the app): the pair (tenant, staff ID) is unambiguous. No policy opens staff_employee or employee_login_link to opes_app:
-- the resolver calls ONE SECURITY DEFINER function that returns only the linked Keycloak subject (no other column, no row). The function is owned by a dedicated NOLOGIN,
-- NOBYPASSRLS role (V1004/V1070 pattern) holding column-level SELECT on exactly the columns it reads, and the only policies that match are restricted TO that role and
-- to the (tenant, staff ID) pair the function itself sets for the duration of the call.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'opes_staff_id_resolver') THEN
        CREATE ROLE opes_staff_id_resolver NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
    END IF;
END
$$;
GRANT USAGE ON SCHEMA workforce TO opes_staff_id_resolver;
GRANT SELECT (tenant_id, id, staff_id, status) ON workforce.staff_employee TO opes_staff_id_resolver;
GRANT SELECT (tenant_id, employee_id, subject_id) ON workforce.employee_login_link TO opes_staff_id_resolver;
CREATE POLICY staff_id_resolver_lookup ON workforce.staff_employee AS PERMISSIVE FOR SELECT TO opes_staff_id_resolver
    USING (tenant_id || '|' || staff_id = NULLIF(current_setting('app.staff_id_resolve', true), ''));
CREATE POLICY staff_id_resolver_lookup ON workforce.employee_login_link AS PERMISSIVE FOR SELECT TO opes_staff_id_resolver
    USING (tenant_id = NULLIF(split_part(current_setting('app.staff_id_resolve', true), '|', 1), ''));

-- Keycloak subject linked to (tenant, staff ID); NULL when unknown, offboarded, not linked or not exactly one match.
CREATE FUNCTION workforce.staff_login_subject(p_tenant text, p_staff_id text) RETURNS text
    LANGUAGE plpgsql VOLATILE SECURITY DEFINER
    SET search_path = pg_catalog
AS $$
DECLARE v_subject text; v_count int;
BEGIN
    IF p_tenant IS NULL OR p_staff_id IS NULL OR p_tenant !~ '^[A-Za-z0-9_.-]{1,64}$' OR p_staff_id !~ '^[A-Z]{2,6}-[0-9]{6,}$' THEN RETURN NULL; END IF;
    PERFORM pg_catalog.set_config('app.staff_id_resolve', p_tenant || '|' || p_staff_id, true);
    SELECT count(*), min(l.subject_id) INTO v_count, v_subject
      FROM workforce.staff_employee e JOIN workforce.employee_login_link l ON l.tenant_id = e.tenant_id AND l.employee_id = e.id
     WHERE e.tenant_id = p_tenant AND e.staff_id = p_staff_id AND e.status <> 'offboarded';
    PERFORM pg_catalog.set_config('app.staff_id_resolve', '', true);
    RETURN CASE WHEN v_count = 1 THEN v_subject END;
END $$;

GRANT opes_staff_id_resolver TO CURRENT_USER;
GRANT CREATE ON SCHEMA workforce TO opes_staff_id_resolver;
ALTER FUNCTION workforce.staff_login_subject(text, text) OWNER TO opes_staff_id_resolver;
REVOKE CREATE ON SCHEMA workforce FROM opes_staff_id_resolver;
REVOKE opes_staff_id_resolver FROM CURRENT_USER;   -- the migration role keeps no membership in the resolver role
REVOKE ALL ON FUNCTION workforce.staff_login_subject(text, text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION workforce.staff_login_subject(text, text) TO opes_app;

-- Keycloak sync: when a staff record is linked to a login, publish the staff ID for the identity sync (attribute "staffId").
CREATE FUNCTION workforce.staff_login_linked_event() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_staff text; v_fac text;
BEGIN
    SELECT staff_id, facility_id INTO v_staff, v_fac FROM workforce.staff_employee WHERE tenant_id = NEW.tenant_id AND id = NEW.employee_id;
    INSERT INTO platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload)
    VALUES (gen_random_uuid(), NEW.tenant_id, v_fac, 'staff_employee', NEW.employee_id, 'workforce.staff_login.linked',
            jsonb_build_object('employeeId', NEW.employee_id, 'staffId', v_staff, 'subjectId', NEW.subject_id, 'keycloakAttribute', 'staffId'));
    RETURN NEW;
END $$;
CREATE TRIGGER staff_login_linked_event AFTER INSERT OR UPDATE OF subject_id ON workforce.employee_login_link FOR EACH ROW EXECUTE FUNCTION workforce.staff_login_linked_event();
