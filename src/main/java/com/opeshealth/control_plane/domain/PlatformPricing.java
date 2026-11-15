package com.opeshealth.control_plane.domain;

import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

/**
 * Pure rules of the platform price catalogue (D850-D869). NO price, rate, discount or tax is defined here: every amount comes from rows the platform owner entered
 * (catalogue or per-tenant override). An item without a usable price is UNPRICED: it is listed, flagged and left out of the totals, never defaulted to a number.
 * Whole minor-unit-free integer math only (long), no floats.
 */
public final class PlatformPricing {
    private PlatformPricing() {}

    public static final List<String> KINDS = List.of("plan", "module", "addon", "storage", "data", "api_metering", "support", "licence", "research_licence", "messaging", "discount", "tax");
    /** Kinds a tenant can be assigned (a tenant never "uses" the tax itself; the plan fee lives on the subscription). */
    public static final List<String> USE_KINDS = List.of("module", "addon", "storage", "data", "support", "licence", "research_licence", "messaging", "discount");
    public static final List<String> UNITS = List.of("per_month", "per_year", "once", "per_unit", "per_1000", "percent_bp");
    /** The one tax item (a tenant override can exempt or change it). */
    public static final String TAX_CODE = "platform_tax";
    private static final Pattern CODE = Pattern.compile("^[a-z0-9][a-z0-9_.:-]{0,59}$");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

    /** One version of a price. {@code tenantId} is null for the catalogue, the tenant id for a per-tenant override. */
    public record Price(String tenantId, String kind, String code, String unit, long amount, String currency, LocalDate effectiveFrom, boolean active, String note) {
        public String key() { return kind + "/" + code; }

        /** Same content (idempotent import compares everything but the note). */
        public boolean sameValueAs(Price o) {
            return kind.equals(o.kind) && code.equals(o.code) && unit.equals(o.unit) && amount == o.amount && currency.equals(o.currency) && active == o.active
                    && java.util.Objects.equals(tenantId, o.tenantId) && effectiveFrom.equals(o.effectiveFrom);
        }
    }

    /** Validates and normalises one price version; throws {@link ControlPlaneValidationException} with a plain-words reason. */
    public static Price price(String tenantId, String kind, String code, String unit, Long amount, String currency, LocalDate effectiveFrom, Boolean active, String note) {
        String k = kind == null ? "" : kind.trim().toLowerCase();
        if (!KINDS.contains(k)) throw new ControlPlaneValidationException("kind must be one of: " + String.join(", ", KINDS));
        String c = code == null ? "" : code.trim().toLowerCase();
        if (!CODE.matcher(c).matches()) throw new ControlPlaneValidationException("code must be 1-60 characters: lower-case letters, digits, . _ : -");
        String u = unit == null ? "" : unit.trim().toLowerCase();
        if (!UNITS.contains(u)) throw new ControlPlaneValidationException("unit must be one of: " + String.join(", ", UNITS));
        boolean pct = k.equals("discount") || k.equals("tax");
        if (pct != u.equals("percent_bp")) throw new ControlPlaneValidationException(pct ? "discount and tax prices use the unit percent_bp (basis points, 100 = 1 %)" : "unit percent_bp is only for discount and tax");
        if (amount == null) throw new ControlPlaneValidationException("amount is required (an item with no price is left unpriced, not defaulted)");
        if (amount < 0) throw new ControlPlaneValidationException("amount must not be negative");
        if (u.equals("percent_bp") && amount > 10_000) throw new ControlPlaneValidationException("a percentage in basis points must be 0-10000");
        String cur = currency == null ? "" : currency.trim().toUpperCase();
        if (!CURRENCY.matcher(cur).matches()) throw new ControlPlaneValidationException("currency must be a 3-letter code (e.g. XAF); it is never defaulted");
        if (effectiveFrom == null) throw new ControlPlaneValidationException("effectiveFrom (yyyy-MM-dd) is required");
        String n = note == null || note.isBlank() ? null : note.trim();
        if (n != null && n.length() > 300) throw new ControlPlaneValidationException("note must be at most 300 characters");
        String t = tenantId == null || tenantId.isBlank() ? null : tenantId.trim();
        if (t != null && n == null) throw new ControlPlaneValidationException("a per-tenant override needs a note giving the reason");
        return new Price(t, k, c, u, amount, cur, effectiveFrom, active == null || active, n);
    }

    /** The version of (kind, code) in force on {@code on}: the latest {@code effectiveFrom <= on}. Empty when none has started yet. */
    public static Optional<Price> effective(List<Price> versions, String kind, String code, LocalDate on) {
        Price best = null;
        for (Price p : versions) {
            if (!p.kind().equals(kind) || !p.code().equals(code) || p.effectiveFrom().isAfter(on)) continue;
            if (best == null || p.effectiveFrom().isAfter(best.effectiveFrom())) best = p;
        }
        return Optional.ofNullable(best);
    }

    public enum Source { OVERRIDE, CATALOGUE, NONE }

    /** The outcome of looking a price up. {@code price} is null exactly when the item is unpriced; {@code reason} then says why. */
    public record Resolved(Price price, Source source, String reason) {
        public boolean priced() { return price != null; }
    }

    /**
     * A tenant's own active override beats the catalogue. A withdrawn override (active = false) hands the item back to the catalogue. A withdrawn catalogue item is
     * WITHDRAWN (unpriced), no catalogue row at all is NO_PRICE.
     */
    public static Resolved resolve(List<Price> catalogue, List<Price> tenantOverrides, String kind, String code, LocalDate on) {
        Optional<Price> o = effective(tenantOverrides, kind, code, on);
        if (o.isPresent() && o.get().active()) return new Resolved(o.get(), Source.OVERRIDE, null);
        Optional<Price> c = effective(catalogue, kind, code, on);
        if (c.isEmpty()) return new Resolved(null, Source.NONE, "NO_PRICE");
        if (!c.get().active()) return new Resolved(null, Source.NONE, "WITHDRAWN");
        return new Resolved(c.get(), Source.CATALOGUE, null);
    }

