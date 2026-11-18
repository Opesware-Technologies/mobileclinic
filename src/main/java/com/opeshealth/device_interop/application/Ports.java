package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.domain.ParsedLabMessage;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Optional;

/** Outbound ports of the device-interoperability module (hexagonal): other modules are reached only through these. */
public final class Ports {
    private Ports() {}

    /** The patient_access module's PUBLIC API. */
    public interface PatientDirectory {
        Optional<PatientSummary> find(TenantContext ctx, String patientId);
    }

    public interface Events {
        void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson);
    }

    /** The diagnostics module's lab orders: look up by accession number, and record results through its own rules (CLINICAL-RISK stays in one place). */
    public interface LabOrderGateway {
        record OrderRef(String id, String facilityId, String status, String patientId, String clinicNumber) {}

        /** All orders of the tenant (RLS) with this accession number, any facility. */
        List<OrderRef> findByAccession(String tenantId, String accession);

        /** Records final results on an open order; the caller has already checked status, facility and patient. */
        void recordResults(TenantContext ctx, String orderId, List<ParsedLabMessage.Result> results, String performedBy);
    }

    /** Module 86 (research_ctms) interop partner registry, read through its PUBLIC application port. Reference data only: nothing is ever called. */
    public interface PartnerRegistry {
        record PartnerRef(long id, String protocol, String baseUrl, boolean active) {}

        Optional<PartnerRef> find(String tenantId, long partnerId);
    }
}
