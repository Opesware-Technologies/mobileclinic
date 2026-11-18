package com.opeshealth.outpatient_clinical.infrastructure.flow;

import static com.opeshealth.outpatient_clinical.infrastructure.flow.JdbcSupport.*;

import com.opeshealth.outpatient_clinical.application.flow.FlowSettingsRepository;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcFlowSettingsRepository implements FlowSettingsRepository {
    private static final String COLS = "setting_key, value_text, decision_reference, updated_by, updated_at, version";
    private final JdbcTemplate jdbc;
    public JdbcFlowSettingsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static FlowSetting map(ResultSet rs, int n) throws SQLException {
        return new FlowSetting(Key.fromDb(rs.getString("setting_key")), rs.getString("value_text"), rs.getString("decision_reference"), rs.getString("updated_by"), inst(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public Optional<FlowSetting> find(String t, Key key) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.flow_setting where tenant_id = ? and setting_key = ?", JdbcFlowSettingsRepository::map, t, key.db()).stream().findFirst();
    }
    @Override public List<FlowSetting> all(String t) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.flow_setting where tenant_id = ? order by setting_key", JdbcFlowSettingsRepository::map, t);
    }
    @Override public boolean save(String t, FlowSetting s, long expected) {
        int n = expected == 0
                ? jdbc.update("insert into outpatient_clinical.flow_setting (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?) on conflict do nothing", t, s.key().db(), s.value(), s.decisionReference(), s.updatedBy(), ts(s.updatedAt()), s.version())
                : jdbc.update("update outpatient_clinical.flow_setting set value_text = ?, decision_reference = ?, updated_by = ?, updated_at = ?, version = ? where tenant_id = ? and setting_key = ? and version = ?",
                        s.value(), s.decisionReference(), s.updatedBy(), ts(s.updatedAt()), s.version(), t, s.key().db(), expected);
        if (n != 1) return false;
        jdbc.update("insert into outpatient_clinical.flow_setting_history (tenant_id, setting_key, version, value_text, decision_reference, changed_by, changed_at) values (?,?,?,?,?,?,?)",
                t, s.key().db(), s.version(), s.value(), s.decisionReference(), s.updatedBy(), ts(s.updatedAt()));
        return true;
    }
}