    /** One thing a tenant is using. {@code quantity} is a count of months-independent units (GB, messages, API calls ...) or 1 for a flat item. */
    public record Use(String kind, String code, long quantity, LocalDate since) {}

    /** One invoice line. {@code amount} is null when unpriced (flagged); a discount line carries a negative amount. */
    public record Line(String kind, String code, String unit, long quantity, Long unitAmount, String currency, String source, Long amount, boolean unpriced, String reason) {}

    /** Charges beyond the plan fee for one billing period. All amounts in {@code currency}. */
    public record Charges(String currency, List<Line> lines, long chargesXaf, long cycleDiscountXaf, long extraDiscountXaf, long taxableXaf, Integer taxBp, boolean taxConfigured, long taxXaf,
                          long totalDueXaf, List<String> unpriced, boolean complete) {}

    /** Currency of the invoice. The plan fee is held in XAF; a line in another currency cannot be added to it and is flagged. */
    public static final String INVOICE_CURRENCY = "XAF";

    private static Line priced(Use u, Resolved r, long amount) {
        return new Line(u.kind(), u.code(), r.price().unit(), u.quantity(), r.price().amount(), r.price().currency(), r.source().name().toLowerCase(), amount, false, null);
    }

    private static Line unpriced(Use u, String reason) { return new Line(u.kind(), u.code(), null, u.quantity(), null, null, "none", null, true, reason); }

    /** Amount of one line for a period of {@code months}; {@code periodStart..periodEnd} (end exclusive) decide whether a one-off charge falls in the period. */
    static long amountOf(Price p, long quantity, int months, Use u, LocalDate periodStart, LocalDate periodEnd) {
        return switch (p.unit()) {
            case "per_month" -> Math.multiplyExact(Math.multiplyExact(p.amount(), quantity), (long) months);
            case "per_year" -> Math.multiplyExact(Math.multiplyExact(p.amount(), quantity), (long) months) / 12L;
            case "once" -> !u.since().isBefore(periodStart) && u.since().isBefore(periodEnd) ? Math.multiplyExact(p.amount(), quantity) : 0L;
            case "per_unit" -> Math.multiplyExact(p.amount(), quantity);
            case "per_1000" -> Math.multiplyExact(p.amount(), quantity) / 1000L;
            default -> throw new ControlPlaneValidationException("unit " + p.unit() + " is not a chargeable unit");
        };
    }

    /**
     * Prices every use with {@code lookup} (kind, code -> Resolved), then applies, in this order: the cycle discount percentage to the recurring lines (per_month, per_year),
     * the tenant's assigned discount items (basis points, on the plan amount due plus charges), and the platform tax (basis points, on the taxable amount). Discounts and tax
     * round DOWN to a whole unit. An unpriced use, a discount with no price, or a line in a currency other than the invoice currency is flagged and left out; the preview is then
     * {@code complete = false}. {@code planAmountDue} is the already discounted plan amount.
     */
    public static Charges assemble(long planAmountDue, int cycleDiscountPct, int months, LocalDate periodStart, LocalDate periodEnd, List<Use> uses, BiFunction<String, String, Resolved> lookup) {
        List<Line> lines = new ArrayList<>();
        List<String> flagged = new ArrayList<>();
        long charges = 0, recurring = 0;
        List<Use> discounts = new ArrayList<>();
        for (Use u : uses) {
            if (u.quantity() <= 0) continue;
            if (u.kind().equals("discount")) { discounts.add(u); continue; }
            Resolved r = lookup.apply(u.kind(), u.code());
            if (!r.priced()) { lines.add(unpriced(u, r.reason())); flagged.add(u.kind() + "/" + u.code()); continue; }
            if (!r.price().currency().equals(INVOICE_CURRENCY)) { lines.add(unpriced(u, "CURRENCY_MISMATCH")); flagged.add(u.kind() + "/" + u.code()); continue; }
            long a = amountOf(r.price(), u.quantity(), months, u, periodStart, periodEnd);
            lines.add(priced(u, r, a));
            charges = Math.addExact(charges, a);
            if (r.price().unit().equals("per_month") || r.price().unit().equals("per_year")) recurring = Math.addExact(recurring, a);
        }
        long cycleDiscount = Math.multiplyExact(recurring, (long) cycleDiscountPct) / 100L;
        long net = planAmountDue + charges - cycleDiscount;
        long extra = 0;
        for (Use u : discounts) {
            Resolved r = lookup.apply("discount", u.code());
            if (!r.priced()) { lines.add(unpriced(u, r.reason())); flagged.add("discount/" + u.code()); continue; }
            long d = Math.multiplyExact(net, r.price().amount()) / 10_000L;
            extra = Math.addExact(extra, d);
            lines.add(new Line("discount", u.code(), r.price().unit(), u.quantity(), r.price().amount(), r.price().currency(), r.source().name().toLowerCase(), -d, false, null));
        }
        extra = Math.min(extra, net);
        long taxable = net - extra;
        Resolved t = lookup.apply("tax", TAX_CODE);
        Integer bp = t.priced() ? (int) t.price().amount() : null;
        long tax = bp == null ? 0 : Math.multiplyExact(taxable, (long) bp) / 10_000L;
        return new Charges(INVOICE_CURRENCY, List.copyOf(lines), charges, cycleDiscount, extra, taxable, bp, bp != null, tax, taxable + tax, List.copyOf(flagged), flagged.isEmpty());
    }
}
