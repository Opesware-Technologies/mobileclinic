package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.StockRepository;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockCount;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.platform.domain.TenantContext;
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

public class JdbcStockRepository implements StockRepository {
    /** Item threshold per site; no row = UNSET (null). */
    private static final String THRESHOLD = "(select th.min_threshold from orders_medication.stock_item_threshold th where th.tenant_id = stock_lot.tenant_id and th.facility_key = coalesce(stock_lot.facility_id, '') and th.item_key = lower(stock_lot.name))";
    private static final String LOT = "id, facility_id, name, generic_name, category, form, unit, " + THRESHOLD + " as min_threshold, batch_number, expiry_date, on_hand, version, status, supplier_name, supplier_reference, unit_cost_xaf, selling_price_xaf";
    private final JdbcTemplate jdbc;

    public JdbcStockRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static StockLot lot(ResultSet rs) throws SQLException {
        return new StockLot(rs.getString("id"), rs.getString("facility_id"), rs.getString("name"), rs.getString("generic_name"), StockLot.Category.fromDb(rs.getString("category")),
                StockLot.Form.fromDb(rs.getString("form")), rs.getString("unit"), (Integer) rs.getObject("min_threshold"), rs.getString("batch_number"), rs.getDate("expiry_date") == null ? null : rs.getDate("expiry_date").toLocalDate(),
                rs.getInt("on_hand"), rs.getLong("version"), StockLot.Status.fromDb(rs.getString("status")),
                new StockLot.Receipt(rs.getString("supplier_name"), rs.getString("supplier_reference"), (Long) rs.getObject("unit_cost_xaf", Long.class), (Long) rs.getObject("selling_price_xaf", Long.class)));
    }

    @Override
    public Optional<StockLot> findLot(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + LOT + " from orders_medication.stock_lot where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, i) -> lot(rs), t, id).stream().findFirst();
    }

    @Override
    public Optional<StockLot> findLotByNameAndBatch(String t, String facilityId, String name, String batch, boolean forUpdate) {
        return jdbc.query("select " + LOT + " from orders_medication.stock_lot where tenant_id = ? and coalesce(facility_id,'') = ? and lower(name) = lower(?) and batch_number = ?" + (forUpdate ? " for update" : ""),
                (rs, i) -> lot(rs), t, facilityId == null ? "" : facilityId, name, batch).stream().findFirst();
    }

    @Override
    public void insertLot(String t, StockLot l) {
        jdbc.update("insert into orders_medication.stock_lot (tenant_id, id, facility_id, name, generic_name, category, form, unit, min_threshold, batch_number, expiry_date, on_hand, version, status, supplier_name, supplier_reference, unit_cost_xaf, selling_price_xaf) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, l.id(), l.facilityId(), l.name(), l.genericName(), l.category().db(), l.form().db(), l.unit(), null, l.batchNumber(), l.expiryDate() == null ? null : java.sql.Date.valueOf(l.expiryDate()), l.onHand(), l.version(), l.status().db(),
                l.receipt().supplierName(), l.receipt().supplierReference(), l.receipt().unitCostXaf(), l.receipt().sellingPriceXaf());
    }

    @Override
    public void updateReceipt(String t, String lotId, StockLot.Receipt r) {
        if (r == null || r.empty()) return;
        jdbc.update("update orders_medication.stock_lot set supplier_name = coalesce(?, supplier_name), supplier_reference = coalesce(?, supplier_reference), unit_cost_xaf = coalesce(?, unit_cost_xaf), "
                + "selling_price_xaf = coalesce(?, selling_price_xaf), updated_at = now() where tenant_id = ? and id = ?", r.supplierName(), r.supplierReference(), r.unitCostXaf(), r.sellingPriceXaf(), t, lotId);
    }

    @Override
    public int applyMovement(String t, StockLot l, StockMovement.Kind kind, int quantity, String reference, String reason, boolean expiredLot, String actor, Instant at, FefoAuthorisation fefo) {
        // the service checks first; this guard plus the on_hand >= 0 constraint make a negative balance impossible even for a caller that forgot
        Integer balance = jdbc.query("update orders_medication.stock_lot set on_hand = on_hand + ?, version = version + 1, updated_at = now() where tenant_id = ? and id = ? and on_hand + ? >= 0 returning on_hand",
                (rs, i) -> rs.getInt(1), quantity, t, l.id(), quantity).stream().findFirst().orElseThrow(() -> new StockLot.StockValidationException("stock can never go negative"));
        jdbc.update("insert into orders_medication.stock_movement (tenant_id, facility_id, lot_id, kind, quantity, balance_after, reference, reason, expired_lot, actor, occurred_at, fefo_recommended_lot, fefo_override_reason, fefo_authorised_by) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, l.facilityId(), l.id(), kind.db(), quantity, balance, reference, reason, expiredLot, actor, Timestamp.from(at),
                fefo == null ? null : fefo.recommendedLotId(), fefo == null ? null : fefo.reason(), fefo == null ? null : fefo.authorisedBy());
        return balance;
    }

