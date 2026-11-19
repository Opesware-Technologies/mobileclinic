package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.PortalLinks;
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
            if (e.kind() == PatientAccessException.Kind.FORBIDDEN) throw new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted");
            throw new DiagnosticsException(DiagnosticsException.Kind.NOT_FOUND, "patient not found");
        }
    }
}
