package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.DuplicateException;
import com.opeshealth.control_plane.application.ControlPlaneRepository.TenantRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.UnknownReferenceException;
import com.opeshealth.control_plane.application.PlatformPricingRepository.ItemUseRow;
import com.opeshealth.control_plane.application.PlatformApprovalService.ChangeView;
import com.opeshealth.control_plane.application.PlatformPricingRepository.PriceRow;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import com.opeshealth.control_plane.domain.PlatformPricing;
import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import com.opeshealth.control_plane.domain.PlatformPricing.Resolved;
import com.opeshealth.control_plane.domain.PlatformPricing.Use;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * Platform price catalogue for the SaaS administrator (D850-D869): every platform price (module, add-on, storage, data, API metering, support tier, licence, research-data
 * licence, messaging pass-through, discount, tax) is a row with an effective date; a tenant can have its own override; nothing is defaulted. Every method checks the
 * platform_admin role FIRST (a refused role sees 403 before any body or id is looked at) and runs in the actor-bound transaction. Every change is audited (CONFIG_UPDATED).
 */
public class PlatformPricingService {
    public record CatalogueItem(String kind, String code, String unit, Long amount, String currency, LocalDate effectiveFrom, Boolean active, String note, String state, LocalDate nextChangeFrom) {}

    public record CatalogueView(LocalDate asOf, List<CatalogueItem> items) {}

    public record PriceVersion(long id, String tenantId, String kind, String code, String unit, long amount, String currency, LocalDate effectiveFrom, boolean active, String note, Instant createdAt, String createdBy) {}

    public record PriceInput(String tenantId, String kind, String code, String unit, Long amount, String currency, String effectiveFrom, Boolean active, String note) {}

    public record ItemInput(String kind, String code, Long quantity, String effectiveFrom, String note) {}

    public record ItemUseView(long id, String tenantId, String kind, String code, long quantity, LocalDate effectiveFrom, String note, Instant createdAt, String createdBy) {}

    public record Gap(String kind, String code, String reason, int tenantsAffected, List<String> tenantIds, boolean tenantIdsTruncated) {}

    public record Readiness(LocalDate asOf, boolean ready, boolean taxConfigured, int tenantsChecked, List<Gap> gaps) {}

    public record Reject(int row, String reason) {}

    public record ImportResult(boolean dryRun, boolean applied, int created, int unchanged, int rejected, List<Reject> rejects, boolean rejectsTruncated) {}

    public static final int MAX_CSV_CHARS = 1_000_000;
    private static final int MAX_REJECTS = 200;
    private static final int MAX_TENANTS_LISTED = 20;

    private final TenantScopedTransactions tx;
    private final ControlPlaneRepository cp;
    private final PlatformPricingRepository repo;
    private final PlatformChargeEngine engine;
    private final AuditTrail audit;

    public PlatformPricingService(TenantScopedTransactions tx, ControlPlaneRepository cp, PlatformPricingRepository repo, PlatformChargeEngine engine, AuditTrail audit) {
        this.tx = tx; this.cp = cp; this.repo = repo; this.engine = engine; this.audit = audit;
    }

    // ---- plumbing -------------------------------------------------------------------------------------------------------------
    private static void requirePlatformAdmin(TenantContext ctx) {
        if (!ctx.hasRole(ControlPlane.PLATFORM_ADMIN_ROLE)) throw new ControlPlaneException(Kind.FORBIDDEN, "role not permitted");
    }

    private <T> T run(TenantContext ctx, Supplier<T> work) {
        requirePlatformAdmin(ctx);
        return tx.execute(ctx, () -> {
            cp.bindActor(ctx.actorId());
            return work.get();
        });
    }

