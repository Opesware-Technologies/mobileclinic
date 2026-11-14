package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.identity.IdentityDirectory;
import com.opeshealth.platform.application.identity.IdentityUserRepository;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * JdbcTemplate adapter of the membership tables. {@link #resolve} is the pre-tenant lookup of the authenticator: it opens its own
 * transaction, exposes exactly the row of the verified (issuer, subject) through the identity_auth_lookup policy, then binds the
 * found tenant in the SAME transaction to read that tenant's status and to keep only facility ids that exist in that tenant.
 * Arrays travel as comma-joined text; role names and facility ids are validated never to contain a comma before they get here.
 */
public class JdbcIdentityRepository implements IdentityUserRepository, IdentityDirectory {
    private static final String COLS = "user_id, issuer, subject, label, status, array_to_string(login_roles, ',') as login_roles, "
            + "array_to_string(facility_ids, ',') as facility_ids, version, created_at, created_by, updated_at, updated_by";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate txt;

    public JdbcIdentityRepository(JdbcTemplate jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc;
        this.txt = new TransactionTemplate(tm);
    }

    @Override
    public Optional<Membership> resolve(String issuer, String subject) {
        return txt.execute(s -> {
            jdbc.queryForObject("select set_config('app.identity_issuer', ?, true)", String.class, issuer);
            jdbc.queryForObject("select set_config('app.identity_subject', ?, true)", String.class, subject);
            List<Object[]> rows = jdbc.query("select tenant_id, " + COLS + " from platform.identity_users where issuer = ? and subject = ?",
                    (rs, i) -> new Object[] {rs.getString("tenant_id"), row(rs)}, issuer, subject);
            if (rows.size() != 1) return Optional.<Membership>empty();
            String tenant = (String) rows.get(0)[0];
            UserRow u = (UserRow) rows.get(0)[1];
            jdbc.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, tenant);
            String tenantStatus = jdbc.queryForObject("select platform.identity_tenant_status()", String.class);
            Set<String> facilities = existingFacilities(u.facilityIds());
            if (u.facilityIds().contains(TenantContext.ALL_FACILITIES)) facilities.add(TenantContext.ALL_FACILITIES);
            return Optional.of(new Membership(tenant, u.userId(), u.status(), u.loginRoles(), facilities, tenantStatus, u.version()));
        });
    }

    @Override
    public boolean insert(String tenantId, UserRow r) {
        try {
            jdbc.update("insert into platform.identity_users (tenant_id, user_id, issuer, subject, label, status, login_roles, facility_ids, version, created_at, created_by, updated_at, updated_by) "
                            + "values (?, ?::uuid, ?, ?, ?, ?, " + ARR + ", " + ARR + ", ?, ?, ?, ?, ?)",
                    tenantId, r.userId(), r.issuer(), r.subject(), r.label(), r.status(), join(r.loginRoles()), join(r.facilityIds()), r.version(),
                    Timestamp.from(r.createdAt()), r.createdBy(), Timestamp.from(r.updatedAt()), r.updatedBy());
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    @Override
    public Optional<UserRow> find(String userId) { return one(userId, ""); }

    @Override
    public Optional<UserRow> findForUpdate(String userId) { return one(userId, " for update"); }

    private Optional<UserRow> one(String userId, String suffix) {
        if (!isUuid(userId)) return Optional.empty();
        // tenant predicate explicit as well as by RLS: the auth-lookup policy must never widen a tenant-bound read
        return jdbc.query("select " + COLS + " from platform.identity_users where tenant_id = platform.current_tenant_id() and user_id = ?::uuid" + suffix,
                (rs, i) -> row(rs), userId).stream().findFirst();
    }

    @Override
    public List<UserRow> list(String status, String afterUserId, int limit) {
        return jdbc.query("select " + COLS + " from platform.identity_users where tenant_id = platform.current_tenant_id() and (?::text is null or status = ?) "
                        + "and (?::uuid is null or user_id > ?::uuid) order by user_id limit ?",
                (rs, i) -> row(rs), status, status, afterUserId, afterUserId, limit);
    }

    @Override
    public boolean update(String userId, long expectedVersion, String status, Set<String> loginRoles, Set<String> facilityIds, Instant now, String actor) {
        return jdbc.update("update platform.identity_users set status = ?, login_roles = " + ARR + ", facility_ids = " + ARR + ", version = version + 1, updated_at = ?, updated_by = ? "
                        + "where tenant_id = platform.current_tenant_id() and user_id = ?::uuid and version = ?",
                status, join(loginRoles), join(facilityIds), Timestamp.from(now), actor, userId, expectedVersion) == 1;
    }

    @Override
    public void insertEvent(String tenantId, MembershipEvent e) {
        jdbc.update("insert into platform.identity_membership_events (event_id, tenant_id, user_id, action, status, login_roles, facility_ids, version, actor_id, reason, occurred_at) "
                        + "values (?::uuid, ?, ?::uuid, ?, ?, " + ARR + ", " + ARR + ", ?, ?, ?, ?)",
                e.eventId(), tenantId, e.userId(), e.action(), e.status(), join(e.loginRoles()), join(e.facilityIds()), e.version(), e.actorId(), e.reason(), Timestamp.from(e.occurredAt()));
    }

    @Override
    public List<MembershipEvent> history(String userId, Long beforeVersion, int limit) {
        if (!isUuid(userId)) return List.of();
        return jdbc.query("select event_id, user_id, action, status, array_to_string(login_roles, ',') as login_roles, array_to_string(facility_ids, ',') as facility_ids, version, actor_id, reason, occurred_at "
                        + "from platform.identity_membership_events where tenant_id = platform.current_tenant_id() and user_id = ?::uuid and (?::bigint is null or version < ?::bigint) order by version desc limit ?",
                (rs, i) -> new MembershipEvent(rs.getString("event_id"), rs.getString("user_id"), rs.getString("action"), rs.getString("status"), split(rs.getString("login_roles")),
                        split(rs.getString("facility_ids")), rs.getLong("version"), rs.getString("actor_id"), rs.getString("reason"), rs.getTimestamp("occurred_at").toInstant()),
                userId, beforeVersion, beforeVersion, limit);
    }

    @Override
    public Set<String> existingFacilities(Set<String> ids) {
        if (ids.isEmpty()) return new LinkedHashSet<>();
        return new LinkedHashSet<>(jdbc.queryForList(
                "select facility_id from platform.facilities where tenant_id = platform.current_tenant_id() and facility_id = any(" + ARR + ")", String.class, join(ids)));
    }

    /** An empty string must become an empty array, not {''}. */
    private static final String ARR = "coalesce(string_to_array(nullif(?, ''), ','), '{}'::text[])";

    private static String join(Set<String> s) { return String.join(",", s); }

    private static Set<String> split(String s) { return s == null || s.isEmpty() ? new LinkedHashSet<>() : new LinkedHashSet<>(Arrays.asList(s.split(","))); }

    private static boolean isUuid(String s) {
        try {
            return s != null && UUID.fromString(s).toString().equalsIgnoreCase(s);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static UserRow row(ResultSet rs) throws SQLException {
        return new UserRow(rs.getString("user_id"), rs.getString("issuer"), rs.getString("subject"), rs.getString("label"), rs.getString("status"), split(rs.getString("login_roles")),
                split(rs.getString("facility_ids")), rs.getLong("version"), rs.getTimestamp("created_at").toInstant(), rs.getString("created_by"),
                rs.getTimestamp("updated_at").toInstant(), rs.getString("updated_by"));
    }
}
