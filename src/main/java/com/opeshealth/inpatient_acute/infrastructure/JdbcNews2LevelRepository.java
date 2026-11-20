package com.opeshealth.inpatient_acute.infrastructure;

import com.opeshealth.inpatient_acute.application.News2Service.Level;
import com.opeshealth.inpatient_acute.application.News2Service.LevelRepository;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter of inpatient_acute.news2_escalation_level (RLS by the surrounding tenant transaction; tenant also in every predicate). */
public class JdbcNews2LevelRepository implements LevelRepository {
    private static final RowMapper<Level> ROW = (rs, n) -> new Level(rs.getString("trigger_code"), rs.getString("responder"), rs.getString("response_time"), rs.getString("signoff_reference"),
            rs.getString("updated_by"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"), rs.getBoolean("notify_responsible_clinician"));
    private final JdbcTemplate jdbc;

    public JdbcNews2LevelRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Level> find(String tenantId, String triggerCode) {
        return jdbc.query("select * from inpatient_acute.news2_escalation_level where tenant_id = ? and trigger_code = ?", ROW, tenantId, triggerCode).stream().findFirst();
    }

    @Override
    public List<Level> all(String tenantId) {
        return jdbc.query("select * from inpatient_acute.news2_escalation_level where tenant_id = ? order by trigger_code", ROW, tenantId);   // at most four rows
    }

    @Override
    public boolean save(String tenantId, Level l, long expectedVersion) {
        if (expectedVersion == 0) {
            return jdbc.update("insert into inpatient_acute.news2_escalation_level (tenant_id, trigger_code, responder, response_time, signoff_reference, updated_by, updated_at, version, notify_responsible_clinician) values (?,?,?,?,?,?,?,?,?) on conflict do nothing",
                    tenantId, l.triggerCode(), l.responder(), l.responseTime(), l.signoffReference(), l.updatedBy(), Timestamp.from(l.updatedAt()), l.version(), l.notifyResponsibleClinician()) == 1;
        }
        return jdbc.update("update inpatient_acute.news2_escalation_level set responder = ?, response_time = ?, signoff_reference = ?, updated_by = ?, updated_at = ?, version = ?, notify_responsible_clinician = ? where tenant_id = ? and trigger_code = ? and version = ?",
                l.responder(), l.responseTime(), l.signoffReference(), l.updatedBy(), Timestamp.from(l.updatedAt()), l.version(), l.notifyResponsibleClinician(), tenantId, l.triggerCode(), expectedVersion) == 1;
    }
}
