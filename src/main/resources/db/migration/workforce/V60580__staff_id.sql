-- Staff IDs (feat/staff-id-profile). Every staff record gets an immutable, tenant-unique staff ID "<PREFIX>-<6 digits>" at creation (BEFORE INSERT trigger, so every
-- insert path - onboarding, legacy import, owner SQL - is covered) and existing rows are backfilled below. The prefix is chosen from the staff member's role code AT ISSUANCE
-- (per-tenant override table workforce.staff_id_prefix, else the built-in defaults in workforce.default_staff_id_prefix). The number is a per-tenant, per-prefix counter in
-- workforce.sequence_counter (name 'staff_id', scope = prefix): never reused, gaps allowed (a rolled-back insert burns its number only if the counter row committed).
-- Industry practice: an identifier must not encode mutable data beyond issuance. A later change of department or role keeps the ORIGINAL staff ID; the change is recorded in
-- workforce.staff_assignment_history and the CURRENT department is shown separately. See docs/STAFF_ID.md.

ALTER TABLE workforce.staff_employee ADD COLUMN staff_role_code varchar(40) CHECK (staff_role_code IS NULL OR staff_role_code ~ '^[a-z][a-z0-9_]{1,38}$');
ALTER TABLE workforce.staff_employee ADD COLUMN staff_id varchar(24) CHECK (staff_id IS NULL OR staff_id ~ '^[A-Z]{2,6}-[0-9]{6,}$');

CREATE TABLE workforce.staff_id_prefix (
    tenant_id  varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    role_code  varchar(40)  NOT NULL CHECK (role_code ~ '^[a-z][a-z0-9_]{1,38}$'),
    prefix     varchar(6)   NOT NULL CHECK (prefix ~ '^[A-Z]{2,6}$'),
    updated_at timestamptz  NOT NULL,
    updated_by varchar(120) NOT NULL,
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

-- Backfill: per tenant (forced RLS binds the owner too), oldest record first.
DO $$
DECLARE t record; e record;
BEGIN
    FOR t IN SELECT tenant_id FROM platform.tenants LOOP
        PERFORM set_config('app.tenant_id', t.tenant_id, true);
        FOR e IN SELECT id, role FROM workforce.staff_employee WHERE tenant_id = t.tenant_id AND staff_id IS NULL ORDER BY created_at, id LOOP
            UPDATE workforce.staff_employee SET staff_role_code = workforce.role_code_of_title(e.role),
                   staff_id = workforce.issue_staff_id(t.tenant_id, workforce.role_code_of_title(e.role))
             WHERE tenant_id = t.tenant_id AND id = e.id;
        END LOOP;
    END LOOP;
    PERFORM set_config('app.tenant_id', '', true);
END $$;

ALTER TABLE workforce.staff_employee ALTER COLUMN staff_id SET NOT NULL;
ALTER TABLE workforce.staff_employee ALTER COLUMN staff_role_code SET NOT NULL;
CREATE UNIQUE INDEX staff_employee_staff_id_uq ON workforce.staff_employee (tenant_id, staff_id);

-- Login by staff ID (native-auth broker): resolved BEFORE a tenant is known. Same shape as user_membership_auth_lookup (V1230): a SELECT-only policy exposing exactly the
-- rows whose staff ID equals a transaction-local setting that only the resolver (JdbcStaffIdDirectory) sets. No other column is read by the resolver.
CREATE POLICY staff_id_auth_lookup ON workforce.staff_employee AS PERMISSIVE FOR SELECT
    USING (staff_id = NULLIF(current_setting('app.staff_id_lookup', true), ''));
CREATE POLICY staff_id_auth_lookup ON workforce.employee_login_link AS PERMISSIVE FOR SELECT
    USING (NULLIF(current_setting('app.staff_id_lookup', true), '') IS NOT NULL
           AND EXISTS (SELECT 1 FROM workforce.staff_employee e WHERE e.tenant_id = employee_login_link.tenant_id AND e.id = employee_login_link.employee_id
                       AND e.staff_id = NULLIF(current_setting('app.staff_id_lookup', true), '')));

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
