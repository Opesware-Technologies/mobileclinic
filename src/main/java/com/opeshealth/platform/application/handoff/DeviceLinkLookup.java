package com.opeshealth.platform.application.handoff;

import com.opeshealth.platform.domain.TenantContext;
import java.util.Optional;

/** Port for other modules (editing lease): the caller's OWN active device link and the labels of its two ends. Never another user's link. */
public interface DeviceLinkLookup {
    record LinkLabels(String linkId, String pcLabel, String phoneLabel) {
        public String label(String device) { return "pc".equals(device) ? pcLabel : phoneLabel; }
    }

    Optional<LinkLabels> activeLink(TenantContext ctx, String linkId);
}
