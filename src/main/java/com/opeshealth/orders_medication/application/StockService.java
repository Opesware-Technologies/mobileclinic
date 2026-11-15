package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.application.StockRepository.Page;
import com.opeshealth.orders_medication.application.StockRepository.Summary;
import com.opeshealth.orders_medication.domain.Fefo;
import com.opeshealth.orders_medication.domain.Shortfall;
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

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    /** Roles that may ask for the FEFO recommendation: the read roles plus the pharmacist, who acts on it (a NEW route; the existing read routes are not widened). */
    public static final Set<String> RECOMMEND_ROLES = Set.of("admin", "clinician", "saas_admin", "pharmacist");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    /** The only role that may authorise a non-FEFO lot choice and change a lot's status (W2, Q-C8). A stock_manager login role is future work. */
    public static final String PHARMACIST = "pharmacist";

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
                    if (lot.status() == StockLot.Status.RECALLED) throw new StockException(Kind.LOT_BLOCKED, "lot " + lot.batchNumber() + " is recalled; stock cannot be received into it");
                    if (!Objects.equals(lot.expiryDate(), in.expiryDate())) {
                        throw new StockException(Kind.INVALID, "this batch already exists with expiry " + lot.expiryDate() + "; a different expiry needs a new batch number");
                    }
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), null, "restock", false, ctx.actorId(), now);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                } else {
                    StockLot lot = new StockLot(UUID.randomUUID().toString(), in.facilityId(), in.name().trim(), in.genericName(), in.category(), in.form(), in.unit(), in.minThreshold(),
                            in.batchNumber().trim(), in.expiryDate(), 0, 1, in.expiryDate() == null ? StockLot.Status.QUARANTINED : StockLot.Status.AVAILABLE);   // no expiry date: quarantined for review, never usable silently (Q-C8)
                    repo.insertLot(ctx.tenantId(), lot);
                    repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, in.quantity(), null, "initial receipt", false, ctx.actorId(), now);
                    result = repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow();
                }
            } catch (StockLot.StockValidationException e) {
                throw new StockException(Kind.INVALID, e.getMessage());
            }
            events.publish(ctx, result.facilityId(), result.id(), "stock_lot", "orders_medication.stock.received",
                    "{\"lotId\":\"" + result.id() + "\",\"quantity\":" + in.quantity() + ",\"onHand\":" + result.onHand() + "}");
            audit.record(ctx, result.facilityId(), "RESTOCK_INVENTORY", result.id(), "Restocked inventory lot " + result.id() + (result.status() == StockLot.Status.QUARANTINED ? " (quarantined: no expiry date)" : ""));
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

    private void recordShortfall(TenantContext ctx, String facilityId, String lotId, String ref, String sourceKey, int requested, int deducted, String reason, Instant at) {
        Shortfall s = new Shortfall(UUID.randomUUID().toString(), facilityId, lotId, ref, sourceKey, requested, deducted, requested - deducted, reason, Shortfall.Status.OPEN, null, null, null, at);
        repo.insertShortfall(ctx.tenantId(), s);
        events.publish(ctx, facilityId, s.id(), "stock_shortfall", "orders_medication.stock.shortfall_recorded", "{\"shortfallId\":\"" + s.id() + "\",\"reference\":\"" + sourceKey + "\",\"missing\":" + s.missing() + "}");
    }

    /** Role gate for routes that parse a body: called first so a caller without the role never gets a validation answer. */
    public void requirePharmacist(TenantContext ctx) { requireRole(ctx, Set.of(PHARMACIST)); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
