package com.opeshealth.platform.api;

import com.opeshealth.platform.application.BillingReadOnlyException;
import com.opeshealth.platform.application.BillingStandingService;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.BillingSafePaths;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/** W4 (D1122): refuses writes outside the safe routes while the tenant's contract standing is READ_ONLY. Reads and safe routes cost nothing (no lookup). */
public class BillingReadOnlyInterceptor implements HandlerInterceptor {
    private final BillingStandingService standing;

    public BillingReadOnlyInterceptor(BillingStandingService standing) { this.standing = standing; }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        if (!BillingSafePaths.isWrite(req.getMethod())) return true;
        String path = req.getRequestURI().substring(req.getContextPath().length());
        if (BillingSafePaths.isSafe(path)) return true;
        var ctx = TenantContextHolder.get().orElse(null);
        if (ctx == null) return true;
        if (standing.current(ctx).restrictsWrites()) throw new BillingReadOnlyException();
        return true;
    }
}
