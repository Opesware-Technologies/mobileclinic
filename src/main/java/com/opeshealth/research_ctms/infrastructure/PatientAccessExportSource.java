package com.opeshealth.research_ctms.infrastructure;

import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ExportService;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import java.util.List;
import java.util.Set;

/** Adapter over the patient_access module's PUBLIC application API only (PatientService.cohortForResearch). */
public class PatientAccessExportSource implements ExportService.ExportSource {
    private final PatientService patients;

    public PatientAccessExportSource(PatientService patients) { this.patients = patients; }

    @Override
    public List<SourcePatient> patients(TenantContext ctx, Set<String> facilityIds, int maxRows) {
        try {
            return patients.cohortForResearch(ctx, facilityIds, maxRows).stream()
                    .map(p -> new SourcePatient(p.id(), p.facilityId(), p.clinicNumber(), p.nationalHealthId(), p.fullName(), p.ageYears(), p.gender(), p.phone(), p.village(), p.region(), p.healthDistrict(), p.emergencyContact(),
                            p.knownAllergies(), p.chronicConditions(), p.registeredAt()))
                    .toList();
        } catch (PatientAccessException e) {
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new ResearchException(Kind.FORBIDDEN, "role not permitted");
                default -> new ResearchException(Kind.INVALID, e.getMessage());
            };
        }
    }
}
