package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.DocumentsPortalService.Document;
import com.opeshealth.governance.application.DocumentsPortalService.Page;
import com.opeshealth.governance.application.DocumentsPortalService.Reads;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter for the portal reads (tenant + patient filtered explicitly, under RLS). */
public class JdbcDocumentsPortalReads implements Reads {
    private final JdbcTemplate jdbc;

    public JdbcDocumentsPortalReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<Document> documents(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, template_type, title, issued_date, facility_name, clinician_name, verification_code, created_at from governance.generated_document where tenant_id = ? and patient_id = ? and voided_at is null");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "created_at", "id");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Document> rows = jdbc.query(sql.toString(), (rs, i) -> new Document(rs.getString("id"), rs.getString("template_type"), rs.getString("title"), rs.getString("issued_date"), rs.getString("facility_name"), rs.getString("clinician_name"), rs.getString("verification_code"), inst(rs, "created_at")), args.toArray());
        
        return page(rows, limit, r -> cursor(r.createdAt(), r.id()));
    }

    static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp ts = rs.getTimestamp(c); return ts == null ? null : ts.toInstant(); }

    static void keyset(StringBuilder sql, List<Object> args, String cursor, String atCol, String idCol) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            Instant at = Instant.parse(c[0]);
            sql.append(" and (").append(atCol).append(", ").append(idCol).append(") < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new GovernanceException(GovernanceException.Kind.INVALID, "invalid cursor");
        }
    }

    static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
