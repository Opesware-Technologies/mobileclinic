package com.opeshealth.patient_access.application;

import com.opeshealth.patient_access.application.PatientAccessException.Kind;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.patient_access.domain.PortalLink;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Safe patient portal (D421). The TypeScript PatientPortal exposed any patient by id/name/phone (WF-17). Here a token with role {@code patient} reads ONLY the
 * records of patients an administrator linked to its account (account = the token subject). A patient who is not linked answers 404, exactly like one that does
 * not exist (no enumeration). Roles (placeholders, owner decision): link/revoke/list links = admin; portal reads = patient only.
 */
public class PortalService {
    public static final Set<String> MANAGE_ROLES = Set.of("admin");
    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    /** What a patient sees of their own registration: identity only (no facility, no audit fields). */
    public record PortalPatient(String id, String clinicNumber, String fullName, int ageYears, String gender, String preferredLanguage) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final PortalRepository repo;
    private final PatientRepository patients;
    private final PatientService.Events events;
    private final Clock clock;

    public PortalService(TenantScopedTransactions tx, PortalRepository repo, PatientRepository patients, PatientService.Events events, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.clock = clock;
    }

    public PortalService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    // ---- administration ---------------------------------------------------------------------------------------------------
    /** Links an account to a patient the admin may see. Idempotent: an existing active link is returned unchanged. */
    public PortalLink link(TenantContext ctx, String patientId, String accountId) {
        requireRole(ctx, MANAGE_ROLES);
        if (patientId == null || patientId.isBlank()) throw new PatientAccessException(Kind.INVALID, "patient is required");
        if (accountId == null || accountId.isBlank()) throw new PatientAccessException(Kind.INVALID, "account is required");
        return tx.execute(ctx, () -> {
            Patient p = patients.find(ctx.tenantId(), patientId, false).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            var existing = repo.findActive(ctx.tenantId(), accountId.trim(), patientId);
            if (existing.isPresent()) return existing.get();
            PortalLink l = new PortalLink(UUID.randomUUID().toString(), patientId, accountId.trim(), PortalLink.Status.ACTIVE, ctx.actorId(), now(), null, null);
            repo.insert(ctx.tenantId(), l);
            events.publish(ctx, p.facilityId(), l.id(), "patient_access.portal_link.created", "{\"linkId\":\"" + l.id() + "\",\"patientId\":\"" + patientId + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", patientId, "Linked portal account to patient, link " + l.id());
            return l;
        });
    }

    public PortalLink revoke(TenantContext ctx, String linkId) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            PortalLink l = repo.find(ctx.tenantId(), linkId).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "link not found"));
            if (!l.active()) throw new PatientAccessException(Kind.INVALID, "link is already revoked");
            repo.revoke(ctx.tenantId(), linkId, ctx.actorId(), now());
            events.publish(ctx, null, linkId, "patient_access.portal_link.revoked", "{\"linkId\":\"" + linkId + "\",\"patientId\":\"" + l.patientId() + "\"}");
            audit.record(ctx, null, "UPDATE_PATIENT", l.patientId(), "Revoked portal link " + linkId);
            return repo.find(ctx.tenantId(), linkId).orElseThrow();
        });
    }

    public Paged<PortalLink> links(TenantContext ctx, String patientId, String accountId, String cursor, int limit) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), patientId, accountId, cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- the portal (role patient) -----------------------------------------------------------------------------------------
    /** The patients linked to the caller's account. */
    public List<PortalPatient> myPatients(TenantContext ctx) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> {
            List<PortalPatient> out = new ArrayList<>();
            for (String id : repo.linkedPatientIds(ctx.tenantId(), ctx.actorId())) patients.find(ctx.tenantId(), id, false).ifPresent(p -> out.add(view(p)));
            return out;
        });
    }

    /** One of the caller's linked patients; anything else is 404. */
    public PortalPatient myPatient(TenantContext ctx, String patientId) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> {
            requireLinkedJoined(ctx, patientId);
            return patients.find(ctx.tenantId(), patientId, false).map(PortalService::view).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        });
    }

    /** Contact details a patient may see and change themselves (with the version for If-Match). */
    public record PortalContact(String patientId, String phone, String village, String region, String emergencyContact, String preferredLanguage, long version) {}
    public record ContactChange(String phone, String village, String region, String emergencyContact, String preferredLanguage) {}

    public PortalContact myContact(TenantContext ctx, String patientId) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> { requireLinkedJoined(ctx, patientId); return contact(loadLinked(ctx, patientId)); });
    }

    /**
     * The patient updates their OWN contact details (phone, village, region, emergency contact, preferred language). Identity and clinical fields never change
     * here. If-Match guarded, audited (UPDATE_PATIENT, actor = the patient account) and published to the outbox.
     */
    public PortalContact updateMyContact(TenantContext ctx, String patientId, Long ifMatch, ContactChange in) {
        requireRole(ctx, PORTAL_ROLES);
        if (ifMatch == null) throw new PatientAccessException(Kind.INVALID, "If-Match header is required");
        if (in == null) throw new PatientAccessException(Kind.INVALID, "body is required");
        String phone = text(in.phone(), 60, "phone", true), village = text(in.village(), 200, "village", false), region = text(in.region(), 200, "region", false),
                emergency = text(in.emergencyContact(), 300, "emergencyContact", false);
        Patient.Language lang;
        try { lang = in.preferredLanguage() == null ? null : Patient.Language.fromDb(in.preferredLanguage()); }
        catch (IllegalArgumentException e) { throw new PatientAccessException(Kind.INVALID, "invalid preferredLanguage"); }
        return tx.execute(ctx, () -> {
            requireLinkedJoined(ctx, patientId);
            Patient cur = loadLinked(ctx, patientId);
            if (cur.version() != ifMatch) throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
            Patient next;
            try {
                next = new Patient(cur.id(), cur.facilityId(), cur.clinicNumber(), cur.nationalHealthId(), cur.fullName(), cur.ageYears(), cur.gender(), phone,
                        village != null ? village : cur.village(), region != null ? region : cur.region(), cur.healthDistrict(), cur.coordinates(),
                        emergency != null ? emergency : cur.emergencyContact(), cur.knownAllergies(), cur.chronicConditions(), lang != null ? lang : cur.preferredLanguage(), cur.registeredAt(), ifMatch + 1);
            } catch (RuntimeException e) {
                throw new PatientAccessException(Kind.INVALID, e.getMessage());
            }
            if (!patients.update(ctx.tenantId(), next, ifMatch)) throw new PatientAccessException(Kind.VERSION_CONFLICT, "version mismatch");
            events.publish(ctx, cur.facilityId(), patientId, "patient_access.patient.updated", "{\"patientId\":\"" + patientId + "\",\"source\":\"portal\"}");
            audit.record(ctx, cur.facilityId(), "UPDATE_PATIENT", patientId, "Portal: patient updated own contact details");
            return contact(next);
        });
    }

    private Patient loadLinked(TenantContext ctx, String patientId) {
        return patients.find(ctx.tenantId(), patientId, false).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
    }

    private static PortalContact contact(Patient p) {
        return new PortalContact(p.id(), p.phone(), p.village(), p.region(), p.emergencyContact(), p.preferredLanguage() == null ? null : p.preferredLanguage().db(), p.version());
    }

    private static String text(String v, int max, String what, boolean required) {
        if (v == null || v.isBlank()) { if (required) throw new PatientAccessException(Kind.INVALID, what + " is required"); return null; }
        if (v.trim().length() > max) throw new PatientAccessException(Kind.INVALID, what + " too long (max " + max + ")");
        return v.trim();
    }

    /**
     * Guard for every OTHER module that opens a portal read: call it inside the tenant transaction before returning a patient's data. Throws NOT_FOUND
     * (never FORBIDDEN) unless the caller has role patient AND an active link to the patient.
     */
    public void requireLinkedJoined(TenantContext ctx, String patientId) {
        requireRole(ctx, PORTAL_ROLES);
        if (patientId == null || !repo.isLinked(ctx.tenantId(), ctx.actorId(), patientId)) throw new PatientAccessException(Kind.NOT_FOUND, "patient not found");
    }

    /** For other modules, inside the tenant transaction: the linked patient's registration facility (null when registered tenant-wide). Same 404 rules. */
    public String registrationFacilityJoined(TenantContext ctx, String patientId) {
        requireLinkedJoined(ctx, patientId);
        return loadLinked(ctx, patientId).facilityId();
    }

    private static PortalPatient view(Patient p) {
        return new PortalPatient(p.id(), p.clinicNumber(), p.fullName(), p.ageYears(), p.gender().db(), p.preferredLanguage() == null ? null : p.preferredLanguage().db());
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    public void requirePortalRole(TenantContext ctx) { requireRole(ctx, PORTAL_ROLES); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new PatientAccessException(Kind.FORBIDDEN, "role not permitted");
    }
}
