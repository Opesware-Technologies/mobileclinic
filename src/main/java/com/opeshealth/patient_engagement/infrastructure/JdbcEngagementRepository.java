package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementRepository;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;

public class JdbcEngagementRepository implements EngagementRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public JdbcEngagementRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return Timestamp.from(i); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((at.apply(last) + "|" + id.apply(last)).getBytes());
        }
        return new Page<>(rows, next);
    }

    private static Message msg(ResultSet rs, int n) throws SQLException {
        return new Message(rs.getString("id"), rs.getString("facility_id"), rs.getString("channel_id"), rs.getString("sender_actor"), rs.getString("sender_name"), rs.getString("body"), rs.getTimestamp("sent_at").toInstant());
    }

    @Override
    public void insertMessage(String t, Message m) {
        jdbc.update("insert into patient_engagement.chat_message (tenant_id, id, facility_id, channel_id, sender_actor, sender_name, body, sent_at) values (?,?,?,?,?,?,?,?)",
                t, m.id(), m.facilityId(), m.channelId(), m.senderActor(), m.senderName(), m.text(), ts(m.sentAt()));
    }

    @Override
    public Optional<Message> findMessage(String t, String id) {
        return jdbc.query("select id, facility_id, channel_id, sender_actor, sender_name, body, sent_at from patient_engagement.chat_message where tenant_id = ? and id = ?", JdbcEngagementRepository::msg, t, id).stream().findFirst();
    }

    @Override
    public Page<Message> messages(String t, String channelId, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, channel_id, sender_actor, sender_name, body, sent_at from patient_engagement.chat_message where tenant_id = ? and channel_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, channelId));
        scope(sql, args, facilityScope);
        return page(sql, args, "sent_at", cursor, limit, JdbcEngagementRepository::msg, Message::id, Message::sentAt);
    }

    private static final String TPL = "id, template_code, category, name_en, name_fr, channels::text as channels, subject_en, subject_fr, body_en, body_fr, variables::text as variables, is_verified_bilingual, is_active, created_by_actor, created_at, version";

    private Template tpl(ResultSet rs, int n) throws SQLException {
        var strings = mapper.getTypeFactory().constructCollectionType(List.class, String.class);
        List<String> ch = mapper.readValue(rs.getString("channels"), strings);
        List<String> vars = mapper.readValue(rs.getString("variables"), strings);
        return new Template(rs.getString("id"), rs.getString("template_code"), Category.fromDb(rs.getString("category")), rs.getString("name_en"), rs.getString("name_fr"), ch.stream().map(Channel::fromDb).toList(),
                rs.getString("subject_en"), rs.getString("subject_fr"), rs.getString("body_en"), rs.getString("body_fr"), vars, rs.getBoolean("is_verified_bilingual"), rs.getBoolean("is_active"),
                rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insertTemplate(String t, Template x) {
        jdbc.update("insert into patient_engagement.notification_template (tenant_id, id, template_code, category, name_en, name_fr, channels, subject_en, subject_fr, body_en, body_fr, variables, is_verified_bilingual, is_active, created_by_actor, created_at, version) values (?,?,?,?,?,?,?::jsonb,?,?,?,?,?::jsonb,?,?,?,?,?)",
                t, x.id(), x.code(), x.category().db(), x.nameEn(), x.nameFr(), mapper.writeValueAsString(x.channels().stream().map(Channel::db).toList()), x.subjectEn(), x.subjectFr(), x.bodyEn(), x.bodyFr(),
                mapper.writeValueAsString(x.variables()), x.verifiedBilingual(), x.active(), x.createdByActor(), ts(x.createdAt()), x.version());
    }

    @Override
    public Optional<Template> findTemplate(String t, String id) {
        return jdbc.query("select " + TPL + " from patient_engagement.notification_template where tenant_id = ? and id = ?", this::tpl, t, id).stream().findFirst();
    }

    @Override
    public boolean templateCodeExists(String t, String code) {
        Integer n = jdbc.queryForObject("select count(*) from patient_engagement.notification_template where tenant_id = ? and template_code = ?", Integer.class, t, code);
        return n != null && n > 0;
    }

    @Override
    public Page<Template> templates(String t, Category category, Boolean active, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + TPL + " from patient_engagement.notification_template where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (category != null) { sql.append(" and category = ?"); args.add(category.db()); }
        if (active != null) { sql.append(" and is_active = ?"); args.add(active); }
        return page(sql, args, "created_at", cursor, limit, this::tpl, Template::id, Template::createdAt);
    }

    private static final String LOG = "id, facility_id, patient_id, phone, message, type, channel, template_code, status, created_by_actor, created_at";

    private static SmsLog log(ResultSet rs, int n) throws SQLException {
        return new SmsLog(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("phone"), rs.getString("message"), LogType.fromDb(rs.getString("type")), Channel.fromDb(rs.getString("channel")),
                rs.getString("template_code"), LogStatus.fromDb(rs.getString("status")), rs.getString("created_by_actor"), rs.getTimestamp("created_at").toInstant());
    }

    @Override
    public void insertLog(String t, SmsLog l) {
        jdbc.update("insert into patient_engagement.sms_log (tenant_id, id, facility_id, patient_id, phone, message, type, channel, template_code, status, created_by_actor, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, l.id(), l.facilityId(), l.patientId(), l.phone(), l.message(), l.type().db(), l.channel().db(), l.templateCode(), l.status().db(), l.createdByActor(), ts(l.createdAt()));
    }

    @Override
    public Optional<SmsLog> findLog(String t, String id) {
        return jdbc.query("select " + LOG + " from patient_engagement.sms_log where tenant_id = ? and id = ?", JdbcEngagementRepository::log, t, id).stream().findFirst();
    }

    @Override
    public Page<SmsLog> logs(String t, String patientId, LogStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + LOG + " from patient_engagement.sms_log where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return page(sql, args, "created_at", cursor, limit, JdbcEngagementRepository::log, SmsLog::id, SmsLog::createdAt);
    }
}
