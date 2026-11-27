package com.opeshealth.outpatient_clinical.application.draft;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.draft.ClinicalDraftRepository.Draft;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.ProgressNote;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesService;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.JsonText;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.handoff.DeviceLinkLookup;
import com.opeshealth.platform.application.handoff.HandoffAudit;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Server drafts and the editing lease for "Continue on another device" (flag api.mobile_practitioner, checked by the controller). Clinician only (the roles
 * that record encounters and write progress notes; placeholders, D37). A draft belongs to ONE user, the same person on phone and PC.
 * <ul>
 * <li>Encounter / treatment: a recorded encounter is insert-only and final, so the draft is a separate row keyed by a client-generated id (UUID) that holds the
 * structured form JSON (max 64 KB) and the current step until the consultation is recorded (status submitted) or discarded. Created by the first PUT (no
 * If-Match), then every PUT needs If-Match = version (412 otherwise).</li>
 * <li>Progress note: REUSES the existing draft note (MobileNotesService): its S/O/A/P text and version are the draft; this row only adds the step and lease.</li>
 * <li>Lease: 60 s (configurable), renewed by heartbeat, held by one end of one of the caller's device links. Another device gets 409 with the holder's label
 * unless it takes over (audited). The lease is advisory UI; If-Match is what prevents a lost update.</li>
 * </ul>
 */
public class ClinicalDraftService {
    public static final Set<String> ROLES = Set.of("clinician");
    public static final Set<String> KINDS = Set.of("encounter", "treatment", "progress_note");
    public static final Set<String> STATUSES = Set.of("open", "submitted", "discarded");
    public static final int FORM_MAX_BYTES = 65_536;
    static final Pattern ID = Pattern.compile("^[A-Za-z0-9._:-]{1,120}$");
    static final Pattern STEP = Pattern.compile("^[a-z0-9_-]{1,60}$");

    public record Lease(String linkId, String device, String label, Instant expiresAt) {}
    public record View(String kind, String id, String patientId, String facilityId, String step, String formJson, String status, Instant updatedAt, long version, Lease lease) {}

    private final TenantScopedTransactions tx;
    private final ClinicalDraftRepository repo;
    private final MobileNotesService notes;
    private final PatientDirectory patients;
    private final DeviceLinkLookup links;
    private final OutpatientEvents events;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Duration leaseTtl;

    public ClinicalDraftService(TenantScopedTransactions tx, ClinicalDraftRepository repo, MobileNotesService notes, PatientDirectory patients, DeviceLinkLookup links,
                                OutpatientEvents events, AuditRecorder audit, Clock clock, Duration leaseTtl) {
        this.tx = tx; this.repo = repo; this.notes = notes; this.patients = patients; this.links = links; this.events = events;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock; this.leaseTtl = leaseTtl;
    }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    public View get(TenantContext ctx, String kind, String id) {
        authorize(ctx);
        kind(kind);
        id(id);
        if ("progress_note".equals(kind)) {
            ProgressNote n = ownDraftNote(ctx, id, false);
            return tx.execute(ctx, () -> noteView(n, repo.find(ctx.tenantId(), kind, id).orElse(null)));
        }
        return tx.execute(ctx, () -> view(ownDraft(ctx, kind, id)));
    }

