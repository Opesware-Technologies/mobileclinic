package com.opeshealth.platform.infrastructure.mobileshell;

import com.opeshealth.platform.application.mobileshell.MobileShellRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcMobileShellRepository implements MobileShellRepository {
    private static final String RCOLS = "request_id, actor_id, request_type, status, note, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcMobileShellRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Acceptance acc(ResultSet rs, int n) throws SQLException {
        return new Acceptance(rs.getString("audience"), rs.getString("version"), rs.getTimestamp("accepted_at").toInstant(), rs.getString("app_version"));
    }

    private static PrivacyRequest req(ResultSet rs, int n) throws SQLException {
        return new PrivacyRequest(rs.getString("request_id"), rs.getString("actor_id"), rs.getString("request_type"), rs.getString("status"), rs.getString("note"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public Optional<Acceptance> latestAcceptance(String t, String actor, String audience) {
        return jdbc.query("select audience, version, accepted_at, app_version from platform.policy_acceptance where tenant_id = ? and actor_id = ? and audience = ? order by accepted_at desc limit 1",
                JdbcMobileShellRepository::acc, t, actor, audience).stream().findFirst();
    }

    @Override
    public Optional<Acceptance> findAcceptance(String t, String actor, String audience, String version) {
        return jdbc.query("select audience, version, accepted_at, app_version from platform.policy_acceptance where tenant_id = ? and actor_id = ? and audience = ? and version = ?",
                JdbcMobileShellRepository::acc, t, actor, audience, version).stream().findFirst();
    }

    @Override
    public void insertAcceptance(String t, String actor, Acceptance a) {
        jdbc.update("insert into platform.policy_acceptance (tenant_id, actor_id, audience, version, accepted_at, app_version) values (?,?,?,?,?,?)",
                t, actor, a.audience(), a.version(), Timestamp.from(a.acceptedAt()), a.appVersion());
    }

    private static UUID uuid(String id) {
        try { return UUID.fromString(id); } catch (IllegalArgumentException e) { return null; }
    }

    @Override
    public Optional<PrivacyRequest> findRequest(String t, String actor, String id) {
        UUID u = uuid(id);
        if (u == null) return Optional.empty();
        return jdbc.query("select " + RCOLS + " from platform.privacy_request where tenant_id = ? and actor_id = ? and request_id = ?", JdbcMobileShellRepository::req, t, actor, u).stream().findFirst();
    }

    @Override
    public Optional<PrivacyRequest> openRequest(String t, String actor, String type) {
        return jdbc.query("select " + RCOLS + " from platform.privacy_request where tenant_id = ? and actor_id = ? and request_type = ? and status in ('received','in_progress')",
                JdbcMobileShellRepository::req, t, actor, type).stream().findFirst();
    }

    @Override
    public void insertRequest(String t, PrivacyRequest r) {
        jdbc.update("insert into platform.privacy_request (tenant_id, " + RCOLS + ") values (?,?,?,?,?,?,?,?,?)", t, UUID.fromString(r.id()), r.actorId(), r.type(), r.status(), r.note(),
                Timestamp.from(r.createdAt()), Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public List<PrivacyRequest> listRequests(String t, String actor) {
        return jdbc.query("select " + RCOLS + " from platform.privacy_request where tenant_id = ? and actor_id = ? order by created_at desc limit 50", JdbcMobileShellRepository::req, t, actor);
    }

    @Override
    public List<Facility> facilities(String t, List<String> ids) {
        if (ids == null) return jdbc.query("select facility_id, display_name, public_code from platform.facilities where tenant_id = ? order by lower(display_name), facility_id limit 200",
                (rs, n) -> new Facility(rs.getString(1), rs.getString(2), rs.getString(3)), t);
        return jdbc.query("select facility_id, display_name, public_code from platform.facilities where tenant_id = ? and facility_id = any(?::text[]) order by lower(display_name), facility_id",
                (rs, n) -> new Facility(rs.getString(1), rs.getString(2), rs.getString(3)), t, "{" + String.join(",", ids.stream().map(i -> "\"" + i.replace("\\", "\\\\").replace("\"", "\\\"") + "\"").toList()) + "}");
    }
}
