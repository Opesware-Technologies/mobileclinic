package com.opeshealth.outpatient_clinical.infrastructure.flow;

import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Keyset cursor and facility-scope helpers shared by the G1 flow repositories. */
final class JdbcSupport {
    private JdbcSupport() {}
    static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    static Instant inst(ResultSet rs, String col) throws SQLException { Timestamp t = rs.getTimestamp(col); return t == null ? null : t.toInstant(); }
    static void scope(StringBuilder sql, List<Object> args, Set<String> scope, String col) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and 1 = 0"); return; }
        sql.append(" and ").append(col).append(" in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")");
        args.addAll(scope);
    }
    static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }
    static void after(StringBuilder sql, List<Object> args, String cursor, String col, boolean desc) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        } catch (RuntimeException e) { throw new Failure(Failure.Kind.INVALID, "invalid cursor"); }
        sql.append(" and (").append(col).append(", id) ").append(desc ? "<" : ">").append(" (?, ?)");
    }
}
