package com.opeshealth.device_interop.infrastructure;

import com.opeshealth.device_interop.application.DeviceInteropRepository;
import com.opeshealth.device_interop.application.ImagingRegistryService;
import com.opeshealth.device_interop.application.LabInterfaceService;
import com.opeshealth.device_interop.application.PartnerBindingService;
import com.opeshealth.research_ctms.application.InteropPartnerRepository;
import com.opeshealth.device_interop.application.Ports;
import com.opeshealth.device_interop.application.RemoteMonitoringService;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DeviceInteropConfig {
    @Autowired private AuditRecorder auditRecorder;

    @Bean DeviceInteropRepository deviceInteropRepository(JdbcTemplate jdbc) { return new JdbcDeviceInteropRepository(jdbc); }
    @Bean(name = "deviceInteropEvents") Ports.Events deviceInteropEvents(JdbcTemplate jdbc) { return new Adapters.OutboxEvents(jdbc); }
    @Bean(name = "deviceInteropPatients") Ports.PatientDirectory deviceInteropPatients(PatientService p) { return new Adapters.Patients(p); }

    @Bean
    PartnerBindingService partnerBindingService(TenantScopedTransactions tx, DeviceInteropRepository repo, InteropPartnerRepository partners, IdempotencyKeys idem, Clock clock) {
        return new PartnerBindingService(tx, repo, new Adapters.Partners(partners), idem, clock).withAudit(auditRecorder);
    }

    @Bean
    LabInterfaceService labInterfaceService(TenantScopedTransactions tx, DeviceInteropRepository repo, JdbcTemplate jdbc, LabService labs, @org.springframework.beans.factory.annotation.Qualifier("deviceInteropEvents") Ports.Events ev,
                                            IdempotencyKeys idem, Clock clock, PartnerBindingService bindings) {
        return new LabInterfaceService(tx, repo, new Adapters.Labs(jdbc, labs), ev, idem, clock, bindings).withAudit(auditRecorder);
    }

    @Bean
    ImagingRegistryService imagingRegistryService(TenantScopedTransactions tx, DeviceInteropRepository repo, @org.springframework.beans.factory.annotation.Qualifier("deviceInteropPatients") Ports.PatientDirectory pd,
                                                  @org.springframework.beans.factory.annotation.Qualifier("deviceInteropEvents") Ports.Events ev, IdempotencyKeys idem, Clock clock, PartnerBindingService bindings,
                                                  com.opeshealth.platform.application.access.ClinicalAccessPolicy access) {
        return new ImagingRegistryService(tx, repo, pd, ev, idem, clock, bindings).withAudit(auditRecorder).withClinicalAccess(access);
    }

    /** Bounded storage: observations kept per patient (rolling window); configurable, default 10 000. */
    @Bean
    RemoteMonitoringService remoteMonitoringService(TenantScopedTransactions tx, DeviceInteropRepository repo, @org.springframework.beans.factory.annotation.Qualifier("deviceInteropPatients") Ports.PatientDirectory pd,
                                                    @org.springframework.beans.factory.annotation.Qualifier("deviceInteropEvents") Ports.Events ev, IdempotencyKeys idem, Clock clock,
                                                    @Value("${opes.device-interop.rpm.max-observations-per-patient:10000}") int cap, PartnerBindingService bindings) {
        return new RemoteMonitoringService(tx, repo, pd, ev, idem, clock, cap, bindings).withAudit(auditRecorder);
    }
}