    private static TenantContext auditContext(TenantContext ctx) {
        Set<String> roles = new HashSet<>(ctx.roles());
        roles.add("saas_admin");
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    private <T> T valid(Supplier<T> s) {
        try { return s.get(); } catch (ControlPlaneValidationException e) { throw new ControlPlaneException(Kind.INVALID, e.getMessage()); }
    }

    private static LocalDate date(String v, String field) {
        try { return LocalDate.parse(v == null ? "" : v.trim()); } catch (RuntimeException e) { throw new ControlPlaneException(Kind.INVALID, field + " must be yyyy-MM-dd"); }
    }

    private static ChangeView changeView(ControlPlaneRepository.ChangeRow c) {
        return new ChangeView(c.id(), c.kind(), c.subjectKey(), c.payload(), c.status(), c.maker(), c.madeAt(), c.checker(), c.decidedAt(), c.decisionNote(), c.appliedRef());
    }

    private static PriceVersion view(PriceRow r) {
        Price p = r.price();
        return new PriceVersion(r.id(), p.tenantId(), p.kind(), p.code(), p.unit(), p.amount(), p.currency(), p.effectiveFrom(), p.active(), p.note(), r.createdAt(), r.createdBy());
    }

    private void requireTenant(String tenantId) {
        if (tenantId == null || cp.tenants(tenantId, null, 1).isEmpty()) throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
    }

    private static String describe(Price p) {
        return p.kind() + "/" + p.code() + " " + (p.active() ? p.amount() + " " + p.currency() + " " + p.unit() : "withdrawn") + " effective " + p.effectiveFrom()
                + (p.tenantId() == null ? "" : " for tenant " + p.tenantId());
    }

    // ---- catalogue ------------------------------------------------------------------------------------------------------------
    /** The catalogue as it stands on {@code asOf} (default today): one entry per item. State in_force, withdrawn (inactive from its effective date) or scheduled (starts later). */
    public CatalogueView catalogue(TenantContext ctx, String kind, String asOf) {
        requirePlatformAdmin(ctx);
        String k = kind == null || kind.isBlank() ? null : kind.trim().toLowerCase();
        if (k != null && !PlatformPricing.KINDS.contains(k)) throw new ControlPlaneException(Kind.INVALID, "kind must be one of: " + String.join(", ", PlatformPricing.KINDS));
        LocalDate on = asOf == null || asOf.isBlank() ? null : date(asOf, "asOf");
        return run(ctx, () -> {
            LocalDate d = on != null ? on : engine.today();
            Map<String, List<Price>> byItem = new TreeMap<>();
            for (PriceRow r : repo.catalogue()) if (k == null || r.price().kind().equals(k)) byItem.computeIfAbsent(r.price().key(), x -> new ArrayList<>()).add(r.price());
            List<CatalogueItem> items = new ArrayList<>();
            for (List<Price> versions : byItem.values()) {
                Price first = versions.get(0);
                var eff = PlatformPricing.effective(versions, first.kind(), first.code(), d);
                LocalDate next = versions.stream().map(Price::effectiveFrom).filter(x -> x.isAfter(d)).min(LocalDate::compareTo).orElse(null);
                if (eff.isEmpty()) items.add(new CatalogueItem(first.kind(), first.code(), null, null, null, null, null, null, "scheduled", next));
                else {
                    Price p = eff.get();
                    items.add(new CatalogueItem(p.kind(), p.code(), p.unit(), p.amount(), p.currency(), p.effectiveFrom(), p.active(), p.note(), p.active() ? "in_force" : "withdrawn", next));
                }
            }
            return new CatalogueView(d, items);
        });
    }

    /** Every stored version of one catalogue item, oldest first. */
    public List<PriceVersion> history(TenantContext ctx, String kind, String code) {
        requirePlatformAdmin(ctx);
        String k = kind == null ? "" : kind.trim().toLowerCase(), c = code == null ? "" : code.trim().toLowerCase();
        return run(ctx, () -> repo.catalogue().stream().filter(r -> r.price().kind().equals(k) && r.price().code().equals(c)).map(PlatformPricingService::view).toList());
    }

    /** PROPOSES one new version of a catalogue price (maker-checker, D1100: a different platform_admin approves it; insert-only, a change is a later effective date; active=false withdraws the item from that date). */
    public ChangeView addPrice(TenantContext ctx, PriceInput in) {
        requirePlatformAdmin(ctx);
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        if (in.tenantId() != null && !in.tenantId().isBlank()) throw new ControlPlaneException(Kind.INVALID, "tenantId belongs to a per-tenant override: use the tenant's price-overrides endpoint");
        Price p = valid(() -> PlatformPricing.price(null, in.kind(), in.code(), in.unit(), in.amount(), in.currency(), date(in.effectiveFrom(), "effectiveFrom"), in.active(), in.note()));
        return run(ctx, () -> {
            if (repo.catalogue().stream().anyMatch(r -> key(r.price()).equals(key(p)))) throw new ControlPlaneException(Kind.CONFLICT, "this item already has a price version with this effective date; prices are insert-only: use a later effectiveFrom");
            var c = PlatformApprovalService.propose(cp, PlatformApprovalService.CATALOGUE, PlatformApprovalService.subjectOf(p), PlatformApprovalService.payloadOf(p));
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed platform price " + describe(p) + " (draft, needs a second platform admin)");
            return changeView(c);
        });
    }

    // ---- per-tenant overrides and assigned items ---------------------------------------------------------------------------------
    public List<PriceVersion> overrides(TenantContext ctx, String tenantId) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        return run(ctx, () -> { requireTenant(t); return repo.overrides(t).stream().map(PlatformPricingService::view).toList(); });
    }

