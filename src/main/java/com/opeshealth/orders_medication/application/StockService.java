package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockRepository.Page;
import com.opeshealth.orders_medication.application.StockRepository.Summary;
import com.opeshealth.orders_medication.domain.Fefo;
import com.opeshealth.orders_medication.domain.Shortfall;
import com.opeshealth.orders_medication.domain.StockCount;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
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

    /** Pharmacy audit (X1): the pharmacist reads the lot list, a lot, its movements, the summary and the shortfall queue. feat/rbac-tightening: + pharmacy_assistant (views, never adjusts). */
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "pharmacy_assistant", "pharmacist");
    /** Roles that may ask for the FEFO recommendation: the read roles plus the pharmacist, who acts on it (a NEW route; the existing read routes are not widened). */
    public static final Set<String> RECOMMEND_ROLES = Set.of("admin", "clinician", "saas_admin", "pharmacist", "pharmacy_assistant");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    /** Pharmacy audit (X1): receiving stock (POST /stock-lots) adds the pharmacist; decrements and the old /resolve stay WRITE_ROLES. */
    public static final Set<String> RECEIVE_ROLES = Set.of("admin", "clinician", "pharmacist");
    /** The only role that may authorise a non-FEFO lot choice and change a lot's status (W2, Q-C8). A stock_manager login role is future work. */
    public static final String PHARMACIST = "pharmacist";

    /** Pharmacy audit (section 6): supplier name, delivery note / supplier reference, unit cost and selling price (whole XAF) are optional receipt details. */
    public record ReceiveInput(String facilityId, String name, String genericName, StockLot.Category category, StockLot.Form form, String unit, int quantity, Integer minThreshold,
                               String batchNumber, LocalDate expiryDate, String supplierName, String supplierReference, Long unitCostXaf, Long sellingPriceXaf) {
        public ReceiveInput(String facilityId, String name, String genericName, StockLot.Category category, StockLot.Form form, String unit, int quantity, Integer minThreshold,
                            String batchNumber, LocalDate expiryDate) {
            this(facilityId, name, genericName, category, form, unit, quantity, minThreshold, batchNumber, expiryDate, null, null, null, null);
        }
    }

    private final TenantScopedTransactions tx;
    private final StockRepository repo;
    private final StockEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public StockService(TenantScopedTransactions tx, StockRepository repo, StockEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public StockLot receive(TenantContext ctx, ReceiveInput in, String idempotencyKey) {
        requireRole(ctx, RECEIVE_ROLES);
        if (!ctx.canAccessFacility(in.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (in.quantity() <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        final StockLot.Receipt receipt;
        try {
            receipt = new StockLot.Receipt(trimToNull(in.supplierName()), trimToNull(in.supplierReference()), in.unitCostXaf(), in.sellingPriceXaf());
        } catch (StockLot.StockValidationException e) {
            throw new StockException(Kind.INVALID, e.getMessage());
        }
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
                    if (lot.status() == StockLot.Status.RECALLED) throw new StockException(Kind.LOT_BLOCKED, "lot " + lot.batchNumber() + " is recalled; stock cannot be received into it");
                    if (!Objects.equals(lot.expiryDate(), in.expiryDate())) {
                        throw new StockException(Kind.INVALID, "this batch already exists with expiry " + lot.expiryDate() + "; a different expiry needs a new batch number");
                    }
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), receipt.supplierReference(), receiptReason("restock", receipt), false, ctx.actorId(), now);
                    repo.updateReceipt(ctx.tenantId(), lot.id(), receipt);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                } else {
                    StockLot lot = new StockLot(UUID.randomUUID().toString(), in.facilityId(), in.name().trim(), in.genericName(), in.category(), in.form(), in.unit(), in.minThreshold(),
                            in.batchNumber().trim(), in.expiryDate(), 0, 1, in.expiryDate() == null ? StockLot.Status.QUARANTINED : StockLot.Status.AVAILABLE, receipt);   // no expiry date: quarantined for review, never usable silently (Q-C8)
                    repo.insertLot(ctx.tenantId(), lot);
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), receipt.supplierReference(), receiptReason("initial receipt", receipt), false, ctx.actorId(), now);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                }
            } catch (StockLot.StockValidationException e) {
                throw new StockException(Kind.INVALID, e.getMessage());
            }
            if (in.minThreshold() != null) {
                if (in.minThreshold() < 0) throw new StockException(Kind.INVALID, "minThreshold must be 0 or more");
                repo.insertThresholdIfAbsent(ctx.tenantId(), result.facilityId(), result.name(), in.minThreshold(), ctx.actorId());   // never overwrites a threshold the pharmacist set
                result = repo.findLot(ctx.tenantId(), result.id(), false).orElseThrow();
            }
            events.publish(ctx, result.facilityId(), result.id(), "stock_lot", "orders_medication.stock.received",
                    "{\"lotId\":\"" + result.id() + "\",\"quantity\":" + in.quantity() + ",\"onHand\":" + result.onHand() + "}");
            audit.record(ctx, result.facilityId(), "RESTOCK_INVENTORY", result.id(), "Restocked inventory lot " + result.id() + (result.status() == StockLot.Status.QUARANTINED ? " (quarantined: no expiry date)" : ""));
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, result.id());
            return result;
        });
    }

    private static String trimToNull(String v) { return v == null || v.isBlank() ? null : v.trim(); }

    /** The ledger reason of a receipt: the supplier is named when given (the delivery note goes in the movement reference). At most 300 characters (column size). */
    private static String receiptReason(String base, StockLot.Receipt r) {
        String s = r.supplierName() == null ? base : base + "; supplier: " + r.supplierName();
        return s.length() > 300 ? s.substring(0, 300) : s;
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

    /** Pharmacy audit (walk-in sale): the selling price recorded on a lot (whole XAF), null when none was recorded or the lot is not visible to the caller. */
    public Long sellingPrice(TenantContext ctx, String lotId) {
        requireRole(ctx, DISPENSE_ROLES);
        return tx.execute(ctx, () -> repo.findLot(ctx.tenantId(), lotId, false).filter(l -> ctx.canAccessFacility(l.facilityId())).map(l -> l.receipt().sellingPriceXaf()).orElse(null));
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

    /**
     * The old note-only resolution. W2 (Q-C9): a note that creates no stock and names no receipt, transfer, revised order or cancellation is refused with a problem; the typed resolution
     * ({@link #resolveShortfallTyped}) replaces it. The role check still comes first.
     */
    public Shortfall resolveShortfall(TenantContext ctx, String id, String resolution) {
        requireRole(ctx, WRITE_ROLES);
        tx.execute(ctx, () -> {
            Shortfall s = repo.findShortfall(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "shortfall not found"));
            if (!ctx.canAccessFacility(s.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return s;
        });
        throw new StockException(Kind.RESOLUTION_REFUSED, "a note-only resolution creates no stock and is refused; resolve the shortfall with a typed resolution (verified_receipt, approved_substitution_with_revised_order, transfer or unfulfilled_cancelled)");
    }

    /** Roles that may dispense (pharmacy dispensing from the worklist); {@code system} is the workflow consumer identity. */
    public static final Set<String> DISPENSE_ROLES = Set.of("admin", "clinician", "system", "pharmacist", "pharmacy_assistant");   // feat/rbac-tightening: + pharmacy_assistant, reached only through a verified-order dispense (no stock route opens)   // pharmacist (D760): dispensing from the pharmacy worklist only; stock routes stay admin|clinician

    /**
     * Result of dispensing one prescribed item. {@code lotId} is the first lot deducted from (or the referenced lot when nothing was deducted); FEFO may spill over several lots, each its own ledger movement.
     */
    public record Dispensed(String lotId, String name, String unit, int requested, int deducted, int missing, boolean replay) {}

    /**
     * Automatic FEFO dispense (the port used by the pharmacy worklist, W1): the item is identified by any of its lots; stock is deducted from the earliest-expiring VALID lot first and spills to the
     * next valid lot. Expired, quarantined and recalled lots are never touched. The missing quantity, if any, is recorded as an open shortfall. IDEMPOTENT on {@code sourceKey}.
     */
    public Dispensed dispense(TenantContext ctx, String facilityId, String medicationRef, int quantity, String sourceKey) {
        return dispense(ctx, facilityId, medicationRef, quantity, sourceKey, null, null);
    }

    /**
     * FEFO dispense with an optional pharmacist choice of lot. Choosing a lot needs the pharmacist role; choosing one other than the first-expiring valid lot also needs a reason, which is recorded on the
     * ledger movement and audited. An expired, recalled or quarantined lot is refused with {@link Kind#LOT_BLOCKED} whoever asks (no override exists). Role checks run before body validation.
     */
    public Dispensed dispense(TenantContext ctx, String facilityId, String medicationRef, int quantity, String sourceKey, String chosenLotId, String overrideReason) {
        requireRole(ctx, DISPENSE_ROLES);
        if (chosenLotId != null && !ctx.hasRole(PHARMACIST)) throw new StockException(Kind.FEFO_OVERRIDE_REQUIRED, "choosing a lot needs pharmacist authorisation");
        if (quantity <= 0) throw new StockException(Kind.INVALID, "quantity must be greater than 0");
        if (sourceKey == null || sourceKey.isBlank()) throw new StockException(Kind.INVALID, "a dispense needs a source key");
        return tx.execute(ctx, () -> {
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            LocalDate today = LocalDate.ofInstant(at, java.time.ZoneOffset.UTC);
            StockLot ref = repo.findLot(ctx.tenantId(), medicationRef, false).orElse(null);
            if (ref == null || (ref.facilityId() != null && !ref.facilityId().equals(facilityId))) {
                String reason = ref == null ? "no stock lot matches this medication id" : "the lot belongs to another facility";
                recordShortfall(ctx, facilityId, ref == null ? null : ref.id(), medicationRef, sourceKey, quantity, 0, reason, at);
                return new Dispensed(ref == null ? null : ref.id(), null, null, quantity, 0, quantity, false);
            }
            List<StockLot> lots = repo.itemLots(ctx.tenantId(), ref.facilityId(), ref.name(), true);
            for (StockLot l : lots) if (repo.dispensed(ctx.tenantId(), l.id(), sourceKey)) return new Dispensed(l.id(), l.name(), l.unit(), quantity, 0, 0, true);
            return chosenLotId == null ? dispenseFefo(ctx, ref, lots, quantity, sourceKey, medicationRef, today, at)
                    : dispenseChosen(ctx, lots, chosenLotId, overrideReason, quantity, sourceKey, medicationRef, today, at);
        });
    }

    private Dispensed dispenseFefo(TenantContext ctx, StockLot ref, List<StockLot> lots, int quantity, String sourceKey, String medicationRef, LocalDate today, Instant at) {
        List<StockLot> order = Fefo.order(lots, today);
        int remaining = quantity;
        StockLot first = null;
        for (StockLot lot : order) {
            if (remaining == 0) break;
            int take = Math.min(remaining, lot.onHand());
            move(ctx, lot, take, sourceKey, "dispensed " + sourceKey + " (FEFO)", null, at);
            audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Dispensed " + take + " " + lot.unit() + " from lot " + lot.id() + " (FEFO) for " + sourceKey);
            remaining -= take;
            if (first == null) first = lot;
        }
        if (remaining > 0) {
            String why = order.isEmpty() ? "no usable lot: every lot is empty, expired, quarantined or recalled" : "insufficient usable stock (" + (quantity - remaining) + " available in valid lots)";
            recordShortfall(ctx, ref.facilityId(), (first == null ? ref : first).id(), medicationRef, sourceKey, quantity, quantity - remaining, why, at);
        }
        return new Dispensed((first == null ? ref : first).id(), ref.name(), ref.unit(), quantity, quantity - remaining, remaining, false);
    }

    private Dispensed dispenseChosen(TenantContext ctx, List<StockLot> lots, String chosenLotId, String overrideReason, int quantity, String sourceKey, String medicationRef, LocalDate today, Instant at) {
        StockLot chosen = lots.stream().filter(l -> l.id().equals(chosenLotId)).findFirst().orElseThrow(() -> new StockException(Kind.INVALID, "the chosen lot is not a lot of this medication at this facility"));
        String blocked = chosen.blockReason(today);
        if (blocked != null) throw new StockException(Kind.LOT_BLOCKED, blocked);   // hard block: no override for expired, recalled or quarantined lots
        StockLot recommended = Fefo.recommended(lots, today).orElse(null);
        boolean override = recommended != null && !recommended.id().equals(chosen.id());
        StockRepository.FefoAuthorisation auth = null;
        if (override) {
            if (overrideReason == null || overrideReason.isBlank()) throw new StockException(Kind.INVALID, "a reason is required to choose a lot other than the first-expiring valid lot");
            if (overrideReason.trim().length() > 500) throw new StockException(Kind.INVALID, "reason is too long (500 characters at most)");
            auth = new StockRepository.FefoAuthorisation(recommended.id(), overrideReason.trim(), ctx.actorId());
        }
        int take = Math.min(chosen.onHand(), quantity);
        if (take > 0) move(ctx, chosen, take, sourceKey, "dispensed " + sourceKey + (override ? " (FEFO override)" : " (FEFO)"), auth, at);
        if (override) {
            audit.record(ctx, chosen.facilityId(), "DISPENSE_INVENTORY", chosen.id(), "FEFO override: dispensed " + take + " " + chosen.unit() + " from lot " + chosen.id() + " instead of " + recommended.id() + " for " + sourceKey + "; reason: " + auth.reason());
            events.publish(ctx, chosen.facilityId(), chosen.id(), "stock_lot", "orders_medication.stock.fefo_override", "{\"lotId\":\"" + chosen.id() + "\",\"recommendedLotId\":\"" + recommended.id() + "\"}");
        } else if (take > 0) {
            audit.record(ctx, chosen.facilityId(), "DISPENSE_INVENTORY", chosen.id(), "Dispensed " + take + " " + chosen.unit() + " from lot " + chosen.id() + " (FEFO) for " + sourceKey);
        }
        if (take < quantity) recordShortfall(ctx, chosen.facilityId(), chosen.id(), medicationRef, sourceKey, quantity, take, "insufficient stock in the chosen lot (" + chosen.onHand() + " on hand)", at);
        return new Dispensed(chosen.id(), chosen.name(), chosen.unit(), quantity, take, quantity - take, false);
    }

    /** One ledger deduction of {@code take} units; the service check ahead of the repository guard and the database constraint (stock can never go negative). */
    private void move(TenantContext ctx, StockLot lot, int take, String reference, String reason, StockRepository.FefoAuthorisation auth, Instant at) {
        if (take <= 0) return;
        if (take > lot.onHand()) throw new StockException(Kind.INVALID, "stock can never go negative");
        try {
            repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.DISPENSE, -take, reference, reason, false, ctx.actorId(), at, auth);
        } catch (StockLot.StockValidationException e) {
            throw new StockException(Kind.INVALID, e.getMessage());
        }
    }

    /**
     * HTTP entry of the FEFO dispense: pharmacist only, Idempotency-Key required (the replay re-checks facility access and refuses a changed request). Same rules as
     * {@link #dispense(TenantContext, String, String, int, String, String, String)}.
     */
    public Dispensed dispenseOnRequest(TenantContext ctx, String facilityId, String medicationRef, int quantity, String chosenLotId, String overrideReason, String idempotencyKey) {
        requireRole(ctx, Set.of(PHARMACIST));
        if (facilityId == null || facilityId.isBlank()) throw new StockException(Kind.INVALID, "facilityId is required");
        if (medicationRef == null || medicationRef.isBlank()) throw new StockException(Kind.INVALID, "medicationRef is required");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        String hash = IdempotencyKeys.sha256("fefo-dispense|" + facilityId + "|" + medicationRef + "|" + quantity + "|" + chosenLotId + "|" + overrideReason);
        var prior = idempotency == null ? java.util.Optional.<IdempotencyKeys.Prior>empty() : tx.execute(ctx, () -> idempotency.find(ctx.tenantId(), idempotencyKey));
        if (prior.isPresent()) {
            if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
            StockLot first = tx.execute(ctx, () -> repo.findLot(ctx.tenantId(), prior.get().resultId(), false)).orElse(null);
            if (first != null && !ctx.canAccessFacility(first.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521: replay re-checks facility access
            return new Dispensed(first == null ? null : first.id(), first == null ? null : first.name(), first == null ? null : first.unit(), quantity, 0, 0, true);
        }
        Dispensed d = dispense(ctx, facilityId, medicationRef, quantity, "fefo:" + idempotencyKey, chosenLotId, overrideReason);
        if (idempotency != null) tx.execute(ctx, () -> { idempotency.remember(ctx.tenantId(), idempotencyKey, hash, d.lotId() == null ? medicationRef : d.lotId()); return null; });
        return d;
    }

    /** The lot FEFO recommends for the item that {@code lotId} belongs to (any of its lots identifies the item); null recommended when no valid lot with stock exists. */
    public record FefoRecommendation(String lotId, StockLot recommended, int usableLots) {}

    public FefoRecommendation recommend(TenantContext ctx, String lotId) {
        requireRole(ctx, RECOMMEND_ROLES);
        return tx.execute(ctx, () -> {
            StockLot ref = repo.findLot(ctx.tenantId(), lotId, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (!ctx.canAccessFacility(ref.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            List<StockLot> usable = Fefo.order(repo.itemLots(ctx.tenantId(), ref.facilityId(), ref.name(), false), LocalDate.ofInstant(Instant.now(clock), java.time.ZoneOffset.UTC));
            return new FefoRecommendation(lotId, usable.isEmpty() ? null : usable.get(0), usable.size());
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
     * Pharmacist changes a lot's status (owner answers Q-C8): reason mandatory, optimistic version check, audited, and written to the append-only status event table. A quarantined lot is released
     * to AVAILABLE only with an unexpired expiry date (given here when the lot was received without one). RECALLED and EXPIRED are final. Idempotent on the key.
     */
    public StockLot changeStatus(TenantContext ctx, String lotId, StockLot.Status to, String reason, LocalDate expiryDate, Long expectedVersion, String idempotencyKey) {
        requireRole(ctx, Set.of(PHARMACIST));
        if (to == null) throw new StockException(Kind.INVALID, "status is required");
        if (reason == null || reason.isBlank()) throw new StockException(Kind.INVALID, "a reason is required");
        if (reason.trim().length() > 500) throw new StockException(Kind.INVALID, "reason is too long (500 characters at most)");
        if (expectedVersion == null) throw new StockException(Kind.INVALID, "expectedVersion is required");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("lot-status|" + lotId + "|" + to + "|" + reason.trim() + "|" + expiryDate + "|" + expectedVersion);
            if (idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    StockLot replayed = repo.findLot(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return replayed;
                }
            }
            StockLot lot = repo.findLot(ctx.tenantId(), lotId, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "stock lot not found"));
            if (!ctx.canAccessFacility(lot.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (lot.version() != expectedVersion) throw new StockException(Kind.VERSION_CONFLICT, "the lot changed since it was read (version " + lot.version() + ")");
            StockLot.Status from = lot.status();
            if (!from.canMoveTo(to)) throw new StockException(Kind.INVALID, "a " + from.db() + " lot cannot become " + to.db());
            if (expiryDate != null && lot.expiryDate() != null && !lot.expiryDate().equals(expiryDate)) throw new StockException(Kind.INVALID, "the expiry date of a received lot cannot be rewritten");
            LocalDate expiry = lot.expiryDate() != null ? lot.expiryDate() : expiryDate;
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            if (to == StockLot.Status.AVAILABLE) {
                if (expiry == null) throw new StockException(Kind.INVALID, "an expiry date is required before a lot can be released");
                if (expiry.isBefore(LocalDate.ofInstant(at, java.time.ZoneOffset.UTC))) throw new StockException(Kind.LOT_BLOCKED, "the lot is past its expiry date and cannot be released");
            }
            LocalDate newExpiry = lot.expiryDate() == null ? expiry : null;
            if (!repo.updateStatus(ctx.tenantId(), lotId, expectedVersion, to, newExpiry)) throw new StockException(Kind.VERSION_CONFLICT, "the lot changed since it was read");
            repo.insertStatusEvent(ctx.tenantId(), lot.facilityId(), lotId, from, to, reason.trim(), newExpiry, ctx.actorId(), at);
            audit.record(ctx, lot.facilityId(), "UPDATE_SYSTEM_CONFIG", lotId, "STOCK_LOT_STATUS_CHANGE: lot " + lotId + " " + from.db() + " -> " + to.db() + "; reason: " + reason.trim());
            events.publish(ctx, lot.facilityId(), lotId, "stock_lot", "orders_medication.stock.lot_status_changed", "{\"lotId\":\"" + lotId + "\",\"from\":\"" + from.db() + "\",\"to\":\"" + to.db() + "\"}");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, lotId);
            return repo.findLot(ctx.tenantId(), lotId, false).orElseThrow();
        });
    }

    /**
     * Manual stock decrement (D590), the port of the TypeScript {@code decrementInventory(itemId, quantity)} called from the pharmacy screen's stock adjuster. W2: an expired, recalled or quarantined
     * lot is refused (LOT_BLOCKED) and a lot that is not the first-expiring valid lot of its item is refused (FEFO_OVERRIDE_REQUIRED): that choice needs a pharmacist authorisation with a reason, given
     * to the FEFO dispense. Stock never goes below zero ({@code max(0, stock - quantity)}), the deduction is a ledger dispense movement audited as {@code DISPENSE_INVENTORY}; no shortfall is recorded.
     * IDEMPOTENT on the Idempotency-Key; a replay re-checks facility access and deducts nothing again.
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
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            LocalDate today = LocalDate.ofInstant(at, java.time.ZoneOffset.UTC);
            String blocked = lot.blockReason(today);
            if (blocked != null) throw new StockException(Kind.LOT_BLOCKED, blocked);
            StockLot recommended = Fefo.recommended(repo.itemLots(ctx.tenantId(), lot.facilityId(), lot.name(), false), today).orElse(null);
            if (recommended != null && !recommended.id().equals(lot.id())) throw new StockException(Kind.FEFO_OVERRIDE_REQUIRED, "lot " + recommended.id() + " expires first; a pharmacist must authorise another lot with a reason");
            int deduct = Math.min(lot.onHand(), quantity);
            if (deduct > 0) {
                move(ctx, lot, deduct, reference, "manual stock decrement", null, at);
                audit.record(ctx, lot.facilityId(), "DISPENSE_INVENTORY", lot.id(), "Dispensed " + deduct + " " + lot.unit() + " of " + lot.name() + " (Batch: " + lot.batchNumber() + ")");
                events.publish(ctx, lot.facilityId(), lot.id(), "stock_lot", "orders_medication.stock.decremented", "{\"lotId\":\"" + lot.id() + "\",\"deducted\":" + deduct + "}");
            }
            return repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
        });
    }

    // ---- W2 / PR2: typed shortfall resolution ----------------------------------------------------------------------------------

    /** The role that resolves shortfalls, sets thresholds and records counts (the catalogue's "Chief Pharmacist / Stock Manager"); a separate stock_manager login role is future work. */
    public static final Set<String> STOCK_AUTHORITY = Set.of(PHARMACIST);

    public record ResolutionInput(Shortfall.ResolutionType type, String reason, String reference, Integer quantity, String lotId, String sourceLotId) {}

    /**
     * Pharmacist resolves an open shortfall with a typed resolution (owner answers Q-C9). Receipts and transfers create stock on the ledger (a transfer also deducts the source lot, never below
     * zero); a substitution needs the reference of the revised order, a cancellation the reference of the cancellation. A reason is always required. Role first, then the body; Idempotency-Key
     * required, replay re-checks facility access.
     */
    public Shortfall resolveShortfallTyped(TenantContext ctx, String id, ResolutionInput in, String idempotencyKey) {
        requireRole(ctx, STOCK_AUTHORITY);
        if (in == null || in.type() == null) throw new StockException(Kind.INVALID, "a resolution type is required");
        if (in.reason() == null || in.reason().isBlank()) throw new StockException(Kind.INVALID, "a reason is required");
        if (in.reason().trim().length() > 500) throw new StockException(Kind.INVALID, "reason is too long (500 characters at most)");
        if (in.reference() == null || in.reference().isBlank() || in.reference().trim().length() > 120) throw new StockException(Kind.INVALID, "a reference (receipt, transfer, revised order or cancellation) is required");
        if (in.type().createsStock()) {
            if (in.quantity() == null || in.quantity() <= 0) throw new StockException(Kind.INVALID, "a quantity greater than 0 is required");
            if (in.lotId() == null || in.lotId().isBlank()) throw new StockException(Kind.INVALID, "the lot that receives the stock is required");
            if (in.type() == Shortfall.ResolutionType.TRANSFER && (in.sourceLotId() == null || in.sourceLotId().isBlank())) throw new StockException(Kind.INVALID, "the source lot of the transfer is required");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("shortfall-res|" + id + "|" + in);
            if (idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    Shortfall replayed = repo.findShortfall(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                    return replayed;
                }
            }
            Shortfall s = repo.findShortfall(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "shortfall not found"));
            if (!ctx.canAccessFacility(s.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (s.status() == Shortfall.Status.RESOLVED) throw new StockException(Kind.VERSION_CONFLICT, "shortfall already resolved");
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            String ref = in.reference().trim();
            String action = "UPDATE_SYSTEM_CONFIG";
            if (in.type().createsStock()) {
                StockLot item = repo.findLot(ctx.tenantId(), s.lotId() != null ? s.lotId() : s.medicationRef(), false).orElseThrow(() -> new StockException(Kind.INVALID, "the shortfall names no stock item"));
                StockLot dest = repo.findLot(ctx.tenantId(), in.lotId(), true).orElseThrow(() -> new StockException(Kind.INVALID, "the receiving lot does not exist"));
                if (!dest.name().equalsIgnoreCase(item.name()) || !java.util.Objects.equals(dest.facilityId(), s.facilityId())) throw new StockException(Kind.INVALID, "the receiving lot must be a lot of the same item at the shortfall's site");
                if (dest.status() == StockLot.Status.RECALLED) throw new StockException(Kind.LOT_BLOCKED, "lot " + dest.batchNumber() + " is recalled; stock cannot be received into it");
                if (in.type() == Shortfall.ResolutionType.TRANSFER) {
                    StockLot src = repo.findLot(ctx.tenantId(), in.sourceLotId(), true).orElseThrow(() -> new StockException(Kind.INVALID, "the source lot does not exist"));
                    if (!ctx.canAccessFacility(src.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    if (src.id().equals(dest.id()) || java.util.Objects.equals(src.facilityId(), dest.facilityId())) throw new StockException(Kind.INVALID, "a transfer moves stock between two different sites");
                    if (!src.name().equalsIgnoreCase(item.name())) throw new StockException(Kind.INVALID, "the source lot must be a lot of the same item");
                    String blocked = src.blockReason(LocalDate.ofInstant(at, java.time.ZoneOffset.UTC));
                    if (blocked != null) throw new StockException(Kind.LOT_BLOCKED, blocked);
                    if (in.quantity() > src.onHand()) throw new StockException(Kind.INVALID, "stock can never go negative: the source lot holds " + src.onHand());
                    move(ctx, src, in.quantity(), "transfer:" + id, "transfer out " + ref + " for shortfall " + id, null, at);
                }
                try {
                    repo.applyMovement(ctx.tenantId(), dest, StockMovement.Kind.RECEIPT, in.quantity(), (in.type() == Shortfall.ResolutionType.TRANSFER ? "transfer:" : "receipt:") + id, (in.type() == Shortfall.ResolutionType.TRANSFER ? "transfer in " : "verified receipt ") + ref + " for shortfall " + id, false, ctx.actorId(), at);
                } catch (StockLot.StockValidationException e) {
                    throw new StockException(Kind.INVALID, e.getMessage());
                }
                action = "RESTOCK_INVENTORY";
            }
            boolean stock = in.type().createsStock();
            if (!repo.resolveShortfallTyped(ctx.tenantId(), id, in.type(), in.reason().trim(), ref, stock ? in.quantity() : null, stock ? in.lotId() : null, in.type() == Shortfall.ResolutionType.TRANSFER ? in.sourceLotId() : null, ctx.actorId(), at))
                throw new StockException(Kind.VERSION_CONFLICT, "shortfall already resolved");
            audit.record(ctx, s.facilityId(), action, id, "STOCK_SHORTFALL_RESOLVED: " + in.type().db() + " ref " + ref + "; reason: " + in.reason().trim());
            events.publish(ctx, s.facilityId(), id, "stock_shortfall", "orders_medication.stock.shortfall_resolved", "{\"shortfallId\":\"" + id + "\",\"type\":\"" + in.type().db() + "\"}");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return repo.findShortfall(ctx.tenantId(), id).orElseThrow();
        });
    }

    /** One shortfall by id (the pharmacist reads the item it is about to resolve). */
    public Shortfall shortfall(TenantContext ctx, String id) {
        requireRole(ctx, RECOMMEND_ROLES);
        return tx.execute(ctx, () -> {
            Shortfall s = repo.findShortfall(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "shortfall not found"));
            if (!ctx.canAccessFacility(s.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return s;
        });
    }

    // ---- minimum thresholds ----------------------------------------------------------------------------------------------------

    public record Threshold(String facilityId, String itemName, int minThreshold) {}

    /** Sets the minimum threshold of one item at one site (pharmacist). No threshold anywhere is seeded: an item without one is UNSET and never reported low. */
    public Threshold setThreshold(TenantContext ctx, String facilityId, String itemName, Integer value) {
        requireRole(ctx, STOCK_AUTHORITY);
        if (facilityId == null || facilityId.isBlank()) throw new StockException(Kind.INVALID, "facilityId is required");
        if (itemName == null || itemName.isBlank() || itemName.trim().length() > 200) throw new StockException(Kind.INVALID, "itemName is required");
        if (value == null || value < 0) throw new StockException(Kind.INVALID, "minThreshold must be 0 or more");
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            if (repo.itemLots(ctx.tenantId(), facilityId, itemName.trim(), false).isEmpty()) throw new StockException(Kind.NOT_FOUND, "no lot of this item at this site");
            repo.upsertThreshold(ctx.tenantId(), facilityId, itemName, value, ctx.actorId());
            audit.record(ctx, facilityId, "UPDATE_SYSTEM_CONFIG", itemName.trim(), "STOCK_THRESHOLD_SET: " + itemName.trim() + " minimum " + value);
            return new Threshold(facilityId, itemName.trim(), value);
        });
    }

    // ---- signed opening count (owner answers Q-C10) ------------------------------------------------------------------------------

    public record CountLineInput(String itemName, String genericName, StockLot.Category category, StockLot.Form form, String unit, String batchNumber, LocalDate expiryDate, String shelf, Integer countedQuantity) {}

    public static final Set<String> COUNT_ROLES = Set.of("pharmacist", "admin");

    /** Records a lot-level opening count as a draft (pharmacist). Opening stock is only for lots not yet in the ledger; variance is counted minus the system balance (0 for a new lot). */
    public StockCount createCount(TenantContext ctx, String facilityId, LocalDate countedOn, List<CountLineInput> lines, String idempotencyKey) {
        requireRole(ctx, STOCK_AUTHORITY);
        if (facilityId == null || facilityId.isBlank()) throw new StockException(Kind.INVALID, "facilityId is required");
        if (countedOn == null) throw new StockException(Kind.INVALID, "countedOn is required");
        if (lines == null || lines.isEmpty() || lines.size() > 500) throw new StockException(Kind.INVALID, "a count has 1 to 500 lines");
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            if (countedOn.isAfter(LocalDate.ofInstant(at, java.time.ZoneOffset.UTC))) throw new StockException(Kind.INVALID, "countedOn cannot be in the future");
            String hash = IdempotencyKeys.sha256("count|" + facilityId + "|" + countedOn + "|" + lines);
            if (idempotency != null) {
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    StockCount c = repo.findCount(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                    if (!ctx.canAccessFacility(c.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    return c;
                }
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            List<StockCount.Line> out = new java.util.ArrayList<>();
            int n = 0;
            for (CountLineInput l : lines) {
                n++;
                if (l == null || l.itemName() == null || l.itemName().isBlank() || l.batchNumber() == null || l.batchNumber().isBlank() || l.unit() == null || l.unit().isBlank()
                        || l.shelf() == null || l.shelf().isBlank() || l.category() == null || l.form() == null || l.countedQuantity() == null || l.countedQuantity() < 0)
                    throw new StockException(Kind.INVALID, "line " + n + ": item, batch, unit, shelf, category, form and a counted quantity of 0 or more are required");
                if (!seen.add(l.itemName().trim().toLowerCase() + "|" + l.batchNumber().trim())) throw new StockException(Kind.INVALID, "line " + n + ": this item and batch appear twice");
                if (repo.findLotByNameAndBatch(ctx.tenantId(), facilityId, l.itemName().trim(), l.batchNumber().trim(), false).isPresent())
                    throw new StockException(Kind.INVALID, "line " + n + ": this lot already exists in the ledger; an opening count is only for lots not yet recorded");
                out.add(new StockCount.Line(n, l.itemName().trim(), l.genericName() == null ? "" : l.genericName().trim(), l.category(), l.form(), l.unit().trim(), l.batchNumber().trim(), l.expiryDate(), l.shelf().trim(),
                        l.countedQuantity(), 0, l.countedQuantity()));
            }
            StockCount count = new StockCount(UUID.randomUUID().toString(), facilityId, countedOn, StockCount.Status.DRAFT, ctx.actorId(), at, null, out, List.of());
            repo.insertCount(ctx.tenantId(), count);
            audit.record(ctx, facilityId, "UPDATE_SYSTEM_CONFIG", count.id(), "STOCK_COUNT_RECORDED: " + out.size() + " lot lines");
            if (idempotency != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, count.id());
            return repo.findCount(ctx.tenantId(), count.id(), false).orElseThrow();
        });
    }

    /** Signs a count as the pharmacist (role pharmacist) or the clinic lead (role admin). The two signers must be two different people; both signatures make the count approved. */
    public StockCount signCount(TenantContext ctx, String countId, StockCount.SignerRole as) {
        requireRole(ctx, COUNT_ROLES);
        if (as == null) as = ctx.hasRole(PHARMACIST) ? StockCount.SignerRole.PHARMACIST : StockCount.SignerRole.CLINIC_LEAD;   // derived from the caller's own role
        if (as == StockCount.SignerRole.PHARMACIST ? !ctx.hasRole(PHARMACIST) : !ctx.hasRole("admin")) throw new StockException(Kind.INVALID, "signerRole does not match your role");
        final StockCount.SignerRole role = as;
        return tx.execute(ctx, () -> {
            StockCount c = repo.findCount(ctx.tenantId(), countId, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "count not found"));
            if (!ctx.canAccessFacility(c.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            for (StockCount.Signature sg : c.signatures()) {
                if (sg.role() == role && sg.signer().equals(ctx.actorId())) return c;   // replay
                if (sg.role() == role) throw new StockException(Kind.VERSION_CONFLICT, "the count is already signed as " + role.db());
                if (sg.signer().equals(ctx.actorId())) throw new StockException(Kind.INVALID, "the two signers must be two different people");
            }
            if (c.status() == StockCount.Status.APPLIED) throw new StockException(Kind.VERSION_CONFLICT, "the count is already applied");
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            repo.insertSignature(ctx.tenantId(), countId, role, ctx.actorId(), at);
            StockCount after = repo.findCount(ctx.tenantId(), countId, false).orElseThrow();
            if (after.approved() && after.status() == StockCount.Status.DRAFT) repo.markCountStatus(ctx.tenantId(), countId, StockCount.Status.SIGNED, null);
            audit.record(ctx, c.facilityId(), "UPDATE_SYSTEM_CONFIG", countId, "STOCK_COUNT_SIGNED: as " + role.db());
            return repo.findCount(ctx.tenantId(), countId, false).orElseThrow();
        });
    }

    /** Takes opening stock from a SIGNED count: each line becomes a lot (quarantined when it has no expiry date) with one opening receipt on the ledger. Once only. */
    public StockCount applyCount(TenantContext ctx, String countId) {
        requireRole(ctx, STOCK_AUTHORITY);
        return tx.execute(ctx, () -> {
            StockCount c = repo.findCount(ctx.tenantId(), countId, true).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "count not found"));
            if (!ctx.canAccessFacility(c.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (c.status() == StockCount.Status.APPLIED) return c;   // replay: nothing written twice
            if (c.status() != StockCount.Status.SIGNED || !c.approved()) throw new StockException(Kind.COUNT_REQUIRED, "opening stock needs a count signed by the pharmacist and the clinic lead (two different people)");
            Instant at = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            for (StockCount.Line l : c.lines()) {
                if (repo.findLotByNameAndBatch(ctx.tenantId(), c.facilityId(), l.itemName(), l.batchNumber(), true).isPresent()) throw new StockException(Kind.INVALID, "line " + l.lineNo() + ": this lot already exists in the ledger");
                StockLot lot = new StockLot(UUID.randomUUID().toString(), c.facilityId(), l.itemName(), l.genericName(), l.category(), l.form(), l.unit(), null, l.batchNumber(), l.expiryDate(), 0, 1,
                        l.expiryDate() == null ? StockLot.Status.QUARANTINED : StockLot.Status.AVAILABLE);
                repo.insertLot(ctx.tenantId(), lot);
                if (l.countedQuantity() > 0) repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, l.countedQuantity(), "count:" + countId, "opening count " + countId + " shelf " + l.shelf(), false, ctx.actorId(), at);
            }
            repo.markCountStatus(ctx.tenantId(), countId, StockCount.Status.APPLIED, at);
            audit.record(ctx, c.facilityId(), "RESTOCK_INVENTORY", countId, "STOCK_COUNT_APPLIED: opening stock for " + c.lines().size() + " lots");
            events.publish(ctx, c.facilityId(), countId, "stock_count", "orders_medication.stock.count_applied", "{\"countId\":\"" + countId + "\"}");
            return repo.findCount(ctx.tenantId(), countId, false).orElseThrow();
        });
    }

    public StockCount getCount(TenantContext ctx, String countId) {
        requireRole(ctx, COUNT_ROLES);
        return tx.execute(ctx, () -> {
            StockCount c = repo.findCount(ctx.tenantId(), countId, false).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "count not found"));
            if (!ctx.canAccessFacility(c.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return c;
        });
    }

    public Page<StockCount> counts(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, COUNT_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.counts(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, l));
    }

    private void recordShortfall(TenantContext ctx, String facilityId, String lotId, String ref, String sourceKey, int requested, int deducted, String reason, Instant at) {
        Shortfall s = new Shortfall(UUID.randomUUID().toString(), facilityId, lotId, ref, sourceKey, requested, deducted, requested - deducted, reason, Shortfall.Status.OPEN, null, null, null, at);
        repo.insertShortfall(ctx.tenantId(), s);
        events.publish(ctx, facilityId, s.id(), "stock_shortfall", "orders_medication.stock.shortfall_recorded", "{\"shortfallId\":\"" + s.id() + "\",\"reference\":\"" + sourceKey + "\",\"missing\":" + s.missing() + "}");
    }

    /** Role gate for routes that parse a body: called first so a caller without the role never gets a validation answer. */
    public void requirePharmacist(TenantContext ctx) { requireRole(ctx, Set.of(PHARMACIST)); }

    public void requireAny(TenantContext ctx, Set<String> roles) { requireRole(ctx, roles); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
