package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.LoginRoleRepository;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Array;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * JdbcTemplate adapter over platform.user_memberships (D232) for the authenticator and for login roles (V1230). {@link #resolve} is the
 * pre-tenant lookup: it opens its own transaction, exposes exactly the row of the verified subject through the user_membership_auth_lookup
 * policy, then binds the found tenant in the SAME transaction to read that tenant's status and to keep only facility ids that exist in
 * that tenant. Role names are validated against a closed list before they get here and travel as a comma-joined parameter.
 */
public class JdbcIdentityRepository implements IdentityDirectory, LoginRoleRepository {
    /** An empty string must become an empty array, not {''}. */
    private static final String ARR = "coalesce(string_to_array(nullif(?, ''), ','), '{}'::text[])";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate txt;

    public JdbcIdentityRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.txt = new TransactionTemplate(tm);
    }

    private record Found(String tenantId, Row row) {}

    @Override
    public Optional<Membership> resolve(String subject) {
        if (subject == null || subject.isBlank()) return Optional.empty();
        return txt.execute(s -> {
            jdbc.queryForObject("select set_config('app.identity_subject', ?, true)", String.class, subject);
            List<Found> rows = jdbc.query("select tenant_id, subject_id, status, facility_ids, login_roles, version from platform.user_memberships where subject_id = ?",
                    (rs, i) -> new Found(rs.getString(1), new Row(rs.getString(2), rs.getString(3), set(rs.getArray(4)), set(rs.getArray(5)), rs.getLong(6))), subject);
            if (rows.size() != 1) return Optional.<Membership>empty();
            String tenant = rows.get(0).tenantId();
            Row u = rows.get(0).row();
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant);
            String tenantStatus = jdbc.queryForObject("select platform.identity_tenant_status()", String.class);
            Set<String> facilities = new LinkedHashSet<>();
            if (!u.facilityIds().isEmpty())
                facilities.addAll(jdbc.query(con -> {
                    var ps = con.prepareStatement("select facility_id from platform.facilities where tenant_id = platform.current_tenant_id() and facility_id = any(?)");
                    ps.setArray(1, con.createArrayOf("text", u.facilityIds().toArray()));
                    return ps;
                }, (rs, i) -> rs.getString(1)));
            if (u.facilityIds().contains(TenantContext.ALL_FACILITIES)) facilities.add(TenantContext.ALL_FACILITIES);
            return Optional.of(new Membership(tenant, u.status(), u.loginRoles(), facilities, tenantStatus, u.version()));
        });
    }

    @Override
    public String tenantStatus() { return jdbc.queryForObject("select platform.identity_tenant_status()", String.class); }

    @Override
    public Optional<Row> find(String subjectId, boolean forUpdate) {
        // tenant predicate explicit as well as by RLS: the auth-lookup policy must never widen a tenant-bound read
        return jdbc.query("select subject_id, status, facility_ids, login_roles, version from platform.user_memberships where tenant_id = platform.current_tenant_id() and subject_id = ?"
                        + (forUpdate ? " for update" : ""),
                (rs, i) -> new Row(rs.getString(1), rs.getString(2), set(rs.getArray(3)), set(rs.getArray(4)), rs.getLong(5)), subjectId).stream().findFirst();
    }

    @Override
    public boolean update(String subjectId, long expectedVersion, Set<String> loginRoles, Instant now, String actor) {
        return jdbc.update("update platform.user_memberships set login_roles = " + ARR + ", version = version + 1, updated_at = ?, updated_by = ? "
                        + "where tenant_id = platform.current_tenant_id() and subject_id = ? and version = ?",
                String.join(",", loginRoles), Timestamp.from(now), actor, subjectId, expectedVersion) == 1;
    }

    @Override
    public void insertEvent(String tenantId, String subjectId, String detail, String actor, String reason, Instant now) {
        jdbc.update("insert into platform.user_membership_events (event_id, tenant_id, subject_id, action, detail, actor_id, reason, occurred_at) values (?::uuid,?,?,'set_login_roles',?,?,?,?)",
                UUID.randomUUID().toString(), tenantId, subjectId, detail, actor, reason, Timestamp.from(now));
    }

    private static Set<String> set(Array a) throws SQLException {
        return a == null ? new LinkedHashSet<>() : new LinkedHashSet<>(Arrays.asList((String[]) a.getArray()));
    }
}
