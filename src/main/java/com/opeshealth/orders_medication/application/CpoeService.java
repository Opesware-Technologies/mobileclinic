package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.OrderingRepository.Page;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Ordering;
import com.opeshealth.orders_medication.domain.Ordering.Item;
import com.opeshealth.orders_medication.domain.Ordering.OrderSet;
import com.opeshealth.orders_medication.domain.Ordering.Setting;
import com.opeshealth.orders_medication.domain.Ordering.VerbalOrder;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 8, CPOE (D1330-D1337). The clinic-authored order-set catalogue (EMPTY: no content is ever seeded; every content edit keeps the earlier version; an edit of an active set returns it to draft so a
 * change is never live unreviewed) and the verbal / telephone order record with read-back and co-signature by the prescriber who gave the order. The co-signature window is a clinic setting, UNSET by
 * default (then no order is ever flagged overdue). Role is checked before the body, the tenant by RLS, the facility on every call and replay; writes are audited, idempotent and use If-Match.
 */
public class CpoeService extends OrderingSupport {
    public static final Set<String> ADMIN_ROLES = Set.of("admin");
    public static final Set<String> CLINICIAN_ROLES = Set.of("clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");

    public record ItemInput(String kind, String reference, String label, String note) {}
    public record OrderSetInput(String facilityId, String name, String description, List<ItemInput> items) {}
    public record VerbalInput(String facilityId, String patientId, String encounterId, String channel, String orderText, String prescriberId, Boolean readBack) {}
    /** {@code overdue} is null while the clinic has not set a co-signature window (UNSET). */
    public record VerbalResult(VerbalOrder order, Boolean overdue) {}
    public record VerbalPage(List<VerbalResult> items, String nextCursor) {}

    public CpoeService(TenantScopedTransactions tx, OrderingRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) { super(tx, repo, events, idempotency, clock); }

    public CpoeService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    // ---- order-set catalogue --------------------------------------------------------------------------------------------------
    public OrderSet createOrderSet(TenantContext ctx, OrderSetInput in, String key) {
        requireRole(ctx, ADMIN_ROLES);
        requireKey(key);
        return tx.execute(ctx, () -> idempotentCreate(ctx, key, "osc|" + in, id -> repo.findOrderSet(ctx.tenantId(), id, false), OrderSet::id, OrderSet::facilityId, () -> {
            String facility = requireText(in.facilityId(), "facilityId", 64);
            requireFacility(ctx, facility);
            Instant now = now();
            OrderSet o = new OrderSet(UUID.randomUUID().toString(), facility, requireText(in.name(), "name", 200), optionalText(in.description(), "description", 1000), "draft", items(in.items(), false), 1,
                    ctx.actorId(), ctx.actorId(), now, now, 1);
            repo.insertOrderSet(ctx.tenantId(), o);
            record(ctx, facility, "UPDATE_SYSTEM_CONFIG", o.id(), "Order set " + o.id() + " created (draft)", "order_set", "orders_medication.order_set.created");
            return o;
        }));
    }

