package com.opeshealth.workforce.infrastructure.achievements;

import com.opeshealth.workforce.application.achievements.AchievementRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;

/** workforce.achievement_share (forced RLS, tenant filtered explicitly too) and the caller's own linked staff record (display fields only). */
public class JdbcAchievementRepository implements AchievementRepository {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String COLS = "id, code, actor_id, display_name, name_verified, role_label, department, staff_number, organisation_name, period, period_from, period_to, zone, "
            + "metrics::text as metrics, message_en, message_fr, created_at, revoked_at, version";
    private final JdbcTemplate jdbc;

    public JdbcAchievementRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<StaffProfile> profile(String t, String actor) {
        return jdbc.query("select e.full_name, e.role, e.department, e.employee_number from workforce.employee_login_link l join workforce.staff_employee e "
                        + "on e.tenant_id = l.tenant_id and e.id = l.employee_id where l.tenant_id = ? and l.subject_id = ? limit 1",
                (rs, i) -> new StaffProfile(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), t, actor).stream().findFirst();
    }

    static String json(List<MetricCount> metrics) {
        ArrayNode a = JSON.createArrayNode();
        for (MetricCount m : metrics) a.addObject().put("key", m.key()).put("count", m.count());
        return a.toString();
    }

    static List<MetricCount> metrics(String raw) {
        List<MetricCount> out = new ArrayList<>();
        for (JsonNode n : JSON.readTree(raw)) out.add(new MetricCount(n.get("key").asString(), n.get("count").asLong()));
        return List.copyOf(out);
    }

    @Override
    public void insert(String t, Share s) {
        jdbc.update("insert into workforce.achievement_share (tenant_id, id, code, actor_id, display_name, name_verified, role_label, department, staff_number, organisation_name, "
                        + "period, period_from, period_to, zone, metrics, message_en, message_fr, created_at, version) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)",
                t, s.id(), s.code(), s.actorId(), s.displayName(), s.nameVerified(), s.roleLabel(), s.department(), s.staffNumber(), s.organisationName(), s.period(),
                Timestamp.from(s.periodFrom()), Timestamp.from(s.periodTo()), s.zone(), json(s.metrics()), s.messageEn(), s.messageFr(), Timestamp.from(s.createdAt()), s.version());
    }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp v = rs.getTimestamp(c); return v == null ? null : v.toInstant(); }

    private static Share map(ResultSet rs) throws SQLException {
        return new Share(rs.getString("id"), rs.getString("code"), rs.getString("actor_id"), rs.getString("display_name"), rs.getBoolean("name_verified"), rs.getString("role_label"),
                rs.getString("department"), rs.getString("staff_number"), rs.getString("organisation_name"), rs.getString("period"), ts(rs, "period_from"), ts(rs, "period_to"),
                rs.getString("zone"), metrics(rs.getString("metrics")), rs.getString("message_en"), rs.getString("message_fr"), ts(rs, "created_at"), ts(rs, "revoked_at"), rs.getLong("version"));
    }

    @Override
    public Optional<Share> find(String t, String id) {
        return jdbc.query("select " + COLS + " from workforce.achievement_share where tenant_id = ? and id = ?", (rs, i) -> map(rs), t, id).stream().findFirst();
    }

    @Override
    public List<Share> listByOwner(String t, String actor, int limit) {
        return jdbc.query("select " + COLS + " from workforce.achievement_share where tenant_id = ? and actor_id = ? order by created_at desc, id desc limit ?", (rs, i) -> map(rs), t, actor, limit);
    }

    @Override
    public boolean revoke(String t, String id, String actor, Instant at, long expectedVersion) {
        return jdbc.update("update workforce.achievement_share set revoked_at = ?, version = version + 1 where tenant_id = ? and id = ? and actor_id = ? and version = ? and revoked_at is null",
                Timestamp.from(at), t, id, actor, expectedVersion) == 1;
    }

    @Override
    public Optional<PublicShare> verify(String code) {
        return jdbc.query("select display_name, name_verified, role_label, department, staff_number, organisation_name, period, period_from, period_to, zone, metrics::text as metrics, "
                        + "message_en, message_fr, created_at, revoked from workforce.verify_achievement_share(?)",
                (rs, i) -> new PublicShare(rs.getString("display_name"), rs.getBoolean("name_verified"), rs.getString("role_label"), rs.getString("department"), rs.getString("staff_number"),
                        rs.getString("organisation_name"), rs.getString("period"), ts(rs, "period_from"), ts(rs, "period_to"), rs.getString("zone"), metrics(rs.getString("metrics")),
                        rs.getString("message_en"), rs.getString("message_fr"), ts(rs, "created_at"), rs.getBoolean("revoked")), code).stream().findFirst();
    }
}