    @Override
    public boolean movementExists(String t, String lotId, String reference, StockMovement.Kind kind) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and reference = ? and kind = ?)", Boolean.class, t, lotId, reference, kind.db()));
    }

    @Override
    public List<StockLot> itemLots(String t, String facilityId, String name, boolean forUpdate) {
        return jdbc.query("select " + LOT + " from orders_medication.stock_lot where tenant_id = ? and coalesce(facility_id,'') = ? and lower(name) = lower(?) order by coalesce(expiry_date, date '9999-12-31'), id" + (forUpdate ? " for update" : ""),
                (rs, i) -> lot(rs), t, facilityId == null ? "" : facilityId, name);
    }

    @Override
    public boolean updateStatus(String t, String lotId, long expectedVersion, StockLot.Status status, java.time.LocalDate expiry) {
        return jdbc.update("update orders_medication.stock_lot set status = ?, expiry_date = coalesce(?, expiry_date), version = version + 1, updated_at = now() where tenant_id = ? and id = ? and version = ?",
                status.db(), expiry == null ? null : java.sql.Date.valueOf(expiry), t, lotId, expectedVersion) == 1;
    }

    @Override
    public void insertStatusEvent(String t, String facilityId, String lotId, StockLot.Status from, StockLot.Status to, String reason, java.time.LocalDate expiry, String actor, Instant at) {
        jdbc.update("insert into orders_medication.stock_lot_status_event (tenant_id, facility_id, lot_id, from_status, to_status, reason, expiry_date, actor, occurred_at) values (?,?,?,?,?,?,?,?,?)",
                t, facilityId, lotId, from.db(), to.db(), reason, expiry == null ? null : java.sql.Date.valueOf(expiry), actor, Timestamp.from(at));
    }

    @Override
    public boolean dispensed(String t, String lotId, String reference) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and reference = ? and kind = 'dispense')", Boolean.class, t, lotId, reference));
    }

    @Override
    public java.util.Map<String, Integer> deductions(String t, String reference) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        jdbc.query("select lot_id, -sum(quantity) as units from orders_medication.stock_movement where tenant_id = ? and reference = ? and kind = 'dispense' group by lot_id order by lot_id",
                rs -> { out.put(rs.getString("lot_id"), rs.getInt("units")); }, t, reference);
        return out;
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public Page<StockLot> search(String t, String text, StockLot.Category category, boolean fefo, boolean lowOnly, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + LOT + ", lower(name) as name_key from orders_medication.stock_lot where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        if (category != null) { sql.append(" and category = ?"); args.add(category.db()); }
        if (lowOnly) sql.append(" and on_hand <= " + THRESHOLD);
        if (text != null && !text.isBlank()) {   // same fields as PharmacyInventory.tsx: name, generic name, batch
            String like = "%" + text.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(name) like ? or lower(generic_name) like ? or lower(batch_number) like ?)");
            for (int i = 0; i < 3; i++) args.add(like);
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            if (fefo) { sql.append(" and (coalesce(expiry_date, date '9999-12-31'), id) > (?::date, ?)"); args.add(c[0]); } else { sql.append(" and (lower(name), id) > (?, ?)"); args.add(c[0]); }
            args.add(c[1]);
        }
        sql.append(fefo ? " order by coalesce(expiry_date, date '9999-12-31'), id limit ?" : " order by lower(name), id limit ?");
        args.add(limit + 1);
        List<StockLot> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> lot(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            StockLot last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString(((fefo ? (last.expiryDate() == null ? "9999-12-31" : last.expiryDate().toString()) : last.name().toLowerCase()) + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Summary summary(String t, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select count(*), coalesce(sum(on_hand), 0), count(*) filter (where on_hand <= " + THRESHOLD + ") from orders_medication.stock_lot where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        return jdbc.queryForObject(sql.toString(), (rs, i) -> new Summary(rs.getInt(1), rs.getLong(2), rs.getInt(3)), args.toArray());
    }

    @Override
    public Page<StockMovement> movements(String t, String lotId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, lot_id, kind, quantity, balance_after, reference, reason, expired_lot, actor, occurred_at, fefo_recommended_lot, fefo_override_reason, fefo_authorised_by from orders_medication.stock_movement where tenant_id = ? and lot_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, lotId));
        if (cursor != null && !cursor.isBlank()) { sql.append(" and id < ?"); args.add(Long.parseLong(cursor)); }
        sql.append(" order by id desc limit ?");
        args.add(limit + 1);
        List<StockMovement> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> new StockMovement(rs.getLong(1), rs.getString(2), StockMovement.Kind.fromDb(rs.getString(3)), rs.getInt(4), rs.getInt(5),
                rs.getString(6), rs.getString(7), rs.getBoolean(8), rs.getString(9), rs.getTimestamp(10).toInstant(), rs.getString(11), rs.getString(12), rs.getString(13)), args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = String.valueOf(rows.get(rows.size() - 1).id()); }
        return new Page<>(rows, next);
    }

    @Override
    public void insertShortfall(String t, Shortfall s) {
        jdbc.update("insert into orders_medication.stock_shortfall (tenant_id, id, facility_id, lot_id, medication_ref, reference, requested, deducted, missing, reason, status) values (?,?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.facilityId(), s.lotId(), s.medicationRef(), s.reference(), s.requested(), s.deducted(), s.missing(), s.reason(), s.status().db());
    }

    private static Shortfall shortfall(ResultSet rs) throws SQLException {
        Timestamp ra = rs.getTimestamp("resolved_at");
        return new Shortfall(rs.getString("id"), rs.getString("facility_id"), rs.getString("lot_id"), rs.getString("medication_ref"), rs.getString("reference"), rs.getInt("requested"), rs.getInt("deducted"),
                rs.getInt("missing"), rs.getString("reason"), Shortfall.Status.fromDb(rs.getString("status")), rs.getString("resolution"), rs.getString("resolved_by"), ra == null ? null : ra.toInstant(),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("resolution_type") == null ? null : Shortfall.ResolutionType.fromDb(rs.getString("resolution_type")), rs.getString("resolution_ref"), (Integer) rs.getObject("resolution_quantity"), rs.getString("resolution_lot_id"));
    }

    private static final String SF = "id, facility_id, lot_id, medication_ref, reference, requested, deducted, missing, reason, status, resolution, resolved_by, resolved_at, created_at, resolution_type, resolution_ref, resolution_quantity, resolution_lot_id";

    @Override
    public Page<Shortfall> shortfalls(String t, Shortfall.Status status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + SF + " from orders_medication.stock_shortfall where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Shortfall> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> shortfall(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Shortfall last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Optional<Shortfall> findShortfall(String t, String id) {
        return jdbc.query("select " + SF + " from orders_medication.stock_shortfall where tenant_id = ? and id = ?", (rs, i) -> shortfall(rs), t, id).stream().findFirst();
    }

    @Override
    public boolean resolveShortfallTyped(String t, String id, Shortfall.ResolutionType type, String note, String ref, Integer quantity, String lotId, String sourceLotId, String actor, Instant at) {
        return jdbc.update("update orders_medication.stock_shortfall set status = 'resolved', resolution = ?, resolved_by = ?, resolved_at = ?, resolution_type = ?, resolution_ref = ?, resolution_quantity = ?, resolution_lot_id = ?, resolution_source_lot_id = ? where tenant_id = ? and id = ? and status = 'open'",
                note, actor, Timestamp.from(at), type.db(), ref, quantity, lotId, sourceLotId, t, id) == 1;
    }

    @Override
    public boolean insertThresholdIfAbsent(String t, String facilityId, String itemName, int value, String actor) {
        return jdbc.update("insert into orders_medication.stock_item_threshold (tenant_id, facility_key, item_key, min_threshold, set_by) values (?,?,lower(?),?,?) on conflict do nothing", t, facilityId == null ? "" : facilityId, itemName.trim(), value, actor) == 1;
    }

    @Override
    public void upsertThreshold(String t, String facilityId, String itemName, int value, String actor) {
        jdbc.update("insert into orders_medication.stock_item_threshold (tenant_id, facility_key, item_key, min_threshold, set_by) values (?,?,lower(?),?,?) on conflict (tenant_id, facility_key, item_key) do update set min_threshold = excluded.min_threshold, set_by = excluded.set_by, updated_at = now()",
                t, facilityId == null ? "" : facilityId, itemName.trim(), value, actor);
    }

    @Override
    public void insertCount(String t, StockCount c) {
        jdbc.update("insert into orders_medication.stock_count (tenant_id, id, facility_id, counted_on, status, created_by, created_at) values (?,?,?,?,?,?,?)", t, c.id(), c.facilityId(), java.sql.Date.valueOf(c.countedOn()), c.status().db(), c.createdBy(), Timestamp.from(c.createdAt()));
        for (StockCount.Line l : c.lines()) {
            jdbc.update("insert into orders_medication.stock_count_line (tenant_id, count_id, line_no, item_name, generic_name, category, form, unit, batch_number, expiry_date, shelf, counted_quantity, expected_quantity, variance) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    t, c.id(), l.lineNo(), l.itemName(), l.genericName(), l.category().db(), l.form().db(), l.unit(), l.batchNumber(), l.expiryDate() == null ? null : java.sql.Date.valueOf(l.expiryDate()), l.shelf(), l.countedQuantity(), l.expectedQuantity(), l.variance());
        }
    }

    private StockCount hydrate(String t, ResultSet rs) throws SQLException {
        String id = rs.getString("id");
        List<StockCount.Line> lines = jdbc.query("select line_no, item_name, generic_name, category, form, unit, batch_number, expiry_date, shelf, counted_quantity, expected_quantity, variance from orders_medication.stock_count_line where tenant_id = ? and count_id = ? order by line_no",
                (r, i) -> new StockCount.Line(r.getInt(1), r.getString(2), r.getString(3), StockLot.Category.fromDb(r.getString(4)), StockLot.Form.fromDb(r.getString(5)), r.getString(6), r.getString(7), r.getDate(8) == null ? null : r.getDate(8).toLocalDate(), r.getString(9), r.getInt(10), r.getInt(11), r.getInt(12)), t, id);
        List<StockCount.Signature> sigs = jdbc.query("select signer_role, signer, signed_at from orders_medication.stock_count_signature where tenant_id = ? and count_id = ? order by signed_at",
                (r, i) -> new StockCount.Signature(StockCount.SignerRole.fromDb(r.getString(1)), r.getString(2), r.getTimestamp(3).toInstant()), t, id);
        Timestamp ap = rs.getTimestamp("applied_at");
        return new StockCount(id, rs.getString("facility_id"), rs.getDate("counted_on").toLocalDate(), StockCount.Status.fromDb(rs.getString("status")), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), ap == null ? null : ap.toInstant(), lines, sigs);
    }

    @Override
    public Optional<StockCount> findCount(String t, String id, boolean forUpdate) {
        return jdbc.query("select id, facility_id, counted_on, status, created_by, created_at, applied_at from orders_medication.stock_count where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, i) -> hydrate(t, rs), t, id).stream().findFirst();
    }

    @Override
    public void insertSignature(String t, String countId, StockCount.SignerRole role, String signer, Instant at) {
        jdbc.update("insert into orders_medication.stock_count_signature (tenant_id, count_id, signer_role, signer, signed_at) values (?,?,?,?,?)", t, countId, role.db(), signer, Timestamp.from(at));
    }

    @Override
    public void markCountStatus(String t, String countId, StockCount.Status status, Instant appliedAt) {
        jdbc.update("update orders_medication.stock_count set status = ?, applied_at = ? where tenant_id = ? and id = ?", status.db(), appliedAt == null ? null : Timestamp.from(appliedAt), t, countId);
    }

    @Override
    public Page<StockCount> counts(String t, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, counted_on, status, created_by, created_at, applied_at from orders_medication.stock_count where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!facilityScope.contains(TenantContext.ALL_FACILITIES)) {
            if (facilityScope.isEmpty()) sql.append(" and false"); else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(facilityScope.size(), "?"))).append(")"); args.addAll(facilityScope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (created_at, id) < (?, ?)"); args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?"); args.add(limit + 1);
        List<StockCount> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> hydrate(t, rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); StockCount last = rows.get(rows.size() - 1); next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes()); }
        return new Page<>(rows, next);
    }

    @Override
    public boolean markProcessed(String t, String consumer, String eventId) {
        return jdbc.update("insert into orders_medication.processed_event (tenant_id, consumer, event_id) values (?,?,?) on conflict do nothing", t, consumer, eventId) == 1;
    }

    @Override
    public Optional<Offset> offset(String t, String consumer) {
        return jdbc.query("select last_at, last_event_id from orders_medication.consumer_offset where tenant_id = ? and consumer = ?", (rs, i) -> new Offset(rs.getTimestamp(1).toInstant(), rs.getString(2)), t, consumer).stream().findFirst();
    }

    @Override
    public void saveOffset(String t, String consumer, Instant at, String eventId) {
        jdbc.update("insert into orders_medication.consumer_offset (tenant_id, consumer, last_at, last_event_id) values (?,?,?,?) on conflict (tenant_id, consumer) do update set last_at = excluded.last_at, last_event_id = excluded.last_event_id",
                t, consumer, Timestamp.from(at), eventId);
    }
}
