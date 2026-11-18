package com.opeshealth.device_interop.infrastructure;

import com.opeshealth.device_interop.application.DeviceInteropException;
import com.opeshealth.device_interop.application.Ports;
import com.opeshealth.device_interop.domain.ParsedLabMessage;
import com.opeshealth.diagnostics.application.DiagnosticsException;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.patient_access.application.PatientAccessException;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Adapters over the PUBLIC application APIs of patient_access and diagnostics, plus the shared outbox. */
final class Adapters {
    private Adapters() {}

    static class Patients implements Ports.PatientDirectory {
        private final PatientService patients;
        Patients(PatientService p) { this.patients = p; }
        @Override public Optional<PatientSummary> find(TenantContext ctx, String id) {
            try { return patients.summary(ctx, id); }
            catch (PatientAccessException e) {
                throw switch (e.kind()) {
                    case FACILITY_FORBIDDEN -> new DeviceInteropException(DeviceInteropException.Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    case FORBIDDEN -> new DeviceInteropException(DeviceInteropException.Kind.FORBIDDEN, "role not permitted");
                    default -> new DeviceInteropException(DeviceInteropException.Kind.INVALID, e.getMessage());
                };
            }
        }
    }

    static class OutboxEvents implements Ports.Events {
        private final JdbcTemplate jdbc;
        OutboxEvents(JdbcTemplate jdbc) { this.jdbc = jdbc; }
        @Override public void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson) {
            jdbc.update("insert into platform.outbox_events (event_id, tenant_id, facility_id, aggregate_type, aggregate_id, event_type, payload) values (?, ?, ?, ?, ?, ?, ?::jsonb)",
                    UUID.randomUUID(), ctx.tenantId(), facilityId, aggregateType, aggregateId, eventType, payloadJson);
        }
    }

    static class Labs implements Ports.LabOrderGateway {
        private final JdbcTemplate jdbc;
        private final LabService labs;
        Labs(JdbcTemplate jdbc, LabService labs) { this.jdbc = jdbc; this.labs = labs; }

        @Override public List<OrderRef> findByAccession(String tenantId, String accession) {
            return jdbc.query("select id, facility_id, status, patient_id, clinic_number from diagnostics.lab_order where tenant_id = ? and accession_number = ? limit 5",
                    (rs, i) -> new OrderRef(rs.getString("id"), rs.getString("facility_id"), rs.getString("status"), rs.getString("patient_id"), rs.getString("clinic_number")), tenantId, accession);
        }

        /** HL7 table 0078 / ASTM E1394 R.7 abnormal flags: N normal, H/&gt; high, L/&lt; low, HH/LL/AA critical; other flags (A, U, D, B, W) carry no LabOrder flag. */
        static LabOrder.Flag flag(String f) {
            if (f == null) return null;
            return switch (f.trim().toUpperCase()) {
                case "N" -> LabOrder.Flag.NORMAL;
                case "H", ">" -> LabOrder.Flag.HIGH;
                case "L", "<" -> LabOrder.Flag.LOW;
                case "HH", "LL", "AA" -> LabOrder.Flag.CRITICAL;
                default -> null;
            };
        }

        @Override public void recordResults(TenantContext ctx, String orderId, List<ParsedLabMessage.Result> results, String performedBy) {
            List<LabOrder.Result> rs = results.stream().map(r -> new LabOrder.Result(r.name() == null || r.name().isBlank() ? r.code() : r.name(), r.value(), r.unit() == null ? "" : r.unit(),
                    r.referenceRange() == null ? "" : r.referenceRange(), flag(r.abnormalFlag()))).toList();
            try { labs.recordResults(ctx, orderId, rs, null, performedBy); }
            catch (DiagnosticsException e) { throw new DeviceInteropException(DeviceInteropException.Kind.INVALID, "lab order refused the results: " + e.getMessage()); }
        }
    }

    static class Partners implements Ports.PartnerRegistry {
        private final com.opeshealth.research_ctms.application.InteropPartnerRepository repo;
        Partners(com.opeshealth.research_ctms.application.InteropPartnerRepository repo) { this.repo = repo; }
        @Override public Optional<PartnerRef> find(String tenantId, long id) { return repo.find(tenantId, id).map(p -> new PartnerRef(p.id(), p.protocol(), p.baseUrl(), p.active())); }
    }
}
