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

    /** Default legal age at which a guardian link on a minor lapses when the tenant has no portal_policy row. VERIFICATION REQUIRED per jurisdiction. */
    public static final int DEFAULT_AGE_OF_MAJORITY = 21;

    private com.opeshealth.platform.application.PatientReadAudit reads = com.opeshealth.platform.application.PatientReadAudit.NONE;
    private PortalAccess access = PortalAccess.NONE;
    private int defaultAgeOfMajority = DEFAULT_AGE_OF_MAJORITY;

    /** S-09: portal reads of every module are audited here (the one guard they all pass through). */
    public PortalService withReadAudit(com.opeshealth.platform.application.PatientReadAudit r) { this.reads = r == null ? com.opeshealth.platform.application.PatientReadAudit.NONE : r; return this; }
    /** S-11: the current portal area (scope) of the request. */
    public PortalService withAccess(PortalAccess a) { this.access = a == null ? PortalAccess.NONE : a; return this; }
    public PortalService withDefaultAgeOfMajority(int age) {
        if (age < 14 || age > 25) throw new IllegalArgumentException("age of majority must be 14-25");
        this.defaultAgeOfMajority = age; return this;
    }

    /** S-11: admin link request. {@code relationship} self|guardian|caregiver (default self); {@code scopes} null = all areas; {@code validUntil} optional. */
    public record LinkRequest(String patientId, String accountId, String relationship, java.util.Set<String> scopes, Instant validUntil) {}

    // ---- administration ---------------------------------------------------------------------------------------------------
    /** Links an account to a patient the admin may see. Idempotent: an existing active link is returned unchanged. */
    public PortalLink link(TenantContext ctx, String patientId, String accountId) { return link(ctx, new LinkRequest(patientId, accountId, null, null, null)); }

    public void requireManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }

    /**
     * S-11: links an account with a relationship, optional scopes and expiry. A guardian link on a MINOR always ends at the age of majority (the earlier of
     * the requested end and the majority date); a caregiver link needs an explicit end. Idempotent: an existing usable link of the same account is returned.
     */
    public PortalLink link(TenantContext ctx, LinkRequest in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null) throw new PatientAccessException(Kind.INVALID, "body is required");
        String patientId = in.patientId(), accountId = in.accountId();
        if (patientId == null || patientId.isBlank()) throw new PatientAccessException(Kind.INVALID, "patient is required");
        if (accountId == null || accountId.isBlank()) throw new PatientAccessException(Kind.INVALID, "account is required");
        PortalLink.Relationship rel;
        try { rel = in.relationship() == null ? PortalLink.Relationship.SELF : PortalLink.Relationship.fromDb(in.relationship()); }
        catch (IllegalArgumentException e) { throw new PatientAccessException(Kind.INVALID, "relationship must be self, guardian or caregiver"); }
        if (in.scopes() != null && (in.scopes().isEmpty() || !PortalLink.SCOPES.containsAll(in.scopes())))
            throw new PatientAccessException(Kind.INVALID, "scopes must be a non-empty subset of " + new java.util.TreeSet<>(PortalLink.SCOPES));
        if (rel == PortalLink.Relationship.SELF && in.scopes() != null) throw new PatientAccessException(Kind.INVALID, "a self link is never scoped");
        if (rel == PortalLink.Relationship.CAREGIVER && in.validUntil() == null) throw new PatientAccessException(Kind.INVALID, "a caregiver link needs validUntil");
        Instant now = now();
        if (in.validUntil() != null && !in.validUntil().isAfter(now)) throw new PatientAccessException(Kind.INVALID, "validUntil must be in the future");
        return tx.execute(ctx, () -> {
            Patient p = patients.find(ctx.tenantId(), patientId, false).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new PatientAccessException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            var existing = repo.findActive(ctx.tenantId(), accountId.trim(), patientId);
            if (existing.isPresent() && existing.get().usable(now)) return existing.get();
            if (existing.isPresent()) repo.revoke(ctx.tenantId(), existing.get().id(), ctx.actorId(), now, "admin");   // expired: replaced
            int majority = ageOfMajorityJoined(ctx);
            Instant until = in.validUntil();
            if (rel == PortalLink.Relationship.GUARDIAN && p.ageYears() < majority) {
                Instant m = majorityInstant(p, majority, now);
                if (!m.isAfter(now)) throw new PatientAccessException(Kind.INVALID, "the patient has reached the age of majority; a guardian link is not allowed");
                until = until == null || m.isBefore(until) ? m : until;
            }
            PortalLink l = new PortalLink(UUID.randomUUID().toString(), patientId, accountId.trim(), PortalLink.Status.ACTIVE, ctx.actorId(), now, null, null, rel, in.scopes(), until);
            repo.insert(ctx.tenantId(), l);
            events.publish(ctx, p.facilityId(), l.id(), "patient_access.portal_link.created", "{\"linkId\":\"" + l.id() + "\",\"patientId\":\"" + patientId + "\",\"relationship\":\"" + rel.db() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", patientId, "Linked portal account to patient, link " + l.id() + " (" + rel.db() + ")");
            return l;
        });
    }

    /**
     * Majority date from the recorded age (no date of birth is held): the EARLIER of "registration + years left at registration" and "now + years left",
     * so a stale age can only end a guardian link early, never late.
     */
    static Instant majorityInstant(Patient p, int majority, Instant now) {
        int left = Math.max(0, majority - p.ageYears());
        java.time.ZonedDateTime fromNow = now.atZone(java.time.ZoneOffset.UTC).plusYears(left);
        Instant m = fromNow.toInstant();
        if (p.registeredAt() != null) {
            Instant fromReg = p.registeredAt().atZone(java.time.ZoneOffset.UTC).plusYears(left).toInstant();
            if (fromReg.isBefore(m)) m = fromReg;
        }
        return m;
    }

    private int ageOfMajorityJoined(TenantContext ctx) { return repo.ageOfMajority(ctx.tenantId()).orElse(defaultAgeOfMajority); }

    // ---- per-tenant portal policy (admin) -----------------------------------------------------------------------------------
    public record PortalPolicy(int ageOfMajority, boolean configured) {}

    public PortalPolicy policy(TenantContext ctx) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> repo.ageOfMajority(ctx.tenantId()).map(a -> new PortalPolicy(a, true)).orElse(new PortalPolicy(defaultAgeOfMajority, false)));
    }

    /** Sets the tenant's age of majority (14-25). Existing guardian links keep their stored end; new links use the new age. Audited. */
    public PortalPolicy setPolicy(TenantContext ctx, Integer ageOfMajority) {
        requireRole(ctx, MANAGE_ROLES);
        if (ageOfMajority == null || ageOfMajority < 14 || ageOfMajority > 25) throw new PatientAccessException(Kind.INVALID, "ageOfMajority must be 14-25");
        return tx.execute(ctx, () -> {
            repo.setAgeOfMajority(ctx.tenantId(), ageOfMajority, ctx.actorId(), now());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "portal_policy", "Portal age of majority set to " + ageOfMajority);
            return new PortalPolicy(ageOfMajority, true);
        });
    }

    public PortalLink revoke(TenantContext ctx, String linkId) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            PortalLink l = repo.find(ctx.tenantId(), linkId).orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "link not found"));
            if (!l.active()) throw new PatientAccessException(Kind.INVALID, "link is already revoked");
            repo.revoke(ctx.tenantId(), linkId, ctx.actorId(), now(), "admin");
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
            for (String id : repo.usablePatientIds(ctx.tenantId(), ctx.actorId(), now())) patients.find(ctx.tenantId(), id, false).ifPresent(p -> out.add(view(p)));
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
        if (patientId == null) throw new PatientAccessException(Kind.NOT_FOUND, "patient not found");
        PortalAccess.Access a = access.current();
        // S-11: active, not expired, and scoped to this portal area; any miss is the same 404 as a foreign patient
        PortalLink l = repo.findUsable(ctx.tenantId(), ctx.actorId(), patientId, now()).filter(x -> x.allows(a.scope()))
                .orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        // S-09: portal reads are audited (ids only; proxy access is distinguishable by the purpose = relationship)
        if (a.read()) reads.record(ctx, new com.opeshealth.platform.application.PatientReadAudit.Read("portal_" + (a.scope() == null ? "unknown" : a.scope()), patientId, patientId, null, "view", l.relationship().db(), null));
    }

    // ---- S-11: the adult patient manages who else can see their record ----------------------------------------------------
    public record LinkSummary(String id, String relationship, java.util.List<String> scopes, String status, Instant linkedAt, Instant validUntil, Instant revokedAt, boolean self) {}

    /** The links on the caller's OWN record (caller must hold a usable SELF link and be an adult); account ids are not shown. */
    public List<LinkSummary> linksOnMyRecord(TenantContext ctx, String patientId) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> {
            PortalLink mine = requireAdultSelf(ctx, patientId);
            return repo.forPatient(ctx.tenantId(), patientId, 100).stream().map(l -> new LinkSummary(l.id(), l.relationship().db(),
                    l.scopes() == null ? null : l.scopes().stream().sorted().toList(), l.usable(now()) ? "active" : (l.active() ? "expired" : "revoked"),
                    l.linkedAt(), l.validUntil(), l.revokedAt(), l.id().equals(mine.id()))).toList();
        });
    }

    /** An adult patient revokes a guardian/caregiver link on their own record. Audited and published. Their own self link cannot be revoked here. */
    public LinkSummary revokeOnMyRecord(TenantContext ctx, String patientId, String linkId) {
        requireRole(ctx, PORTAL_ROLES);
        return tx.execute(ctx, () -> {
            PortalLink mine = requireAdultSelf(ctx, patientId);
            PortalLink l = repo.find(ctx.tenantId(), linkId == null ? "" : linkId).filter(x -> x.patientId().equals(patientId))
                    .orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "link not found"));
            if (l.id().equals(mine.id()) || l.relationship() == PortalLink.Relationship.SELF) throw new PatientAccessException(Kind.INVALID, "your own access is ended by the clinic, not here");
            if (!l.active()) throw new PatientAccessException(Kind.INVALID, "link is already revoked");
            Instant at = now();
            repo.revoke(ctx.tenantId(), l.id(), ctx.actorId(), at, "patient");
            Patient p = loadLinked(ctx, patientId);
            events.publish(ctx, p.facilityId(), l.id(), "patient_access.portal_link.revoked", "{\"linkId\":\"" + l.id() + "\",\"patientId\":\"" + patientId + "\",\"by\":\"patient\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", patientId, "Portal: patient revoked " + l.relationship().db() + " link " + l.id());
            return new LinkSummary(l.id(), l.relationship().db(), l.scopes() == null ? null : l.scopes().stream().sorted().toList(), "revoked", l.linkedAt(), l.validUntil(), at, false);
        });
    }

    private PortalLink requireAdultSelf(TenantContext ctx, String patientId) {
        if (patientId == null) throw new PatientAccessException(Kind.NOT_FOUND, "patient not found");
        PortalLink mine = repo.findUsable(ctx.tenantId(), ctx.actorId(), patientId, now()).filter(l -> l.relationship() == PortalLink.Relationship.SELF)
                .orElseThrow(() -> new PatientAccessException(Kind.NOT_FOUND, "patient not found"));
        Patient p = loadLinked(ctx, patientId);
        if (p.ageYears() < ageOfMajorityJoined(ctx)) throw new PatientAccessException(Kind.FORBIDDEN, "only an adult patient can manage access to their record");
        return mine;
    }

    /** S-07: the patient's registered phone (for mobile-money payer checks); same 404 rules as {@link #requireLinkedJoined}. */
    public String registeredPhoneJoined(TenantContext ctx, String patientId) {
        requireLinkedJoined(ctx, patientId);
        return loadLinked(ctx, patientId).phone();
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
