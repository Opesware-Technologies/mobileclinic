package com.opeshealth.orders_medication.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Patient portal (role patient only; scoped by the patient_access portal link, D421). Only ACTIVE prescriptions (ordered, pharmacist_verified, partially_dispensed); cancelled, rejected, fully dispensed and imported history are not listed.
 * Another patient's id (same tenant) answers 404 exactly like an unknown one.
 */
public class MedicationPortalService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    public record PrescriptionLine(int lineNo, String medicationName, String dosage, String frequency, int durationDays, int quantityOrdered, int quantityDispensed, String instructions) {}
    public record Prescription(String id, String facilityId, String encounterId, String state, String prescriberId, String prescriberName, Instant createdAt, Instant verifiedAt, List<PrescriptionLine> lines) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    /** Read port; every statement filters by tenant AND patient explicitly and runs under RLS. */
    public interface Reads {
        Page<Prescription> activePrescriptions(String tenantId, String patientId, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Reads reads;
    private final PortalLinks links;

    public MedicationPortalService(TenantScopedTransactions tx, Reads reads, PortalLinks links) { this.tx = tx; this.reads = reads; this.links = links; }

    private PrescriberDirectory prescribers = PrescriberDirectory.NONE;
    public MedicationPortalService withPrescribers(PrescriberDirectory d) { this.prescribers = java.util.Objects.requireNonNull(d); return this; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new StockException(StockException.Kind.FORBIDDEN, "role not permitted");
    }

    public Page<Prescription> activePrescriptions(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); var page = reads.activePrescriptions(ctx.tenantId(), patientId, cursor, Math.max(1, Math.min(limit, 200)));
            return new Page<>(page.items().stream().map(p -> new Prescription(p.id(), p.facilityId(), p.encounterId(), p.state(), p.prescriberId(), prescribers.prescriberName(ctx.tenantId(), p.prescriberId()),
                    p.createdAt(), p.verifiedAt(), p.lines())).toList(), page.nextCursor()); });
    }
}