    /** Encounter / treatment form autosave. */
    public View putForm(TenantContext ctx, String kind, String id, String patientId, String step, String formJson, String status, String ifMatch) {
        authorize(ctx);
        kind(kind);
        if ("progress_note".equals(kind)) throw new Failure(Kind.INVALID, "use the progress note draft");
        id(id);
        step(step);
        String form = form(formJson);
        String st = status == null ? "open" : status;
        if (!STATUSES.contains(st)) throw new Failure(Kind.INVALID, "status must be open, submitted or discarded");
        Long v = optionalVersion(ifMatch);
        return tx.execute(ctx, () -> {
            Instant now = now();
            var cur = repo.find(ctx.tenantId(), kind, id);
            Draft d;
            if (cur.isEmpty()) {
                if (v != null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match sent but this draft does not exist");
                if (!"open".equals(st)) throw new Failure(Kind.INVALID, "a new draft starts open");
                if ("encounter".equals(kind) && repo.recordedEncounterExists(ctx.tenantId(), id)) throw new Failure(Kind.STATE_CONFLICT, "this encounter is already recorded");
                PatientSummary p = patient(ctx, patientId);
                d = new Draft(kind, id, p.facilityId(), p.id(), ctx.actorId(), step, form, "open", null, null, null, null, now, now, 1);
                repo.insert(ctx.tenantId(), d);
            } else {
                Draft c = cur.get();
                if (!c.ownerActor().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "draft not found");
                if (!ctx.canAccessFacility(c.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                if (!"open".equals(c.status())) throw new Failure(Kind.STATE_CONFLICT, "draft already " + c.status());
                if (v == null) throw new Failure(Kind.INVALID, "If-Match header (version) is required to update a draft");
                if (v != c.version()) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + c.version());
                if (patientId != null && !patientId.equals(c.patientId())) throw new Failure(Kind.INVALID, "the patient of a draft cannot change");
                d = new Draft(kind, id, c.facilityId(), c.patientId(), c.ownerActor(), step, form, st, c.leaseLinkId(), c.leaseDevice(), c.leaseLabel(), c.leaseExpiresAt(),
                        c.createdAt(), now, c.version() + 1);
                if (!repo.updateContent(ctx.tenantId(), d, c.version())) throw new Failure(Kind.VERSION_CONFLICT, "draft changed concurrently");
            }
            events.publish(ctx, d.facilityId(), d.id(), "clinical_draft", "outpatient_clinical.clinical_draft.saved",
                    "{\"kind\":\"" + kind + "\",\"draftId\":\"" + JsonText.esc(id) + "\",\"version\":" + d.version() + "}");
            audit.record(ctx, d.facilityId(), "UPDATE_PATIENT", d.patientId(), "Clinical draft (" + kind + ") " + (d.version() == 1 ? "started" : "saved") + (st.equals("open") ? "" : " and " + st));
            return view(d);
        });
    }

    /** Progress note autosave: the note text through MobileNotesService (If-Match = note version), the step here. */
    public View putNote(TenantContext ctx, String id, MobileNotesService.NoteInput in, String step, String ifMatch) {
        authorize(ctx);
        id(id);
        step(step);
        return tx.execute(ctx, () -> {
            ProgressNote n = notes.updateDraft(ctx, id, in, ifMatch);
            Instant now = now();
            var cur = repo.find(ctx.tenantId(), "progress_note", id);
            Draft d;
            if (cur.isEmpty()) {
                d = new Draft("progress_note", id, n.facilityId(), n.patientId(), ctx.actorId(), step, "{}", "open", null, null, null, null, now, now, 1);
                repo.insert(ctx.tenantId(), d);
            } else {
                Draft c = cur.get();
                d = new Draft(c.kind(), c.id(), c.facilityId(), c.patientId(), c.ownerActor(), step, "{}", c.status(), c.leaseLinkId(), c.leaseDevice(), c.leaseLabel(), c.leaseExpiresAt(),
                        c.createdAt(), now, c.version() + 1);
                repo.updateContent(ctx.tenantId(), d, c.version());
            }
            return noteView(n, d);
        });
    }

    /** Takes or renews (heartbeat) the 60 s editing lease for one end of the caller's device link. */
    public Lease lease(TenantContext ctx, String kind, String id, String linkId, String device, boolean takeOver) {
        authorize(ctx);
        kind(kind);
        id(id);
        if (device == null || !Set.of("pc", "phone").contains(device)) throw new Failure(Kind.INVALID, "device must be pc or phone");
        DeviceLinkLookup.LinkLabels link = links.activeLink(ctx, linkId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "device link not found or no longer active"));
        if ("progress_note".equals(kind)) ownDraftNote(ctx, id, true);
        return tx.execute(ctx, () -> {
            Instant now = now();
            Draft d;
            if ("progress_note".equals(kind)) {
                var cur = repo.find(ctx.tenantId(), kind, id);
                if (cur.isEmpty()) {
                    ProgressNote n = ownDraftNote(ctx, id, true);
                    d = new Draft(kind, id, n.facilityId(), n.patientId(), ctx.actorId(), null, "{}", "open", null, null, null, null, now, now, 1);
                    repo.insert(ctx.tenantId(), d);
                } else d = cur.get();
            } else d = ownDraft(ctx, kind, id);
            if (!"open".equals(d.status())) throw new Failure(Kind.STATE_CONFLICT, "draft already " + d.status());
            boolean heldByOther = d.leaseExpiresAt() != null && d.leaseExpiresAt().isAfter(now) && !(link.linkId().equals(d.leaseLinkId()) && device.equals(d.leaseDevice()));
            if (heldByOther && !takeOver) throw new Failure(Kind.STATE_CONFLICT, "being edited on " + d.leaseLabel());
            String label = link.label(device);
            Lease l = new Lease(link.linkId(), device, label, now.plus(leaseTtl));
            repo.setLease(ctx.tenantId(), kind, id, l.linkId(), device, label, l.expiresAt());
            if (heldByOther) audit.record(ctx, d.facilityId(), HandoffAudit.LEASE_TAKEOVER.action(), d.patientId(),
                    HandoffAudit.LEASE_TAKEOVER.details(kind + " " + id + " taken over on " + label + " from " + d.leaseLabel()));
            return l;
        });
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------
    private Draft ownDraft(TenantContext ctx, String kind, String id) {
        Draft d = repo.find(ctx.tenantId(), kind, id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "draft not found"));
        if (!d.ownerActor().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "draft not found");
        if (!ctx.canAccessFacility(d.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return d;
    }

    private ProgressNote ownDraftNote(TenantContext ctx, String id, boolean mustBeDraft) {
        ProgressNote n = notes.note(ctx, id);
        if (!n.author().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "draft not found");
        if (mustBeDraft && !"draft".equals(n.status())) throw new Failure(Kind.STATE_CONFLICT, "progress note already signed");
        return n;
    }

    private View view(Draft d) { return new View(d.kind(), d.id(), d.patientId(), d.facilityId(), d.step(), d.formJson(), d.status(), d.updatedAt(), d.version(), lease(d)); }

    private View noteView(ProgressNote n, Draft d) {
        String form = "{\"template\":" + q(n.template()) + ",\"subjective\":" + q(n.subjective()) + ",\"objective\":" + q(n.objective()) + ",\"assessment\":" + q(n.assessment())
                + ",\"plan\":" + q(n.plan()) + "}";
        return new View("progress_note", n.id(), n.patientId(), n.facilityId(), d == null ? null : d.step(), form, "draft".equals(n.status()) ? "open" : "submitted",
                d == null ? n.createdAt() : d.updatedAt(), n.version(), d == null ? null : lease(d));
    }

    private Lease lease(Draft d) {
        return d.leaseExpiresAt() != null && d.leaseExpiresAt().isAfter(now()) ? new Lease(d.leaseLinkId(), d.leaseDevice(), d.leaseLabel(), d.leaseExpiresAt()) : null;
    }

    private PatientSummary patient(TenantContext ctx, String patientId) {
        if (patientId == null || patientId.isBlank() || patientId.length() > 120) throw new Failure(Kind.INVALID, "patientId is required to start a draft");
        try {
            PatientSummary p = patients.find(ctx, patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return p;
        } catch (OutpatientException e) {
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new Failure(Kind.FORBIDDEN, "role not permitted");
                default -> new Failure(Kind.NOT_FOUND, "patient not found");
            };
        }
    }

    private static String q(String v) { return v == null ? "null" : "\"" + JsonText.esc(v) + "\""; }

    private static void kind(String kind) { if (kind == null || !KINDS.contains(kind)) throw new Failure(Kind.NOT_FOUND, "draft not found"); }
    private static void id(String id) { if (id == null || !ID.matcher(id).matches()) throw new Failure(Kind.NOT_FOUND, "draft not found"); }
    private static void step(String step) { if (step != null && !STEP.matcher(step).matches()) throw new Failure(Kind.INVALID, "step must match ^[a-z0-9_-]{1,60}$"); }

    private static String form(String json) {
        if (json == null || json.isBlank()) return "{}";
        if (json.getBytes(StandardCharsets.UTF_8).length > FORM_MAX_BYTES) throw new Failure(Kind.INVALID, "form too large (max 64 KB)");
        return json;
    }

    static Long optionalVersion(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) return null;
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
