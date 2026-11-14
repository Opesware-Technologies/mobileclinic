-- Pass 4A: typed staff shifts (expand step; JSON scaffold table workforce.staff_shifts from V12000 left untouched).
-- Source: TypeScript StaffShift (types/index.ts:293), createShift/getStaffShifts (offlineSqlEngine.ts:3221-3236).
-- TypeScript defects fixed here: id from Date.now(), userId invented by the UI (staff-NNNN), no end>start check, no overlap check, no status vocabulary enforcement.

CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE workforce.shift (
    tenant_id        varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id               varchar(120) NOT NULL,
    facility_id      varchar(64),
    user_id          varchar(120) NOT NULL CHECK (btrim(user_id) <> ''),
    user_name        varchar(200) NOT NULL CHECK (btrim(user_name) <> ''),
    start_time       timestamptz  NOT NULL,
    end_time         timestamptz  NOT NULL,
    role             varchar(120) NOT NULL CHECK (btrim(role) <> ''),
    assigned_area    varchar(120) NOT NULL CHECK (btrim(assigned_area) <> ''),
    status           varchar(10)  NOT NULL CHECK (status IN ('scheduled', 'active', 'completed', 'absent')),
    created_by_actor varchar(120) NOT NULL,
    created_at       timestamptz  NOT NULL,
    version          bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT shift_end_after_start CHECK (end_time > start_time),
    -- one person cannot hold two overlapping shifts (an absent shift frees its slot)
    CONSTRAINT shift_no_overlap_per_user EXCLUDE USING gist (tenant_id WITH =, user_id WITH =, tstzrange(start_time, end_time) WITH &&) WHERE (status <> 'absent')
);
CREATE INDEX shift_start_idx ON workforce.shift (tenant_id, start_time DESC, id DESC);

SELECT platform.enable_tenant_rls('workforce.shift');
GRANT SELECT, INSERT, UPDATE ON workforce.shift TO opes_app;     -- no DELETE: a cancelled shift is marked absent, never removed

-- only the status may change after creation; the schedule itself is immutable
CREATE FUNCTION workforce.shift_schedule_frozen() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.user_id, NEW.user_name, NEW.start_time, NEW.end_time, NEW.role, NEW.assigned_area, NEW.facility_id, NEW.created_by_actor, NEW.created_at)
       IS DISTINCT FROM (OLD.user_id, OLD.user_name, OLD.start_time, OLD.end_time, OLD.role, OLD.assigned_area, OLD.facility_id, OLD.created_by_actor, OLD.created_at) THEN
        RAISE EXCEPTION 'shift schedule is immutable; only the status changes';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER shift_schedule_frozen BEFORE UPDATE ON workforce.shift FOR EACH ROW EXECUTE FUNCTION workforce.shift_schedule_frozen();
