package com.opeshealth.hospital_operations.infrastructure;

import com.opeshealth.hospital_operations.application.AdmissionPort;
import com.opeshealth.hospital_operations.application.OperationsException;
import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.platform.domain.TenantContext;

/** Adapter over inpatient_acute's PUBLIC application API only (InpatientService.admit). */
public class InpatientAdmissionPort implements AdmissionPort {
    private final InpatientService inpatient;

    public InpatientAdmissionPort(InpatientService inpatient) { this.inpatient = inpatient; }

    @Override
    public Admitted admit(TenantContext ctx, String patientId, String bedId, String wardId, String provisionalDiagnosis, String key) {
        try {
            var a = inpatient.admitToBed(ctx, new InpatientService.AdmitInput(patientId, bedId, wardId, provisionalDiagnosis, null), key);
            return new Admitted(a.admissionId(), a.patientId(), a.wardId(), a.bedId());
        } catch (InpatientException e) {
            throw new OperationsException(switch (e.kind()) {
                case FORBIDDEN -> OperationsException.Kind.FORBIDDEN;
                case FACILITY_FORBIDDEN -> OperationsException.Kind.FACILITY_FORBIDDEN;
                case NOT_FOUND -> OperationsException.Kind.NOT_FOUND;
                case VERSION_CONFLICT -> OperationsException.Kind.VERSION_CONFLICT;
                case IDEMPOTENCY_CONFLICT -> OperationsException.Kind.IDEMPOTENCY_CONFLICT;
                default -> OperationsException.Kind.INVALID;
            }, e.getMessage());
        }
    }
}
