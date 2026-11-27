package com.opeshealth.governance.infrastructure;

import com.opeshealth.governance.application.AuditRepository;
import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Status;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcAuditRepository implements AuditRepository {
    private static final String COLS = "id, chain, seq, occurred_at, facility_id, facility_name, actor_id, actor_roles, action, entity_id, details, status, ip_address, prev_hash, entry_hash, legacy_id, legacy_actor_name, hash_version, before_json, after_json, purpose, device_id, app_version, client_time";
    private static final RowMapper<Entry> MAP = (rs, i) -> new Entry(rs.getString("id"), Chain.fromDb(rs.getString("chain")), rs.getLong("seq"), rs.getTimestamp("occurred_at").toInstant(),
            rs.getString("facility_id"), rs.getString("facility_name"), rs.getString("actor_id"), rs.getString("actor_roles"), rs.getString("action"), rs.getString("entity_id"),
            rs.getString("details"), Status.fromDb(rs.getString("status")), rs.getString("ip_address"), rs.getString("prev_hash"), rs.getString("entry_hash"), rs.getString("legacy_id"), rs.getString("legacy_actor_name"),
            rs.getInt("hash_version"), new AuditEntries.Extra(rs.getString("before_json"), rs.getString("after_json"), rs.getString("purpose"), rs.getString("device_id"), rs.getString("app_version"),
                    rs.getTimestamp("client_time") == null ? null : rs.getTimestamp("client_time").toInstant()));

    private final JdbcTemplate jdbc;

    public JdbcAuditRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Head lockHead(String tenantId, Chain chain) {
        jdbc.update("insert into governance.audit_chain_head (tenant_id, chain, last_seq, last_hash) values (?,?,0,?) on conflict do nothing", tenantId, chain.db(), AuditEntries.GENESIS_HASH);
        return jdbc.queryForObject("select last_seq, last_hash from governance.audit_chain_head where tenant_id = ? and chain = ? for update",
                (rs, i) -> new Head(rs.getLong(1), rs.getString(2)), tenantId, chain.db());
    }

    @Override
    public void append(String tenantId, Entry e, Head newHead) {
        jdbc.update("insert into governance.audit_entry (tenant_id, " + COLS + ") values (?,?::uuid,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", tenantId, e.id(), e.chain().db(), e.seq(), Timestamp.from(e.occurredAt()),
                e.facilityId(), e.facilityName(), e.actorId(), e.actorRoles(), e.action(), e.entityId(), e.details(), e.status().db(), e.ipAddress(), e.prevHash(), e.entryHash(), e.legacyId(), e.legacyActorName(),
                e.hashVersion(), e.extra().beforeJson(), e.extra().afterJson(), e.extra().purpose(), e.extra().deviceId(), e.extra().appVersion(),
                e.extra().clientTime() == null ? null : Timestamp.from(e.extra().clientTime()));
        jdbc.update("update governance.audit_chain_head set last_seq = ?, last_hash = ? where tenant_id = ? and chain = ?", newHead.lastSeq(), newHead.lastHash(), tenantId, e.chain().db());
    }

    @Override
    public Optional<Head> head(String tenantId, Chain chain) {
        return jdbc.query("select last_seq, last_hash from governance.audit_chain_head where tenant_id = ? and chain = ?", (rs, i) -> new Head(rs.getLong(1), rs.getString(2)), tenantId, chain.db()).stream().findFirst();
    }

    @Override
    public Optional<Entry> find(String tenantId, String id, Chain chain) {
        try {
            return jdbc.query("select " + COLS + " from governance.audit_entry where tenant_id = ? and id = ?::uuid and chain = ?", MAP, tenantId, id, chain.db()).stream().findFirst();
        } catch (org.springframework.dao.DataIntegrityViolationException | org.springframework.jdbc.BadSqlGrammarException e) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Entry> findAnyChain(String tenantId, String id) {
        return jdbc.query("select " + COLS + " from governance.audit_entry where tenant_id = ? and id = ?::uuid", MAP, tenantId, id).stream().findFirst();
    }

    @Override
    public Optional<Entry> findLegacy(String tenantId, Chain chain, String legacyId) {
        return jdbc.query("select " + COLS + " from governance.audit_entry where tenant_id = ? and chain = ? and legacy_id = ?", MAP, tenantId, chain.db(), legacyId).stream().findFirst();
    }

    @Override
    public Page<Entry> page(String tenantId, Chain chain, String action, Status status, String actorId, String entityId, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.audit_entry where tenant_id = ? and chain = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId, chain.db()));
        if (action != null) { sql.append(" and action = ?"); args.add(action); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (actorId != null) { sql.append(" and actor_id = ?"); args.add(actorId); }
        if (entityId != null) { sql.append(" and entity_id = ?"); args.add(entityId); }
        if (scope != null) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            long c;
            try { c = Long.parseLong(cursor); } catch (NumberFormatException ex) { throw new IllegalArgumentException("invalid cursor"); }
            sql.append(" and seq < ?");
            args.add(c);
        }
        sql.append(" order by seq desc limit ?");
        args.add(limit + 1);
        List<Entry> rows = new ArrayList<>(jdbc.query(sql.toString(), MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            next = Long.toString(rows.get(rows.size() - 1).seq());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Page<Entry> activity(String tenantId, String actorId, String entityId, Set<String> actions, java.time.Instant from, java.time.Instant to, Set<String> scope, Long beforeSeq, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from governance.audit_entry where tenant_id = ? and chain = 'tenant'");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (actorId != null) { sql.append(" and actor_id = ?"); args.add(actorId); }
        if (entityId != null) { sql.append(" and entity_id = ?"); args.add(entityId); }
        if (actions != null && !actions.isEmpty()) { sql.append(" and action in (").append(String.join(",", Collections.nCopies(actions.size(), "?"))).append(")"); args.addAll(actions); }
        if (from != null) { sql.append(" and occurred_at >= ?"); args.add(Timestamp.from(from)); }
        if (to != null) { sql.append(" and occurred_at < ?"); args.add(Timestamp.from(to)); }
        if (scope != null) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (beforeSeq != null) { sql.append(" and seq < ?"); args.add(beforeSeq); }
        sql.append(" order by seq desc limit ?");
        args.add(limit + 1);
        List<Entry> rows = new ArrayList<>(jdbc.query(sql.toString(), MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = Long.toString(rows.get(rows.size() - 1).seq()); }
        return new Page<>(rows, next);
    }

    @Override
    public void anchor(String tenantId, Chain chain, java.time.LocalDate day, Head head, String hmac, String keyId, java.time.Instant at) {
        jdbc.update("insert into governance.audit_chain_anchor (tenant_id, chain, anchor_date, last_seq, last_hash, hmac, key_id, created_at) values (?,?,?,?,?,?,?,?) on conflict do nothing",
                tenantId, chain.db(), java.sql.Date.valueOf(day), head.lastSeq(), head.lastHash(), hmac, keyId, Timestamp.from(at));
    }

    @Override
    public List<Anchor> anchors(String tenantId, Chain chain, int limit) {
        return jdbc.query("select anchor_date, last_seq, last_hash, hmac, key_id, created_at from governance.audit_chain_anchor where tenant_id = ? and chain = ? order by anchor_date desc limit ?",
                (rs, i) -> new Anchor(rs.getDate(1).toLocalDate(), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), tenantId, chain.db(), limit);
    }

    @Override
    public List<Entry> scan(String tenantId, Chain chain, long afterSeq, int limit) {
        return jdbc.query("select " + COLS + " from governance.audit_entry where tenant_id = ? and chain = ? and seq > ? order by seq asc limit ?", MAP, tenantId, chain.db(), afterSeq, limit);
    }
}
