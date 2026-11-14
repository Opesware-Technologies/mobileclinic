package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Optional;

/**
 * Shared-kernel port for the append-only log of scheduled audit-chain verifications (D352, table platform.audit_chain_verifications). The verifier lives in
 * governance and writes through this port, so the platform kernel never depends on governance. Rows carry identifiers, counts, booleans and times only.
 */
public interface AuditVerificationLog {
    enum Outcome { INTACT, BROKEN, ERROR }

    /** {@code chain} is 'tenant' or 'platform'; {@code intact}/{@code entriesChecked} are null for ERROR; {@code reason} is a fixed verifier vocabulary (or null). */
    record Result(String chain, Outcome outcome, Boolean intact, Long entriesChecked, Long firstBrokenSeq, String reason, Instant verifiedAt) {}

    /** Time of the most recent verification row (any chain, any outcome) of the context's tenant. */
    Optional<Instant> lastVerifiedAt(TenantContext ctx);

    /** Appends one row for the context's tenant in its own tenant-scoped transaction. */
    void append(TenantContext ctx, Result result);
}
