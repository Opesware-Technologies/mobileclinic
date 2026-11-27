package com.opeshealth.governance.infrastructure.audit;

import com.opeshealth.governance.application.AuditTrail;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter: the platform {@link AuditRecorder} port backed by the governance hash-chained tenant audit trail (D250). Successful business steps only. */
public final class GovernanceAuditRecorder implements AuditRecorder {
    private final AuditTrail trail;

    public GovernanceAuditRecorder(AuditTrail trail) { this.trail = trail; }

    @Override
    public void record(TenantContext ctx, String facilityId, String action, String entityId, String details) {
        trail.record(ctx, facilityId, action, entityId, details, Status.SUCCESS);
    }

    @Override
    public void record(TenantContext ctx, String facilityId, String action, String entityId, String details, Structured s) {
        if (s == null) { record(ctx, facilityId, action, entityId, details); return; }
        trail.record(ctx, facilityId, action, entityId, details, s.refused() ? Status.FAILURE : Status.SUCCESS,
                new com.opeshealth.governance.domain.AuditEntries.Extra(s.beforeJson(), s.afterJson(), s.purpose(), s.deviceId(), s.appVersion(), s.clientTime()));
    }
}
