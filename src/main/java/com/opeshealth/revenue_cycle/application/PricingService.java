package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.CatalogueService.Reject;
import com.opeshealth.revenue_cycle.application.PricingRepository.PricedItem;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import com.opeshealth.revenue_cycle.domain.Catalogue.Item;
import com.opeshealth.revenue_cycle.domain.Tariffs;
import com.opeshealth.revenue_cycle.domain.Tariffs.Category;
import com.opeshealth.revenue_cycle.domain.Tariffs.TariffPrice;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The one way a clinic configures what it charges (D801-D809), on top of the existing catalogue (what exists) and tariff list (what it costs):
 * <ul>
 * <li>{@link #readiness}: every active catalogue item, ward category and posted invoice line that has no price, with counts per category and a {@code ready} flag;</li>
 * <li>{@link #exportCsv} / {@link #importPrices}: the whole price list as CSV and back, dry run first, per-row rejection reasons, idempotent, audited per change;</li>
 * <li>{@link #importStarter}: a CSV of item NAMES only (no prices) that fills the catalogue so the clinic then fills the prices;</li>
 * <li>{@link #settings} / {@link #saveSettings}: currency display and default tax rate of the clinic.</li>
 * </ul>
 * Nothing is defaulted: a missing price stays missing (UNPRICED), never a number. The only default is the explicit placeholder ledger account {@value #UNMAPPED_CODE} on a tariff created
 * by an import that did not name one (an accountant maps it; docs/CLINICAL_REVIEW_TODO.md). Read = admin|clinician|saas_admin (as the tariff list), write = admin.
 */
public class PricingService {
    public static final Set<String> READ_ROLES = TariffLedgerService.TARIFF_READ_ROLES;
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final int MAX_ROWS = 2000, MAX_GAPS = 500;
    public static final String UNMAPPED_CODE = "UNMAPPED", UNMAPPED_NAME = "Unmapped (set the ledger account)";
    public static final String EXPORT_HEADER = "kind,code,name,tariffCode,category,standardPriceXaf,subsidizedPriceXaf,cnpsCoPayPercentage,isTaxExempt,ledgerAccountCode,ledgerAccountName";

    public record CategoryCount(String category, int catalogued, int priced, int unpriced, int zeroPriced) {}
    /** reason: NO_TARIFF_LINKED (the item names no tariff), TARIFF_NOT_FOUND (it names a tariff that does not exist) or ZERO_PRICE (the tariff price is 0: confirm it is really free). */
    public record Gap(String category, String code, String name, String reason) {}
    public record Readiness(boolean ready, int catalogued, int unpricedItems, int zeroPricedItems, long unpricedInvoiceLines, List<String> wardsWithoutBedPrice, List<CategoryCount> categories, List<Gap> gaps,
                            boolean gapsTruncated, boolean currencyConfigured, boolean taxConfigured) {}
    public record PriceImportResult(boolean dryRun, int created, int updated, int unchanged, int linked, int rejected, List<Reject> rejects, boolean rejectsTruncated) {}
    public record StarterResult(boolean dryRun, int created, int unchanged, int rejected, List<Reject> rejects, boolean rejectsTruncated, int itemsNeedingPrice) {}
    public record SettingsInput(String currencyCode, String currencySymbol, Integer currencyDecimals, String taxLabel, Integer defaultTaxRateBp) {}

    private final TenantScopedTransactions tx;
    private final CatalogueRepository catalogue;
    private final TariffRepository tariffs;
    private final PricingRepository pricing;
    private final RevenueEvents events;
    private final Clock clock;
    private WardCategoryDirectory wards = ctx -> List.of();
    private AuditRecorder audit = AuditRecorder.NONE;

    public PricingService(TenantScopedTransactions tx, CatalogueRepository catalogue, TariffRepository tariffs, PricingRepository pricing, RevenueEvents events, Clock clock) {
        this.tx = tx; this.catalogue = catalogue; this.tariffs = tariffs; this.pricing = pricing; this.events = events; this.clock = clock;
    }

    public PricingService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }
    public PricingService withWards(WardCategoryDirectory w) { this.wards = java.util.Objects.requireNonNull(w, "wards"); return this; }

    /** Role gate first, so a refused role gets 403 whatever the body says (controllers call it before parsing a body). */
    public void requireWriteRole(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }

    // ---- readiness ----------------------------------------------------------------------------------------------------------------
    public Readiness readiness(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Map<String, int[]> cats = new LinkedHashMap<>();   // catalogued, priced, unpriced, zero
            for (Catalogue.Kind k : Catalogue.Kind.values()) cats.put(k.db(), new int[4]);
            List<Gap> gaps = new ArrayList<>();
            int unpriced = 0, zero = 0, total = 0;
            for (PricedItem i : pricing.catalogueWithPrices(ctx.tenantId())) {
                int[] c = cats.get(i.kind());
                c[0]++; total++;
                String reason = i.tariffCode() == null ? "NO_TARIFF_LINKED" : i.standardPriceXaf() == null ? "TARIFF_NOT_FOUND" : i.standardPriceXaf() == 0 ? "ZERO_PRICE" : null;
                if (reason == null) { c[1]++; continue; }
                if (reason.equals("ZERO_PRICE")) { c[3]++; zero++; } else { c[2]++; unpriced++; }
                gaps.add(new Gap(i.kind(), i.code(), i.name(), reason));
            }
            long lines = pricing.unpricedInvoiceLines(ctx.tenantId()).stream().mapToLong(PricingRepository.UnpricedLines::count).sum();
            List<String> badWards = new ArrayList<>();
            for (String w : wards.wardCategories(ctx)) if (!bedPriced(ctx, w)) badWards.add(w);
            var s = pricing.settings(ctx.tenantId());
            boolean truncated = gaps.size() > MAX_GAPS;
            List<CategoryCount> out = cats.entrySet().stream().map(e -> new CategoryCount(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3])).toList();
            boolean ready = total > 0 && unpriced == 0 && lines == 0 && badWards.isEmpty();
            return new Readiness(ready, total, unpriced, zero, lines, badWards, out, truncated ? gaps.subList(0, MAX_GAPS) : gaps, truncated,
                    s.isPresent() && s.get().currencyCode() != null, s.isPresent() && s.get().defaultTaxRateBp() != null);
        });
    }

    /** Same resolution as the nightly bed-day charge: the active bed catalogue item named by the ward category (code or name), then its tariff; else a tariff whose code or name is the category. Price 0 is not priced. */
    private boolean bedPriced(TenantContext ctx, String ward) {
        Optional<TariffPrice> t = Optional.empty();
        var item = catalogue.findActiveByRef(ctx.tenantId(), Catalogue.Kind.BED, ward);
        if (item.isPresent() && item.get().tariffCode() != null) t = tariffs.findTariffByCodeOrName(ctx.tenantId(), item.get().tariffCode());
        if (t.isEmpty()) t = tariffs.findTariffByCodeOrName(ctx.tenantId(), ward);
        return t.isPresent() && t.get().standardPriceXaf() > 0;
    }

    // ---- export -------------------------------------------------------------------------------------------------------------------
    /** The whole price list in the import format: every active catalogue item (blank price columns when unpriced, ready to fill) then the tariffs no item points at. */
    public String exportCsv(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            StringBuilder sb = new StringBuilder(EXPORT_HEADER).append("\r\n");
            for (PricedItem i : pricing.catalogueWithPrices(ctx.tenantId()))
                row(sb, i.kind(), i.code(), i.name(), i.tariffCode(), i.tariffCategory(), i.standardPriceXaf(), i.subsidizedPriceXaf(), i.cnpsCoPayPct(), i.taxExempt(), i.ledgerAccountCode(), i.ledgerAccountName());
            for (var t : pricing.looseTariffs(ctx.tenantId()))
                row(sb, null, null, t.name(), t.tariffCode(), t.category(), t.standardPriceXaf(), t.subsidizedPriceXaf(), t.cnpsCoPayPct(), t.taxExempt(), t.ledgerAccountCode(), t.ledgerAccountName());
            audit.record(ctx, null, "EXPORT_DATA", "pricing", "Exported the price list");
            return sb.toString();
        });
    }

    private static void row(StringBuilder sb, Object... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            if (cells[i] != null) sb.append(csv(cells[i].toString()));
        }
        sb.append("\r\n");
    }

    /** RFC 4180 quoting, plus a leading apostrophe-free neutralisation of spreadsheet formulas (a name starting with = + - @ is quoted and prefixed with a space). */
    static String csv(String v) {
        if (!v.isEmpty() && "=+@".indexOf(v.charAt(0)) >= 0) v = " " + v;
        boolean q = v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        return q ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    // ---- price import -------------------------------------------------------------------------------------------------------------
    /**
     * Upserts the price list from CSV. Columns (header row, any order, case-insensitive): {@code standardPriceXaf} (required) and {@code tariffCode} or {@code code}; optional {@code kind}, {@code name},
     * {@code category}, {@code subsidizedPriceXaf}, {@code cnpsCoPayPercentage}, {@code isTaxExempt}, {@code ledgerAccountCode}, {@code ledgerAccountName}. A row with {@code kind}+{@code code} also LINKS that
     * catalogue item to the tariff. Whole XAF only (no decimals, no thousands separators). Dry run: same decisions, nothing written, bad rows counted with their reason; apply: all or nothing,
     * the first bad row fails the file with its row number. Idempotent: the same file twice changes nothing the second time. Every created/changed tariff and every link is audited, and a price
     * change writes the same tariff_adjustment journal entry as the single-tariff edit.
     */
    public PriceImportResult importPrices(TenantContext ctx, String csv, boolean dryRun) {
        requireRole(ctx, WRITE_ROLES);
        List<List<String>> rows = parse(csv);
        List<String> header = rows.get(0).stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        int cKind = header.indexOf("kind"), cCode = header.indexOf("code"), cTc = header.indexOf("tariffcode"), cName = header.indexOf("name"), cCat = header.indexOf("category"), cPrice = header.indexOf("standardpricexaf"),
                cSub = header.indexOf("subsidizedpricexaf"), cPct = header.indexOf("cnpscopaypercentage"), cEx = header.indexOf("istaxexempt"), cLc = header.indexOf("ledgeraccountcode"), cLn = header.indexOf("ledgeraccountname");
        if (cPrice < 0 || (cTc < 0 && cCode < 0)) throw new RevenueException(Kind.INVALID, "csv header must contain standardPriceXaf and tariffCode (or code)");
        if (rows.size() - 1 > MAX_ROWS) throw new RevenueException(Kind.INVALID, "at most " + MAX_ROWS + " rows per import");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, TariffPrice> simT = new HashMap<>();
            Map<String, Item> simI = new HashMap<>();
            List<Reject> rejects = new ArrayList<>();
            int created = 0, updated = 0, unchanged = 0, linked = 0, rejected = 0, any = 0;
            for (int r = 1; r < rows.size(); r++) {
                List<String> f = rows.get(r);
                if (f.stream().allMatch(String::isBlank)) continue;
                any++;
                final int at = r;
                try {
                    String code = cell(f, cCode), tc = first(cell(f, cTc), code), kindS = cell(f, cKind);
                    if (tc == null) throw bad(at, "tariffCode or code is required");
                    Long price = whole(cell(f, cPrice), "standardPriceXaf", true, at);
                    Long sub = whole(cell(f, cSub), "subsidizedPriceXaf", false, at);
                    Integer pct = null;
                    if (cell(f, cPct) != null) { Long p = whole(cell(f, cPct), "cnpsCoPayPercentage", false, at); if (p > 100) throw bad(at, "cnpsCoPayPercentage must be between 0 and 100"); pct = p.intValue(); }
                    Boolean exempt = null;
                    if (cell(f, cEx) != null) {
                        String b = cell(f, cEx).toLowerCase(Locale.ROOT);
                        if (b.equals("true") || b.equals("1") || b.equals("yes")) exempt = true; else if (b.equals("false") || b.equals("0") || b.equals("no")) exempt = false; else throw bad(at, "isTaxExempt must be true or false");
                    }
                    Item item = null;
                    Catalogue.Kind kind = null;
                    if (kindS != null) {
                        try { kind = Catalogue.Kind.fromDb(kindS); } catch (IllegalArgumentException e) { throw bad(at, "invalid kind"); }
                        if (code == null) throw bad(at, "code is required with kind");
                        String key = kind.db() + "|" + code.toLowerCase(Locale.ROOT);
                        item = simI.containsKey(key) ? simI.get(key) : catalogue.findByCode(ctx.tenantId(), kind, code, !dryRun).orElse(null);
                        if (item == null) throw bad(at, "no catalogue item " + kind.db() + "/" + code + " (load the item names first with the starter template)");
                    }
                    Category cat = null;
                    if (cell(f, cCat) != null) { try { cat = Category.fromDb(cell(f, cCat)); } catch (IllegalArgumentException e) { throw bad(at, "invalid category"); } }
                    String tkey = tc.toLowerCase(Locale.ROOT);
                    TariffPrice cur = simT.containsKey(tkey) ? simT.get(tkey) : tariffs.findTariffByCode(ctx.tenantId(), tc, !dryRun).orElse(null);
                    boolean changed = false;
                    if (cur == null) {
                        if (cat == null && kind != null) cat = defaultCategory(kind);
                        if (cat == null) throw bad(at, "category is required for a new tariff (consultation, laboratory, pharmacy, inpatient_bed, procedure, imaging or package)");
                        String name = first(cell(f, cName), item == null ? null : item.name());
                        if (name == null) throw bad(at, "name is required for a new tariff");
                        final Category fc = cat; final Integer pct0 = pct; final Boolean ex0 = exempt;
                        TariffPrice t = validT(at, () -> new TariffPrice(UUID.randomUUID().toString(), fc, tc, name, price, pct0 == null ? 0 : pct0, sub == null ? price : sub,
                                first(cell(f, cLc), UNMAPPED_CODE), first(cell(f, cLn), UNMAPPED_NAME), Boolean.TRUE.equals(ex0), now, ctx.actorId(), 1));
                        if (!dryRun) {
                            tariffs.insertTariff(ctx.tenantId(), t);
                            events.publish(ctx, null, t.id(), "tariff_price", "revenue_cycle.tariff.created", "{\"tariffId\":\"" + t.id() + "\",\"standardPriceXaf\":" + t.standardPriceXaf() + "}");
                            audit.record(ctx, null, "UPDATE_TARIFF", t.id(), "Bulk import created tariff " + t.tariffCode() + " at " + t.standardPriceXaf() + " XAF");
                        }
                        simT.put(tkey, t);
                        created++; changed = true;
                    } else {
                        if (cat != null && cat != cur.category()) throw bad(at, "category of an existing tariff cannot be changed");
                        final TariffPrice before = cur;
                        final Integer fpct = pct; final Boolean fex = exempt;
                        TariffPrice after = validT(at, () -> before.with(price, fpct, sub, cell(f, cLc), cell(f, cLn), fex, cell(f, cName), now, ctx.actorId()));
                        boolean same = after.standardPriceXaf() == before.standardPriceXaf() && after.subsidizedPriceXaf() == before.subsidizedPriceXaf() && after.cnpsCoPayPct() == before.cnpsCoPayPct()
                                && after.taxExempt() == before.taxExempt() && after.ledgerAccountCode().equals(before.ledgerAccountCode()) && after.ledgerAccountName().equals(before.ledgerAccountName()) && after.name().equals(before.name());
                        if (!same) {
                            if (!dryRun) {
                                if (!tariffs.saveTariff(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "tariff changed concurrently");
                                if (after.standardPriceXaf() != before.standardPriceXaf()) {
                                    var e = Tariffs.priceChange(UUID.randomUUID().toString(), now, voucher(ctx, now), before, after, ctx.actorId());
                                    tariffs.insertEntry(ctx.tenantId(), e);
                                    events.publish(ctx, null, e.id(), "journal_entry", "revenue_cycle.journal.recorded", "{\"entryId\":\"" + e.id() + "\",\"voucher\":\"" + e.voucherNumber() + "\",\"amountXaf\":" + e.amountXaf() + "}");
                                }
                                events.publish(ctx, null, after.id(), "tariff_price", "revenue_cycle.tariff.updated", "{\"tariffId\":\"" + after.id() + "\",\"standardPriceXaf\":" + after.standardPriceXaf() + "}");
                                audit.record(ctx, null, "UPDATE_TARIFF", after.id(), "Bulk import changed tariff " + after.tariffCode() + ": " + before.standardPriceXaf() + " -> " + after.standardPriceXaf() + " XAF");
                            }
                            simT.put(tkey, after);   // a later row of the same file sees this one
                            updated++; changed = true;
                        }
                    }
                    if (item != null && !tc.equalsIgnoreCase(item.tariffCode() == null ? "" : item.tariffCode())) {
                        final Item before = item;
                        Item after = before.with(null, tc, null, now);
                        if (!dryRun) {
                            if (!catalogue.save(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "catalogue changed concurrently");
                            audit.record(ctx, null, "UPDATE_TARIFF", before.id(), "Bulk import linked " + before.kind().db() + " " + before.code() + " to tariff " + tc);
                        }
                        simI.put(before.kind().db() + "|" + before.code().toLowerCase(Locale.ROOT), after);
                        linked++; changed = true;
                    }
                    if (!changed) unchanged++;
                } catch (RevenueException e) {
                    if (!dryRun || e.kind() != Kind.INVALID) throw e;
                    rejected++;
                    if (rejects.size() < CatalogueService.MAX_REJECTS) rejects.add(new Reject(at, e.getMessage().replaceFirst("^row \\d+: ", "")));
                }
            }
            if (any == 0) throw new RevenueException(Kind.INVALID, "nothing to import");
            if (!dryRun) audit.record(ctx, null, "IMPORT_DATA", "pricing", "Imported price list: " + created + " created, " + updated + " updated, " + linked + " linked, " + unchanged + " unchanged");
            return new PriceImportResult(dryRun, created, updated, unchanged, linked, rejected, rejects, rejected > rejects.size());
        });
    }

    private static Category defaultCategory(Catalogue.Kind k) {
        return switch (k) {
            case MEDICATION -> Category.PHARMACY;
            case LAB_TEST -> Category.LABORATORY;
            case IMAGING -> Category.IMAGING;
            case BED -> Category.INPATIENT_BED;
            case PACKAGE -> Category.PACKAGE;
            case SERVICE -> null;   // consultation or procedure: the clinic must say which
        };
    }

    private String voucher(TenantContext ctx, Instant now) {
        var z = now.atZone(ZoneOffset.UTC);
        String month = String.format("%02d", z.getMonthValue());
        long seq = tariffs.nextSequence(ctx.tenantId(), "journal-" + month, z.getYear(), 1);
        return "JRN-" + z.getYear() + "-" + month + "-" + String.format("%03d", seq);
    }

    // ---- starter template ---------------------------------------------------------------------------------------------------------
    /**
     * Loads a CSV of item NAMES (header {@code kind,name[,code]}) into the catalogue with NO price: the items then show as unpriced in {@link #readiness} until the clinic prices them. Without a code one is derived
     * from the name (upper-case letters and digits, hyphens); a derived code that is taken by a different name gets -2, -3, ...; the same file twice changes nothing.
     */
    public StarterResult importStarter(TenantContext ctx, String csv, boolean dryRun) {
        requireRole(ctx, WRITE_ROLES);
        List<List<String>> rows = parse(csv);
        List<String> header = rows.get(0).stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        int cKind = header.indexOf("kind"), cName = header.indexOf("name"), cCode = header.indexOf("code");
        if (cKind < 0 || cName < 0) throw new RevenueException(Kind.INVALID, "csv header must contain kind and name");
        if (header.contains("standardpricexaf") || header.contains("price")) throw new RevenueException(Kind.INVALID, "the starter template carries names only: remove the price column and use the price import");
        if (rows.size() - 1 > MAX_ROWS) throw new RevenueException(Kind.INVALID, "at most " + MAX_ROWS + " rows per import");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, Item> sim = new HashMap<>();
            List<Reject> rejects = new ArrayList<>();
            int created = 0, unchanged = 0, rejected = 0, any = 0;
            for (int r = 1; r < rows.size(); r++) {
                List<String> f = rows.get(r);
                if (f.stream().allMatch(String::isBlank)) continue;
                any++;
                final int at = r;
                try {
                    Catalogue.Kind kind;
                    try { kind = Catalogue.Kind.fromDb(cell(f, cKind) == null ? "" : cell(f, cKind)); } catch (IllegalArgumentException e) { throw bad(at, "invalid kind"); }
                    String name = cell(f, cName);
                    if (name == null) throw bad(at, "name is required");
                    String given = cell(f, cCode);
                    String base = given != null ? given : slug(name);
                    if (base.isEmpty()) throw bad(at, "name has no letters or digits to derive a code from; give a code");
                    String chosen = null;
                    boolean same = false;
                    for (int n = 1; n <= 99 && chosen == null; n++) {
                        String cand = n == 1 ? base : base + "-" + n;
                        String key = kind.db() + "|" + cand.toLowerCase(Locale.ROOT);
                        Item ex = sim.containsKey(key) ? sim.get(key) : catalogue.findByCode(ctx.tenantId(), kind, cand, false).orElse(null);
                        if (ex == null) chosen = cand;
                        else if (ex.name().equalsIgnoreCase(name)) { chosen = cand; same = true; }
                        else if (given != null) throw bad(at, "code " + cand + " is already used by \"" + ex.name() + "\"");
                    }
                    if (chosen == null) throw bad(at, "no free code could be derived; give a code");
                    if (same) { unchanged++; continue; }
                    final String code = chosen;
                    Item i = validI(at, () -> new Item(UUID.randomUUID().toString(), kind, code, name, null, true, ctx.actorId(), now, now, 1));
                    if (!dryRun) catalogue.insert(ctx.tenantId(), i);
                    sim.put(kind.db() + "|" + code.toLowerCase(Locale.ROOT), i);
                    created++;
                } catch (RevenueException e) {
                    if (!dryRun || e.kind() != Kind.INVALID) throw e;
                    rejected++;
                    if (rejects.size() < CatalogueService.MAX_REJECTS) rejects.add(new Reject(at, e.getMessage().replaceFirst("^row \\d+: ", "")));
                }
            }
            if (any == 0) throw new RevenueException(Kind.INVALID, "nothing to import");
            if (!dryRun) audit.record(ctx, null, "IMPORT_DATA", "catalogue", "Starter template: " + created + " unpriced items created, " + unchanged + " unchanged");
            return new StarterResult(dryRun, created, unchanged, rejected, rejects, rejected > rejects.size(), created);
        });
    }

    static String slug(String name) {
        String s = Normalizer.normalize(name.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.length() > 50 ? s.substring(0, 50).replaceAll("-+$", "") : s;
    }

    // ---- settings -----------------------------------------------------------------------------------------------------------------
    public PricingRepository.Settings settings(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> pricing.settings(ctx.tenantId()).orElse(new PricingRepository.Settings(null, null, null, null, null, null, null, 0)));
    }

    /** Full replace (null clears a field). Nothing is defaulted: an unset field stays unset. Audited. */
    public PricingRepository.Settings saveSettings(TenantContext ctx, SettingsInput in) {
        requireRole(ctx, WRITE_ROLES);
        if (in == null) throw new RevenueException(Kind.INVALID, "request body is required");
        String code = blank(in.currencyCode()), sym = blank(in.currencySymbol()), label = blank(in.taxLabel());
        if (code != null && !code.matches("^[A-Za-z]{3,8}$")) throw new RevenueException(Kind.INVALID, "currencyCode must be 3-8 letters");
        if (sym != null && sym.length() > 8) throw new RevenueException(Kind.INVALID, "currencySymbol is too long");
        if (label != null && label.length() > 40) throw new RevenueException(Kind.INVALID, "taxLabel is too long");
        if (in.currencyDecimals() != null && (in.currencyDecimals() < 0 || in.currencyDecimals() > 4)) throw new RevenueException(Kind.INVALID, "currencyDecimals must be 0-4");
        if (in.defaultTaxRateBp() != null && (in.defaultTaxRateBp() < 0 || in.defaultTaxRateBp() > 10000)) throw new RevenueException(Kind.INVALID, "defaultTaxRateBp must be 0-10000 (basis points)");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            pricing.saveSettings(ctx.tenantId(), new PricingRepository.Settings(code == null ? null : code.toUpperCase(Locale.ROOT), sym, in.currencyDecimals(), label, in.defaultTaxRateBp(), null, null, 0), now, ctx.actorId());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "pricing-settings", "Pricing settings: currency " + code + ", tax rate " + in.defaultTaxRateBp() + " bp");
            return pricing.settings(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private static List<List<String>> parse(String csv) {
        if (csv == null || csv.isBlank()) throw new RevenueException(Kind.INVALID, "provide csv");
        try {
            List<List<String>> rows = CatalogueCsv.rows(csv);
            if (rows.isEmpty()) throw new RevenueException(Kind.INVALID, "empty csv");
            return rows;
        } catch (IllegalArgumentException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
    }

    private static String cell(List<String> f, int i) {
        if (i < 0 || i >= f.size()) return null;
        String v = f.get(i).trim();
        return v.isEmpty() ? null : v;
    }

    private static String first(String a, String b) { return a != null ? a : b; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static RevenueException bad(int row, String why) { return new RevenueException(Kind.INVALID, "row " + row + ": " + why); }

    private static Long whole(String v, String what, boolean required, int row) {
        if (v == null) { if (required) throw bad(row, what + " is required"); return null; }
        if (!v.matches("^[0-9]{1,13}$")) throw bad(row, what + " must be a whole number of XAF (digits only: no decimals, spaces, separators or sign)");
        return Long.parseLong(v);
    }

    private static <T> T validT(int row, java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (Tariffs.TariffValidationException e) { throw bad(row, e.getMessage()); }
    }

    private static <T> T validI(int row, java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (Catalogue.CatalogueValidationException e) { throw bad(row, e.getMessage()); }
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
