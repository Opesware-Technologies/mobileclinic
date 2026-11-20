package com.opeshealth.patient_access.infrastructure;

import com.opeshealth.patient_access.application.PortalAccess;

/** Derives the portal scope from the request path (/api/v1/{module}/portal/...); a GET is a read. Unknown portal paths need an unscoped link. */
public class HttpPortalAccess implements PortalAccess {
    @Override
    public Access current() {
        var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof org.springframework.web.context.request.ServletRequestAttributes s)) return new Access(null, false);
        var req = s.getRequest();
        return new Access(scopeOf(req.getRequestURI()), "GET".equalsIgnoreCase(req.getMethod()));
    }

    /** Pure mapping, unit tested. */
    public static String scopeOf(String path) {
        if (path == null) return null;
        String p = path;
        int q = p.indexOf('?'); if (q >= 0) p = p.substring(0, q);
        if (!p.startsWith("/api/v1/")) return null;
        String rest = p.substring("/api/v1/".length());
        int slash = rest.indexOf('/');
        String module = slash < 0 ? rest : rest.substring(0, slash);
        String tail = slash < 0 ? "" : rest.substring(slash);
        if (!tail.startsWith("/portal")) return "unknown";
        return switch (module) {
            case "revenue-cycle" -> "billing";
            case "diagnostics" -> "results";
            case "governance" -> "documents";
            case "patient-engagement" -> "messages";
            case "outpatient-clinical" -> "appointments";
            case "orders-medication" -> "medications";
            case "patient-access" -> tail.matches("^/portal/patients/[^/]+/contact/?$") ? "contact" : "demographics";
            default -> "unknown";
        };
    }
}
