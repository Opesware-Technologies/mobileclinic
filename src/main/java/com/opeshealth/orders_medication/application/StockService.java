package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockRepository.Page;
import com.opeshealth.orders_medication.application.StockRepository.Summary;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Pharmacy stock (checklist 16/58): receiving stock, the lot list (name or FEFO order), low-stock figures, the ledger and the shortfall queue.
 * Role sets are configurable placeholders until the Part 11 RBAC work (a pharmacist role does not exist yet): read = admin|clinician|saas_admin,
 * write = admin|clinician. Differences from TypeScript restockInventory (D32): a restock of an existing batch must carry the SAME expiry date
 * (TypeScript silently overwrote it); every receipt is a ledger entry.
 */
public class StockService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public StockService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");

    public record ReceiveInput(String facilityId, String name, String genericName, StockLot.Category category, StockLot.Form form, String unit, int quantity, int minThreshold,
                               String batchNumber, LocalDate expiryDate) {}

    private final TenantScopedTransactions tx;
    private final StockRepository repo;
    private final StockEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public StockService(TenantScopedTransactions tx, StockRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public StockLot receive(TenantContext ctx, ReceiveInput in, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (!ctx.canAccessFacility(in.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (in.quantity() <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("receive|" + in);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findLot(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Instant now = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            StockLot result;
            try {
                var existing = repo.findLotByNameAndBatch(ctx.tenantId(), in.facilityId(), in.name() == null ? "" : in.name().trim(), in.batchNumber() == null ? "" : in.batchNumber().trim(), true);
                if (existing.isPresent()) {
                    StockLot lot = existing.get();
                    if (!lot.expiryDate().equals(in.expiryDate())) {
                        throw new StockException(Kind.INVALID, "this batch already exists with expiry " + lot.expiryDate() + "; a different expiry needs a new batch number");
                    }
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), null, "restock", false, ctx.actorId(), now);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                } else {
                    StockLot lot = new StockLot(UUID.randomUUID().toString(), in.facilityId(), in.name().trim(), in.genericName(), in.category(), in.form(), in.unit(), in.minThreshold(),
                            in.batchNumber().trim(), in.expiryDate(), 0, 1);
                    repo.insertLot(ctx.tenantId(), lot);
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), null, "initial receipt", false, ctx.actorId(), now);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                }
            } catch (StockLot.StockValidationException e) {
                throw new StockException(Kind.INVALID, e.getMessage());
            }
            events.publish(ctx, result.facilityId(), result.id(), "stock_lot", "orders_medication.stock.received",
                    "{\"lotId\":\"" + result.id() + "\",\"quantity\":" + in.quantity() + ",\"onHand\":" + result.onHand() + "}");
            audit.record(ctx, result.facilityId(), "RESTOCK_INVENTORY", result.id(), "Restocked inventory lot " + result.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, result.id());
            return result;
        });
    }

    /** The lot list as the pharmacy screen shows it: substring search over name, generic name and batch, optional category, alphabetical or FEFO (earliest expiry first). */
    public Page<StockLot> list(TenantContext ctx, String text, StockLot.Category category, boolean fefo, boolean lowOnly, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.search(ctx.tenantId(), text == null ? "" : text.trim(), category, fefo, lowOnly, ctx.allowedFacilityIds(), cursor, l));
    }

    public StockLot get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            StockLot lot = repo.findLot(ctx.tenantId(), id, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (!ctx.canAccessFacility(lot.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return lot;
        });
    }

    public Summary summary(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.summary(ctx.tenantId(), ctx.allowedFacilityIds()));
    }

    public Page<StockMovement> movements(TenantContext ctx, String lotId, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> {
            StockLot lot = repo.findLot(ctx.tenantId(), lotId, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (!ctx.canAccessFacility(lot.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return repo.movements(ctx.tenantId(), lotId, cursor, l);
        });
    }

    public Page<Shortfall> shortfalls(TenantContext ctx, Shortfall.Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.shortfalls(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, l));
    }

    /** A pharmacist records how a shortfall was settled (recount, supplier error, ...). The note is mandatory and the resolution is audited. */
    public Shortfall resolveShortfall(TenantContext ctx, String id, String resolution) {
        requireRole(ctx, WRITE_ROLES);
        if (resolution == null || resolution.isBlank()) throw new StockException(Kind.INVALID, "resolution is required");
        return tx.execute(ctx, () -> {
            Shortfall s = repo.findShortfall(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "shortfall not found"));
            if (!ctx.canAccessFacility(s.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (s.status() == Shortfall.Status.RESOLVED) throw new StockException(Kind.INVALID, "shortfall already resolved");
            repo.resolveShortfall(ctx.tenantId(), id, resolution.trim(), ctx.actorId(), Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS));
            events.publish(ctx, s.facilityId(), id, "stock_shortfall", "orders_medication.stock.shortfall_resolved", "{\"shortfallId\":\"" + id + "\"}");
            return repo.findShortfall(ctx.tenantId(), id).orElseThrow();
        });
    }

    /** Roles that may dispense (pharmacy dispensing from the worklist); {@code system} is the workflow consumer identity. */
    public static final Set<String> DISPENSE_ROLES = Set.of("admin", "clinician", "system", "pharmacist");   // pharmacist (D760): dispensing from the pharmacy worklist only; stock routes stay admin|clinician

    /**
     * The pharmacist dispenses one prescribed item: deducts {@code min(onHand, quantity)} from the lot (the TypeScript rule: stock never goes below zero) and writes a ledger movement referenced
     * by {@code sourceKey}. The missing quantity, if any, is recorded as an open shortfall (TypeScript discarded it). IDEMPOTENT: a database guard allows one dispense movement per lot and
     * {@code sourceKey}, so a replay deducts nothing again ({@link Dispensed#replay()} is true).
     */
    public record Dispensed(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay) {}

    public Dispensed dispense(TenantContext ctx, String facilityId, String medicationRef, int quantity, String sourceKey) {
        requireRole(ctx, DISPENSE_ROLES);
        if (quantity <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        if (sourceKey == null || sourceKey.isBlank()) throw new StockException(Kind.INVALID, "a dispense needs a source key");
        return tx.execute(ctx, () -> {
            StockLot lot = repo.findLot(ctx.tenantId(), medicationRef, true).orElse(null);
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            if (lot == null || (lot.facilityId() != null && !lot.facilityId().equals(facilityId))) {
                String reason = lot == null ? "no stock lot matches this medication id" : "the lot belongs to another facility";
                recordShortfall(ctx, facilityId, lot == null ? null : lot.id(), medicationRef, sourceKey, quantity, 0, reason, at);
                return new Dispensed(lot == null ? null : lot.id(), null, null, quantity, 0, quantity, false);
            }
            if (repo.dispensed(ctx.tenantId(), lot.id(), sourceKey)) return new Dispensed(lot.id(), lot.name(), lot.unit(), quantity, 0, 0, true);
            var plan = com.opeshealth.orders_medication.domain.Dispensing.plan(lot.onHand(), quantity);
            if (plan.deduct() > 0) {
                repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.DISPENSE, -plan.deduct(), sourceKey, "dispensed " + sourceKey, lot.isExpiredOn(java.time.LocalDate.ofInstant(at, java.time.ZoneOffset.UTC)), ctx.actorId(), at);
                audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Dispensed " + plan.deduct() + " " + lot.unit() + " from lot " + lot.id() + " for " + sourceKey);
            }
            if (plan.missing() > 0) recordShortfall(ctx, lot.facilityId(), lot.id(), medicationRef, sourceKey, quantity, plan.deduct(), "insufficient stock (" + lot.onHand() + " on hand)", at);
            return new Dispensed(lot.id(), lot.name(), lot.unit(), quantity, plan.deduct(), plan.missing(), false);
        });
    }

    public static final Set<String> RETURN_ROLES = Set.of("admin", "pharmacist");

    public record Returned(String lotId, String name, String unit, int quantity, boolean replay) {}

    /**
     * The ONLY way dispensed stock is reversed (W1, D1022): an audited, append-only ledger movement of kind RETURN (positive) on the lot, with a mandatory reason. IDEMPOTENT: one return movement per lot and
     * {@code reference}; a replay adds nothing. The facility of the lot must match the prescription's facility.
     */
    public Returned returnToStock(TenantContext ctx, String facilityId, String medicationRef, int quantity, String reference, String reason) {
        requireRole(ctx, RETURN_ROLES);
        if (quantity <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        if (reference == null || reference.isBlank()) throw new StockException(Kind.INVALID, "a return needs a reference");
        if (reason == null || reason.isBlank()) throw new StockException(Kind.INVALID, "a return needs a reason");
        return tx.execute(ctx, () -> {
            StockLot lot = repo.findLot(ctx.tenantId(), medicationRef, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (lot.facilityId() != null && !lot.facilityId().equals(facilityId)) throw new StockException(Kind.INVALID, "the lot belongs to another facility");
            if (!ctx.canAccessFacility(lot.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (repo.movementExists(ctx.tenantId(), lot.id(), reference, StockMovement.Kind.RETURN)) return new Returned(lot.id(), lot.name(), lot.unit(), quantity, true);
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RETURN, quantity, reference, reason.trim(), false, ctx.actorId(), at);
            audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Returned " + quantity + " " + lot.unit() + " to lot " + lot.id() + " (" + reference + ")");
            events.publish(ctx, lot.facilityId(), lot.id(), "stock_lot", "orders_medication.stock.returned", "{\"lotId\":\"" + lot.id() + "\",\"quantity\":" + quantity + "}");
            return new Returned(lot.id(), lot.name(), lot.unit(), quantity, false);
        });
    }

    /**
     * Manual stock decrement (D590), the port of the TypeScript {@code decrementInventory(itemId, quantity)} called from the pharmacy screen's stock adjuster:
     * stock never goes below zero ({@code max(0, stock - quantity)}), the deduction is written to the ledger as a dispense movement and audited as
     * {@code DISPENSE_INVENTORY}, as the TS logs it. Unlike the prescription dispense, the TypeScript records no shortfall here, so none is recorded.
     * IDEMPOTENT on the Idempotency-Key (one movement per lot and {@code manual:<key>}); a replay re-checks facility access and deducts nothing again.
     */
    public StockLot decrement(TenantContext ctx, String lotId, int quantity, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (quantity <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        String reference = "manual:" + idempotencyKey;
        return tx.execute(ctx, () -> {
            StockLot lot = repo.findLot(ctx.tenantId(), lotId, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (!ctx.canAccessFacility(lot.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (repo.dispensed(ctx.tenantId(), lot.id(), reference)) return lot;   // replay: nothing deducted again
            int deduct = Math.min(lot.onHand(), quantity);
            if (deduct > 0) {
                Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
                repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.DISPENSE, -deduct, reference, "manual stock decrement", lot.isExpiredOn(java.time.LocalDate.ofInstant(at, java.time.ZoneOffset.UTC)), ctx.actorId(), at);
                audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Dispensed " + deduct + " " + lot.unit() + " of " + lot.name() + " (Batch: " + lot.batchNumber() + ")");
                events.publish(ctx, lot.facilityId(), lot.id(), "stock_lot", "orders_medication.stock.decremented", "{\"lotId\":\"" + lot.id() + "\",\"deducted\":" + deduct + "}");
            }
            return repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
        });
    }

    private void recordShortfall(TenantContext ctx, String facilityId, String lotId, String ref, String sourceKey, int requested, int deducted, String reason, Instant at) {
        Shortfall s = new Shortfall(UUID.randomUUID().toString(), facilityId, lotId, ref, sourceKey, requested, deducted, requested - deducted, reason, Shortfall.Status.OPEN, null, null, null, at);
        repo.insertShortfall(ctx.tenantId(), s);
        events.publish(ctx, facilityId, s.id(), "stock_shortfall", "orders_medication.stock.shortfall_recorded", "{\"shortfallId\":\"" + s.id() + "\",\"reference\":\"" + sourceKey + "\",\"missing\":" + s.missing() + "}");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
