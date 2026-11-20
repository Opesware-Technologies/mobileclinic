-- Staff self-service on the roster ("My shifts", mobile): tenant settings, clock in/out, swap and cover requests (colleague accepts, HR/manager approves),
-- time-off requests (no leave module exists yet; HR approves) and unavailable days for planning. Every table: forced tenant RLS, no DELETE grant.
-- No threshold is invented: every grace period, reminder lead time and clock-in window is NULL (= feature not shown / not sent) until the tenant sets it.

--
-- LOCKS (section 1, workforce.shift): every ALTER below takes ACCESS EXCLUSIVE on workforce.shift for the length of this migration's transaction, blocking roster
-- reads and writes. Expected size: one row per person per shift (synthetic estimate ~200 staff x ~1 shift/day ~= 75k rows per facility-year; low hundreds of
-- thousands of rows for a multi-site tenant). The status CHECK is added NOT VALID here (no scan under the exclusive lock) and validated in V60593 (SHARE UPDATE
-- EXCLUSIVE, concurrent reads/writes allowed). The EXCLUDE constraint cannot be added NOT VALID and must be rebuilt: its predicate has to skip 'reassigned' rows,
-- otherwise a person whose shift was handed off could never take a swap / cover back for the same slot (and a swap between two overlapping shifts would fail).
-- Rebuilding the gist index over the sizes above takes seconds; run this release in a low-traffic window. Every other table in this migration is new.

-- 1. a swapped or covered shift is kept and marked 'reassigned' (the schedule stays immutable); like 'absent' it frees the person's slot
ALTER TABLE workforce.shift DROP CONSTRAINT shift_status_check;
ALTER TABLE workforce.shift ADD CONSTRAINT shift_status_check CHECK (status IN ('scheduled', 'active', 'completed', 'absent', 'reassigned')) NOT VALID;
ALTER TABLE workforce.shift DROP CONSTRAINT shift_no_overlap_per_user;
ALTER TABLE workforce.shift ADD CONSTRAINT shift_no_overlap_per_user EXCLUDE USING gist (tenant_id WITH =, user_id WITH =, tstzrange(start_time, end_time) WITH &&) WHERE (status NOT IN ('absent', 'reassigned'));
CREATE INDEX shift_user_start_idx ON workforce.shift (tenant_id, user_id, start_time, id);

-- 2. per-tenant settings (absent row = everything off)
CREATE TABLE workforce.shift_self_service_config (
    tenant_id                  varchar(64)  NOT NULL PRIMARY KEY REFERENCES platform.tenants (tenant_id),
    clock_enabled              boolean      NOT NULL DEFAULT false,
    clock_in_opens_minutes     integer      CHECK (clock_in_opens_minutes BETWEEN 0 AND 1440),       -- NULL: clock-in allowed any time before the shift ends
    late_grace_minutes         integer      CHECK (late_grace_minutes BETWEEN 0 AND 720),            -- NULL: no late flag
    early_leave_grace_minutes  integer      CHECK (early_leave_grace_minutes BETWEEN 0 AND 720),     -- NULL: no early-leave flag
    reminder_lead_minutes      integer      CHECK (reminder_lead_minutes BETWEEN 1 AND 10080),       -- NULL: no reminder
    updated_by                 varchar(120) NOT NULL,
    updated_at                 timestamptz  NOT NULL,
    version                    bigint       NOT NULL DEFAULT 1
);
SELECT platform.enable_tenant_rls('workforce.shift_self_service_config');
GRANT SELECT, INSERT, UPDATE ON workforce.shift_self_service_config TO opes_app;

-- 3. clock in / out: device time as reported AND server time, by the shift's own person
CREATE TABLE workforce.shift_attendance (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    shift_id             varchar(120) NOT NULL,
    actor_id             varchar(120) NOT NULL,
    clock_in_device_at   timestamptz,
    clock_in_server_at   timestamptz  NOT NULL,
    clock_out_device_at  timestamptz,
    clock_out_server_at  timestamptz,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, shift_id),
    FOREIGN KEY (tenant_id, shift_id) REFERENCES workforce.shift (tenant_id, id),
    CONSTRAINT attendance_out_after_in CHECK (clock_out_server_at IS NULL OR clock_out_server_at >= clock_in_server_at)
);
SELECT platform.enable_tenant_rls('workforce.shift_attendance');
GRANT SELECT, INSERT, UPDATE ON workforce.shift_attendance TO opes_app;

