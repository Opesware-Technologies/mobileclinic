package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.PatientReadAudit;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Quoted in-app items (references, never content). Authorisation is ALWAYS decided at read time by the source module, as the reader:
 * <ul>
 * <li>quote (send): the SENDER must be able to read the item now through the same source read; otherwise 422 "you can only quote items you can read"
 *     (no hint whether it exists). The stored reference is {type, id, version-at-quote, generic label}.</li>
 * <li>open (read): re-authorised for the READER (staff: source module RBAC + facility; patient: own linked patient + released only). Permitted: live content +
 *     whether it changed since it was quoted, audited as a sensitive read. Not permitted: a generic "Clinical item" with NO type, id or label, and the denied
 *     attempt is audited.</li>
 * </ul>
 */
public class QuotedItems {
    public static final String GENERIC_LABEL = "Clinical item";
    public static final int MAX_REFS = 5;

    public record RefInput(String type, String id) {}
    public record Ref(String type, String id, String version, String label) {}
    /** What a reader gets. When {@code cleared} is false every other field except {@code label} (= "Clinical item") is null. */
    public record Opened(boolean cleared, String type, String label, String id, String quotedVersion, String currentVersion, Boolean changedSinceQuoted, String title, Map<String, Object> content) {
        static Opened denied() { return new Opened(false, null, GENERIC_LABEL, null, null, null, null, null, null); }
    }
    /** A quote accepted for sending, with the patient it belongs to (for the conversation's patient context check). */
    public record Accepted(Ref ref, String patientId, String facilityId) {}

    private final Map<String, QuotedItemSource> sources = new LinkedHashMap<>();
    private final TenantFeatureFlags flags;
    private PatientReadAudit reads = PatientReadAudit.NONE;
    private AuditRecorder audit = AuditRecorder.NONE;

    public QuotedItems(List<QuotedItemSource> sources, TenantFeatureFlags flags) {
        for (QuotedItemSource s : sources) this.sources.putIfAbsent(s.type(), s);
        this.flags = flags;
    }

    public QuotedItems withAudit(AuditRecorder a, PatientReadAudit r) { this.audit = Objects.requireNonNull(a); this.reads = Objects.requireNonNull(r); return this; }

    /** The item types this deployment can quote, for the given audience. */
    public List<Map<String, Object>> types(boolean patient) {
        return sources.values().stream().filter(s -> !patient || s.patientReadable()).map(s -> Map.<String, Object>of("type", s.type(), "label", s.label())).toList();
    }

    /** Whether a type can be opened by a patient in the portal. */
    public boolean patientVisible(String type) { QuotedItemSource s = sources.get(type); return s != null && s.patientReadable(); }

    // ---- quoting (send side) ----
    public List<Accepted> acceptStaff(TenantContext ctx, List<RefInput> in) {
        return accept(in, (s, r) -> s.read(ctx, r.id()), ctx);
    }

    public List<Accepted> acceptPatient(TenantContext ctx, String patientId, List<RefInput> in) {
        return accept(in, (s, r) -> { if (!s.patientReadable()) throw new UnsupportedOperationException(); return s.readAsPatient(ctx, patientId, r.id()); }, ctx);
    }

    private List<Accepted> accept(List<RefInput> in, java.util.function.BiFunction<QuotedItemSource, RefInput, QuotedItemSource.Item> read, TenantContext ctx) {
        if (in == null || in.isEmpty()) return List.of();
        if (in.size() > MAX_REFS) throw new EngagementException(Kind.INVALID, "at most " + MAX_REFS + " quoted items per message");
        return in.stream().map(r -> {
            if (r == null || r.type() == null || r.id() == null || r.id().isBlank() || r.id().length() > 300) throw new EngagementException(Kind.INVALID, "quoted item needs type and id");
            QuotedItemSource s = sources.get(r.type());
            if (s == null) throw new EngagementException(Kind.INVALID, "unknown quoted item type");
            QuotedItemSource.Item item = flagOn(ctx, s) ? safeRead(() -> read.apply(s, r)) : null;
            if (item == null) throw new EngagementException(Kind.INVALID, "you can only quote items you can read");
            return new Accepted(new Ref(s.type(), r.id(), item.version(), s.label()), item.patientId(), item.facilityId());
        }).toList();
    }

    // ---- opening (read side) ----
    public Opened openStaff(TenantContext ctx, Ref ref, String messageId) {
        QuotedItemSource s = sources.get(ref.type());
        QuotedItemSource.Item item = s != null && flagOn(ctx, s) ? safeRead(() -> s.read(ctx, ref.id())) : null;
        return finish(ctx, s, ref, item, messageId, "care");
    }

    public Opened openPatient(TenantContext ctx, String patientId, Ref ref, String messageId) {
        QuotedItemSource s = sources.get(ref.type());
        QuotedItemSource.Item item = s != null && s.patientReadable() && flagOn(ctx, s) ? safeRead(() -> s.readAsPatient(ctx, patientId, ref.id())) : null;
        if (item != null && item.patientId() != null && !item.patientId().equals(patientId)) item = null;   // belt and braces: only the patient's own data
        return finish(ctx, s, ref, item, messageId, "self");
    }

    private Opened finish(TenantContext ctx, QuotedItemSource s, Ref ref, QuotedItemSource.Item item, String messageId, String purpose) {
        if (item == null) {
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", messageId, "Quoted item not cleared for reader (message " + messageId + ")");
            reads.record(ctx, new PatientReadAudit.Read("quoted_item_denied", messageId, null, null, "view", "denied", 0));
            return Opened.denied();
        }
        reads.record(ctx, new PatientReadAudit.Read("quoted_" + s.type(), item.id(), item.patientId(), item.facilityId(), "view", purpose, null));
        Boolean changed = ref.version() == null || item.version() == null ? null : !ref.version().equals(item.version());
        return new Opened(true, s.type(), s.label(), item.id(), ref.version(), item.version(), changed, item.title(), item.content());
    }

    private boolean flagOn(TenantContext ctx, QuotedItemSource s) { return s.flag() == null || flags == null || flags.isEnabled(ctx, s.flag()); }

    /** Any failure of the source read (forbidden, facility, not found, not released, unsupported) is "not cleared"; the reason is never surfaced. */
    private static QuotedItemSource.Item safeRead(java.util.function.Supplier<QuotedItemSource.Item> r) {
        try { return r.get(); } catch (RuntimeException e) { return null; }
    }
}
