package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.CatalogueRepository.Page;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import com.opeshealth.revenue_cycle.domain.Catalogue.Item;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Clinic-owned catalogues (medications, lab tests, imaging, services, bed types). Create/edit/import = admin (placeholder role, as the tariff list); read = admin|clinician|saas_admin|system.
 * Items are deactivated, never deleted (they may be referenced by posted charges). The import upserts by (kind, code), so re-importing the same file changes nothing (idempotent).
 */
public class CatalogueService {
    private AuditRecorder audit = AuditRecorder.NONE;
    public CatalogueService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "system");
    /** Pharmacy audit (section 6): the pharmacist and the cashier read the catalogue (GET /catalogue-items, /catalogue-items/{id}) to find and price an item; writes stay admin. */
    public static final Set<String> ITEM_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "system", "pharmacist", "cashier");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final int MAX_IMPORT_ROWS = 2000;

    public record ItemInput(Catalogue.Kind kind, String code, String name, String tariffCode) {}
    public record ItemUpdate(long version, String name, String tariffCode, Boolean active) {}
    public record ImportRow(String kind, String code, String name, String tariffCode, Boolean active) {}
    /** {@code rejected}/{@code rejects} are only ever non-zero for a dry run (a real import fails whole on the first bad row). */
    public record Reject(int row, String reason) {}
    public record ImportResult(int created, int updated, int unchanged, boolean dryRun, int rejected, List<Reject> rejects, boolean rejectsTruncated) {
        public ImportResult(int created, int updated, int unchanged) { this(created, updated, unchanged, false, 0, List.of(), false); }
    }
    public static final int MAX_REJECTS = 50;

    private final TenantScopedTransactions tx;
    private final CatalogueRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public CatalogueService(TenantScopedTransactions tx, CatalogueRepository repo, IdempotencyKeys idempotency, Clock clock) { this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock; }

    /** Role gate first, so a refused role gets 403 whatever the body says (the controller parses the body after this). */
    public void requireWriteRole(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }

    public Item create(TenantContext ctx, ItemInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("catalogue|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow();
                }
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Item i = valid(() -> new Item(UUID.randomUUID().toString(), in.kind(), in.code(), in.name(), in.tariffCode(), true, ctx.actorId(), now, now, 1));
            if (repo.findByCode(ctx.tenantId(), i.kind(), i.code(), false).isPresent()) throw new RevenueException(Kind.INVALID, "a catalogue item with this kind and code already exists");
            repo.insert(ctx.tenantId(), i);
            audit.record(ctx, null, "UPDATE_TARIFF", i.id(), "Added catalogue item " + i.kind().db() + " " + i.code());
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, i.id());
            return i;
        });
    }

    public Item update(TenantContext ctx, String id, ItemUpdate in) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Item before = repo.find(ctx.tenantId(), id, true).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "catalogue item not found"));
            if (before.version() != in.version()) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            Item after = valid(() -> before.with(in.name(), in.tariffCode(), in.active(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS)));
            if (!repo.save(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_TARIFF", id, "Updated catalogue item " + after.kind().db() + " " + after.code());
            return after;
        });
    }

    public Item get(TenantContext ctx, String id) {
        requireRole(ctx, ITEM_READ_ROLES);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "catalogue item not found")));
    }

    public Page<Item> list(TenantContext ctx, Catalogue.Kind kind, Boolean active, String cursor, int limit) {
        requireRole(ctx, ITEM_READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), kind, active, cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** Upserts the rows by (kind, code); the whole file is validated first and applied in one transaction (all or nothing). */
    public ImportResult importItems(TenantContext ctx, List<ImportRow> rows) { return importItems(ctx, rows, false); }

    /**
     * {@code dryRun} (D766): the SAME validation and the same created/updated/unchanged decision per row, but nothing is written (no row, no audit entry) and a bad row is COUNTED as rejected with
     * its row number and reason instead of failing the whole file (a real import still fails all-or-nothing). Rows later in the file see the rows before them (a repeated code is an update/unchanged
     * of the first one, as in the real import). The counts of a dry run with no rejection are exactly what the real import then does.
     */
    public ImportResult importItems(TenantContext ctx, List<ImportRow> rows, boolean dryRun) {
        requireRole(ctx, WRITE_ROLES);
        if (rows == null || rows.isEmpty()) throw new RevenueException(Kind.INVALID, "nothing to import");
        if (rows.size() > MAX_IMPORT_ROWS) throw new RevenueException(Kind.INVALID, "at most " + MAX_IMPORT_ROWS + " rows per import");
        return tx.execute(ctx, () -> {
            int created = 0, updated = 0, unchanged = 0;
            List<Reject> rejects = new java.util.ArrayList<>();
            int rejected = 0;
            java.util.Map<String, Item> simulated = new java.util.HashMap<>();   // dry run only: the file's own earlier rows
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            int line = 0;
            for (ImportRow r : rows) {
                line++;
                final int at = line;
                try {
                    Catalogue.Kind kind;
                    try { kind = Catalogue.Kind.fromDb(r.kind() == null ? "" : r.kind().trim()); } catch (IllegalArgumentException e) { throw new RevenueException(Kind.INVALID, "row " + at + ": invalid kind"); }
                    String code = r.code() == null ? "" : r.code();
                    String key = kind.db() + "|" + code.trim().toLowerCase(java.util.Locale.ROOT);
                    java.util.Optional<Item> existing = dryRun && simulated.containsKey(key) ? java.util.Optional.of(simulated.get(key)) : repo.findByCode(ctx.tenantId(), kind, code, !dryRun);
                    if (existing.isEmpty()) {
                        Item i = validRow(at, () -> new Item(UUID.randomUUID().toString(), kind, r.code(), r.name(), r.tariffCode(), r.active() == null || r.active(), ctx.actorId(), now, now, 1));
                        if (dryRun) simulated.put(key, i); else repo.insert(ctx.tenantId(), i);
                        created++;
                    } else {
                        Item before = existing.get();
                        Item after = validRow(at, () -> before.with(r.name(), r.tariffCode(), r.active(), now));
                        boolean same = after.name().equals(before.name()) && java.util.Objects.equals(after.tariffCode(), before.tariffCode()) && after.active() == before.active();
                        if (same) { unchanged++; continue; }
                        if (dryRun) simulated.put(key, after);
                        else if (!repo.save(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "catalogue changed concurrently");
                        updated++;
                    }
                } catch (RevenueException e) {
                    if (!dryRun || e.kind() != Kind.INVALID) throw e;
                    rejected++;
                    if (rejects.size() < MAX_REJECTS) rejects.add(new Reject(at, e.getMessage().replaceFirst("^row \\d+: ", "")));
                }
            }
            if (!dryRun) audit.record(ctx, null, "IMPORT_DATA", "catalogue", "Imported catalogue items: " + created + " created, " + updated + " updated, " + unchanged + " unchanged");
            return new ImportResult(created, updated, unchanged, dryRun, rejected, rejects, rejected > rejects.size());
        });
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (Catalogue.CatalogueValidationException e) { throw new RevenueException(Kind.INVALID, e.getMessage()); }
    }

    private static <T> T validRow(int line, java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (Catalogue.CatalogueValidationException e) { throw new RevenueException(Kind.INVALID, "row " + line + ": " + e.getMessage()); }
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
