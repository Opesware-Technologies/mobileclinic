package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Emar;
import com.opeshealth.orders_medication.domain.Emar.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Typed eMAR (module 19). Five rights (patient, drug, dose, route, time) are verified by the SERVER against the order: the caller presents what was scanned/read at the bedside,
 * and a mismatch refuses the administration (422) naming the failed rights. Time uses the server clock against the clinic's configured window (defaults per CMS 42 CFR 482.23(c) /
 * ISMP timing guidelines); outside the window the administration needs a late reason and is flagged. High-alert drugs (clinic data seeded from the ISMP 2024 list) need an independent
 * second checker who is a different person from the administering user. Roles: administer/not-given/read = triage_nurse|clinician|admin; orders = clinician|admin; config and high-alert data = admin.
 * Administration records are never deleted and a decided task is final.
 */
public class EmarService {
    public static final Set<String> GIVE_ROLES = Set.of("admin", "clinician", "triage_nurse");
    public static final Set<String> ORDER_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");
    public record PatientRef(String id, String facilityId) {}
    public record OrderInput(String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, List<Instant> scheduledTimes) {}
    public record Presented(String patientId, String drugCode, BigDecimal doseValue, String doseUnit, String route, String secondCheckerId, String lateReason) {}
    public record OrderWithTasks(Order order, List<Administration> tasks) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final EmarRepository repo;
    private final PatientLookup lookup;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public interface PatientLookup { Optional<PatientRef> find(TenantContext ctx, String patientId); }

    public EmarService(TenantScopedTransactions tx, EmarRepository repo, PatientLookup lookup, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.lookup = lookup; this.idempotency = idempotency; this.clock = clock;
    }

