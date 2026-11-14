package com.opeshealth.sandbox.application;

import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.domain.Operations.Category;
import com.opeshealth.hospital_operations.domain.Operations.ResourceStatus;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Fills the demo sandbox tenant with SYNTHETIC records, only through the public application services (so every rule, role check, RLS binding,
 * idempotency check and outbox event of the real API applies). Deterministic: no randomness, fixed future booking dates, deterministic
 * idempotency keys, so running it twice creates nothing twice. All values are obviously fake ("Synthetic Patient 001", phone +0000000000NN).
 * The tenant itself and its facilities are created by the demo Flyway location (db/demo/platform), never by this class; the seeder refuses a
 * tenant that is not flagged {@code is_demo}.
 */
public class SandboxSeeder {
    public static final String MARKER_KEY = "sandbox-seed:v1";
    public static final String FACILITY = "fac_demo_site_01";
    static final int PATIENTS = 12;

    public record Summary(boolean alreadySeeded, int patients, int resources, int bookings) {}

    /** Reads whether the tenant is a demo tenant and whether a facility exists (platform tables belong to the kernel). */
    public interface TenantInfo {
        boolean isDemoTenant(TenantContext ctx);
        boolean facilityExists(TenantContext ctx, String facilityId);
    }

    private final boolean enabled;
    private final String environment;
    private final Collection<String> profiles;
    private final String tenantId;
    private final TenantScopedTransactions tx;
    private final TenantInfo info;
    private final IdempotencyKeys idem;
    private final PatientService patients;
    private final OperationsService operations;

    public SandboxSeeder(boolean enabled, String environment, Collection<String> profiles, String tenantId, TenantScopedTransactions tx, TenantInfo info,
            IdempotencyKeys idem, PatientService patients, OperationsService operations) {
        this.enabled = enabled;
        this.environment = environment;
        this.profiles = profiles;
        this.tenantId = tenantId;
        this.tx = tx;
        this.info = info;
        this.idem = idem;
        this.patients = patients;
        this.operations = operations;
    }

    /** @throws SandboxSeedGuard.Refused unless explicitly enabled, outside production, and the tenant is a demo tenant with the demo facility. */
    public Summary seed() {
        SandboxSeedGuard.check(enabled, environment, profiles);
        if (tenantId == null || tenantId.isBlank()) throw new SandboxSeedGuard.Refused("no sandbox tenant configured");
        TenantContext ctx = new TenantContext(tenantId, Set.of(TenantContext.ALL_FACILITIES), "system:sandbox-seeder", Set.of("admin"), false);
        if (!info.isDemoTenant(ctx)) throw new SandboxSeedGuard.Refused("tenant '" + tenantId + "' is not a demo tenant; refusing to seed");
        if (!info.facilityExists(ctx, FACILITY)) throw new SandboxSeedGuard.Refused("demo facility " + FACILITY + " is missing (demo Flyway location not applied)");
        if (tx.execute(ctx, () -> idem.find(tenantId, MARKER_KEY)).isPresent()) return new Summary(true, 0, 0, 0);

        List<String> patientIds = new java.util.ArrayList<>();
        for (int i = 1; i <= PATIENTS; i++) {
            String n = String.format("%03d", i);
            var p = new Patient(null, null, null, null, "Synthetic Patient " + n, 18 + (i * 3) % 60, i % 2 == 0 ? Patient.Gender.FEMALE : Patient.Gender.MALE,
                    "+0000000000" + String.format("%02d", i), "Sandbox Village", null, null, null, null, List.of(), List.of(), Patient.Language.EN, null, 0);
            patientIds.add(patients.register(ctx, FACILITY, p, "sandbox-seed:patient:" + n).id());
        }
        String[][] resources = {{"Synthetic Consultation Room 1", "ROOM"}, {"Synthetic Ultrasound Unit", "EQUIPMENT"}, {"Synthetic Ambulance", "VEHICLE"}, {"Synthetic Theatre", "ROOM"}};
        List<String> resourceIds = new java.util.ArrayList<>();
        for (int i = 0; i < resources.length; i++) {
            var r = operations.createResource(ctx, new OperationsService.ResourceInput(FACILITY, resources[i][0], Category.valueOf(resources[i][1]), "Synthetic sandbox resource",
                    ResourceStatus.AVAILABLE, "Sandbox site"), "sandbox-seed:resource:" + (i + 1));
            resourceIds.add(r.id());
        }
        Instant base = Instant.parse("2030-01-15T09:00:00Z");
        for (int i = 0; i < 3; i++) {
            operations.book(ctx, new OperationsService.BookingInput(resourceIds.get(i), "Synthetic sandbox booking " + (i + 1), patientIds.get(i), base.plusSeconds(i * 7200L), base.plusSeconds(i * 7200L + 3600)),
                    "sandbox-seed:booking:" + (i + 1));
        }
        tx.execute(ctx, () -> { idem.remember(tenantId, MARKER_KEY, "v1", "seeded"); return null; });
        return new Summary(false, patientIds.size(), resourceIds.size(), 3);
    }
}
