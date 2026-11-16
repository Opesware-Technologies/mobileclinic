package com.opeshealth.control_plane.application;

import com.opeshealth.control_plane.application.ControlPlaneException.Kind;
import com.opeshealth.control_plane.application.ControlPlaneRepository.SubscriptionPaymentRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.TenantRow;
import com.opeshealth.control_plane.application.ControlPlaneRepository.UnknownReferenceException;
import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Platform subscription payment records (module 85, D1450-D1452; TypeScript recordPlatformSubscription / getPlatformSubscriptions). A record states what a clinic PAID: the amount is the payer's
 * data, never a price (no amount, currency, plan or provider is defaulted or hardcoded). Insert-only; a retry with the same Idempotency-Key returns the original row, the same key with a
 * different body is a conflict. Role (platform_admin) is checked before the body or key is looked at; every record is audited (CONFIG_UPDATED on the platform chain; TypeScript text kept).
 */
public class SubscriptionPaymentService {
    public record PaymentInput(String planName, Long amount, String currency, String provider) {}

    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final Pattern KEY = Pattern.compile("^[A-Za-z0-9._:-]{1,80}$");

    private final TenantScopedTransactions tx;
    private final ControlPlaneRepository repo;
    private final AuditTrail audit;

    public SubscriptionPaymentService(TenantScopedTransactions tx, ControlPlaneRepository repo, AuditTrail audit) { this.tx = tx; this.repo = repo; this.audit = audit; }

    private <T> T run(TenantContext ctx, Supplier<T> work) {
        PlatformApprovalService.requirePlatformAdmin(ctx);
        return tx.execute(ctx, () -> {
            repo.bindActor(ctx.actorId());
            return work.get();
        });
    }

    private static <T> T valid(Supplier<T> s) {
        try { return s.get(); } catch (ControlPlaneValidationException e) { throw new ControlPlaneException(Kind.INVALID, e.getMessage()); }
    }

    private static TenantContext auditContext(TenantContext ctx) {
        Set<String> roles = new HashSet<>(ctx.roles());
        roles.add("saas_admin");
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), roles, ctx.mfaVerified());
    }

    public SubscriptionPaymentRow record(TenantContext ctx, String tenantId, PaymentInput in, String idempotencyKey) {
        PlatformApprovalService.requirePlatformAdmin(ctx);
        String t = valid(() -> ControlPlane.tenantId(tenantId));
        if (idempotencyKey == null || !KEY.matcher(idempotencyKey.trim()).matches()) throw new ControlPlaneException(Kind.INVALID, "Idempotency-Key header is required (letters, digits and . _ : -, at most 80 characters)");
        if (in == null) throw new ControlPlaneException(Kind.INVALID, "request body is required");
        String plan = valid(() -> ControlPlane.required(in.planName(), "planName", 120));
        String provider = valid(() -> ControlPlane.required(in.provider(), "provider", 60));
        if (in.amount() == null || in.amount() < 0) throw new ControlPlaneException(Kind.INVALID, "amount is required and cannot be negative");
        String currency = in.currency() == null ? "" : in.currency().trim().toUpperCase();
        if (!CURRENCY.matcher(currency).matches()) throw new ControlPlaneException(Kind.INVALID, "currency is required: a three-letter code");
        String key = idempotencyKey.trim();
        return run(ctx, () -> {
            TenantRow tenant = repo.tenants(t, null, 1).stream().findFirst().orElseThrow(() -> new ControlPlaneException(Kind.NOT_FOUND, "tenant not found"));
            ControlPlaneRepository.Recorded rec;
            try {
                rec = repo.recordSubscriptionPayment(t, tenant.displayName(), plan, in.amount(), currency, provider, key);
            } catch (UnknownReferenceException e) {
                throw new ControlPlaneException(Kind.NOT_FOUND, "tenant not found");
            }
            SubscriptionPaymentRow row = repo.subscriptionPayments(t, rec.id(), 1).get(0);
            if (!rec.created()) {
                if (!row.planName().equals(plan) || row.amount() != in.amount() || !row.currency().equals(currency) || !row.provider().equals(provider))
                    throw new ControlPlaneException(Kind.CONFLICT, "this Idempotency-Key was already used with a different request");
                return row;
            }
            audit.recordPlatform(auditContext(ctx), "CONFIG_UPDATED", null, tenant.displayName(),
                    "Platform SaaS subscription paid: " + tenant.displayName() + " (" + plan + " - " + in.amount() + " " + currency + " via " + provider + ")");
            return row;
        });
    }

    public List<SubscriptionPaymentRow> list(TenantContext ctx, String tenantId, int limit) {
        PlatformApprovalService.requirePlatformAdmin(ctx);
        String t = tenantId == null ? null : valid(() -> ControlPlane.tenantId(tenantId));
        int n = Math.max(1, Math.min(limit, 200));
        return run(ctx, () -> repo.subscriptionPayments(t, null, n));
    }
}
