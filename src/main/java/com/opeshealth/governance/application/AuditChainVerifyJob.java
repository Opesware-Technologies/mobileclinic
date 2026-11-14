package com.opeshealth.governance.application;

import com.opeshealth.governance.domain.AuditEntries.Chain;
import com.opeshealth.governance.domain.AuditEntries.Verification;
import com.opeshealth.platform.application.AuditVerificationLog;
import com.opeshealth.platform.application.AuditVerificationLog.Outcome;
import com.opeshealth.platform.application.AuditVerificationLog.Result;
import com.opeshealth.platform.application.OpesMetrics;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Scheduled, read-only audit-chain verification (D352). Runs through the TenantJobRunner (so {@code opes.jobs.enabled} gates it), at most once per
 * {@code interval} per tenant: verifies the tenant chain and the platform chain with the existing {@link AuditService#verify} and appends one row per chain
 * to the platform port {@link AuditVerificationLog}. A verification error is recorded as outcome 'error' (never as intact). Logs carry the job name,
 * tenant id and outcome only.
 */
public class AuditChainVerifyJob implements TenantJob {
    public static final String NAME = "governance.audit_chain_verify";
    private static final Logger LOG = LoggerFactory.getLogger(AuditChainVerifyJob.class);
    /** Internal verifier identity: the verify call needs the chain's read role and every facility. Never leaves this class. */
    private static final String VERIFIER_ACTOR = "system:audit-verify";

    private final AuditService audit;
    private final AuditVerificationLog log;
    private final OpesMetrics metrics;
    private final Clock clock;
    private final Duration interval;

    public AuditChainVerifyJob(AuditService audit, AuditVerificationLog log, OpesMetrics metrics, Clock clock, Duration interval) {
        if (interval == null || interval.isNegative()) throw new IllegalArgumentException("interval must be >= 0");
        this.audit = audit; this.log = log; this.metrics = metrics == null ? OpesMetrics.NOOP : metrics; this.clock = clock; this.interval = interval;
    }

    @Override public String name() { return NAME; }

    @Override
    public int run(TenantContext ctx) {
        Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        Optional<Instant> last = log.lastVerifiedAt(ctx);
        if (last.isPresent() && now.isBefore(last.get().plus(interval))) return 0;
        int n = 0;
        for (Chain chain : Chain.values()) {
            String role = chain == Chain.TENANT ? "admin" : "saas_admin";
            TenantContext verifier = new TenantContext(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), VERIFIER_ACTOR, Set.of(role), false);
            Result r;
            try {
                Verification v = audit.verify(verifier, chain);
                r = new Result(chain.db(), v.intact() ? Outcome.INTACT : Outcome.BROKEN, v.intact(), v.entries(), v.intact() ? null : v.firstBrokenSeq(), v.reason(), now);
                metrics.auditVerification(v.intact() ? OpesMetrics.AuditVerification.INTACT : OpesMetrics.AuditVerification.BROKEN);
                if (!v.intact()) LOG.warn("audit chain verification BROKEN job={} tenant={} chain={}", NAME, ctx.tenantId(), chain.db());
            } catch (RuntimeException e) {
                metrics.auditVerification(OpesMetrics.AuditVerification.ERROR);
                LOG.warn("audit chain verification error job={} tenant={} chain={} error={}", NAME, ctx.tenantId(), chain.db(), e.getClass().getSimpleName());
                r = new Result(chain.db(), Outcome.ERROR, null, null, null, null, now);
            }
            log.append(ctx, r);
            n++;
        }
        return n;
    }
}
