package com.opeshealth.patient_access.application.mobile;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.PortalService;
import com.opeshealth.patient_access.application.mobile.EmergencyContactRepository.Contact;
import com.opeshealth.patient_access.application.mobile.EmergencyContactRepository.DateOfBirth;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Owner decision (mobile registration): date of birth (exact, or "approximate" = an estimated year stored as 1 January of that year) and structured
 * emergency contacts (name, phone, enumerated relationship, one primary). Registration with these details runs in ONE transaction with the patient
 * registration itself (PatientService.register joins it). Flag api.mobile_practitioner (portal read: api.patient_access), checked by the controller.
 * Roles (placeholders, D37): register / date of birth = the patient write roles (admin|clinician); contacts read = the banner floor roles; contacts write
 * admin|clinician|triage_nurse; portal read = the linked patient only. Audited; outbox events carry ids only.
 */
public class PatientDetailsService {
    public static final Set<String> CONTACT_WRITE_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> RELATIONSHIPS = Set.of("parent", "spouse_partner", "child", "sibling", "other_relative", "guardian", "friend", "other");
    static final int MAX_CONTACTS = 5;

    public record ContactInput(String fullName, String phone, String relationship, Boolean primary) {}
    public record DobInput(String dateOfBirth, Boolean approximate) {}
    public record Registered(Patient patient, DateOfBirth dateOfBirth, List<Contact> emergencyContacts) {}

    private final TenantScopedTransactions tx;
    private final PatientService patients;
    private final PatientRepository patientRepo;
    private final EmergencyContactRepository repo;
    private final PatientService.Events events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;
    private PortalService portal;

    public PatientDetailsService(TenantScopedTransactions tx, PatientService patients, PatientRepository patientRepo, EmergencyContactRepository repo, PatientService.Events events,
                                 IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.patients = patients; this.patientRepo = patientRepo; this.repo = repo; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    public PatientDetailsService withPortal(PortalService p) { this.portal = p; return this; }

    public void authorizeRegister(TenantContext ctx) { requireRole(ctx, PatientService.WRITE_ROLES); }
    public void authorizeContactRead(TenantContext ctx) { requireRole(ctx, PatientBannerService.READ_ROLES); }
    public void authorizeContactWrite(TenantContext ctx) { requireRole(ctx, CONTACT_WRITE_ROLES); }

    /** Registers the patient with DOB (required) and 1..5 emergency contacts; the age is computed from the DOB. Same Idempotency-Key = same patient, no duplicate contacts. */
    public Registered register(TenantContext ctx, String facilityId, Patient draft, DobInput dobIn, List<ContactInput> contacts, String idempotencyKey) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        DateOfBirth dob = dob(dobIn);
        if (dob == null) throw new Failure(Kind.INVALID, "dateOfBirth is required");
        List<ContactInput> list = contacts == null ? List.of() : contacts;
        if (list.isEmpty()) throw new Failure(Kind.INVALID, "at least one emergency contact is required");
        if (list.size() > MAX_CONTACTS) throw new Failure(Kind.INVALID, "at most " + MAX_CONTACTS + " emergency contacts");
        List<ContactInput> checked = new ArrayList<>();
        for (ContactInput c : list) checked.add(contact(c));
        if (checked.stream().filter(c -> Boolean.TRUE.equals(c.primary())).count() > 1) throw new Failure(Kind.INVALID, "only one emergency contact can be primary");
        int age = age(dob.date());
        Patient withAge = new Patient(draft.id(), draft.facilityId(), draft.clinicNumber(), draft.nationalHealthId(), draft.fullName(), age, draft.gender(), draft.phone(),
                draft.village(), draft.region(), draft.healthDistrict(), draft.coordinates(), draft.emergencyContact(), draft.knownAllergies(), draft.chronicConditions(),
                draft.preferredLanguage(), draft.registeredAt(), draft.version());
        return tx.execute(ctx, () -> {
            Patient p = patients.register(ctx, facilityId, withAge, idempotencyKey);
            if (!repo.active(ctx.tenantId(), p.id()).isEmpty()) return new Registered(p, repo.dateOfBirth(ctx.tenantId(), p.id()).orElse(null), repo.active(ctx.tenantId(), p.id()));   // idempotent replay
            if (!repo.setDateOfBirth(ctx.tenantId(), p.id(), dob, age, p.version())) throw new Failure(Kind.VERSION_CONFLICT, "patient changed concurrently");
            boolean anyPrimary = checked.stream().anyMatch(c -> Boolean.TRUE.equals(c.primary()));
            for (int i = 0; i < checked.size(); i++) {
                ContactInput c = checked.get(i);
                repo.insert(ctx.tenantId(), newContact(ctx, p, c, anyPrimary ? Boolean.TRUE.equals(c.primary()) : i == 0));
            }
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.emergency_contacts.recorded", "{\"patientId\":\"" + p.id() + "\",\"count\":" + checked.size() + "}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Date of birth" + (dob.approximate() ? " (approximate)" : "") + " and " + checked.size() + " emergency contact(s) recorded at registration");
            Patient fresh = patientRepo.find(ctx.tenantId(), p.id(), false).orElse(p);
            return new Registered(fresh, dob, repo.active(ctx.tenantId(), p.id()));
        });
    }

