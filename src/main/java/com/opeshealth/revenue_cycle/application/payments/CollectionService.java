package com.opeshealth.revenue_cycle.application.payments;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.application.RevenueRepository;
import com.opeshealth.revenue_cycle.domain.Billing.Invoice;
import com.opeshealth.revenue_cycle.domain.Billing.Method;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Mobile-money collections through a {@link PaymentProvider}. Lifecycle: {@code pending} (provider accepted the request) -> {@code successful} | {@code failed} | {@code expired};
 * {@code review} when the provider confirmed but the amount could not be applied to the invoice (money received, human decision needed).
 *
 * NEVER fake success: a collection becomes successful only when {@link PaymentProvider#status} (server-to-server) answers SUCCESSFUL with the provider's own transaction id.
 * Only then is an ordinary {@code revenue_cycle.payment} recorded through {@link BillingService#recordPayment} (same invoice/shift/audit/money rules, reference = provider transaction id so the
 * existing unique-reference index blocks a double posting) and reconciled by {@code payment_reconciliation} (statement reference = the provider transaction). The database also refuses
 * 'successful' without payment and provider transaction id. The provider HTTP calls run OUTSIDE database transactions.
 */
public class CollectionService {
    public static final Set<String> ROLES = Set.of("admin", "cashier", "pharmacy_assistant");   // feat/rbac-tightening: + pharmacy_assistant, for a pharmacy sale only (BillingService.requirePharmacySale)
    public static final String SYSTEM_ACTOR = "system:payment-provider";

    public record Collection(String id, String facilityId, String invoiceId, String provider, long amount, String currency, String payerMasked, String status, String providerTransactionId,
                             String failureReason, String paymentId, String paymentUrl, String requestedBy, Instant requestedAt, Instant updatedAt) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final RevenueRepository repo;
    private final BillingService billing;
    private final Map<String, PaymentProvider> providers;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final String currency;
    private final BiFunction<String, String, String> callbackUrl;

    public CollectionService(TenantScopedTransactions tx, JdbcTemplate jdbc, RevenueRepository repo, BillingService billing, Map<String, PaymentProvider> providersByName, IdempotencyKeys idempotency, Clock clock,
                             String currency, BiFunction<String, String, String> callbackUrlFactory) {
        this.tx = tx; this.jdbc = jdbc; this.repo = repo; this.billing = billing; this.providers = Map.copyOf(providersByName); this.idempotency = idempotency; this.clock = clock; this.currency = currency; this.callbackUrl = callbackUrlFactory;
    }

    public CollectionService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /**
     * S-07: portal mobile-money quotas, enforced in the database (hold across instances): collections started per patient ACCOUNT and per payer PHONE in
     * a rolling 24 hours. Operational defaults (not clinical values), configurable: opes.payments.portal.per-account-per-day / per-phone-per-day.
     */
    public record PortalQuotas(int perAccountPerDay, int perPhonePerDay) {
        public static final PortalQuotas DEFAULT = new PortalQuotas(10, 5);
        public PortalQuotas { if (perAccountPerDay < 1 || perPhonePerDay < 1) throw new IllegalArgumentException("quotas must be >= 1"); }
    }

    private PortalQuotas quotas = PortalQuotas.DEFAULT;
    private com.opeshealth.platform.application.ratelimit.RateLimiter portalBurst;

    public CollectionService withPortalQuotas(PortalQuotas q) { this.quotas = java.util.Objects.requireNonNull(q); return this; }
    /** S-07: short-window burst limit per patient account (in memory, per instance), checked right after the role check. */
    public CollectionService withPortalBurstLimiter(com.opeshealth.platform.application.ratelimit.RateLimiter l) { this.portalBurst = l; return this; }

    /** Hash of the national significant number (trailing 9 digits), so +237 / 00237 / national forms of one phone share one quota. */
    static String payerHash(String tenantId, String msisdn) {
        String d = msisdn.replaceAll("[^0-9]", "");
        return IdempotencyKeys.sha256("payer|" + tenantId + "|" + (d.length() > 9 ? d.substring(d.length() - 9) : d));
    }

    /** Digits only; numbers are compared on their trailing 9 digits (national significant number) so +237/00237/national forms match. */
    static boolean samePhone(String a, String b) {
        if (a == null || b == null) return false;
        String x = a.replaceAll("[^0-9]", ""), y = b.replaceAll("[^0-9]", "");
        if (x.length() < 8 || y.length() < 8) return false;
        int n = Math.min(9, Math.min(x.length(), y.length()));
        return x.substring(x.length() - n).equals(y.substring(y.length() - n));
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** Starts a collection. Returns it 'pending' (or 'failed' when the provider rejected it); success is never reported here. */
    public Collection request(TenantContext ctx, String invoiceId, long amount, String providerName, String payerMsisdn, String key) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        return start(ctx, invoiceId, amount, providerName, payerMsisdn, key, () -> {}, false, inv -> {
            if (!ctx.canAccessFacility(inv.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            BillingService.requirePharmacySale(ctx, inv);
        });
    }

    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    /**
     * Patient portal: the caller pays one of its OWN linked patient's invoices by mobile money (role patient; the portal link is checked inside the transaction and
     * the invoice must belong to that patient, otherwise 404). Same pending-until-provider-confirms rules as the cashier path.
     */
    public Collection requestForPatient(TenantContext ctx, String patientId, String invoiceId, long amount, String providerName, String payerMsisdn, String key,
                                        com.opeshealth.revenue_cycle.application.PortalLinks links) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (portalBurst != null) portalBurst.acquireOrThrow(ctx.tenantId() + "|" + ctx.actorId());
        java.util.function.Consumer<String> ownInvoice = invId -> {
            Invoice inv = repo.findInvoice(ctx.tenantId(), invId, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "invoice not found"));
            if (!inv.patientId().equals(patientId)) throw new RevenueException(Kind.NOT_FOUND, "invoice not found");
        };
        return start(ctx, invoiceId, amount, providerName, payerMsisdn, key, () -> {
            links.requireLinked(ctx, patientId);
            ownInvoice.accept(invoiceId);
            // S-07: no OTP provider exists, so the payer must be the patient's registered phone (no USSD prompts to arbitrary numbers)
            String registered = links.registeredPhone(ctx, patientId).orElse(null);
            if (!samePhone(registered, payerMsisdn)) throw new RevenueException(Kind.INVALID, "payerPhone must be the patient's registered phone number");
        }, true, inv -> {
            if (!inv.patientId().equals(patientId)) throw new RevenueException(Kind.NOT_FOUND, "invoice not found");
        });
    }

    /** Patient portal: status of one of the caller's OWN collections (the collection must be for that invoice, the invoice the linked patient's), else 404. */
    public Collection getForPatient(TenantContext ctx, String patientId, String invoiceId, String id, com.opeshealth.revenue_cycle.application.PortalLinks links) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        Collection c = tx.execute(ctx, () -> {
            links.requireLinked(ctx, patientId);
            Invoice inv = repo.findInvoice(ctx.tenantId(), invoiceId, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "collection not found"));
            Collection x = find(ctx.tenantId(), id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "collection not found"));
            if (!inv.patientId().equals(patientId) || !x.invoiceId().equals(invoiceId)) throw new RevenueException(Kind.NOT_FOUND, "collection not found");
            return x;
        });
        // S-06: a pending collection is resolved by asking the provider (authoritative), so the one-pending-per-invoice rule cannot block the patient forever
        if (!c.status().equals("pending")) return c;
        try { return settle(ctx, c); }
        catch (CollectionUnavailable | RevenueException e) { return c; }
    }

    private Collection start(TenantContext ctx, String invoiceId, long amount, String providerName, String payerMsisdn, String key, Runnable firstInTx,
                             boolean portal, java.util.function.Consumer<Invoice> invoiceGuard) {
        if (key == null || key.isBlank()) throw new RevenueException(Kind.INVALID, "Idempotency-Key header is required");
        PaymentProvider provider = providers.get(providerName);
        if (provider == null) throw new RevenueException(Kind.INVALID, "no adapter is configured for provider " + providerName);
        if (amount <= 0) throw new RevenueException(Kind.INVALID, "amount must be positive");
        if (payerMsisdn == null || !payerMsisdn.matches("\\+?[0-9]{8,15}")) throw new RevenueException(Kind.INVALID, "payer phone must be 8-15 digits");
        String msisdn = payerMsisdn.startsWith("+") ? payerMsisdn.substring(1) : payerMsisdn;
        String hash = IdempotencyKeys.sha256("collection|" + invoiceId + "|" + amount + "|" + providerName + "|" + msisdn);
        String id = UUID.randomUUID().toString();
        Collection pending = tx.execute(ctx, () -> {
            firstInTx.run();
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Collection c = find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                // staff: facility re-check; portal: firstInTx already proved the link and that this invoice (part of the hash) is the patient's own
                if (!portal && !ctx.canAccessFacility(c.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return c;
            }
            Invoice inv = repo.findInvoice(ctx.tenantId(), invoiceId, false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "invoice not found"));
            invoiceGuard.accept(inv);
            if (amount > inv.balanceDue()) throw new RevenueException(Kind.INVALID, "amount exceeds the balance due");
            String payer = payerHash(ctx.tenantId(), msisdn);
            // S-06: serialise starts per invoice, then allow ONE pending collection per invoice; with at most one pending and amount <= balance due, the pending total never exceeds the balance
            jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))", "collection|" + ctx.tenantId() + "|" + invoiceId);
            var pendings = jdbc.query("select id, amount, requested_by, payer_hash, provider from revenue_cycle.payment_collection where tenant_id = ? and invoice_id = ? and status = 'pending' order by requested_at",
                    (rs, i) -> new String[] {rs.getString(1), Long.toString(rs.getLong(2)), rs.getString(3), rs.getString(4), rs.getString(5)}, ctx.tenantId(), invoiceId);
            if (!pendings.isEmpty()) {
                String[] p = pendings.get(0);
                // the same payer retrying the same payment with a lost key gets the SAME pending collection (no second USSD prompt)
                if (ctx.actorId().equals(p[2]) && payer.equals(p[3]) && Long.toString(amount).equals(p[1]) && providerName.equals(p[4])) {
                    idempotency.remember(ctx.tenantId(), key, hash, p[0]);
                    return find(ctx.tenantId(), p[0]).orElseThrow();
                }
                throw new RevenueException(Kind.STATE_CONFLICT, "a mobile-money payment is already pending for this invoice; wait for it to complete");
            }
            Instant at = now();
            if (portal) {
                Timestamp since = Timestamp.from(at.minus(1, ChronoUnit.DAYS));
                Long byAccount = jdbc.queryForObject("select count(*) from revenue_cycle.payment_collection where tenant_id = ? and requested_by = ? and requested_at > ?", Long.class, ctx.tenantId(), ctx.actorId(), since);
                if (byAccount != null && byAccount >= quotas.perAccountPerDay()) throw new com.opeshealth.platform.application.ratelimit.RateLimitedException("mobile_money_account", retryAfter(ctx.tenantId(), "requested_by", ctx.actorId(), quotas.perAccountPerDay(), at));
                Long byPhone = jdbc.queryForObject("select count(*) from revenue_cycle.payment_collection where tenant_id = ? and payer_hash = ? and requested_at > ?", Long.class, ctx.tenantId(), payer, since);
                if (byPhone != null && byPhone >= quotas.perPhonePerDay()) throw new com.opeshealth.platform.application.ratelimit.RateLimitedException("mobile_money_phone", retryAfter(ctx.tenantId(), "payer_hash", payer, quotas.perPhonePerDay(), at));
            }
            jdbc.update("insert into revenue_cycle.payment_collection (tenant_id, id, facility_id, invoice_id, provider, amount, currency, payer_masked, status, requested_by, requested_at, updated_at, payer_hash) values (?,?,?,?,?,?,?,?,'pending',?,?,?,?)",
                    ctx.tenantId(), id, inv.facilityId(), invoiceId, providerName, amount, currency, com.opeshealth.revenue_cycle.domain.Gateways.maskPhone(msisdn), ctx.actorId(), Timestamp.from(at), Timestamp.from(at), payer);
            idempotency.remember(ctx.tenantId(), key, hash, id);
            audit.record(ctx, inv.facilityId(), "RECORD_PAYMENT", id, "Requested " + amount + " " + currency + " " + providerName + " collection " + id + " for invoice " + invoiceId + " (pending provider confirmation)");
            return find(ctx.tenantId(), id).orElseThrow();
        });
        if (!pending.id().equals(id)) return pending;   // idempotent replay
        try {
            var init = provider.requestToPay(new PaymentProvider.CollectionRequest(id, "INV-" + invoiceId, amount, currency, msisdn, "Hospital bill", "Invoice " + invoiceId, callbackUrl.apply(ctx.tenantId(), id)));
            tx.execute(ctx, () -> jdbc.update("update revenue_cycle.payment_collection set provider_token = ?, notif_token_hash = ?, payment_url = ?, updated_at = ? where tenant_id = ? and id = ?",
                    init.providerToken(), init.notifToken() == null ? null : com.opeshealth.platform.application.WebhookSignatures.sha256Hex(init.notifToken()), init.redirectUrl(), Timestamp.from(now()), ctx.tenantId(), id));
        } catch (PaymentProvider.ProviderRejected e) {
            tx.execute(ctx, () -> jdbc.update("update revenue_cycle.payment_collection set status = 'failed', failure_reason = ?, updated_at = ? where tenant_id = ? and id = ? and status = 'pending'", cut(e.getMessage()), Timestamp.from(now()), ctx.tenantId(), id));
        } catch (PaymentProvider.ProviderUnavailable e) {
            throw new CollectionUnavailable(id);   // stays 'pending': a later refresh asks the provider what happened to this reference
        }
        return tx.execute(ctx, () -> find(ctx.tenantId(), id).orElseThrow());
    }

    /** Seconds until the oldest of the last {@code quota} requests leaves the 24-hour window. {@code column} is a constant chosen by this class. */
    private long retryAfter(String tenantId, String column, String value, int quota, Instant now) {
        var at = jdbc.queryForList("select requested_at from revenue_cycle.payment_collection where tenant_id = ? and " + column + " = ? and requested_at > ? order by requested_at desc offset ? limit 1",
                Timestamp.class, tenantId, value, Timestamp.from(now.minus(1, ChronoUnit.DAYS)), quota - 1);
        if (at.isEmpty()) return 60;
        return Math.max(1, java.time.Duration.between(now, at.get(0).toInstant().plus(1, ChronoUnit.DAYS)).getSeconds());
    }

    /** Raised when the provider could not be reached; the collection {@code id} exists and remains pending. */
    public static class CollectionUnavailable extends RuntimeException {
        private final String collectionId;
        public CollectionUnavailable(String id) { super("payment provider unavailable; collection " + id + " remains pending"); this.collectionId = id; }
        public String collectionId() { return collectionId; }
    }

    public Collection get(TenantContext ctx, String id) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        return tx.execute(ctx, () -> {
            Collection c = find(ctx.tenantId(), id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "collection not found"));
            if (!ctx.canAccessFacility(c.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (BillingService.pharmacyDeskOnly(ctx)) BillingService.requirePharmacySale(ctx, repo.findInvoice(ctx.tenantId(), c.invoiceId(), false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "collection not found")));
            return c;
        });
    }

    /** Asks the provider (authoritative) and settles. Used by the user-facing refresh and by the verified callback (which passes {@link #systemContext}). */
    public Collection refresh(TenantContext ctx, String id) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        Collection c = get(ctx, id);
        return settle(ctx, c);
    }

    /** The verified callback may name only a collection of the tenant in its URL; the provider is then asked, the callback body decides nothing. */
    public Collection onVerifiedCallback(String tenantId, String id) {
        TenantContext sys = systemContext(tenantId);
        return settle(sys, get(sys, id));
    }

    public Optional<String> notifTokenHash(String tenantId, String id) {
        return tx.execute(systemContext(tenantId), () -> jdbc.queryForList("select notif_token_hash from revenue_cycle.payment_collection where tenant_id = ? and id = ? and notif_token_hash is not null", String.class, tenantId, id).stream().findFirst());
    }

    public static TenantContext systemContext(String tenantId) { return new TenantContext(tenantId, Set.of(TenantContext.ALL_FACILITIES), SYSTEM_ACTOR, Set.of("cashier"), false); }

    private Collection settle(TenantContext ctx, Collection c) {
        if (!c.status().equals("pending")) return c;   // terminal (or review): nothing to ask
        PaymentProvider provider = providers.get(c.provider());
        if (provider == null) throw new RevenueException(Kind.INVALID, "no adapter is configured for provider " + c.provider());
        PaymentProvider.StatusResult st;
        try {
            String token = tx.execute(ctx, () -> jdbc.queryForList("select provider_token from revenue_cycle.payment_collection where tenant_id = ? and id = ?", String.class, ctx.tenantId(), c.id()).stream().findFirst().orElse(null));
            st = provider.status(new PaymentProvider.Lookup(c.id(), c.amount(), token));
        } catch (PaymentProvider.ProviderRejected e) {
            if ("unknown_reference".equals(e.getMessage())) return finish(ctx, c, "failed", null, null, "unknown_reference");
            throw new CollectionUnavailable(c.id());
        } catch (PaymentProvider.ProviderUnavailable e) {
            throw new CollectionUnavailable(c.id());
        }
        switch (st.state()) {
            case PENDING: return c;
            case FAILED: return finish(ctx, c, "failed", null, null, st.reason());
            case EXPIRED: return finish(ctx, c, "expired", null, null, st.reason());
            default: break;
        }
        // SUCCESSFUL, confirmed by the provider: record the payment (idempotent per collection) and reconcile it.
        try {
            var p = billing.recordPayment(systemOrSelf(ctx), new BillingService.PaymentInput(c.invoiceId(), c.amount(), Method.MOBILE_MONEY, c.provider(), st.providerTransactionId(), "provider-confirmed " + c.provider() + " " + st.providerTransactionId()), "collection:" + c.id());
            return finish(ctx, c, "successful", st.providerTransactionId(), p.id(), null);
        } catch (RevenueException e) {
            if (e.kind() == Kind.INVALID || e.kind() == Kind.VERSION_CONFLICT) return finish(ctx, c, "review", st.providerTransactionId(), null, "not_applied:" + cut(e.getMessage()));
            throw e;
        }
    }

    private static TenantContext systemOrSelf(TenantContext ctx) { return ctx.roles().contains("cashier") || ctx.roles().contains("admin") ? ctx : systemContext(ctx.tenantId()); }

    private Collection finish(TenantContext ctx, Collection c, String status, String txnId, String paymentId, String reason) {
        return tx.execute(ctx, () -> {
            Instant at = now();
            int n = jdbc.update("update revenue_cycle.payment_collection set status = ?, provider_txn_id = ?, payment_id = ?, failure_reason = ?, updated_at = ? where tenant_id = ? and id = ? and status = 'pending'",
                    status, txnId, paymentId, reason == null ? null : cut(reason), Timestamp.from(at), ctx.tenantId(), c.id());
            if (n == 1 && paymentId != null) {
                jdbc.update("insert into revenue_cycle.payment_reconciliation (tenant_id, payment_id, statement_reference, note, reconciled_by, reconciled_at) values (?,?,?,?,?,?) on conflict do nothing",
                        ctx.tenantId(), paymentId, c.provider() + " transaction " + txnId, "confirmed by the provider status API (server-to-server)", SYSTEM_ACTOR, Timestamp.from(at));
                audit.record(ctx, c.facilityId(), "RECORD_PAYMENT", paymentId, "Collection " + c.id() + " confirmed by " + c.provider() + " transaction " + txnId + "; payment recorded and reconciled");
            } else if (n == 1) {
                audit.record(ctx, c.facilityId(), "RECORD_PAYMENT", c.id(), "Collection " + c.id() + " ended '" + status + "' (" + (reason == null ? "-" : cut(reason)) + ")");
            }
            return find(ctx.tenantId(), c.id()).orElseThrow();
        });
    }

    private Optional<Collection> find(String t, String id) {
        return jdbc.query("select id, facility_id, invoice_id, provider, amount, currency, payer_masked, status, provider_txn_id, failure_reason, payment_id, payment_url, requested_by, requested_at, updated_at from revenue_cycle.payment_collection where tenant_id = ? and id = ?",
                (rs, i) -> new Collection(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13),
                        rs.getTimestamp(14).toInstant(), rs.getTimestamp(15).toInstant()), t, id).stream().findFirst();
    }

    private static String cut(String s) { return s == null ? null : (s.length() > 200 ? s.substring(0, 200) : s); }
}
