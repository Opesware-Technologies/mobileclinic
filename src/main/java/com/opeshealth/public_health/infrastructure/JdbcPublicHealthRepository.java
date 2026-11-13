package com.opeshealth.public_health.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.PublicHealthRepository;
import com.opeshealth.public_health.domain.Alert;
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
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcPublicHealthRepository implements PublicHealthRepository {
    private final JdbcTemplate jdbc;

    public JdbcPublicHealthRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final String COLS = "id, facility_id, title, category, severity, published_date, description, region, action_required, published_by_actor, published_at, version";

    private static Alert alert(ResultSet rs, int n) throws SQLException {
        return new Alert(rs.getString("id"), rs.getString("facility_id"), rs.getString("title"), Alert.Category.fromDb(rs.getString("category")), Alert.Severity.fromDb(rs.getString("severity")),
                rs.getDate("published_date").toLocalDate(), rs.getString("description"), rs.getString("region"), rs.getString("action_required"), rs.getString("published_by_actor"),
                rs.getTimestamp("published_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, Alert a) {
        jdbc.update("insert into public_health.alert (tenant_id, id, facility_id, title, category, severity, published_date, description, region, action_required, published_by_actor, published_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.facilityId(), a.title(), a.category().db(), a.severity().db(), java.sql.Date.valueOf(a.publishedDate()), a.description(), a.region(), a.actionRequired(), a.publishedByActor(),
                Timestamp.from(a.publishedAt()), a.version());
    }

    @Override
    public Optional<Alert> find(String t, String id) {
        return jdbc.query("select " + COLS + " from public_health.alert where tenant_id = ? and id = ?", JdbcPublicHealthRepository::alert, t, id).stream().findFirst();
    }

    @Override
    public Page<Alert> list(String t, Alert.Category category, Alert.Severity severity, String region, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from public_health.alert where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (category != null) { sql.append(" and category = ?"); args.add(category.db()); }
        if (severity != null) { sql.append(" and severity = ?"); args.add(severity.db()); }
        if (region != null) { sql.append(" and region = ?"); args.add(region); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (published_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by published_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Alert> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcPublicHealthRepository::alert, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Alert last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.publishedAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }
}