    public DateOfBirth setDateOfBirth(TenantContext ctx, String patientId, DobInput in, String ifMatch) {
        requireRole(ctx, PatientService.WRITE_ROLES);
        long v = version(ifMatch);
        DateOfBirth dob = dob(in);
        if (dob == null) throw new Failure(Kind.INVALID, "dateOfBirth is required");
        return tx.execute(ctx, () -> {
            Patient p = load(ctx, patientId);
            if (p.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current patient version " + p.version());
            if (!repo.setDateOfBirth(ctx.tenantId(), p.id(), dob, age(dob.date()), v)) throw new Failure(Kind.VERSION_CONFLICT, "patient changed concurrently");
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.date_of_birth.set", "{\"patientId\":\"" + p.id() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Date of birth set" + (dob.approximate() ? " (approximate)" : ""));
            return dob;
        });
    }

    public List<Contact> contacts(TenantContext ctx, String patientId) {
        requireRole(ctx, PatientBannerService.READ_ROLES);
        return tx.execute(ctx, () -> repo.active(ctx.tenantId(), load(ctx, patientId).id()));
    }

    /** The patient's own emergency contacts in the portal (linked patient only; anything else is 404). */
    public List<Contact> portalContacts(TenantContext ctx, String patientId) {
        if (portal == null) throw new Failure(Kind.NOT_FOUND, "portal not configured");
        return tx.execute(ctx, () -> {
            portal.requireLinkedJoined(ctx, patientId);
            return repo.active(ctx.tenantId(), patientId);
        });
    }

    public Contact addContact(TenantContext ctx, String patientId, ContactInput in, String idempotencyKey) {
        requireRole(ctx, CONTACT_WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        ContactInput c = contact(in);
        String hash = IdempotencyKeys.sha256("emergency-contact|" + patientId + "|" + c);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Contact x = repo.find(ctx.tenantId(), patientId, prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(x.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return x;
            }
            Patient p = load(ctx, patientId);
            List<Contact> current = repo.active(ctx.tenantId(), p.id());
            if (current.size() >= MAX_CONTACTS) throw new Failure(Kind.STATE_CONFLICT, "at most " + MAX_CONTACTS + " emergency contacts");
            boolean primary = Boolean.TRUE.equals(c.primary()) || current.isEmpty();
            if (primary) repo.clearPrimary(ctx.tenantId(), p.id());
            Contact x = newContact(ctx, p, c, primary);
            repo.insert(ctx.tenantId(), x);
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.emergency_contact.added", "{\"patientId\":\"" + p.id() + "\",\"contactId\":\"" + x.id() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Emergency contact added (" + c.relationship() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, x.id());
            return x;
        });
    }

    public void removeContact(TenantContext ctx, String patientId, String contactId, String ifMatch) {
        requireRole(ctx, CONTACT_WRITE_ROLES);
        long v = version(ifMatch);
        tx.execute(ctx, () -> {
            Patient p = load(ctx, patientId);
            Contact x = repo.find(ctx.tenantId(), p.id(), contactId == null ? "" : contactId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "emergency contact not found"));
            if (x.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + x.version());
            if (!repo.remove(ctx.tenantId(), x.id(), ctx.actorId(), now(), v)) throw new Failure(Kind.VERSION_CONFLICT, "emergency contact changed concurrently");
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.emergency_contact.removed", "{\"patientId\":\"" + p.id() + "\",\"contactId\":\"" + x.id() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Emergency contact removed (" + x.relationship() + ")");
            return null;
        });
    }

    /** For the banner (inside the caller's transaction). */
    public static Contact primary(List<Contact> active) { return active.stream().filter(Contact::primary).findFirst().orElse(active.isEmpty() ? null : active.get(0)); }

    private Contact newContact(TenantContext ctx, Patient p, ContactInput c, boolean primary) {
        return new Contact(UUID.randomUUID().toString(), p.id(), p.facilityId(), c.fullName(), c.phone(), c.relationship(), primary, now(), ctx.actorId(), 1);
    }

    private Patient load(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "patient not found");
        Patient p = patientRepo.find(ctx.tenantId(), id, false).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    static ContactInput contact(ContactInput in) {
        if (in == null) throw new Failure(Kind.INVALID, "emergency contact is required");
        String name = in.fullName() == null ? "" : in.fullName().strip();
        String phone = in.phone() == null ? "" : in.phone().strip();
        if (name.isEmpty() || name.length() > 200) throw new Failure(Kind.INVALID, "emergency contact name is required (max 200)");
        if (!phone.matches("^\\+?[0-9][0-9 ()-]{5,28}$")) throw new Failure(Kind.INVALID, "emergency contact phone is not a phone number");
        if (in.relationship() == null || !RELATIONSHIPS.contains(in.relationship())) throw new Failure(Kind.INVALID, "relationship must be one of " + String.join(", ", new java.util.TreeSet<>(RELATIONSHIPS)));
        return new ContactInput(name, phone, in.relationship(), Boolean.TRUE.equals(in.primary()));
    }

    DateOfBirth dob(DobInput in) {
        if (in == null || in.dateOfBirth() == null || in.dateOfBirth().isBlank()) return null;
        LocalDate d;
        try { d = LocalDate.parse(in.dateOfBirth().trim()); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "dateOfBirth must be YYYY-MM-DD"); }
        boolean approx = Boolean.TRUE.equals(in.approximate());
        if (approx) d = LocalDate.of(d.getYear(), 1, 1);   // an estimated year: kept as 1 January, flagged approximate
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        if (d.isAfter(today)) throw new Failure(Kind.INVALID, "dateOfBirth is in the future");
        if (Period.between(d, today).getYears() > 130) throw new Failure(Kind.INVALID, "dateOfBirth is more than 130 years ago");
        return new DateOfBirth(d, approx);
    }

    private int age(LocalDate dob) { return Period.between(dob, LocalDate.now(clock.withZone(ZoneOffset.UTC))).getYears(); }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (version) is required");
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
