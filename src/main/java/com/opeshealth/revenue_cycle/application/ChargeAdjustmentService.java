package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * C-14 (mobile wave W5): the two billing operations the pharmacy confirm/undo flow needs, as the PUBLIC application API of this module.
 * <ul>
 * <li>{@link #quote}: the clinic tariff unit price an automatic charge for these refs WOULD use (the same resolution as {@link ChargePostingService}); empty = unpriced (never guessed).</li>
 * <li>{@link #reverse}: reverses ONE automatic charge line, keyed by its source key, inside the caller's transaction. Invoice lines are insert-only, so the reversal is an append-only
 * {@code charge_reversal} row plus an invoice adjustment (discount += amount; total and balance -= amount). Only an invoice that can still change (draft, unpaid, partial) and still owes at least the
 * amount is adjusted; otherwise VERSION_CONFLICT (a paid invoice is corrected by a credit note). Idempotent on the reversal key; a charge is reversed at most once. Audited, outboxed.</li>
 * </ul>
 * Roles: the dispensing hand-off roles of {@link ChargePostingService#POST_ROLES}; there is no HTTP route of its own.
 */
public class ChargeAdjustmentService {
    public static final Set<String> ROLES = ChargePostingService.ADJUST_ROLES;

    public record Reversed(String invoiceId, long amount, boolean replay) {}

    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final TariffRepository tariffs;
    private final CatalogueRepository catalogue;
    private final RevenueEvents events;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ChargeAdjustmentService(TenantScopedTransactions tx, JdbcTemplate jdbc, TariffRepository tariffs, CatalogueRepository catalogue, RevenueEvents events, Clock clock) {
        this.tx = tx; this.jdbc = jdbc; this.tariffs = tariffs; this.catalogue = catalogue; this.events = events; this.clock = clock;
    }

    public ChargeAdjustmentService withAudit(AuditRecorder a) { this.audit = Objects.requireNonNull(a, "audit"); return this; }

    /** Medication unit price from the clinic tariff (catalogue item first, then tariff code or name); empty when the clinic configured none. */
    public Optional<Long> quoteMedication(TenantContext ctx, List<String> refs) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            List<String> rs = refs == null ? List.of() : refs.stream().filter(Objects::nonNull).toList();
            for (String ref : rs) {
                var item = catalogue.findActiveByRef(ctx.tenantId(), Catalogue.Kind.MEDICATION, ref);
                if (item.isPresent() && item.get().tariffCode() != null) {
                    var t = tariffs.findTariffByCodeOrName(ctx.tenantId(), item.get().tariffCode());
                    if (t.isPresent()) return Optional.of(t.get().standardPriceXaf());
                }
            }
            for (String ref : rs) {
                var t = tariffs.findTariffByCodeOrName(ctx.tenantId(), ref);
                if (t.isPresent()) return Optional.of(t.get().standardPriceXaf());
            }
            return Optional.<Long>empty();
        });
    }

    public Reversed reverse(TenantContext ctx, String sourceKey, String reversalKey, String reason) {
        requireRole(ctx);
        if (sourceKey == null || sourceKey.isBlank() || reversalKey == null || reversalKey.isBlank()) throw new RevenueException(Kind.INVALID, "a reversal needs the charge source key and its own key");
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) throw new RevenueException(Kind.INVALID, "a reversal needs a reason (500 characters at most)");
        return tx.execute(ctx, () -> {
            var prior = jdbc.query("select invoice_id, amount, source_key from revenue_cycle.charge_reversal where tenant_id = ? and reversal_key = ?",
                    (rs, i) -> new String[] {rs.getString(1), String.valueOf(rs.getLong(2)), rs.getString(3)}, ctx.tenantId(), reversalKey);
            if (!prior.isEmpty()) {
                if (!prior.get(0)[2].equals(sourceKey)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "reversal key reused for another charge");
                return new Reversed(prior.get(0)[0], Long.parseLong(prior.get(0)[1]), true);
            }
            var posting = jdbc.query("select invoice_id, line_position, facility_id from revenue_cycle.charge_posting where tenant_id = ? and source_key = ?",
                    (rs, i) -> new Object[] {rs.getString(1), rs.getInt(2), rs.getString(3)}, ctx.tenantId(), sourceKey);
            if (posting.isEmpty()) throw new RevenueException(Kind.NOT_FOUND, "no charge was posted for this dispensing");
            String invoiceId = (String) posting.get(0)[0];
            int position = (Integer) posting.get(0)[1];
            String facility = (String) posting.get(0)[2];
            if (facility != null && !ctx.canAccessFacility(facility)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Integer already = jdbc.queryForObject("select count(*) from revenue_cycle.charge_reversal where tenant_id = ? and source_key = ?", Integer.class, ctx.tenantId(), sourceKey);
            if (already != null && already > 0) throw new RevenueException(Kind.VERSION_CONFLICT, "this charge was already reversed");
            var inv = jdbc.query("select status, balance_due, version from revenue_cycle.invoice where tenant_id = ? and id = ? for update",
                    (rs, i) -> new Object[] {rs.getString(1), rs.getLong(2), rs.getLong(3)}, ctx.tenantId(), invoiceId);
            if (inv.isEmpty()) throw new RevenueException(Kind.NOT_FOUND, "invoice not found");
            String status = (String) inv.get(0)[0];
            long balance = (Long) inv.get(0)[1];
            Long amount = jdbc.queryForObject("select total from revenue_cycle.invoice_line where tenant_id = ? and invoice_id = ? and position = ?", Long.class, ctx.tenantId(), invoiceId, position);
            long amt = amount == null ? 0 : amount;
            if (amt > 0) {
                if (!Set.of("draft", "unpaid", "partial").contains(status)) throw new RevenueException(Kind.VERSION_CONFLICT, "the invoice is " + status + "; correct it with a credit note");
                if (balance < amt) throw new RevenueException(Kind.VERSION_CONFLICT, "the invoice balance no longer covers this charge; correct it with a credit note");
                if (jdbc.update("update revenue_cycle.invoice set discount = discount + ?, total_amount = total_amount - ?, balance_due = balance_due - ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                        amt, amt, amt, ctx.tenantId(), invoiceId, inv.get(0)[2]) != 1) throw new RevenueException(Kind.VERSION_CONFLICT, "invoice changed concurrently");
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            jdbc.update("insert into revenue_cycle.charge_reversal (tenant_id, reversal_key, source_key, facility_id, invoice_id, line_position, amount, reason, actor, reversed_at) values (?,?,?,?,?,?,?,?,?,?)",
                    ctx.tenantId(), reversalKey, sourceKey, facility, invoiceId, position, amt, reason.trim(), ctx.actorId(), Timestamp.from(now));
            audit.record(ctx, facility, "CREATE_INVOICE", invoiceId, "Charge line " + position + " reversed (" + amt + " XAF): " + reason.trim());
            events.publish(ctx, facility, invoiceId, "invoice", "revenue_cycle.charge.reversed", "{\"invoiceId\":\"" + invoiceId + "\",\"position\":" + position + ",\"amount\":" + amt + "}");
            return new Reversed(invoiceId, amt, false);
        });
    }

    private static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