    public EmarService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    // ---- configuration (administration windows) ----
    public Config config(TenantContext ctx) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> repo.config(ctx.tenantId()).orElse(new Config(0, Emar.DEFAULT_WINDOW_MIN, Emar.DEFAULT_TIME_CRITICAL_WINDOW_MIN, false, null, null)));
    }

    public Config putConfig(TenantContext ctx, long ifMatch, int window, int timeCritical) {
        requireRole(ctx, CONFIG_ROLES);
        if (window < 0 || window > 720 || timeCritical < 0 || timeCritical > 720) throw new StockException(Kind.INVALID, "windows are 0-720 minutes");
        return tx.execute(ctx, () -> {
            if (!repo.saveConfig(ctx.tenantId(), ifMatch, window, timeCritical, ctx.actorId(), now())) throw new StockException(Kind.PRECONDITION_FAILED, "If-Match does not match the current configuration version");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "emar-config", "eMAR administration windows set to " + window + "/" + timeCritical + " minutes");
            return repo.config(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- high-alert drug list (ISMP, as data) ----
    public List<HighAlert> highAlerts(TenantContext ctx) { requireRole(ctx, GIVE_ROLES); return tx.execute(ctx, () -> repo.highAlerts(ctx.tenantId())); }

    public HighAlert addHighAlert(TenantContext ctx, String drugKey, String label, String source) {
        requireRole(ctx, CONFIG_ROLES);
        if (drugKey == null || drugKey.isBlank() || drugKey.length() > 120) throw new StockException(Kind.INVALID, "drugKey is required (max 120)");
        HighAlert h = new HighAlert(drugKey.trim().toLowerCase(Locale.ROOT), label == null || label.isBlank() ? drugKey.trim() : label.trim(), source == null || source.isBlank() ? "clinic-entered" : source.trim(), ctx.actorId(), now());
        return tx.execute(ctx, () -> { repo.addHighAlert(ctx.tenantId(), h); audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", h.drugKey(), "High-alert drug list: added " + h.drugKey()); return h; });
    }

    public int importIsmp(TenantContext ctx) {
        requireRole(ctx, CONFIG_ROLES);
        return tx.execute(ctx, () -> {
            int n = 0;
            for (String c : Emar.ISMP_CLASSES) if (repo.addHighAlert(ctx.tenantId(), new HighAlert(c.toLowerCase(Locale.ROOT), c, Emar.ISMP_SOURCE, ctx.actorId(), now()))) n++;
            audit.record(ctx, null, "IMPORT_DATA", "emar-high-alert", "Imported " + n + " ISMP high-alert classes");
            return n;
        });
    }

    public void removeHighAlert(TenantContext ctx, String key) {
        requireRole(ctx, CONFIG_ROLES);
        tx.execute(ctx, () -> { if (!repo.removeHighAlert(ctx.tenantId(), key.trim().toLowerCase(Locale.ROOT))) throw new StockException(Kind.NOT_FOUND, "entry not found"); audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", key, "High-alert drug list: removed " + key); return null; });
    }

    // ---- orders and scheduled tasks ----
    public OrderWithTasks createOrder(TenantContext ctx, OrderInput in, String key) {
        requireRole(ctx, ORDER_ROLES);
        if (in == null || blank(in.patientId()) || blank(in.drugCode()) || blank(in.drugName()) || blank(in.doseUnit()) || blank(in.route())) throw new StockException(Kind.INVALID, "patientId, drugCode, drugName, doseUnit and route are required");
        if (in.doseValue() == null || in.doseValue().signum() <= 0) throw new StockException(Kind.INVALID, "doseValue must be positive");
        if (in.scheduledTimes() == null || in.scheduledTimes().isEmpty() || in.scheduledTimes().size() > 200) throw new StockException(Kind.INVALID, "1-200 scheduledTimes are required");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("emar-order|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = repo.order(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    return withTasks(ctx, replayed);
                }
            }
            PatientRef p = lookup.find(ctx, in.patientId()).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Order o = new Order(UUID.randomUUID().toString(), p.facilityId(), p.id(), in.drugCode().trim(), in.drugName().trim(), blank(in.drugClass()) ? null : in.drugClass().trim(), in.doseValue(), in.doseUnit().trim(), in.route().trim(), in.timeCritical(), ctx.actorId(), now());
            repo.insertOrder(ctx.tenantId(), o);
            for (Instant at : in.scheduledTimes()) repo.insertAdministration(ctx.tenantId(), new Administration(UUID.randomUUID().toString(), o.id(), o.facilityId(), o.patientId(), at.truncatedTo(ChronoUnit.MICROS), "scheduled", null, null, null, null, null, null, null));
            audit.record(ctx, o.facilityId(), "UPDATE_PATIENT", o.patientId(), "eMAR order " + o.id() + " created with " + in.scheduledTimes().size() + " scheduled administrations");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, o.id());
            return withTasks(ctx, o);
        });
    }

    private OrderWithTasks withTasks(TenantContext ctx, Order o) { return new OrderWithTasks(o, repo.administrations(ctx.tenantId(), o.patientId(), null, null, Set.of(TenantContext.ALL_FACILITIES), 500).stream().filter(a -> a.orderId().equals(o.id())).toList()); }

    public OrderWithTasks order(TenantContext ctx, String id) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> {
            Order o = repo.order(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "order not found"));
            if (!ctx.canAccessFacility(o.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return withTasks(ctx, o);
        });
    }

    public List<Order> orders(TenantContext ctx, String patientId, int limit) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> repo.orders(ctx.tenantId(), patientId, ctx.allowedFacilityIds(), bound(limit)));
    }

    public List<Administration> tasks(TenantContext ctx, String patientId, String status, Instant dueBefore, int limit) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> repo.administrations(ctx.tenantId(), patientId, status, dueBefore, ctx.allowedFacilityIds(), bound(limit)));
    }

    // ---- the five rights ----
    public Administration administer(TenantContext ctx, String taskId, Presented in, String key) {
        requireRole(ctx, GIVE_ROLES);
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        return tx.execute(ctx, () -> {
            Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!"scheduled".equals(a.status())) {
                if ("given".equals(a.status()) && ctx.actorId().equals(a.administeredBy()) && key != null) return a;   // idempotent replay by the same nurse
                throw new StockException(Kind.CONFLICT, "task is already " + a.status());
            }
            Order o = repo.order(ctx.tenantId(), a.orderId()).orElseThrow();
            List<String> failed = new ArrayList<>();
            if (blank(in.patientId()) || !in.patientId().trim().equals(o.patientId())) failed.add("patient");
            if (blank(in.drugCode()) || !in.drugCode().trim().equalsIgnoreCase(o.drugCode())) failed.add("drug");
            if (in.doseValue() == null || in.doseValue().compareTo(o.doseValue()) != 0 || blank(in.doseUnit()) || !in.doseUnit().trim().equalsIgnoreCase(o.doseUnit())) failed.add("dose");
            if (blank(in.route()) || !in.route().trim().equalsIgnoreCase(o.route())) failed.add("route");
            if (!failed.isEmpty()) throw new StockException(Kind.RESOLUTION_REFUSED, "five-rights check failed: wrong " + String.join(", ", failed) + "; nothing was recorded as given");
            Config cfg = repo.config(ctx.tenantId()).orElse(new Config(0, Emar.DEFAULT_WINDOW_MIN, Emar.DEFAULT_TIME_CRITICAL_WINDOW_MIN, false, null, null));
            Instant at = now();
            long limit = o.timeCritical() ? cfg.timeCriticalWindowMinutes() : cfg.windowMinutes();
            boolean within = Duration.between(a.scheduledAt(), at).abs().compareTo(Duration.ofMinutes(limit)) <= 0;
            if (!within && blank(in.lateReason())) throw new StockException(Kind.RESOLUTION_REFUSED, "five-rights check failed: wrong time (outside the +-" + limit + " minute window); a lateReason is required to record it");
            if (repo.isHighAlert(ctx.tenantId(), o.drugCode(), o.drugClass())) {
                if (blank(in.secondCheckerId())) throw new StockException(Kind.RESOLUTION_REFUSED, "high-alert drug: an independent double check by a second person is required");
                if (in.secondCheckerId().trim().equals(ctx.actorId())) throw new StockException(Kind.RESOLUTION_REFUSED, "the second checker must be a different person from the administering user");
            }
            Administration done = new Administration(a.id(), a.orderId(), a.facilityId(), a.patientId(), a.scheduledAt(), "given", null, null, at, ctx.actorId(), blank(in.secondCheckerId()) ? null : in.secondCheckerId().trim(), within, within ? null : in.lateReason().trim());
            if (!repo.decide(ctx.tenantId(), done)) throw new StockException(Kind.CONFLICT, "task was decided concurrently");
            audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR administration " + a.id() + " given" + (within ? "" : " outside window"));
            return done;
        });
    }

    public Administration notGiven(TenantContext ctx, String taskId, String status, String reasonCode, String note) {
        requireRole(ctx, GIVE_ROLES);
        if (status == null || !Emar.NOT_GIVEN.contains(status)) throw new StockException(Kind.INVALID, "status must be held, refused or omitted");
        if (reasonCode == null || !Emar.REASONS.contains(reasonCode)) throw new StockException(Kind.INVALID, "reasonCode is required (" + String.join(", ", new java.util.TreeSet<>(Emar.REASONS)) + ")");
        if ("other".equals(reasonCode) && blank(note)) throw new StockException(Kind.INVALID, "a note is required when the reason is other");
        if (note != null && note.length() > 500) throw new StockException(Kind.INVALID, "note is too long");
        return tx.execute(ctx, () -> {
            Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!"scheduled".equals(a.status())) throw new StockException(Kind.CONFLICT, "task is already " + a.status());
            Administration d = new Administration(a.id(), a.orderId(), a.facilityId(), a.patientId(), a.scheduledAt(), status, reasonCode, blank(note) ? null : note.trim(), now(), ctx.actorId(), null, null, null);
            if (!repo.decide(ctx.tenantId(), d)) throw new StockException(Kind.CONFLICT, "task was decided concurrently");
            audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR administration " + a.id() + " " + status + " (" + reasonCode + ")");
            return d;
        });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static int bound(int l) { return Math.max(1, Math.min(l, 200)); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted"); }
}
