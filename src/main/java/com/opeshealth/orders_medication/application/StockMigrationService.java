package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.orders_medication.domain.StockMovement;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports the legacy pharmacy inventory ({@code state.inventory}, TypeScript {@code InventoryItem}) as stock lots. Admin only; idempotent (an existing lot id is
 * skipped, never overwritten, so a re-run after dispensing cannot reset a balance); validating; reconciled through {@link Reconciliation}.
 *
 * <p>The stock ledger is append-only and {@code on_hand} is its projection, so a lot's legacy quantity enters as ONE opening RECEIPT movement
 * ({@value #OPENING_REASON}) rather than as a bare number: the projection can always be re-derived from the ledger. A lot with quantity 0 has no movement.
 * The legacy item has no facility, so every lot goes to the facility of the run. A duplicate name + batch inside the file or in the database is rejected (the
 * typed model has one lot per name and batch; TypeScript silently allowed two rows).
 */
public class StockMigrationService {
    public static final String MODULE = "orders_medication";
    public static final String OPENING_REASON = "legacy import opening balance";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyItem(String id, String name, String genericName, String category, String form, String unit, Double stockQuantity, Double minThreshold, String batchNumber, String expiryDate) {}
    /** The part of the legacy DatabaseState this importer reads ({@code inventory}); other keys are ignored. */
    public record LegacyExport(List<LegacyItem> inventory) {}

    private final TenantScopedTransactions tx;
    private final StockRepository repo;
    private final StockEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public StockMigrationService(TenantScopedTransactions tx, StockRepository repo, StockEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) { return run(ctx, facilityId, export, dryRun, null); }

    /**
     * W2 (Q-C10): opening stock from browser data needs an approved count record. A real run without {@code countId} of a SIGNED (or applied) count of this facility is refused; a dry run may be
     * made without one (it writes nothing) but, when a count is given, every legacy lot is checked against its lines. A lot is imported only when the signed count has the same item, batch,
     * expiry and quantity.
     */
    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun, String countId) {
        if (!ctx.hasRole("admin")) throw new StockException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new StockException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        com.opeshealth.orders_medication.domain.StockCount count = null;
        if (countId != null && !countId.isBlank()) {
            count = tx.execute(ctx, () -> repo.findCount(ctx.tenantId(), countId, false)).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "count not found"));
            if (!facilityId.equals(count.facilityId())) throw new StockException(Kind.INVALID, "the count belongs to another facility");
            if (!count.approved() || count.status() == com.opeshealth.orders_medication.domain.StockCount.Status.DRAFT) throw new StockException(Kind.COUNT_REQUIRED, "the count is not signed by both the pharmacist and the clinic lead");
        } else if (!dryRun) {
            throw new StockException(Kind.COUNT_REQUIRED, "opening stock needs an approved, signed lot-level count record (countId); run a dry run first, then import with the count");
        }
        final var signed = count;
        List<LegacyItem> src = nz(export == null ? null : export.inventory());
        try {
            Reconciliation.checkSizes(src);
        } catch (IllegalArgumentException e) {
            throw new StockException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            EntityRun er = new EntityRun("inventory", src.size());
            Set<String> ids = new HashSet<>(), keys = new HashSet<>();
            for (LegacyItem li : src) {
                String id = li == null ? null : li.id();
                try {
                    StockLot lot = toLot(li, facilityId);
                    if (ids.contains(lot.id())) { er.skip(identity(lot), identity(lot)); continue; }
                    Optional<StockLot> existing = repo.findLot(ctx.tenantId(), lot.id(), false);
                    if (existing.isPresent()) { ids.add(lot.id()); er.skip(identity(lot), identity(existing.get())); continue; }
                    String key = lot.name().toLowerCase() + "|" + lot.batchNumber();
                    if (keys.contains(key) || repo.findLotByNameAndBatch(ctx.tenantId(), facilityId, lot.name(), lot.batchNumber(), false).isPresent()) {
                        er.reject(id, "a lot with this name and batch number already exists");
                        continue;
                    }
                    if (signed != null) {
                        var line = signed.lines().stream().filter(l -> l.itemName().equalsIgnoreCase(lot.name()) && l.batchNumber().equals(lot.batchNumber())).findFirst();
                        if (line.isEmpty()) { er.reject(id, "not in the signed count record"); continue; }
                        if (!java.util.Objects.equals(line.get().expiryDate(), lot.expiryDate()) || line.get().countedQuantity() != lot.onHand()) { er.reject(id, "differs from the signed count record (expiry or quantity)"); continue; }
                    }
                    ids.add(lot.id());
                    keys.add(key);
                    if (dryRun) { er.imported(line(lot), line(lot)); continue; }
                    repo.insertLot(ctx.tenantId(), new StockLot(lot.id(), lot.facilityId(), lot.name(), lot.genericName(), lot.category(), lot.form(), lot.unit(), lot.minThreshold(), lot.batchNumber(), lot.expiryDate(), 0, 1));
                    if (lot.onHand() > 0) {
                        repo.applyMovement(ctx.tenantId(), lot, StockMovement.Kind.RECEIPT, lot.onHand(), null, OPENING_REASON, false, LEGACY_ACTOR, now);
                    }
                    er.imported(line(lot), line(repo.findLot(ctx.tenantId(), lot.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    er.reject(id, e.getMessage());
                }
            }
            var all = List.of(er.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "orders_medication.migration.completed", "{\"runId\":\"" + runId + "\",\"lots\":" + all.get(0).imported() + "}");
            }
            return report;
        });
    }

    private static StockLot toLot(LegacyItem li, String facility) {
        if (li == null) throw new IllegalArgumentException("empty record");
        validId(li.id());
        required(li.name(), "name"); required(li.batchNumber(), "batchNumber"); required(li.category(), "category"); required(li.form(), "form"); required(li.expiryDate(), "expiryDate");
        len(li.name(), 200, "name"); len(li.genericName(), 200, "genericName"); len(li.unit(), 40, "unit"); len(li.batchNumber(), 80, "batchNumber");
        LocalDate expiry;
        try {
            expiry = LocalDate.parse(li.expiryDate().substring(0, Math.min(10, li.expiryDate().length())));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid expiryDate");
        }
        try {
            return new StockLot(li.id(), facility, li.name().trim(), li.genericName(), StockLot.Category.fromDb(li.category()), StockLot.Form.fromDb(li.form()), li.unit(),
                    whole(li.minThreshold(), "minThreshold"), li.batchNumber().trim(), expiry, whole(li.stockQuantity(), "stockQuantity"), 1);
        } catch (StockLot.StockValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private static int whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || Math.abs(d) > Integer.MAX_VALUE) throw new IllegalArgumentException(field + " must be a whole number");
        return d.intValue();
    }

    /** Full line, used for newly written lots (the balance is the opening receipt). */
    static String line(StockLot l) {
        return String.join("|", "LOT", l.id(), l.name(), n(l.genericName()), l.category().db(), l.form().db(), n(l.unit()), "UNSET", l.batchNumber(), l.expiryDate().toString(), String.valueOf(l.onHand()));
    }

    /** Skipped lots compare identity only: a balance legitimately moves after the import (dispenses), so it must not make a re-run look unreconciled. */
    static String identity(StockLot l) {
        return String.join("|", "LOT-ID", l.id(), l.name(), l.batchNumber(), l.expiryDate().toString());
    }
}
