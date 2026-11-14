package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.AuditVerificationLog;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** RLS-bound adapter over platform.audit_chain_verifications (V1770): INSERT and SELECT only, the app role has no UPDATE/DELETE. */
public class JdbcAuditVerificationLog implements AuditVerificationLog {
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;

    public JdbcAuditVerificationLog(TenantScopedTransactions tx, JdbcTemplate jdbc) { this.tx = tx; this.jdbc = jdbc; }

    @Override
    public Optional<Instant> lastVerifiedAt(TenantContext ctx) {
        return tx.execute(ctx, () -> Optional.ofNullable(jdbc.queryForObject(
                "select max(verified_at) from platform.audit_chain_verifications where tenant_id = ?", Timestamp.class, ctx.tenantId())).map(Timestamp::toInstant));
    }

    @Override
    public void append(TenantContext ctx, Result r) {
        String reason = r.reason() == null ? null : (r.reason().length() > 80 ? r.reason().substring(0, 80) : r.reason());
        tx.execute(ctx, () -> jdbc.update("insert into platform.audit_chain_verifications (verification_id, tenant_id, chain, outcome, intact, entries_checked, first_broken_seq, reason, verified_at) "
                + "values (?, ?, ?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), ctx.tenantId(), r.chain(), r.outcome().name().toLowerCase(Locale.ROOT), r.intact(), r.entriesChecked(),
                r.firstBrokenSeq(), reason, Timestamp.from(r.verifiedAt())));
    }
}
