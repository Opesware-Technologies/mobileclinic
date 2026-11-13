package com.opeshealth.platform.application;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Request-scoped holder for the verified {@link TenantContext}. Cleared by the web filter in finally. */
public final class TenantContextHolder {

    private static final ThreadLocal<TenantContext> CURRENT = new ThreadLocal<>();

    private TenantContextHolder() {}

    public static void set(TenantContext context) {
        CURRENT.set(context);
    }

    public static Optional<TenantContext> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    /** Fail closed: no tenant context means no data access. */
    public static TenantContext require() {
        return get().orElseThrow(() -> new TenantContextMissingException("No verified tenant context for this request"));
    }

    public static void clear() {
        CURRENT.remove();
    }
}
