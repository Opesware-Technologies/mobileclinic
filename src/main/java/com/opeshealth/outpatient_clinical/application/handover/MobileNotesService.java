package com.opeshealth.outpatient_clinical.application.handover;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.Cursor;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.Handover;
import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository.ProgressNote;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Mobile practitioner (flag api.mobile_practitioner, checked by the controller): shift handover in SBAR form and the doctor's minimal structured progress note.
 * <ul>
 * <li>Handover (C-16): the outgoing nurse or clinician writes S/B/A/R per patient; a DIFFERENT clinician or nurse (the incoming one) acknowledges it, once. Roles
 * clinician|triage_nurse (placeholders, D37). The list is per facility (the ward list), facility-scoped, newest first.</li>
 * <li>Progress note (C-15): template soap|ward_round|procedure|free; written as a draft and signed by its author (clinician only); a signed note is final. Nurses read.
 * Prescribing and ordering stay on the web (later phase).</li>
 * </ul>
 * Patient identity is read through the patient_access public API and snapshotted (name + clinic number) so lists never show a raw id. Every write is audited and
 * emits an outbox event with ids only (no note text).
 */
public class MobileNotesService {
    public static final Set<String> HANDOVER_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> NOTE_READ_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> NOTE_WRITE_ROLES = Set.of("clinician");
    public static final Set<String> TEMPLATES = Set.of("soap", "ward_round", "procedure", "free");
    static final int SBAR_MAX = 2000;
    static final int NOTE_MAX = 4000;

    public record SbarInput(String patientId, String situation, String background, String assessment, String recommendation) {}
    public record NoteInput(String patientId, String template, String subjective, String objective, String assessment, String plan) {}
    public record HandoverPage(List<Handover> items, String nextCursor) {}

    private final TenantScopedTransactions tx;
    private final MobileNotesRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public MobileNotesService(TenantScopedTransactions tx, MobileNotesRepository repo, PatientDirectory patients, OutpatientEvents events, IdempotencyKeys idempotency,
                              AuditRecorder audit, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    public void authorizeHandover(TenantContext ctx) { requireRole(ctx, HANDOVER_ROLES); }
    public void authorizeNoteRead(TenantContext ctx) { requireRole(ctx, NOTE_READ_ROLES); }
    public void authorizeNoteWrite(TenantContext ctx) { requireRole(ctx, NOTE_WRITE_ROLES); }

    // ---- handover ---------------------------------------------------------------------------------------------------------------
    public HandoverPage handovers(TenantContext ctx, String facilityId, String status, String cursor, int limit) {
        requireRole(ctx, HANDOVER_ROLES);
        Boolean open = status == null || status.isBlank() ? null : switch (status) {
            case "open" -> Boolean.TRUE;
            case "acknowledged" -> Boolean.FALSE;
            default -> throw new Failure(Kind.INVALID, "status must be open or acknowledged");
        };
        Set<String> scope;
        if (facilityId != null && !facilityId.isBlank()) {
            if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            scope = Set.of(facilityId);
        } else scope = ctx.allowedFacilityIds().contains("*") ? null : ctx.allowedFacilityIds();
        Cursor after = decode(cursor);
        int l = Math.max(1, Math.min(limit, 100));
        return tx.execute(ctx, () -> {
            List<Handover> rows = repo.listHandovers(ctx.tenantId(), scope, open, after, l + 1);
            boolean more = rows.size() > l;
            List<Handover> page = more ? rows.subList(0, l) : rows;
            return new HandoverPage(List.copyOf(page), more ? encode(page.get(page.size() - 1)) : null);
        });
    }

    public Handover handover(TenantContext ctx, String id) {
        requireRole(ctx, HANDOVER_ROLES);
        return tx.execute(ctx, () -> loadHandover(ctx, id));
    }

    public Handover writeHandover(TenantContext ctx, SbarInput in, String idempotencyKey) {
        requireRole(ctx, HANDOVER_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        String s = text("situation", in.situation(), SBAR_MAX, true), b = text("background", in.background(), SBAR_MAX, true);
        String a = text("assessment", in.assessment(), SBAR_MAX, true), r = text("recommendation", in.recommendation(), SBAR_MAX, true);
        String hash = IdempotencyKeys.sha256("handover|" + in.patientId() + "|" + s + "|" + b + "|" + a + "|" + r);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadHandover(ctx, prior.get().resultId());
            }
            PatientSummary p = patient(ctx, in.patientId());
            var h = new Handover(UUID.randomUUID().toString(), p.facilityId(), p.id(), p.fullName(), p.clinicNumber(), s, b, a, r, ctx.actorId(), now(), null, null, 1);
            repo.insertHandover(ctx.tenantId(), h);
            events.publish(ctx, p.facilityId(), h.id(), "shift_handover", "outpatient_clinical.handover.written", "{\"handoverId\":\"" + h.id() + "\",\"patientId\":\"" + p.id() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Shift handover (SBAR) written");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, h.id());
            return h;
        });
    }

