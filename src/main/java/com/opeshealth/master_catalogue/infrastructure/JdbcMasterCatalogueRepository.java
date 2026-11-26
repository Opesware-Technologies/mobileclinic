package com.opeshealth.master_catalogue.infrastructure;

import com.opeshealth.master_catalogue.application.MasterCatalogueRepository;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Fields;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Item;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Status;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Type;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcMasterCatalogueRepository implements MasterCatalogueRepository {
    private static final String COLS = "id, item_type, name, strength, form, route, atc_code, loinc_code, specimen, unit, reference_range, modality, body_part, category, synonyms, status, merged_into, version, created_by, created_at, updated_by, updated_at";
    private static final String P_COLS = "tenant_id, id, item_type, proposed_name, detail, catalogue_item_id, status, master_item_id, created_by, created_at, decided_by, decided_at, note";
    private static final String L_COLS = "c.id, c.kind, c.code, c.name, c.master_item_id, c.master_status, m.name as master_name";
    private final JdbcTemplate jdbc;

    public JdbcMasterCatalogueRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Item item(ResultSet rs, int n) throws SQLException {
        String syn = rs.getString("synonyms");
        Fields f = new Fields(rs.getString("name"), rs.getString("strength"), rs.getString("form"), rs.getString("route"), rs.getString("atc_code"), rs.getString("loinc_code"),
                rs.getString("specimen"), rs.getString("unit"), rs.getString("reference_range"), rs.getString("modality"), rs.getString("body_part"), rs.getString("category"),
                syn == null || syn.isEmpty() ? List.of() : Arrays.asList(syn.split("\n")));
        return new Item(rs.getString("id"), Type.fromDb(rs.getString("item_type")), f, Status.fromDb(rs.getString("status")), rs.getString("merged_into"), rs.getLong("version"),
                rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("updated_by"), rs.getTimestamp("updated_at").toInstant());
    }

    private static Proposal proposal(ResultSet rs, int n) throws SQLException {
        Timestamp d = rs.getTimestamp("decided_at");
        return new Proposal(rs.getString("tenant_id"), rs.getString("id"), Type.fromDb(rs.getString("item_type")), rs.getString("proposed_name"), rs.getString("detail"), rs.getString("catalogue_item_id"),
                rs.getString("status"), rs.getString("master_item_id"), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getString("decided_by"), d == null ? null : d.toInstant(), rs.getString("note"));
    }

    private static Link link(ResultSet rs, int n) throws SQLException {
        return new Link(rs.getString("id"), rs.getString("kind"), rs.getString("code"), rs.getString("name"), rs.getString("master_item_id"), rs.getString("master_status"), rs.getString("master_name"));
    }

    @Override public void bindPlatformActor(String actor) { jdbc.queryForObject("select set_config('app.platform_actor', ?, true)", String.class, actor); }

    @Override public List<Item> all(Type type) {
        return jdbc.query("select " + COLS + " from platform.mc_item where item_type = ? and status <> 'merged'", JdbcMasterCatalogueRepository::item, type.db());
    }

    @Override public Optional<Item> find(String id, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from platform.mc_item where id = ?" + (forUpdate ? " for update" : ""), JdbcMasterCatalogueRepository::item, id).stream().findFirst();
    }

    @Override public Optional<Item> findLiveByKey(Type type, String key) {
        return jdbc.query("select " + COLS + " from platform.mc_item where item_type = ? and name_key = ? and status <> 'merged'", JdbcMasterCatalogueRepository::item, type.db(), key).stream().findFirst();
    }

    private static Object[] values(Item i) {
        Fields f = i.fields();
        return new Object[] {i.type().db(), f.name(), i.nameKey(), f.strength(), f.form(), f.route(), f.atcCode(), f.loincCode(), f.specimen(), f.unit(), f.referenceRange(), f.modality(), f.bodyPart(), f.category(),
                String.join("\n", f.synonyms()), i.status().db(), i.mergedInto(), i.version(), i.updatedBy(), Timestamp.from(i.updatedAt())};
    }

    @Override public void insert(Item i) {
        List<Object> a = new ArrayList<>(List.of(i.id()));
        a.addAll(Arrays.asList(values(i)));
        a.add(i.createdBy());
        a.add(Timestamp.from(i.createdAt()));
        jdbc.update("insert into platform.mc_item (id, item_type, name, name_key, strength, form, route, atc_code, loinc_code, specimen, unit, reference_range, modality, body_part, category, synonyms, status, merged_into, version, updated_by, updated_at, created_by, created_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", a.toArray());
    }

    @Override public boolean save(Item before, Item after) {
        List<Object> a = new ArrayList<>(Arrays.asList(values(after)));
        a.add(after.id());
        a.add(before.version());
        return jdbc.update("update platform.mc_item set item_type = ?, name = ?, name_key = ?, strength = ?, form = ?, route = ?, atc_code = ?, loinc_code = ?, specimen = ?, unit = ?, reference_range = ?, modality = ?, body_part = ?, "
                + "category = ?, synonyms = ?, status = ?, merged_into = ?, version = ?, updated_by = ?, updated_at = ? where id = ? and version = ?", a.toArray()) > 0;
    }

    @Override public void history(Item i, String action, String actor, Instant at) {
        Fields f = i.fields();
        String snap = "{\"type\":" + q(i.type().db()) + ",\"name\":" + q(f.name()) + ",\"strength\":" + q(f.strength()) + ",\"form\":" + q(f.form()) + ",\"route\":" + q(f.route()) + ",\"atcCode\":" + q(f.atcCode())
                + ",\"loincCode\":" + q(f.loincCode()) + ",\"specimen\":" + q(f.specimen()) + ",\"unit\":" + q(f.unit()) + ",\"referenceRange\":" + q(f.referenceRange()) + ",\"modality\":" + q(f.modality())
                + ",\"bodyPart\":" + q(f.bodyPart()) + ",\"category\":" + q(f.category()) + ",\"synonyms\":[" + String.join(",", f.synonyms().stream().map(JdbcMasterCatalogueRepository::q).toList()) + "]"
                + ",\"status\":" + q(i.status().db()) + ",\"mergedInto\":" + q(i.mergedInto()) + "}";
        jdbc.update("insert into platform.mc_item_history (item_id, version, action, actor, at, snapshot) values (?,?,?,?,?,?)", i.id(), i.version(), action, actor, Timestamp.from(at), snap);
    }

    private static String q(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.append('"').toString();
    }

    @Override public Page<Item> list(Type type, Status status, String query, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from platform.mc_item where true");
        List<Object> a = new ArrayList<>();
        if (type != null) { sql.append(" and item_type = ?"); a.add(type.db()); }
        if (status != null) { sql.append(" and status = ?"); a.add(status.db()); }
        if (query != null && !query.isBlank()) { sql.append(" and (lower(name) like ? or lower(synonyms) like ?)"); String like = "%" + query.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"; a.add(like); a.add(like); }
        if (cursor != null && !cursor.isBlank()) { sql.append(" and id > ?"); a.add(cursor); }
        sql.append(" order by id limit ?");
        a.add(limit + 1);
        return page(jdbc.query(sql.toString(), JdbcMasterCatalogueRepository::item, a.toArray()), limit, Item::id);
    }

    @Override public Page<HistoryEntry> history(String id, String cursor, int limit) {
        long after = cursor == null || cursor.isBlank() ? 0 : Long.parseLong(cursor);
        List<HistoryEntry> rows = jdbc.query("select id, version, action, actor, at, snapshot from platform.mc_item_history where item_id = ? and id > ? order by id limit ?",
                (rs, n) -> new HistoryEntry(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6)), id, after, limit + 1);
        return page(rows, limit, h -> Long.toString(h.id()));
    }

    private static <T> Page<T> page(List<T> rows, int limit, java.util.function.Function<T, String> key) {
        List<T> r = new ArrayList<>(rows);
        String next = null;
        if (r.size() > limit) { r = new ArrayList<>(r.subList(0, limit)); next = key.apply(r.get(r.size() - 1)); }
        return new Page<>(r, next);
    }

    @Override public void insertProposal(Proposal p) {
        jdbc.update("insert into platform.mc_proposal (" + P_COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?)", p.tenantId(), p.id(), p.type().db(), p.proposedName(), p.detail(), p.catalogueItemId(), p.status(),
                p.masterItemId(), p.createdBy(), Timestamp.from(p.createdAt()), null, null, p.note());
    }

    @Override public Optional<Proposal> findProposal(String id, boolean forUpdate) {
        return jdbc.query("select " + P_COLS + " from platform.mc_proposal where id = ?" + (forUpdate ? " for update" : ""), JdbcMasterCatalogueRepository::proposal, id).stream().findFirst();
    }

    @Override public Optional<Proposal> openProposalFor(String t, String itemId) {
        return jdbc.query("select " + P_COLS + " from platform.mc_proposal where tenant_id = ? and catalogue_item_id = ? and status = 'pending'", JdbcMasterCatalogueRepository::proposal, t, itemId).stream().findFirst();
    }

    @Override public void decide(String t, String id, String status, String masterItemId, String actor, Instant at, String note) {
        jdbc.update("update platform.mc_proposal set status = ?, master_item_id = ?, decided_by = ?, decided_at = ?, note = ? where tenant_id = ? and id = ? and status = 'pending'",
                status, masterItemId, actor, Timestamp.from(at), note, t, id);
    }

    @Override public Page<Proposal> proposals(String t, String status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + P_COLS + " from platform.mc_proposal where true");
        List<Object> a = new ArrayList<>();
        if (t != null) { sql.append(" and tenant_id = ?"); a.add(t); }
        if (status != null) { sql.append(" and status = ?"); a.add(status); }
        if (cursor != null && !cursor.isBlank()) { sql.append(" and id > ?"); a.add(cursor); }
        sql.append(" order by id limit ?");
        a.add(limit + 1);
        return page(jdbc.query(sql.toString(), JdbcMasterCatalogueRepository::proposal, a.toArray()), limit, Proposal::id);
    }

    private static final String L_FROM = " from revenue_cycle.catalogue_item c left join platform.mc_item m on m.id = c.master_item_id where c.tenant_id = ?";

    @Override public Map<String, Link> links(String t, Collection<String> ids) {
        Map<String, Link> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        List<Object> a = new ArrayList<>(List.of(t));
        a.addAll(ids);
        jdbc.query("select " + L_COLS + L_FROM + " and c.id in (" + "?,".repeat(ids.size() - 1) + "?)", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            Link l = link(rs, 0);
            out.put(l.itemId(), l);
        }, a.toArray());
        return out;
    }

    @Override public Optional<Link> link(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + L_COLS + L_FROM + " and c.id = ?" + (forUpdate ? " for update of c" : ""), JdbcMasterCatalogueRepository::link, t, id).stream().findFirst();
    }

    @Override public Optional<Link> linkedTo(String t, String masterId) {
        return jdbc.query("select " + L_COLS + L_FROM + " and c.master_item_id = ?", JdbcMasterCatalogueRepository::link, t, masterId).stream().findFirst();
    }

    @Override public List<Link> unlinked(String t, int limit) {
        return jdbc.query("select " + L_COLS + L_FROM + " and c.master_item_id is null and c.active and c.kind in ('medication', 'lab_test', 'imaging', 'service') order by c.id limit ?",
                JdbcMasterCatalogueRepository::link, t, limit);
    }

    @Override public Optional<Link> sameItem(String t, String kind, String code, String name) {
        return jdbc.query("select " + L_COLS + L_FROM + " and c.kind = ? and (lower(c.code) = lower(?) or lower(c.name) = lower(?)) order by (lower(c.code) = lower(?)) desc, c.id limit 1",
                JdbcMasterCatalogueRepository::link, t, kind, code == null ? "" : code, name == null ? "" : name, code == null ? "" : code).stream().findFirst();
    }

    @Override public void setLink(String t, String id, String masterId, String status, Instant at) {
        jdbc.update("update revenue_cycle.catalogue_item set master_item_id = ?, master_status = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ?", masterId, status, Timestamp.from(at), t, id);
    }

    @Override public int applyDecisions(String t, Instant at) {
        Timestamp ts = Timestamp.from(at);
        int n = jdbc.update("update revenue_cycle.catalogue_item c set master_item_id = p.master_item_id, master_status = 'linked', updated_at = ?, version = c.version + 1 from platform.mc_proposal p "
                + "where p.tenant_id = ? and c.tenant_id = p.tenant_id and c.id = p.catalogue_item_id and p.status in ('accepted', 'merged') and not p.applied and c.master_item_id is null "
                + "and not exists (select 1 from revenue_cycle.catalogue_item o where o.tenant_id = c.tenant_id and o.master_item_id = p.master_item_id)", ts, t);
        n += jdbc.update("update revenue_cycle.catalogue_item c set master_status = 'unmatched', updated_at = ?, version = c.version + 1 from platform.mc_proposal p "
                + "where p.tenant_id = ? and c.tenant_id = p.tenant_id and c.id = p.catalogue_item_id and p.status = 'rejected' and not p.applied and c.master_status = 'pending_review'", ts, t);
        jdbc.update("update platform.mc_proposal set applied = true where tenant_id = ? and status <> 'pending' and not applied", t);
        return n;
    }
}
