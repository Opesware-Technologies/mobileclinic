package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.PortalLinks;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter over the patient_access PUBLIC application API (PortalService.requireLinkedJoined), never its tables. */
public class PatientAccessPortalLinks implements PortalLinks {
    private final PortalService portal;

    public PatientAccessPortalLinks(PortalService portal) { this.portal = portal; }

    @Override
    public void requireLinked(TenantContext ctx, String patientId) {
        try {
            portal.requireLinkedJoined(ctx, patientId);
        } catch (PatientAccessException e) {
            if (e.kind() == PatientAccessException.Kind.FORBIDDEN) throw new EngagementException(EngagementException.Kind.FORBIDDEN, "role not permitted");
            throw new EngagementException(EngagementException.Kind.NOT_FOUND, "patient not found");
        }
    }

    @Override
    public String requireLinkedFacility(TenantContext ctx, String patientId) {
        try {
            return portal.registrationFacilityJoined(ctx, patientId);
        } catch (PatientAccessException e) {
            if (e.kind() == PatientAccessException.Kind.FORBIDDEN) throw new EngagementException(EngagementException.Kind.FORBIDDEN, "role not permitted");
            throw new EngagementException(EngagementException.Kind.NOT_FOUND, "patient not found");
        }
    }
}
