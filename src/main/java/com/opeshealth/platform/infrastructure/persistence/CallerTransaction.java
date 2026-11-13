package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.function.Supplier;

/**
 * Runs work inside the CALLER's already tenant-bound transaction (sync batches). Unlike a nested TransactionTemplate it never marks the
 * outer transaction rollback-only when the work signals a business rejection with an exception, so a refused change does not abort the batch.
 * Only use it from code already running in {@link RlsTenantScopedTransactions#execute}.
 */
public final class CallerTransaction implements TenantScopedTransactions {
    @Override
    public <T> T execute(TenantContext context, Supplier<T> work) { return work.get(); }
}
