package com.opeshealth.patient_access.infrastructure.mobile;

import com.opeshealth.patient_access.application.mobile.WristbandDischargeJob;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** Offset of the wristband discharge consumer; tenant in every predicate and forced RLS. */
public class JdbcWristbandDischargeCursor implements WristbandDischargeJob.Cursor {
    private final JdbcTemplate jdbc;

    public JdbcWristbandDischargeCursor(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Position> get(String t) {
        return jdbc.query("select after_at, after_event_id from patient_access.wristband_discharge_cursor where tenant_id = ?",
                (rs, i) -> new Position(rs.getTimestamp(1).toInstant(), rs.getString(2)), t).stream().findFirst();
    }

    @Override
    public void put(String t, Position p, Instant now) {
        jdbc.update("insert into patient_access.wristband_discharge_cursor (tenant_id, after_at, after_event_id, updated_at) values (?,?,?,?) "
                + "on conflict (tenant_id) do update set after_at = excluded.after_at, after_event_id = excluded.after_event_id, updated_at = excluded.updated_at",
                t, Timestamp.from(p.at()), p.eventId(), Timestamp.from(now));
    }
}
