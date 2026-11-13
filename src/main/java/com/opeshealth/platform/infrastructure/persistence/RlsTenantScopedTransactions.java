package com.opeshealth.platform.infrastructure.persistence;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Binds every transaction to the verified tenant using {@code set_config(..., is_local => true)},
 * i.e. SET LOCAL semantics: the setting dies with the transaction, so pooled connections cannot
 * leak a tenant into the next request.
 */
public class RlsTenantScopedTransactions implements TenantScopedTransactions {

    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbcTemplate;

    public RlsTenantScopedTransactions(PlatformTransactionManager transactionManager, JdbcTemplate jdbcTemplate) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public <T> T execute(TenantContext context, Supplier<T> work) {
        return transactionTemplate.execute(status -> {
            jdbcTemplate.queryForObject("select set_config('app.tenant_id', ?, true)", String.class, context.tenantId());
            return work.get();
        });
    }
}
