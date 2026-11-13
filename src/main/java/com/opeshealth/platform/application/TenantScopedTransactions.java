package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.function.Supplier;

/** Port: runs work in one database transaction bound to a tenant (RLS). */
public interface TenantScopedTransactions {

    /** Runs {@code work} in a transaction with {@code SET LOCAL app.tenant_id} for {@code context}. */
    <T> T execute(TenantContext context, Supplier<T> work);

    /** Same, using the {@link TenantContextHolder} context; fails closed when absent. */
    default <T> T execute(Supplier<T> work) {
        return execute(TenantContextHolder.require(), work);
    }
}
