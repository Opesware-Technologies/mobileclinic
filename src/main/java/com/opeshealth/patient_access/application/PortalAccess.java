package com.opeshealth.patient_access.application;

/**
 * S-11: which portal AREA (scope) the current request reads or writes, so {@link PortalService#requireLinkedJoined} can enforce a link's scopes for
 * every module's portal endpoint without each module naming its scope. The HTTP adapter derives it from the request path; outside a request
 * {@link #NONE} answers "no specific area" (any usable link) and "not a read" (no read audit).
 */
public interface PortalAccess {
    /** {@code scope}: one of PortalLink.SCOPES, {@code "unknown"} (needs an unscoped link) or null (not an HTTP portal call). */
    record Access(String scope, boolean read) {}

    Access current();

    PortalAccess NONE = () -> new Access(null, false);
}
