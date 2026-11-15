package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.application.OptOutRepository;
import com.opeshealth.patient_engagement.domain.ContactOptOut;
import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under RLS. */
public class JdbcOptOutRepository implements OptOutRepository {
    private static final String COLS = "id, facility_id, patient_id, channel, reason, recorded_by, opted_out_at, revoked_by, revoked_at";
    private static final RowMapper<ContactOptOut> MAP = (rs, i) -> new ContactOptOut(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), Channel.fromDb(rs.getString("channel")),
            rs.getString("reason"), rs.getString("recorded_by"), rs.getTimestamp("opted_out_at").toInstant(), rs.getString("revoked_by"), rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant());
    private final JdbcTemplate jdbc;

    public JdbcOptOutRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void insert(String t, ContactOptOut o) {
        jdbc.update("insert into patient_engagement.contact_optout (tenant_id, id, facility_id, patient_id, channel, reason, recorded_by, opted_out_at) values (?,?,?,?,?,?,?,?)",
                t, o.id(), o.facilityId(), o.patientId(), o.channel().db(), o.reason(), o.recordedBy(), Timestamp.from(o.optedOutAt()));
    }

    @Override
    public Optional<ContactOptOut> find(String t, String id) {
        return jdbc.query("select " + COLS + " from patient_engagement.contact_optout where tenant_id = ? and id = ?", MAP, t, id).stream().findFirst();
    }

    @Override
    public Optional<ContactOptOut> findActive(String t, String patientId, Channel channel) {
        return jdbc.query("select " + COLS + " from patient_engagement.contact_optout where tenant_id = ? and patient_id = ? and channel = ? and revoked_at is null", MAP, t, patientId, channel.db()).stream().findFirst();
    }

    @Override
    public boolean revoke(String t, String id, String by, Instant at) {
        return jdbc.update("update patient_engagement.contact_optout set revoked_by = ?, revoked_at = ? where tenant_id = ? and id = ? and revoked_at is null", by, Timestamp.from(at), t, id) > 0;
    }

    @Override
    public Page<ContactOptOut> list(String t, String patientId, Boolean active, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from patient_engagement.contact_optout where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (active != null) sql.append(active ? " and revoked_at is null" : " and revoked_at is not null");
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (opted_out_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by opted_out_at desc, id desc limit ?");
        args.add(limit + 1);
        List<ContactOptOut> rows = new ArrayList<>(jdbc.query(sql.toString(), MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            ContactOptOut last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.optedOutAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }
}