    /** The incoming clinician or nurse confirms they received the handover. The writer cannot acknowledge their own handover. */
    public Handover acknowledge(TenantContext ctx, String id, String ifMatch) {
        requireRole(ctx, HANDOVER_ROLES);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Handover h = loadHandover(ctx, id);
            if (h.acknowledged()) throw new Failure(Kind.STATE_CONFLICT, "handover already acknowledged");
            if (h.writtenBy().equals(ctx.actorId())) throw new Failure(Kind.UNPROCESSABLE, "the incoming clinician or nurse acknowledges a handover, not its writer");
            if (h.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + h.version());
            Instant at = now();
            if (!repo.acknowledgeHandover(ctx.tenantId(), h.id(), ctx.actorId(), at, v)) throw new Failure(Kind.VERSION_CONFLICT, "handover changed concurrently");
            events.publish(ctx, h.facilityId(), h.id(), "shift_handover", "outpatient_clinical.handover.acknowledged", "{\"handoverId\":\"" + h.id() + "\",\"patientId\":\"" + h.patientId() + "\"}");
            audit.record(ctx, h.facilityId(), "UPDATE_PATIENT", h.patientId(), "Shift handover (SBAR) acknowledged");
            return new Handover(h.id(), h.facilityId(), h.patientId(), h.patientName(), h.clinicNumber(), h.situation(), h.background(), h.assessment(), h.recommendation(),
                    h.writtenBy(), h.writtenAt(), ctx.actorId(), at, v + 1);
        });
    }

    // ---- progress notes ---------------------------------------------------------------------------------------------------------
    public List<ProgressNote> notes(TenantContext ctx, String patientId) {
        requireRole(ctx, NOTE_READ_ROLES);
        return tx.execute(ctx, () -> repo.notesForPatient(ctx.tenantId(), patient(ctx, patientId).id(), 100));
    }

    public ProgressNote writeNote(TenantContext ctx, NoteInput in, String idempotencyKey) {
        requireRole(ctx, NOTE_WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        if (in.template() == null || !TEMPLATES.contains(in.template())) throw new Failure(Kind.INVALID, "template must be one of soap, ward_round, procedure, free");
        String s = text("subjective", in.subjective(), NOTE_MAX, false), o = text("objective", in.objective(), NOTE_MAX, false);
        String a = text("assessment", in.assessment(), NOTE_MAX, false), pl = text("plan", in.plan(), NOTE_MAX, false);
        if (s == null && o == null && a == null && pl == null) throw new Failure(Kind.INVALID, "a progress note needs at least one section");
        String hash = IdempotencyKeys.sha256("note|" + in.patientId() + "|" + in.template() + "|" + s + "|" + o + "|" + a + "|" + pl);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadNote(ctx, prior.get().resultId());
            }
            PatientSummary p = patient(ctx, in.patientId());
            var n = new ProgressNote(UUID.randomUUID().toString(), p.facilityId(), p.id(), p.fullName(), p.clinicNumber(), in.template(), s, o, a, pl, "draft", ctx.actorId(), now(), null, 1);
            repo.insertNote(ctx.tenantId(), n);
            events.publish(ctx, p.facilityId(), n.id(), "progress_note", "outpatient_clinical.progress_note.drafted", "{\"noteId\":\"" + n.id() + "\",\"patientId\":\"" + p.id() + "\"}");
            audit.record(ctx, p.facilityId(), "UPDATE_PATIENT", p.id(), "Progress note drafted (" + in.template() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, n.id());
            return n;
        });
    }

    /**
     * Server autosave of a DRAFT note ("Continue on another device"): only its author, only while it is a draft; If-Match = note version (412 otherwise). The
     * patient cannot change. Audited; outbox event with ids only.
     */
    public ProgressNote updateDraft(TenantContext ctx, String id, NoteInput in, String ifMatch) {
        requireRole(ctx, NOTE_WRITE_ROLES);
        long v = version(ifMatch);
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        if (in.template() == null || !TEMPLATES.contains(in.template())) throw new Failure(Kind.INVALID, "template must be one of soap, ward_round, procedure, free");
        String s = text("subjective", in.subjective(), NOTE_MAX, false), o = text("objective", in.objective(), NOTE_MAX, false);
        String a = text("assessment", in.assessment(), NOTE_MAX, false), pl = text("plan", in.plan(), NOTE_MAX, false);
        if (s == null && o == null && a == null && pl == null) throw new Failure(Kind.INVALID, "a progress note needs at least one section");
        return tx.execute(ctx, () -> {
            ProgressNote n = loadNote(ctx, id);
            if (!"draft".equals(n.status())) throw new Failure(Kind.STATE_CONFLICT, "progress note already signed");
            if (!n.author().equals(ctx.actorId())) throw new Failure(Kind.UNPROCESSABLE, "only the author edits a draft progress note");
            if (in.patientId() != null && !in.patientId().equals(n.patientId())) throw new Failure(Kind.INVALID, "the patient of a progress note cannot change");
            if (n.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + n.version());
            if (!repo.updateDraftNote(ctx.tenantId(), n.id(), in.template(), s, o, a, pl, v)) throw new Failure(Kind.VERSION_CONFLICT, "progress note changed concurrently");
            events.publish(ctx, n.facilityId(), n.id(), "progress_note", "outpatient_clinical.progress_note.draft_updated", "{\"noteId\":\"" + n.id() + "\",\"patientId\":\"" + n.patientId() + "\"}");
            audit.record(ctx, n.facilityId(), "UPDATE_PATIENT", n.patientId(), "Progress note draft updated (" + in.template() + ")");
            return new ProgressNote(n.id(), n.facilityId(), n.patientId(), n.patientName(), n.clinicNumber(), in.template(), s, o, a, pl, "draft", n.author(), n.createdAt(), null, v + 1);
        });
    }

    /** The note as its author sees it for editing (facility-scoped). */
    public ProgressNote note(TenantContext ctx, String id) {
        requireRole(ctx, NOTE_READ_ROLES);
        return tx.execute(ctx, () -> loadNote(ctx, id));
    }

    /** Only the author signs; a signed note is final (database trigger). */
    public ProgressNote sign(TenantContext ctx, String id, String ifMatch) {
        requireRole(ctx, NOTE_WRITE_ROLES);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            ProgressNote n = loadNote(ctx, id);
            if ("signed".equals(n.status())) throw new Failure(Kind.STATE_CONFLICT, "progress note already signed");
            if (!n.author().equals(ctx.actorId())) throw new Failure(Kind.UNPROCESSABLE, "only the author signs a progress note");
            if (n.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + n.version());
            Instant at = now();
            if (!repo.signNote(ctx.tenantId(), n.id(), at, v)) throw new Failure(Kind.VERSION_CONFLICT, "progress note changed concurrently");
            events.publish(ctx, n.facilityId(), n.id(), "progress_note", "outpatient_clinical.progress_note.signed", "{\"noteId\":\"" + n.id() + "\",\"patientId\":\"" + n.patientId() + "\"}");
            audit.record(ctx, n.facilityId(), "UPDATE_PATIENT", n.patientId(), "Progress note signed");
            return new ProgressNote(n.id(), n.facilityId(), n.patientId(), n.patientName(), n.clinicNumber(), n.template(), n.subjective(), n.objective(), n.assessment(), n.plan(),
                    "signed", n.author(), n.createdAt(), at, v + 1);
        });
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------
    private Handover loadHandover(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "handover not found");
        Handover h = repo.findHandover(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "handover not found"));
        if (!ctx.canAccessFacility(h.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return h;
    }

    private ProgressNote loadNote(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "progress note not found");
        ProgressNote n = repo.findNote(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "progress note not found"));
        if (!ctx.canAccessFacility(n.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return n;
    }

    private PatientSummary patient(TenantContext ctx, String patientId) {
        if (patientId == null || patientId.isBlank() || patientId.length() > 120) throw new Failure(Kind.INVALID, "patientId is required");
        try {
            return patients.find(ctx, patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
        } catch (OutpatientException e) {
            throw switch (e.kind()) {
                case FACILITY_FORBIDDEN -> new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                case FORBIDDEN -> new Failure(Kind.FORBIDDEN, "role not permitted");
                default -> new Failure(Kind.NOT_FOUND, "patient not found");
            };
        }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    static String text(String field, String v, int max, boolean required) {
        String t = v == null ? null : v.strip();
        if (t == null || t.isEmpty()) {
            if (required) throw new Failure(Kind.INVALID, field + " is required");
            return null;
        }
        if (t.length() > max) throw new Failure(Kind.INVALID, field + " too long (max " + max + ")");
        return t;
    }

    static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (version) is required");
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
    }

    static String encode(Handover h) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((h.writtenAt() + "|" + h.id()).getBytes(StandardCharsets.UTF_8));
    }

    static Cursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) return null;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 2);
            if (c.length != 2 || c[1].isBlank()) throw new IllegalArgumentException();
            return new Cursor(Instant.parse(c[0]), c[1]);
        } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid cursor"); }
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
