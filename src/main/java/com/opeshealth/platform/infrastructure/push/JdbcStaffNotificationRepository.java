package com.opeshealth.platform.infrastructure.push;

import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.push.StaffNotificationService.Entry;
import com.opeshealth.platform.application.push.StaffNotificationService.Page;
import com.opeshealth.platform.application.push.StaffNotificationService.Repository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcStaffNotificationRepository implements Repository {
    private static final String COLS = "id, recipient_actor, facility_id, category, message_key, ref_type, ref_id, created_at, read_at, version";
    private final JdbcTemplate jdbc;

    public JdbcStaffNotificationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Entry map(ResultSet rs, int n) throws SQLException {
        Timestamp r = rs.getTimestamp("read_at");
        return new Entry(rs.getString("id"), rs.getString("recipient_actor"), rs.getString("facility_id"), rs.getString("category"), rs.getString("message_key"), rs.getString("ref_type"),
                rs.getString("ref_id"), rs.getTimestamp("created_at").toInstant(), r == null ? null : r.toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Entry e) {
        jdbc.update("insert into platform.staff_notification (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?)", t, e.id(), e.recipientActor(), e.facilityId(), e.category(),
                e.messageKey(), e.refType(), e.refId(), Timestamp.from(e.createdAt()), e.readAt() == null ? null : Timestamp.from(e.readAt()), e.version());
    }

    @Override
    public boolean insertDeduped(String t, Entry e, String dedupeKey) {
        return jdbc.update("insert into platform.staff_notification (tenant_id, " + COLS + ", dedupe_key) values (?,?,?,?,?,?,?,?,?,?,?,?) "
                + "on conflict (tenant_id, recipient_actor, dedupe_key) where dedupe_key is not null do nothing", t, e.id(), e.recipientActor(), e.facilityId(), e.category(),
                e.messageKey(), e.refType(), e.refId(), Timestamp.from(e.createdAt()), null, e.version(), dedupeKey) == 1;
    }

    @Override
    public Optional<Entry> find(String t, String actor, String id) {
        return jdbc.query("select " + COLS + " from platform.staff_notification where tenant_id = ? and recipient_actor = ? and id = ?", JdbcStaffNotificationRepository::map, t, actor, id)
                .stream().findFirst();
    }

    @Override
    public boolean markRead(String t, String actor, String id, Instant at, long expected) {
        return jdbc.update("update platform.staff_notification set read_at = ?, version = version + 1 where tenant_id = ? and recipient_actor = ? and id = ? and version = ? and read_at is null",
                Timestamp.from(at), t, actor, id, expected) == 1;
    }

    @Override
    public Page page(String t, String actor, boolean unreadOnly, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from platform.staff_notification where tenant_id = ? and recipient_actor = ?");
        List<Object> args = new ArrayList<>(List.of(t, actor));
        if (unreadOnly) sql.append(" and read_at is null");
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Entry> rows = jdbc.query(sql.toString(), JdbcStaffNotificationRepository::map, args.toArray());
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            Entry last = rows.get(limit - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        Long unread = jdbc.queryForObject("select count(*) from platform.staff_notification where tenant_id = ? and recipient_actor = ? and read_at is null", Long.class, t, actor);
        return new Page(List.copyOf(rows), next, unread == null ? 0 : unread);
    }
}