-- 4. swap / cover requests (maker-checker: the approver is neither party)
CREATE TABLE workforce.shift_swap_request (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    facility_id          varchar(64),
    kind                 varchar(10)  NOT NULL CHECK (kind IN ('swap', 'cover')),
    requester_shift_id   varchar(120) NOT NULL,
    requester_user_id    varchar(120) NOT NULL,
    requested_by_actor   varchar(120) NOT NULL,
    requester_name       varchar(200) NOT NULL,
    target_user_id       varchar(120) NOT NULL,
    target_user_name     varchar(200) NOT NULL,
    target_shift_id      varchar(120),
    reason               varchar(500),
    status               varchar(20)  NOT NULL CHECK (status IN ('pending_colleague', 'pending_approval', 'approved', 'rejected', 'declined', 'cancelled')),
    responded_by_actor   varchar(120),
    responded_at         timestamptz,
    decided_by_actor     varchar(120),
    decided_at           timestamptz,
    decision_note        varchar(500),
    created_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    FOREIGN KEY (tenant_id, requester_shift_id) REFERENCES workforce.shift (tenant_id, id),
    FOREIGN KEY (tenant_id, target_shift_id) REFERENCES workforce.shift (tenant_id, id),
    CONSTRAINT swap_kind_target CHECK ((kind = 'swap') = (target_shift_id IS NOT NULL)),
    CONSTRAINT swap_not_self CHECK (target_user_id <> requester_user_id),
    CONSTRAINT swap_separation_of_duties CHECK (decided_by_actor IS NULL OR (decided_by_actor <> requested_by_actor AND decided_by_actor IS DISTINCT FROM responded_by_actor))
);
CREATE INDEX shift_swap_requester_idx ON workforce.shift_swap_request (tenant_id, requester_user_id, created_at DESC, id DESC);
CREATE INDEX shift_swap_target_idx ON workforce.shift_swap_request (tenant_id, target_user_id, created_at DESC, id DESC);
CREATE INDEX shift_swap_status_idx ON workforce.shift_swap_request (tenant_id, status, created_at DESC, id DESC);
-- one open request per shift
CREATE UNIQUE INDEX shift_swap_one_open ON workforce.shift_swap_request (tenant_id, requester_shift_id) WHERE status IN ('pending_colleague', 'pending_approval');
SELECT platform.enable_tenant_rls('workforce.shift_swap_request');
GRANT SELECT, INSERT, UPDATE ON workforce.shift_swap_request TO opes_app;

-- 5. time-off requests (stored for HR approval; no leave module exists)
CREATE TABLE workforce.time_off_request (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    facility_id          varchar(64),                                                                  -- requester's facility (NULL = organisation-wide); HR / admin see their facilities only
    requested_by_actor   varchar(120) NOT NULL,
    requester_name       varchar(200),
    start_date           date         NOT NULL,
    end_date             date         NOT NULL,
    reason               varchar(500),
    status               varchar(10)  NOT NULL CHECK (status IN ('pending', 'approved', 'rejected', 'cancelled')),
    decided_by_actor     varchar(120),
    decided_at           timestamptz,
    decision_note        varchar(500),
    created_at           timestamptz  NOT NULL,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id),
    CONSTRAINT time_off_dates CHECK (end_date >= start_date AND end_date - start_date <= 366),
    CONSTRAINT time_off_separation_of_duties CHECK (decided_by_actor IS NULL OR decided_by_actor <> requested_by_actor)
);
CREATE INDEX time_off_actor_idx ON workforce.time_off_request (tenant_id, requested_by_actor, created_at DESC, id DESC);
CREATE INDEX time_off_status_idx ON workforce.time_off_request (tenant_id, status, created_at DESC, id DESC);
CREATE INDEX time_off_facility_status_idx ON workforce.time_off_request (tenant_id, facility_id, status, created_at DESC, id DESC);
SELECT platform.enable_tenant_rls('workforce.time_off_request');
GRANT SELECT, INSERT, UPDATE ON workforce.time_off_request TO opes_app;

-- 6. unavailable days (planning input for HR; withdrawn, never deleted)
CREATE TABLE workforce.staff_unavailability (
    tenant_id            varchar(64)  NOT NULL REFERENCES platform.tenants (tenant_id),
    id                   varchar(120) NOT NULL,
    facility_id          varchar(64),                                                                  -- requester's facility (NULL = organisation-wide); HR / admin see their facilities only
    actor_id             varchar(120) NOT NULL,
    actor_name           varchar(200),
    day                  date         NOT NULL,
    note                 varchar(300),
    status               varchar(10)  NOT NULL CHECK (status IN ('active', 'withdrawn')),
    created_at           timestamptz  NOT NULL,
    withdrawn_at         timestamptz,
    version              bigint       NOT NULL DEFAULT 1,
    PRIMARY KEY (tenant_id, id)
);
CREATE UNIQUE INDEX staff_unavailability_one_active ON workforce.staff_unavailability (tenant_id, actor_id, day) WHERE status = 'active';
CREATE INDEX staff_unavailability_day_idx ON workforce.staff_unavailability (tenant_id, day, id);
CREATE INDEX staff_unavailability_facility_day_idx ON workforce.staff_unavailability (tenant_id, facility_id, day, id);
SELECT platform.enable_tenant_rls('workforce.staff_unavailability');
GRANT SELECT, INSERT, UPDATE ON workforce.staff_unavailability TO opes_app;
CREATE INDEX staff_unavailability_created_idx ON workforce.staff_unavailability (tenant_id, created_at DESC, id DESC);