    public OrderSet updateOrderSet(TenantContext ctx, String id, long ifMatch, OrderSetInput in) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            OrderSet b = loadSet(ctx, id, ifMatch);
            if (b.status().equals("retired")) throw new StockException(Kind.CONFLICT, "a retired order set cannot be edited");
            Instant now = now();
            repo.insertOrderSetRevision(ctx.tenantId(), b, ctx.actorId(), now);
            OrderSet n = new OrderSet(id, b.facilityId(), requireText(in.name(), "name", 200), optionalText(in.description(), "description", 1000), "draft", items(in.items(), false), b.contentRev() + 1,
                    b.createdBy(), ctx.actorId(), b.createdAt(), now, b.version());
            saved(repo.updateOrderSet(ctx.tenantId(), n, ifMatch), "order set");
            record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", id, "Order set " + id + " edited to content revision " + n.contentRev() + " (back to draft)", "order_set", "orders_medication.order_set.updated");
            return repo.findOrderSet(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public OrderSet activateOrderSet(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            OrderSet b = loadSet(ctx, id, ifMatch);
            if (!b.status().equals("draft")) throw new StockException(Kind.CONFLICT, "only a draft order set can be activated (it is " + b.status() + ")");
            if (b.items().isEmpty()) throw new StockException(Kind.NOT_CONFIGURED, "an order set with no items cannot be activated");
            return moveSet(ctx, b, "active", ifMatch, "activated");
        });
    }

    public OrderSet retireOrderSet(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            OrderSet b = loadSet(ctx, id, ifMatch);
            if (b.status().equals("retired")) throw new StockException(Kind.CONFLICT, "the order set is already retired");
            return moveSet(ctx, b, "retired", ifMatch, "retired");
        });
    }

    public OrderSet getOrderSet(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            OrderSet o = repo.findOrderSet(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "order set not found"));
            requireFacility(ctx, o.facilityId());
            return o;
        });
    }

    public Page<OrderSet> listOrderSets(TenantContext ctx, String status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (status != null) oneOf(status, Set.of("draft", "active", "retired"), "status");
        return tx.execute(ctx, () -> repo.pageOrderSets(ctx.tenantId(), ctx.allowedFacilityIds(), status, cursor, clamp(limit)));
    }

    private OrderSet moveSet(TenantContext ctx, OrderSet b, String status, long ifMatch, String verb) {
        OrderSet n = new OrderSet(b.id(), b.facilityId(), b.name(), b.description(), status, b.items(), b.contentRev(), b.createdBy(), ctx.actorId(), b.createdAt(), now(), b.version());
        saved(repo.updateOrderSet(ctx.tenantId(), n, ifMatch), "order set");
        record(ctx, b.facilityId(), "UPDATE_SYSTEM_CONFIG", b.id(), "Order set " + b.id() + " " + verb, "order_set", "orders_medication.order_set." + verb);
        return repo.findOrderSet(ctx.tenantId(), b.id(), false).orElseThrow();
    }

    private OrderSet loadSet(TenantContext ctx, String id, long ifMatch) {
        OrderSet o = repo.findOrderSet(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "order set not found"));
        requireFacility(ctx, o.facilityId());
        checkVersion(o.version(), ifMatch, "order set");
        return o;
    }

    private static List<Item> items(List<ItemInput> in, boolean ignored) {
        if (in == null) return List.of();
        if (in.size() > 100) throw new StockException(Kind.INVALID, "an order set has at most 100 items");
        List<Item> out = new ArrayList<>();
        for (ItemInput i : in) {
            if (i == null) throw new StockException(Kind.INVALID, "an item cannot be empty");
            out.add(new Item(oneOf(i.kind(), Ordering.ITEM_KINDS, "item kind"), requireText(i.reference(), "item reference", 200), requireText(i.label(), "item label", 200), optionalText(i.note(), "item note", 500)));
        }
        return out;
    }

    // ---- verbal / telephone orders ----------------------------------------------------------------------------------------------
    public VerbalResult recordVerbal(TenantContext ctx, VerbalInput in, String key) {
        requireRole(ctx, CLINICIAN_ROLES);
        requireKey(key);
        VerbalOrder o = tx.execute(ctx, () -> idempotentCreate(ctx, key, "vo|" + in, id -> repo.findVerbal(ctx.tenantId(), id, false), VerbalOrder::id, VerbalOrder::facilityId, () -> {
            String facility = requireText(in.facilityId(), "facilityId", 64);
            requireFacility(ctx, facility);
            String prescriber = requireText(in.prescriberId(), "prescriberId", 120);
            if (prescriber.equals(ctx.actorId())) throw new StockException(Kind.INVALID, "the prescriber who gave the order cannot be the person who records it");
            if (!Boolean.TRUE.equals(in.readBack())) throw new StockException(Kind.INVALID, "the order must be read back to the prescriber (readBack = true)");
            Instant now = now();
            VerbalOrder v = new VerbalOrder(UUID.randomUUID().toString(), facility, requireText(in.patientId(), "patientId", 120), blankToNull(in.encounterId()), oneOf(in.channel(), Ordering.CHANNELS, "channel"),
                    requireText(in.orderText(), "orderText", 2000), prescriber, ctx.actorId(), true, "recorded", null, null, null, now, now, 1);
            repo.insertVerbal(ctx.tenantId(), v);
            record(ctx, facility, "GENERATE_DOCUMENT", v.id(), "Verbal order " + v.id() + " recorded", "verbal_order", "orders_medication.verbal_order.recorded");
            return v;
        }));
        return tx.execute(ctx, () -> withOverdue(ctx, o, window(ctx)));
    }

    /** Only the named prescriber co-signs, never the person who recorded it. */
    public VerbalResult cosign(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, CLINICIAN_ROLES);
        return tx.execute(ctx, () -> {
            VerbalOrder b = loadVerbal(ctx, id, ifMatch);
            if (!ctx.actorId().equals(b.prescriberId())) throw new StockException(Kind.FORBIDDEN, "only the prescriber who gave the order can co-sign it");
            if (!b.state().equals("recorded")) throw new StockException(Kind.CONFLICT, "only a recorded verbal order can be co-signed (it is " + b.state() + ")");
            return decide(ctx, b, "cosigned", null, ifMatch, "co-signed");
        });
    }

    public VerbalResult rejectVerbal(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, CLINICIAN_ROLES);
        return tx.execute(ctx, () -> {
            VerbalOrder b = loadVerbal(ctx, id, ifMatch);
            if (!ctx.actorId().equals(b.prescriberId())) throw new StockException(Kind.FORBIDDEN, "only the prescriber who gave the order can reject it");
            if (!b.state().equals("recorded")) throw new StockException(Kind.CONFLICT, "only a recorded verbal order can be rejected (it is " + b.state() + ")");
            return decide(ctx, b, "rejected", requireText(reason, "reason", 500), ifMatch, "rejected");
        });
    }

    public VerbalResult getVerbal(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            VerbalOrder o = repo.findVerbal(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "verbal order not found"));
            requireFacility(ctx, o.facilityId());
            return withOverdue(ctx, o, window(ctx));
        });
    }

    public VerbalPage listVerbal(TenantContext ctx, String patientId, String state, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (state != null) oneOf(state, Set.of("recorded", "cosigned", "rejected"), "state");
        return tx.execute(ctx, () -> {
            Page<VerbalOrder> p = repo.pageVerbal(ctx.tenantId(), ctx.allowedFacilityIds(), patientId, state, cursor, clamp(limit));
            Integer hours = window(ctx);
            return new VerbalPage(p.items().stream().map(o -> withOverdue(ctx, o, hours)).toList(), p.nextCursor());
        });
    }

    private VerbalResult decide(TenantContext ctx, VerbalOrder b, String state, String reason, long ifMatch, String verb) {
        Instant now = now();
        VerbalOrder n = new VerbalOrder(b.id(), b.facilityId(), b.patientId(), b.encounterId(), b.channel(), b.orderText(), b.prescriberId(), b.recordedBy(), b.readBack(), state, ctx.actorId(), now, reason, b.createdAt(), now, b.version());
        saved(repo.updateVerbal(ctx.tenantId(), n, ifMatch), "verbal order");
        record(ctx, b.facilityId(), "GENERATE_DOCUMENT", b.id(), "Verbal order " + b.id() + " " + verb, "verbal_order", "orders_medication.verbal_order." + verb.replace("-", ""));
        return withOverdue(ctx, repo.findVerbal(ctx.tenantId(), b.id(), false).orElseThrow(), window(ctx));
    }

    private VerbalOrder loadVerbal(TenantContext ctx, String id, long ifMatch) {
        VerbalOrder o = repo.findVerbal(ctx.tenantId(), id, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "verbal order not found"));
        requireFacility(ctx, o.facilityId());
        checkVersion(o.version(), ifMatch, "verbal order");
        return o;
    }

    private Integer window(TenantContext ctx) { return repo.findSetting(ctx.tenantId(), "verbal_order_cosign_hours", false).map(Setting::valueInt).orElse(null); }

    private VerbalResult withOverdue(TenantContext ctx, VerbalOrder o, Integer hours) {
        Boolean overdue = hours == null ? null : (o.state().equals("recorded") && Duration.between(o.createdAt(), now()).compareTo(Duration.ofHours(hours)) > 0);
        return new VerbalResult(o, overdue);
    }

    // ---- clinic settings (UNSET by default, versioned, audited) ---------------------------------------------------------------------
    public List<Setting> settings(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.settings(ctx.tenantId()));
    }

    /** {@code ifMatch} is the current version of the setting, 0 while it is UNSET. */
    public Setting putSetting(TenantContext ctx, String key, long ifMatch, Integer value) {
        requireRole(ctx, ADMIN_ROLES);
        return tx.execute(ctx, () -> {
            oneOf(key, Ordering.SETTING_KEYS, "setting key");
            if (value == null || value <= 0 || value > 100000) throw new StockException(Kind.INVALID, "value must be a whole number between 1 and 100000");
            Instant now = now();
            var cur = repo.findSetting(ctx.tenantId(), key, true);
            long current = cur.map(Setting::version).orElse(0L);
            checkVersion(current, ifMatch, "setting");
            Setting n = new Setting(key, value, ctx.actorId(), now, current + 1);
            if (cur.isPresent()) saved(repo.updateSetting(ctx.tenantId(), n, current), "setting"); else repo.insertSetting(ctx.tenantId(), n);
            repo.insertSettingRevision(ctx.tenantId(), n);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", key, "Ordering setting " + key + " set to " + value + " (version " + n.version() + ")");
            return n;
        });
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    static int clamp(int limit) { return Math.max(1, Math.min(limit, 200)); }
}
