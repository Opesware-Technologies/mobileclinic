package com.opeshealth.device_interop.infrastructure;

import com.opeshealth.device_interop.application.ImagingRegistryService;
import com.opeshealth.device_interop.application.LabInterfaceService;
import com.opeshealth.device_interop.application.PartnerBindingService;
import com.opeshealth.device_interop.application.RemoteMonitoringService;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import java.time.Clock;
import org.springframework.jdbc.core.JdbcTemplate;

/** Hand wiring of the three services without a Spring context (tests and tools); production wiring is {@link DeviceInteropConfig}. */
public final class DeviceInteropTestWiring {
    private final LabInterfaceService lab;
    private final ImagingRegistryService imaging;
    private final RemoteMonitoringService rpm;
    private final PartnerBindingService bindings;

    public DeviceInteropTestWiring(JdbcTemplate jdbc, TenantScopedTransactions tx, PatientService patients, LabService labs, IdempotencyKeys idem, Clock clock, int rpmCap,
                                   com.opeshealth.research_ctms.application.InteropPartnerRepository partners) {
        var repo = new JdbcDeviceInteropRepository(jdbc);
        var ev = new Adapters.OutboxEvents(jdbc);
        var pd = new Adapters.Patients(patients);
        this.bindings = new PartnerBindingService(tx, repo, new Adapters.Partners(partners), idem, clock);
        this.lab = new LabInterfaceService(tx, repo, new Adapters.Labs(jdbc, labs), ev, idem, clock, bindings);
        this.imaging = new ImagingRegistryService(tx, repo, pd, ev, idem, clock, bindings);
        this.rpm = new RemoteMonitoringService(tx, repo, pd, ev, idem, clock, rpmCap, bindings);
    }

    public LabInterfaceService lab() { return lab; }
    public ImagingRegistryService imaging() { return imaging; }
    public RemoteMonitoringService rpm() { return rpm; }
    public PartnerBindingService bindings() { return bindings; }
}
