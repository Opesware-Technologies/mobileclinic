package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.push.PushDeviceRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPushDeviceRepository implements PushDeviceRepository {
    private static final String COLS = "actor_id, device_id, platform, push_token, app_version, registered_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcPushDeviceRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Device map(ResultSet rs, int n) throws SQLException {
        return new Device(rs.getString("actor_id"), rs.getString("device_id"), rs.getString("platform"), rs.getString("push_token"), rs.getString("app_version"),
                rs.getTimestamp("registered_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public Optional<Device> find(String t, String actor, String deviceId) {
        return jdbc.query("select " + COLS + " from platform.push_device where tenant_id = ? and actor_id = ? and device_id = ?", JdbcPushDeviceRepository::map, t, actor, deviceId).stream().findFirst();
    }

    @Override
    public void insert(String t, Device d) {
        jdbc.update("insert into platform.push_device (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?)", t, d.actorId(), d.deviceId(), d.platform(), d.pushToken(), d.appVersion(),
                Timestamp.from(d.registeredAt()), Timestamp.from(d.updatedAt()), d.version());
    }

    @Override
    public boolean update(String t, Device d, long expected) {
        return jdbc.update("update platform.push_device set platform = ?, push_token = ?, app_version = ?, updated_at = ?, version = ? where tenant_id = ? and actor_id = ? and device_id = ? and version = ?",
                d.platform(), d.pushToken(), d.appVersion(), Timestamp.from(d.updatedAt()), d.version(), t, d.actorId(), d.deviceId(), expected) == 1;
    }

    @Override
    public boolean delete(String t, String actor, String deviceId) {
        return jdbc.update("delete from platform.push_device where tenant_id = ? and actor_id = ? and device_id = ?", t, actor, deviceId) == 1;
    }

    @Override
    public List<Device> list(String t, String actor) {
        return jdbc.query("select " + COLS + " from platform.push_device where tenant_id = ? and actor_id = ? order by updated_at desc, device_id limit 50", JdbcPushDeviceRepository::map, t, actor);
    }

    @Override
    public int deleteByToken(String t, String token) {
        return jdbc.update("delete from platform.push_device where tenant_id = ? and push_token = ?", t, token);
    }

    @Override
    public int releaseFromOtherActors(String t, String actor, String deviceId, String token) {
        return jdbc.update("delete from platform.push_device where tenant_id = ? and actor_id <> ? and (device_id = ? or push_token = ?)", t, actor, deviceId, token);
    }

    @Override
    public Optional<AlertSetting> alertSetting(String t) {
        return jdbc.query("select ios_critical_alerts, updated_by, updated_at, version from platform.push_alert_setting where tenant_id = ?",
                (rs, n) -> new AlertSetting(rs.getBoolean(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getLong(4)), t).stream().findFirst();
    }

    @Override
    public void insertAlertSetting(String t, AlertSetting s) {
        jdbc.update("insert into platform.push_alert_setting (tenant_id, ios_critical_alerts, updated_by, updated_at, version) values (?,?,?,?,1)", t, s.iosCriticalAlerts(), s.updatedBy(),
                Timestamp.from(s.updatedAt()));
    }

    @Override
    public boolean updateAlertSetting(String t, AlertSetting s, long expectedVersion) {
        return jdbc.update("update platform.push_alert_setting set ios_critical_alerts = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and version = ?",
                s.iosCriticalAlerts(), s.updatedBy(), Timestamp.from(s.updatedAt()), t, expectedVersion) == 1;
    }
}
