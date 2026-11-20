package com.opeshealth.platform.infrastructure.handoff;

import com.opeshealth.platform.application.handoff.HandoffRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Platform handoff tables under forced RLS (the caller's tenant transaction). No DELETE: rows end by status, revocation or expiry. */
public class JdbcHandoffRepository implements HandoffRepository {
    private static final String P = "id, actor_id, facility_id, code_hash, match_hash, status, failed_claims, pc_browser, pc_os, pc_ip, pc_session_id, phone_label, created_at, expires_at, "
            + "claimed_at, decided_at, link_id, version";
    private static final String L = "id, actor_id, pairing_id, facility_id, pc_browser, pc_os, pc_ip, pc_session_id, phone_label, created_at, expires_at, revoked_at, revoke_reason, version";
    private static final String T = "id, actor_id, link_id, target, resource_type, resource_id, resource_version, step, facility_id, created_at, expires_at, accepted_at, version";
    private final JdbcTemplate jdbc;

    public JdbcHandoffRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static UUID uuid(String s) { return s == null ? null : UUID.fromString(s); }

    private static Pairing pairing(ResultSet rs, int n) throws SQLException {
        return new Pairing(rs.getString("id"), rs.getString("actor_id"), rs.getString("facility_id"), rs.getString("code_hash"), rs.getString("match_hash"), rs.getString("status"),
                rs.getInt("failed_claims"), rs.getString("pc_browser"), rs.getString("pc_os"), rs.getString("pc_ip"), rs.getString("pc_session_id"), rs.getString("phone_label"),
                at(rs, "created_at"), at(rs, "expires_at"), at(rs, "claimed_at"), at(rs, "decided_at"), rs.getString("link_id"), rs.getLong("version"));
    }

    private static Link link(ResultSet rs, int n) throws SQLException {
        return new Link(rs.getString("id"), rs.getString("actor_id"), rs.getString("pairing_id"), rs.getString("facility_id"), rs.getString("pc_browser"), rs.getString("pc_os"),
                rs.getString("pc_ip"), rs.getString("pc_session_id"), rs.getString("phone_label"), at(rs, "created_at"), at(rs, "expires_at"), at(rs, "revoked_at"),
                rs.getString("revoke_reason"), rs.getLong("version"));
    }

    private static Transfer transfer(ResultSet rs, int n) throws SQLException {
        return new Transfer(rs.getString("id"), rs.getString("actor_id"), rs.getString("link_id"), rs.getString("target"), rs.getString("resource_type"), rs.getString("resource_id"),
                rs.getLong("resource_version"), rs.getString("step"), rs.getString("facility_id"), at(rs, "created_at"), at(rs, "expires_at"), at(rs, "accepted_at"), rs.getLong("version"));
    }

    @Override
    public void insertPairing(String t, Pairing p) {
        jdbc.update("insert into platform.handoff_pairing (tenant_id, " + P + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, uuid(p.id()), p.actorId(), p.facilityId(),
                p.codeHash(), p.matchHash(), p.status(), p.failedClaims(), p.pcBrowser(), p.pcOs(), p.pcIp(), p.pcSessionId(), p.phoneLabel(), ts(p.createdAt()), ts(p.expiresAt()),
                ts(p.claimedAt()), ts(p.decidedAt()), uuid(p.linkId()), p.version());
    }

    @Override
    public Optional<Pairing> findPairing(String t, String id) {
        return jdbc.query("select " + P + " from platform.handoff_pairing where tenant_id = ? and id = ?", JdbcHandoffRepository::pairing, t, uuid(id)).stream().findFirst();
    }

    @Override
    public List<Pairing> findPairingsByCode(String t, String codeHash) {
        return jdbc.query("select " + P + " from platform.handoff_pairing where tenant_id = ? and code_hash = ? order by created_at desc limit 20", JdbcHandoffRepository::pairing, t, codeHash);
    }

    @Override
    public List<Pairing> openPairingsOf(String t, String actor, Instant now) {
        return jdbc.query("select " + P + " from platform.handoff_pairing where tenant_id = ? and actor_id = ? and status = 'pending' and expires_at > ? order by created_at desc limit 20",
                JdbcHandoffRepository::pairing, t, actor, ts(now));
    }

    @Override
    public boolean updatePairing(String t, Pairing p, long expected) {
        return jdbc.update("update platform.handoff_pairing set status = ?, failed_claims = ?, phone_label = ?, expires_at = ?, claimed_at = ?, decided_at = ?, link_id = ?, version = ? "
                + "where tenant_id = ? and id = ? and version = ?", p.status(), p.failedClaims(), p.phoneLabel(), ts(p.expiresAt()), ts(p.claimedAt()), ts(p.decidedAt()), uuid(p.linkId()),
                p.version(), t, uuid(p.id()), expected) == 1;
    }

    @Override
    public void insertLink(String t, Link l) {
        jdbc.update("insert into platform.device_link (tenant_id, " + L + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, uuid(l.id()), l.actorId(), uuid(l.pairingId()), l.facilityId(),
                l.pcBrowser(), l.pcOs(), l.pcIp(), l.pcSessionId(), l.phoneLabel(), ts(l.createdAt()), ts(l.expiresAt()), ts(l.revokedAt()), l.revokeReason(), l.version());
    }

    @Override
    public Optional<Link> findLink(String t, String id) {
        return jdbc.query("select " + L + " from platform.device_link where tenant_id = ? and id = ?", JdbcHandoffRepository::link, t, uuid(id)).stream().findFirst();
    }

    @Override
    public List<Link> activeLinks(String t, String actor, Instant now, int limit) {
        return jdbc.query("select " + L + " from platform.device_link where tenant_id = ? and actor_id = ? and revoked_at is null and expires_at > ? order by created_at desc, id desc limit ?",
                JdbcHandoffRepository::link, t, actor, ts(now), limit);
    }

    @Override
    public boolean revokeLink(String t, String actor, String id, Instant at, String reason) {
        return jdbc.update("update platform.device_link set revoked_at = ?, revoke_reason = ?, version = version + 1 where tenant_id = ? and actor_id = ? and id = ? and revoked_at is null",
                ts(at), reason, t, actor, uuid(id)) == 1;
    }

    @Override
    public int revokeAllLinks(String t, String actor, Instant at, String reason) {
        return jdbc.update("update platform.device_link set revoked_at = ?, revoke_reason = ?, version = version + 1 where tenant_id = ? and actor_id = ? and revoked_at is null and expires_at > ?",
                ts(at), reason, t, actor, ts(at));
    }

    @Override
    public void insertTransfer(String t, Transfer x) {
        jdbc.update("insert into platform.handoff_transfer (tenant_id, " + T + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, uuid(x.id()), x.actorId(), uuid(x.linkId()), x.target(),
                x.resourceType(), x.resourceId(), x.resourceVersion(), x.step(), x.facilityId(), ts(x.createdAt()), ts(x.expiresAt()), ts(x.acceptedAt()), x.version());
    }

    @Override
    public Optional<Transfer> findTransfer(String t, String id) {
        return jdbc.query("select " + T + " from platform.handoff_transfer where tenant_id = ? and id = ?", JdbcHandoffRepository::transfer, t, uuid(id)).stream().findFirst();
    }

    @Override
    public List<Transfer> pendingTransfers(String t, String actor, String target, String pcSessionId, Instant now, int limit) {
        String cols = T.replaceAll("(\\w+)", "x.$1");
        return jdbc.query("select " + cols + " from platform.handoff_transfer x join platform.device_link l on l.tenant_id = x.tenant_id and l.id = x.link_id "
                + "where x.tenant_id = ? and x.actor_id = ? and x.target = ? and x.accepted_at is null and x.expires_at > ? and l.revoked_at is null and l.expires_at > ? "
                + "and (?::varchar is null or l.pc_session_id is null or l.pc_session_id = ?) order by x.created_at desc, x.id desc limit ?",
                JdbcHandoffRepository::transfer, t, actor, target, ts(now), ts(now), pcSessionId, pcSessionId, limit);
    }

    @Override
    public boolean acceptTransfer(String t, String id, Instant at) {
        return jdbc.update("update platform.handoff_transfer set accepted_at = ?, version = version + 1 where tenant_id = ? and id = ? and accepted_at is null", ts(at), t, uuid(id)) == 1;
    }
}