    /** PROPOSES a custom price for ONE tenant (beats the catalogue from its effective date once a different platform_admin approves it). The note is the mandatory reason. */
    public ChangeView addOverride(TenantContext ctx, String tenantId, PriceInput in) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        Price p = valid(() -> PlatformPricing.price(t, in.kind(), in.code(), in.unit(), in.amount(), in.currency(), date(in.effectiveFrom(), "effectiveFrom"), in.active(), in.note()));
        return run(ctx, () -> {
            requireTenant(t);
            if (repo.overrides(t).stream().anyMatch(r -> key(r.price()).equals(key(p)))) throw new ControlPlaneException(Kind.CONFLICT, "this tenant already has an override for this item with this effective date; prices are insert-only: use a later effectiveFrom");
            var c = PlatformApprovalService.propose(cp, PlatformApprovalService.OVERRIDE, PlatformApprovalService.subjectOf(p), PlatformApprovalService.payloadOf(p));
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed platform price override " + describe(p) + " (draft, needs a second platform admin)");
            return changeView(c);
        });
    }

    public List<ItemUseView> items(TenantContext ctx, String tenantId) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        return run(ctx, () -> { requireTenant(t); return repo.itemUses(t).stream().map(PlatformPricingService::view).toList(); });
    }

    private static ItemUseView view(ItemUseRow r) { return new ItemUseView(r.id(), r.tenantId(), r.kind(), r.code(), r.quantity(), r.effectiveFrom(), r.note(), r.createdAt(), r.createdBy()); }

    /** Assigns an item to a tenant (add-on, support tier, storage GB, SMS count, discount ...) from a date; quantity 0 ends it. Insert-only. */
    public ItemUseView addItem(TenantContext ctx, String tenantId, ItemInput in) {
        requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        String kind = in.kind() == null ? "" : in.kind().trim().toLowerCase(), code = in.code() == null ? "" : in.code().trim().toLowerCase();
        if (!PlatformPricing.USE_KINDS.contains(kind)) throw new ControlPlaneException(Kind.INVALID, "kind must be one of: " + String.join(", ", PlatformPricing.USE_KINDS));
        if (!code.matches("^[a-z0-9][a-z0-9_.:-]{0,59}$")) throw new ControlPlaneException(Kind.INVALID, "code must be 1-60 characters: lower-case letters, digits, . _ : -");
        if (in.quantity() == null || in.quantity() < 0) throw new ControlPlaneException(Kind.INVALID, "quantity must be a whole number >= 0 (0 ends the use)");
        LocalDate from = date(in.effectiveFrom(), "effectiveFrom");
        String note = in.note() == null || in.note().isBlank() ? null : in.note().trim();
        if (note != null && note.length() > 300) throw new ControlPlaneException(Kind.INVALID, "note must be at most 300 characters");
        return run(ctx, () -> {
            requireTenant(t);
            long id;
            try { id = repo.addItemUse(t, kind, code, in.quantity(), from, note); }
            catch (DuplicateException e) { throw new ControlPlaneException(Kind.CONFLICT, e.getMessage() + "; insert-only: use a later effectiveFrom"); }
            catch (UnknownReferenceException e) { throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found"); }
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Tenant " + t + " item " + kind + "/" + code + " quantity " + in.quantity() + " effective " + from);
            return repo.itemUses(t).stream().filter(r -> r.id() == id).findFirst().map(PlatformPricingService::view).orElseThrow();
        });
    }

    // ---- readiness ------------------------------------------------------------------------------------------------------------------
    /**
     * Platform items that are USED or METERED (plan modules, assigned items, this month's API and event usage, assigned discounts) by at least one live tenant but have NO
     * usable price for that tenant (no price, withdrawn, or a currency other than the invoice currency). A tenant's own override counts as a price for that tenant only.
     */
    public Readiness readiness(TenantContext ctx) {
        return run(ctx, () -> {
            LocalDate today = engine.today();
            var snap = engine.snapshot(null);
            Map<String, String> reason = new LinkedHashMap<>();
            Map<String, TreeSet<String>> tenantsBy = new TreeMap<>();
            int checked = 0;
            String after = null;
            while (true) {
                List<TenantRow> page = cp.tenants(null, after, 200);
                for (TenantRow row : page) {
                    after = row.tenantId();
                    if (row.status() == null || row.status().equals("deprovisioned")) continue;
                    checked++;
                    for (Use u : engine.uses(snap, row, today)) {
                        if (u.quantity() <= 0) continue;
                        Resolved r = engine.lookup(snap, row.tenantId(), u.kind(), u.code(), today);
                        String why = !r.priced() ? r.reason() : r.price().currency().equals(PlatformPricing.INVOICE_CURRENCY) ? null : "CURRENCY_MISMATCH";
                        if (why == null) continue;
                        String key = u.kind() + "/" + u.code();
                        reason.putIfAbsent(key, why);
                        tenantsBy.computeIfAbsent(key, x -> new TreeSet<>()).add(row.tenantId());
                    }
                }
                if (page.size() < 200) break;
            }
            List<Gap> gaps = new ArrayList<>();
            for (Map.Entry<String, TreeSet<String>> e : tenantsBy.entrySet()) {
                String[] kc = e.getKey().split("/", 2);
                List<String> ids = e.getValue().stream().limit(MAX_TENANTS_LISTED).toList();
                gaps.add(new Gap(kc[0], kc[1], reason.get(e.getKey()), e.getValue().size(), ids, e.getValue().size() > ids.size()));
            }
            boolean tax = engine.lookup(snap, "", "tax", PlatformPricing.TAX_CODE, today).priced();
            return new Readiness(today, gaps.isEmpty(), tax, checked, gaps);
        });
    }

    // ---- CSV export / import --------------------------------------------------------------------------------------------------------
    /** Every catalogue version and every per-tenant override version as CSV in the import format. Audited. */
    public String exportCsv(TenantContext ctx) {
        return run(ctx, () -> {
            List<Price> all = new ArrayList<>();
            repo.catalogue().forEach(r -> all.add(r.price()));
            repo.overrides(null).forEach(r -> all.add(r.price()));
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Platform price list exported to CSV (" + all.size() + " versions)");
            return PlatformPriceCsv.write(all);
        });
    }

    /**
     * Dry run (counts and per-row reasons, nothing written, no audit) or apply. Apply is ALL OR NOTHING: if any row is rejected nothing is written and {@code applied} is false. Applying PROPOSES every new row as a draft (D1100); a different platform_admin approves each.
     * Idempotent: a row identical to a stored version counts as unchanged; a row that names an existing item and effective date with a DIFFERENT value is rejected (prices are
     * insert-only, use a later effectiveFrom). Role is checked before the CSV is read.
     */
    public ImportResult importCsv(TenantContext ctx, String csv, boolean dryRun) {
        requirePlatformAdmin(ctx);
        if (csv == null || csv.isBlank()) throw new ControlPlaneException(Kind.INVALID, "csv is required");
        if (csv.length() > MAX_CSV_CHARS) throw new ControlPlaneException(Kind.INVALID, "csv is too large (at most " + MAX_CSV_CHARS + " characters)");
        List<PlatformPriceCsv.Row> rows;
        try { rows = PlatformPriceCsv.parse(csv); } catch (IllegalArgumentException e) { throw new ControlPlaneException(Kind.INVALID, e.getMessage()); }
        final List<PlatformPriceCsv.Row> fileRows = rows;
        return run(ctx, () -> {
            Map<String, Price> known = new HashMap<>();
            repo.catalogue().forEach(r -> known.put(key(r.price()), r.price()));
            repo.overrides(null).forEach(r -> known.put(key(r.price()), r.price()));
            Set<String> tenants = null;
            List<ControlPlaneRepository.ChangeRow> waiting = cp.changes(null, "draft", 200, false).stream().filter(c -> c.kind().equals(PlatformApprovalService.CATALOGUE) || c.kind().equals(PlatformApprovalService.OVERRIDE)).toList();
            List<Reject> rejects = new ArrayList<>();
            int rejected = 0, unchanged = 0;
            List<Price> create = new ArrayList<>();
            for (PlatformPriceCsv.Row r : fileRows) {
                String why = null;
                Price p = null;
                try {
                    Long amount = parseAmount(r.amount());
                    LocalDate from = parseDate(r.effectiveFrom());
                    Boolean active = r.active() == null || r.active().isBlank() ? null : parseBool(r.active());
                    p = PlatformPricing.price(r.tenantId(), r.kind(), r.code(), r.unit(), amount, r.currency(), from, active, r.note());
                } catch (ControlPlaneValidationException | IllegalArgumentException e) { why = e.getMessage(); }
                if (why == null && p.tenantId() != null) {
                    if (tenants == null) tenants = allTenantIds();
                    if (!tenants.contains(p.tenantId())) why = "unknown tenant '" + p.tenantId() + "'";
                }
                if (why == null) {
                    final Price p2 = p;
                    Price existing = known.get(key(p));
                    if (existing == null) {
                        var same = waiting.stream().filter(c -> c.subjectKey().equals(PlatformApprovalService.subjectOf(p2))).findFirst();
                        if (same.isPresent() && same.get().payload().equals(normalisedPayload(p2))) unchanged++;   // an identical proposal already waits
                        else if (same.isPresent()) why = "a different proposal for this item and effective date is already waiting for approval";
                        else { known.put(key(p), p); create.add(p); }
                    }
                    else if (existing.sameValueAs(p)) unchanged++;
                    else why = "this item already has a different price for effective date " + p.effectiveFrom() + "; prices are insert-only, use a later effectiveFrom";
                }
                if (why != null) { rejected++; if (rejects.size() < MAX_REJECTS) rejects.add(new Reject(r.number(), why)); }
            }
            boolean truncated = rejected > rejects.size();
            if (dryRun || rejected > 0) return new ImportResult(dryRun, false, create.size(), unchanged, rejected, rejects, truncated);
            for (Price p : create) {
                PlatformApprovalService.propose(cp, p.tenantId() == null ? PlatformApprovalService.CATALOGUE : PlatformApprovalService.OVERRIDE, PlatformApprovalService.subjectOf(p), PlatformApprovalService.payloadOf(p));
                audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Proposed platform price " + describe(p) + " (CSV import, draft, needs a second platform admin)");
            }
            if (!create.isEmpty()) audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, null, "Platform price list imported as proposals: " + create.size() + " proposed, " + unchanged + " unchanged");
            return new ImportResult(false, true, create.size(), unchanged, 0, List.of(), false);
        });
    }

    /** The payload as the database returns it (small numbers as Integer). */
    private static Map<String, Object> normalisedPayload(Price p) {
        Map<String, Object> out = new LinkedHashMap<>();
        PlatformApprovalService.payloadOf(p).forEach((k, v) -> out.put(k, v instanceof Long l && l <= Integer.MAX_VALUE ? (Object) l.intValue() : v));
        return out;
    }

    private static String key(Price p) { return (p.tenantId() == null ? "" : p.tenantId()) + "|" + p.kind() + "|" + p.code() + "|" + p.effectiveFrom(); }

    private Set<String> allTenantIds() {
        Set<String> ids = new HashSet<>();
        String after = null;
        while (true) {
            List<TenantRow> page = cp.tenants(null, after, 200);
            for (TenantRow t : page) { ids.add(t.tenantId()); after = t.tenantId(); }
            if (page.size() < 200) return ids;
        }
    }

    private static Long parseAmount(String v) {
        if (v == null || v.isBlank()) throw new ControlPlaneValidationException("amount is required (an item with no price is left unpriced, not defaulted)");
        String s = v.trim();
        if (!s.matches("[0-9]{1,15}")) throw new ControlPlaneValidationException("amount must be a whole number without spaces, signs or decimals");
        return Long.parseLong(s);
    }

    private static LocalDate parseDate(String v) {
        try { return LocalDate.parse(v == null ? "" : v.trim()); } catch (RuntimeException e) { throw new ControlPlaneValidationException("effectiveFrom must be yyyy-MM-dd"); }
    }

    private static Boolean parseBool(String v) {
        String s = v.trim().toLowerCase();
        if (s.equals("true")) return true;
        if (s.equals("false")) return false;
        throw new ControlPlaneValidationException("active must be true or false");
    }
}
