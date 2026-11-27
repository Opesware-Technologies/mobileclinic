package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.PatientDirectory;
import com.opeshealth.patient_engagement.application.SecureCommsRepository;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository.*;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts.ChartFiling;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts.Push;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts.StaffEntry;
import com.opeshealth.patient_engagement.application.messaging.MessagingPorts.StaffLookup;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems.Accepted;
import com.opeshealth.patient_engagement.application.messaging.QuotedItems.RefInput;
import com.opeshealth.patient_engagement.domain.SecureComms.Escalation;
import com.opeshealth.patient_engagement.domain.SecureComms.OnCall;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Clinical secure messaging between staff (extends Module 74 secure comms: its on-call roster and escalation records are reused).
 * <ul>
 * <li>Roles (placeholders, D37): messaging = every floor/desk staff role {@link #STAFF_ROLES}; settings = admin; save-to-chart = clinician (the progress-note
 *     author role). The role is checked BEFORE any header or body is read.</li>
 * <li>Conversations: direct (get-or-create per pair), group, department, consult (routed to the department's current on-call), care_team (get-or-create per
 *     patient/encounter). A conversation with a patient context pins the patient banner in the app, which the app reads through the banner endpoint (its own
 *     RBAC and sensitive-read audit).</li>
 * <li>Care-team access is need-to-know: being able to read the patient is NOT enough to join an existing care team (the codebase has no care-relationship
 *     source such as an attending/ward assignment to derive one from). Staff join an existing care team only (a) when invited by a member
 *     ({@link #addMembers}) or (b) through audited emergency ("break-glass") access with a mandatory stated purpose: recorded in cm_break_glass, audited,
 *     announced in the conversation ("break_glass:&lt;name&gt;") and pushed to every existing member (message.break_glass, bypasses mute). Anyone else gets 403.</li>
 * <li>History: a member invited later sees only messages sent from their join onwards unless the inviter sets {@code includeHistory}; creators, consult
 *     on-call routing, escalation targets and break-glass access see the whole history (break-glass exists to give the emergency reader the record, and is
 *     alerted and audited for exactly that reason).</li>
 * <li>Members are validated against the workforce messaging directory (active staff with a login in the caller's tenant + facility scope): patients, unknown
 *     or out-of-scope ids are refused (400).</li>
 * <li>Medical semantics: priority routine|urgent|stat; urgent, STAT and consult requests require acknowledgement ("Acknowledged by X at T"); read receipts
 *     for all; structured templates (SBAR, consult request, result notification, handover note, callback request) validated per template.</li>
 * <li>Escalation: unacknowledged urgent/STAT messages escalate after the TENANT-configured interval (null = never) to the current on-call of the
 *     conversation's department (or of its facility), recorded as a secure-comms escalation; the on-call person joins the conversation.</li>
 * <li>Retention / legal hold: nothing is hard-deleted; "delete for me" hides a message for one member only. Every write is audited.</li>
 * <li>No free-text clinical orders: chat is not an order channel (the app shows a notice; orders go through ordering).</li>
 * <li>Push: generic keys only (message.new / message.urgent / message.stat), never names or clinical text. Urgent/STAT bypass mute.</li>
 * </ul>
 */
public class ClinicalMessagingService {
    /**
     * feat/rbac-tightening (owner-approved): conversation CONTENT is clinical. Cashier removed (no billing-only channel exists, so none is kept); admin removed
     * (an admin reads a care-team conversation of ONE patient only through an active break-glass session); ward_nurse added (same messaging as triage_nurse).
     */
    public static final Set<String> STAFF_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer");
    /** Non-content reads (staff directory, on-call, item types, escalation settings): the messaging staff plus admin, who configures them. */
    public static final Set<String> DIRECTORY_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public ClinicalMessagingService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }
    public static final Set<String> ADMIN_ROLES = Set.of("admin");
    public static final Set<String> CHART_ROLES = Set.of("clinician");
    /** RBAC audit: emergency entry into a patient's care team (full history) is for clinical desks only; cashier stays need-to-know (invitation only). */
    public static final Set<String> BREAK_GLASS_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer");
    public static final Set<String> KINDS = Set.of("direct", "group", "care_team", "department", "consult");
    public static final Set<String> PRIORITIES = Set.of("routine", "urgent", "stat");
    public static final Map<String, List<String>> TEMPLATES = Map.of(
            "sbar", List.of("situation", "background", "assessment", "recommendation"),
            "consult_request", List.of("question", "urgency", "reason", "specialty"),
            "result_notification", List.of("summary", "action"),
            "handover_note", List.of("summary", "outstanding", "risks"),
            "callback_request", List.of("reason", "callbackBy", "extension"));
    private static final Map<String, List<String>> REQUIRED = Map.of(
            "sbar", List.of("situation", "recommendation"),
            "consult_request", List.of("question", "urgency", "reason"),
            "result_notification", List.of("summary"),
            "handover_note", List.of("summary"),
            "callback_request", List.of("reason"));
    static final int BODY_MAX = 4000, FIELD_MAX = 2000, MAX_MEMBERS = 100, PURPOSE_MIN = 10, PURPOSE_MAX = 500;
    public static final String SYSTEM_ACTOR = "system:clinical-messaging";
    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    public record MemberInput(String actorId, String displayName) {}
    /** {@code breakGlassPurpose}: care_team only; required to enter an EXISTING care team the caller was not invited to (emergency access, audited and alerted). */
    public record ConversationInput(String kind, String title, String facilityId, String patientId, String encounterId, String department, List<MemberInput> members,
                                    String breakGlassPurpose) {
        public ConversationInput(String kind, String title, String facilityId, String patientId, String encounterId, String department, List<MemberInput> members) {
            this(kind, title, facilityId, patientId, encounterId, department, members, null);
        }
    }
    /**
     * {@code purposeCode}: required when the message shares patient data (a quoted item that belongs to a patient, or any message in a patient conversation):
     * a code of the tenant's purpose list ({@link #purposes}); {@code purposeText}: optional free text (required for codes that say so, e.g. "other"); kept in
     * the disclosure log only, the audit chain records its length and SHA-256.
     * {@code attachments}: ids of the sender's own unsent uploads in this conversation ({@link ChatAttachmentService}).
     */
    public record SendInput(String body, String priority, String template, Map<String, String> fields, List<RefInput> items, String purposeCode, String purposeText, List<String> attachments) {
        public SendInput(String body, String priority, String template, Map<String, String> fields, List<RefInput> items) { this(body, priority, template, fields, items, null, null, null); }
        public SendInput(String body, String priority, String template, Map<String, String> fields, List<RefInput> items, String purposeCode, String purposeText) { this(body, priority, template, fields, items, purposeCode, purposeText, null); }
        public SendInput(String body, String priority, String template, Map<String, String> fields, List<RefInput> items, List<String> attachments) { this(body, priority, template, fields, items, null, null, attachments); }
    }
    /** Built-in purpose list (used until the tenant configures its own). Codes are stable; labels are English (the app localises by code). */
    public static final List<ChatDisclosures.Purpose> DEFAULT_PURPOSES = List.of(
            new ChatDisclosures.Purpose("consult", "Consult", false, true, 0), new ChatDisclosures.Purpose("second_opinion", "Second opinion", false, true, 1),
            new ChatDisclosures.Purpose("handover", "Handover", false, true, 2), new ChatDisclosures.Purpose("referral", "Referral", false, true, 3),
            new ChatDisclosures.Purpose("medication_query", "Medication query", false, true, 4), new ChatDisclosures.Purpose("result_review", "Result review", false, true, 5),
            new ChatDisclosures.Purpose("other", "Other (state the purpose)", true, true, 6));
    public static final Set<String> RESOLUTION_STATUSES = Set.of("resolved", "not_needed");
    public static final int PURPOSE_TEXT_MAX = 500;
    public record PurposeList(List<ChatDisclosures.Purpose> purposes, int version, boolean configured) {}
    public record Detail(Conversation conversation, List<Member> members, boolean muted, List<OnCall> routedTo) {}
    public record ReceiptView(String actorId, String name, Instant readAt, Instant ackAt) {}
    public record MessageView(Message message, Map<String, String> fields, boolean mine, int readCount, List<ReceiptView> acks, Instant myReadAt, Instant myAckAt,
                              List<ChatAttachmentService.View> attachments) {}
    /** An acknowledgement with the acknowledger's worklist items it created or joined (empty for an FYI / plain message). */
    public record AckResult(MessageView view, List<String> worklistItemIds) {}
    public record MessagePage(List<MessageView> items, Long oldestSeq, Long newestSeq) {}

    private final TenantScopedTransactions tx;
    private final ClinicalMessagingRepository repo;
    private final SecureCommsRepository comms;
    private final PatientDirectory patients;
    private final QuotedItems quotes;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private StaffLookup staff = new StaffLookup() {
        public List<StaffEntry> search(TenantContext c, String q, String d, String t, int l) { return List.of(); }
        public Optional<StaffEntry> byActor(TenantContext c, String a) { return Optional.empty(); }
        public Optional<StaffEntry> messageable(TenantContext c, String a) { return Optional.empty(); }   // no directory wired: nobody can be added (fail closed)
    };
    private ChartFiling chart;
    private Push push = Push.NONE;
    private MessagingPorts.Worklist worklist = MessagingPorts.Worklist.NONE;
    private AuditRecorder audit = AuditRecorder.NONE;
    private ChatDisclosures disclosures;
    private ChatAttachmentService attachments;

    public ClinicalMessagingService(TenantScopedTransactions tx, ClinicalMessagingRepository repo, SecureCommsRepository comms, PatientDirectory patients, QuotedItems quotes,
                                    IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.comms = comms; this.patients = patients; this.quotes = quotes; this.idempotency = idempotency; this.clock = clock;
    }

    public ClinicalMessagingService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }
    public ClinicalMessagingService withStaff(StaffLookup s) { this.staff = java.util.Objects.requireNonNull(s); return this; }
    public ClinicalMessagingService withChart(ChartFiling c) { this.chart = c; return this; }
    public ClinicalMessagingService withWorklist(MessagingPorts.Worklist w) { this.worklist = w == null ? MessagingPorts.Worklist.NONE : w; return this; }
    /** File attachments (images / PDF); without it a send carrying attachment ids is refused. */
    public ClinicalMessagingService withAttachments(ChatAttachmentService a) { this.attachments = a; return this; }
    public ClinicalMessagingService withPush(Push p) { this.push = p == null ? Push.NONE : p; return this; }
    public ClinicalMessagingService withDisclosures(ChatDisclosures d) { this.disclosures = d; return this; }

    public void authorize(TenantContext ctx) { role(ctx, STAFF_ROLES); }
    public void authorizeDirectory(TenantContext ctx) { role(ctx, DIRECTORY_ROLES); }
    public void authorizeAdmin(TenantContext ctx) { role(ctx, ADMIN_ROLES); }
    public void authorizeChart(TenantContext ctx) { role(ctx, CHART_ROLES); }
    public QuotedItems quotes() { return quotes; }

    // ---- directory & on-call ----
    public List<StaffEntry> directory(TenantContext ctx, String q, String department, String title, int limit) {
        authorizeDirectory(ctx);
        String text = blank(q);
        if (text != null && (text.length() < 2 || text.length() > 100)) throw invalid("q must be 2-100 characters");
        return tx.execute(ctx, () -> staff.search(ctx, text, blank(department), blank(title), bound(limit, 50)));
    }

    public List<OnCall> onCall(TenantContext ctx, String department) {
        authorizeDirectory(ctx);
        return tx.execute(ctx, () -> comms.onCallAt(ctx.tenantId(), now(), blank(department), ctx.allowedFacilityIds()));
    }

    // ---- conversations ----
    public Page<Summary> conversations(TenantContext ctx, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> repo.conversations(ctx.tenantId(), ctx.actorId(), ctx.allowedFacilityIds(), cursor, bound(limit, 100)));
    }

    public Detail create(TenantContext ctx, ConversationInput in, String key) {
        authorize(ctx);
        if (in == null) throw invalid("request body is required");
        if (in.kind() == null || !KINDS.contains(in.kind())) throw invalid("kind must be one of direct, group, care_team, department, consult");
        requireKey(key);
        String facility = blank(in.facilityId());
        if (facility != null && !ctx.canAccessFacility(facility)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        Map<String, Member> members = new LinkedHashMap<>();
        Instant at = now();
        members.put(ctx.actorId(), new Member(ctx.actorId(), selfName(ctx), at, "creator", false, null));
        List<String> requested = new ArrayList<>();
        if (in.members() != null) for (MemberInput m : in.members()) {
            if (m == null || blank(m.actorId()) == null || m.actorId().trim().length() > 120) throw invalid("member actorId is required");
            if (blank(m.displayName()) != null && m.displayName().trim().length() > 200) throw invalid("member displayName is too long");
            String a = m.actorId().trim();
            if (!a.equals(ctx.actorId()) && !requested.contains(a)) requested.add(a);
        }
        if (requested.size() + 1 > MAX_MEMBERS) throw invalid("too many members");
        String purpose = blank(in.breakGlassPurpose());
        if (purpose != null) {
            if (!"care_team".equals(in.kind())) throw invalid("breakGlassPurpose applies to care-team conversations only");
            if (purpose.length() < PURPOSE_MIN || purpose.length() > PURPOSE_MAX) throw invalid("breakGlassPurpose must be " + PURPOSE_MIN + "-" + PURPOSE_MAX + " characters");
        }
        String patientId = blank(in.patientId()), encounterId = blank(in.encounterId()), department = blank(in.department());
        String title = blank(in.title());
        String contextKey = null;
        switch (in.kind()) {
            case "direct" -> {
                if (requested.size() != 1) throw invalid("a direct conversation has exactly one other member");
                contextKey = "direct:" + String.join("|", new java.util.TreeSet<>(List.of(ctx.actorId(), requested.get(0))));
                if (title == null) title = "Direct";
            }
            case "care_team" -> {
                if (patientId == null) throw invalid("patientId is required for a care-team conversation");
                contextKey = "care:" + patientId + ":" + (encounterId == null ? "-" : encounterId);
                if (title == null) title = "Care team";
            }
            case "consult", "department" -> { if (department == null || department.length() > 120) throw invalid("department is required"); }
            default -> { }
        }
        if (title == null || title.length() > 200) throw invalid("title is required and at most 200 characters");
        final String fTitle = title, fKey = contextKey;
        String hash = IdempotencyKeys.sha256("cm-conv|" + ctx.actorId() + "|" + in);
        List<String> alert = new ArrayList<>();
        Detail out = tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return detail(ctx, load(ctx, prior.get().resultId()), List.of());
            }
            String fac = facility;
            if (patientId != null) {
                PatientSummaryRef p = patientOf(ctx, patientId);
                if (!ctx.canAccessFacility(p.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                if (fac == null) fac = p.facilityId();
                if (!fac.equals(p.facilityId())) throw invalid("a patient conversation belongs to the patient's facility");
            }
            if (fac == null) fac = singleFacility(ctx);
            if (fac == null) throw invalid("facilityId is required: a Health Chat belongs to exactly one facility");
            final String convFacility = fac;
            if (fKey != null) {
                Optional<Conversation> existing = repo.findByContext(ctx.tenantId(), fKey);
                if (existing.isPresent()) {
                    Conversation c = existing.get();
                    if (c.facilityId() != null && !ctx.canAccessFacility(c.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    List<Member> current = repo.members(ctx.tenantId(), c.id());
                    if (current.stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) {
                        // need-to-know: not invited and no stated emergency purpose -> refused (403); the attempt is audited
                        if (purpose == null || !"care_team".equals(c.kind())) {
                            audit.record(ctx, c.facilityId(), "BREAK_GLASS_ACCESS", c.id(), "Refused: not a member of care-team conversation " + c.id() + " (no invitation, no emergency access)",
                                    new AuditRecorder.Structured(null, json("conversationId", c.id(), "patientId", c.patientId()), null, null, null, null, true));
                            throw new EngagementException(Kind.FORBIDDEN, "you are not on this patient's care team: ask a member to invite you, or use emergency access with a stated purpose");
                        }
                        if (ctx.roles().stream().noneMatch(BREAK_GLASS_ROLES::contains)) {
                            audit.record(ctx, c.facilityId(), "UPDATE_SYSTEM_CONFIG", c.id(), "Refused: emergency access to care-team conversation " + c.id() + " by a non-clinical role");
                            throw new EngagementException(Kind.FORBIDDEN, "emergency access to a care team is limited to clinical roles");
                        }
                        breakGlass(ctx, c, purpose, at);
                        current.stream().map(Member::actorId).filter(a -> !a.equals(ctx.actorId())).forEach(alert::add);
                    }
                    idempotency.remember(ctx.tenantId(), key, hash, c.id());
                    return detail(ctx, c, List.of());
                }
            }
            for (String a : requested) members.putIfAbsent(a, new Member(a, messageableName(ctx, a, convFacility), at, "added", false, null));
            List<OnCall> routed = List.of();
            if ("consult".equals(in.kind())) {
                routed = comms.onCallAt(ctx.tenantId(), at, department, Set.of(convFacility)).stream().filter(o -> o.facilityId() == null || convFacility.equals(o.facilityId())).toList();
                for (OnCall o : routed) members.putIfAbsent(o.staffActor(), new Member(o.staffActor(), o.staffName(), at, "on_call", false, null));
            }
            Conversation c = new Conversation(UUID.randomUUID().toString(), convFacility, in.kind(), fTitle, patientId, encounterId, department, fKey, ctx.actorId(), at, at, 1);
            repo.insertConversation(ctx.tenantId(), c, new ArrayList<>(members.values()));
            idempotency.remember(ctx.tenantId(), key, hash, c.id());
            audit.record(ctx, c.facilityId(), "CHAT_CREATE", c.id(), "Created " + c.kind() + " conversation " + c.id() + " with " + members.size() + " members"
                    + (routed.isEmpty() ? "" : ", routed to " + routed.size() + " on-call"),
                    AuditRecorder.Structured.after(json("kind", c.kind(), "patientId", c.patientId(), "members", members.size(), "routedOnCall", routed.size())));
            return detail(ctx, c, routed);
        });
        List<String> others = out.members().stream().map(Member::actorId).filter(a -> !a.equals(ctx.actorId())).toList();
        if (!others.isEmpty() && "consult".equals(out.conversation().kind())) push.push(ctx, others, "message.consult");
        if (!alert.isEmpty()) push.push(ctx, alert, "message.break_glass");   // the alert: every existing member, regardless of mute
        return out;
    }

    /** Emergency access: record (append-only), audit, system message in the conversation; the caller then pushes the alert to the members after commit. */
    private void breakGlass(TenantContext ctx, Conversation c, String purpose, Instant at) {
        String name = selfName(ctx);
        repo.addMember(ctx.tenantId(), c.id(), new Member(ctx.actorId(), name, at, "break_glass", false, null));
        String id = UUID.randomUUID().toString();
        repo.insertBreakGlass(ctx.tenantId(), new BreakGlass(id, c.id(), c.facilityId(), c.patientId(), ctx.actorId(), String.join(",", new java.util.TreeSet<>(ctx.roles())), purpose, at));
        repo.insertMessage(ctx.tenantId(), new Message(UUID.randomUUID().toString(), c.id(), c.facilityId(), 0, SYSTEM_ACTOR, "Medicabria", "system",
                "break_glass:" + name, "routine", null, null, false, at, null, null, null, null, null, null, List.of()));
        audit.record(ctx, c.facilityId(), "BREAK_GLASS_ACCESS", c.id(), "BREAK-GLASS emergency access " + id + " to care-team conversation " + c.id() + " for patient " + c.patientId(),
                new AuditRecorder.Structured(null, json("breakGlassId", id, "conversationId", c.id(), "patientId", c.patientId()), purpose, null, null, null, false));
    }

    public Detail conversation(TenantContext ctx, String id) {
        var a = access.gate(ctx, STAFF_ROLES, () -> new EngagementException(EngagementException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> detail(ctx, loadForRead(ctx, a, id), List.of()));
    }

    /** Members read as before; an admin under break-glass reads a care-team conversation of the covered patient (logged), never a direct/team chat without a patient. */
    private Conversation loadForRead(TenantContext ctx, com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access a, String id) {
        if (a == com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access.ROUTINE) return loadAsMember(ctx, id);
        Conversation c = load(ctx, id);
        access.check(ctx, a, c.patientId(), c.facilityId(), "clinical_conversation", c.id());
        return c;
    }

    public Detail addMembers(TenantContext ctx, String id, int version, List<MemberInput> add) { return addMembers(ctx, id, version, add, false); }

    /** Invite members. {@code includeHistory} false (default): they see only messages from now on; true: the whole history (the inviter's decision, audited). */
    public Detail addMembers(TenantContext ctx, String id, int version, List<MemberInput> add, boolean includeHistory) {
        authorize(ctx);
        if (add == null || add.isEmpty()) throw invalid("members are required");
        return tx.execute(ctx, () -> {
            Conversation c = loadAsMember(ctx, id);
            if ("direct".equals(c.kind())) throw invalid("members cannot be added to a direct conversation");
            if (!repo.bumpVersion(ctx.tenantId(), id, version)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            List<Member> current = repo.members(ctx.tenantId(), id);
            if (current.size() + add.size() > MAX_MEMBERS) throw invalid("too many members");
            Instant at = now();
            int n = 0;
            for (MemberInput m : add) {
                if (m == null || blank(m.actorId()) == null || m.actorId().trim().length() > 120) throw invalid("member actorId is required");
                String a = m.actorId().trim();
                if (current.stream().anyMatch(x -> x.actorId().equals(a))) continue;
                repo.addMember(ctx.tenantId(), id, new Member(a, messageableName(ctx, a, c.facilityId()), at, "added", false, includeHistory ? null : at));
                if (includeHistory) discloseHistory(ctx, c, a, at);
                n++;
            }
            audit.record(ctx, c.facilityId(), "CHAT_MEMBER_ADD", id, "Added " + n + " members to conversation " + id + (includeHistory ? " with history" : " without history"),
                    AuditRecorder.Structured.after(json("added", n, "includeHistory", includeHistory)));
            return detail(ctx, repo.findConversation(ctx.tenantId(), id).orElseThrow(), List.of());
        });
    }

    public Detail mute(TenantContext ctx, String id, boolean muted) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Conversation c = loadAsMember(ctx, id);
            repo.setMuted(ctx.tenantId(), id, ctx.actorId(), muted);
            return detail(ctx, c, List.of());
        });
    }

    // ---- messages ----
    public MessagePage messages(TenantContext ctx, String id, Long beforeSeq, Long afterSeq, int limit) {
        var a = access.gate(ctx, STAFF_ROLES, () -> new EngagementException(EngagementException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            loadForRead(ctx, a, id);
            List<Message> ms = repo.messages(ctx.tenantId(), id, ctx.actorId(), beforeSeq, afterSeq, bound(limit, 100));
            Map<String, List<Receipt>> byMsg = new LinkedHashMap<>();
            for (Receipt r : repo.receipts(ctx.tenantId(), ms.stream().map(Message::id).toList())) byMsg.computeIfAbsent(r.messageId(), k -> new ArrayList<>()).add(r);
            Map<String, List<ChatAttachmentService.View>> files = attachments == null ? Map.of() : attachments.forMessages(ctx, ms.stream().map(Message::id).toList());
            List<MessageView> views = ms.stream().map(m -> view(ctx, m, byMsg.getOrDefault(m.id(), List.of()), files.getOrDefault(m.id(), List.of()))).toList();
            if (disclosures != null) disclosures.markDelivered(ctx.tenantId(), ms.stream().map(Message::id).toList(), ctx.actorId(), now());
            Long oldest = ms.isEmpty() ? null : ms.get(ms.size() - 1).seq(), newest = ms.isEmpty() ? null : ms.get(0).seq();
            return new MessagePage(views, oldest, newest);
        });
    }

    public MessageView send(TenantContext ctx, String id, SendInput in, String key) {
        authorize(ctx);
        requireKey(key);
        if (in == null) throw invalid("request body is required");
        String priority = in.priority() == null ? "routine" : in.priority();
        if (!PRIORITIES.contains(priority)) throw invalid("priority must be routine, urgent or stat");
        String body = blank(in.body());
        if (body != null && body.length() > BODY_MAX) throw invalid("body is at most " + BODY_MAX + " characters");
        Map<String, String> fields = template(in.template(), in.fields());
        if ("consult_request".equals(in.template())) {
            String u = fields.get("urgency");
            if (!PRIORITIES.contains(u)) throw invalid("consult urgency must be routine, urgent or stat");
            if (rank(u) > rank(priority)) priority = u;
        }
        boolean hasFiles = in.attachments() != null && !in.attachments().isEmpty();
        if (hasFiles && attachments == null) throw invalid("file attachments are not available");
        if (body == null && fields == null && (in.items() == null || in.items().isEmpty()) && !hasFiles) throw invalid("a message needs text, a template, a quoted item or a file");
        // quotes are checked AS THE SENDER through the source modules before anything is written (outside our transaction: a refused source read never poisons it)
        String purposeCode = blank(in.purposeCode()), purposeText = blank(in.purposeText());
        if (purposeCode != null && !purposeCode.matches("[a-z_]{2,40}")) throw invalid("purposeCode is not a known purpose");
        if (purposeText != null && purposeText.length() > PURPOSE_TEXT_MAX) throw invalid("purposeText is at most " + PURPOSE_TEXT_MAX + " characters");
        List<Accepted> accepted = quotes.acceptStaff(ctx, in.items());
        String fp = priority;
        String hash = IdempotencyKeys.sha256("cm-msg|" + ctx.actorId() + "|" + id + "|" + body + "|" + fp + "|" + in.template() + "|" + fields + "|" + in.items() + "|" + purposeCode + "|" + purposeText + "|" + in.attachments());
        Message saved = tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Message m = repo.findMessage(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                loadVisible(ctx, m);
                return m;
            }
            Conversation c = loadAsMember(ctx, id);
            List<ChatAttachmentRepository.Attachment> files = hasFiles ? attachments.claimForSend(ctx, c, in.attachments()) : List.of();
            for (Accepted a : accepted) {
                if (c.patientId() != null && a.patientId() != null && !c.patientId().equals(a.patientId())) throw invalid("a quoted item belongs to another patient than this conversation");
            }
            // internal-only: a Health Chat stays inside its one facility
            if (c.facilityId() == null) throw new EngagementException(Kind.CONFLICT, "this conversation has no facility; start a new Health Chat in one facility");
            boolean patientData = c.patientId() != null || accepted.stream().anyMatch(a -> a.patientId() != null);
            ChatDisclosures.Purpose purpose = null;
            if (patientData) {
                if (purposeCode == null) throw invalid("purposeCode is required when a message shares patient data");
                purpose = activePurposes(ctx.tenantId()).stream().filter(p -> p.code().equals(purposeCode)).findFirst().orElseThrow(() -> invalid("purposeCode is not a known purpose"));
                if (purpose.requiresText() && purposeText == null) throw invalid("purposeText is required for purpose " + purposeCode);
            } else if (purposeCode != null || purposeText != null) throw invalid("a purpose applies only when a message shares patient data");
            boolean ack = !"routine".equals(fp) || "consult_request".equals(in.template());
            Settings s = repo.settings(ctx.tenantId()).orElse(null);
            Integer minutes = s == null ? null : "stat".equals(fp) ? s.statEscalateMinutes() : "urgent".equals(fp) ? s.urgentEscalateMinutes() : null;
            Instant at = now();
            List<ItemRef> refs = new ArrayList<>();
            for (int i = 0; i < accepted.size(); i++) { var r = accepted.get(i).ref(); refs.add(new ItemRef(i, r.type(), r.id(), r.version(), r.label())); }
            Message m = new Message(UUID.randomUUID().toString(), c.id(), c.facilityId(), 0, ctx.actorId(), memberName(ctx, c.id()), "user", body, fp, blank(in.template()),
                    fields == null ? null : JSON.writeValueAsString(fields), ack, at, minutes == null ? null : at.plus(Duration.ofMinutes(minutes)), null, null, null, null, null, refs);
            repo.insertMessage(ctx.tenantId(), m, files.size());
            if (!files.isEmpty()) attachments.bind(ctx, files, m.id(), at);
            repo.markRead(ctx.tenantId(), c.id(), ctx.actorId(), at);
            idempotency.remember(ctx.tenantId(), key, hash, m.id());
            audit.record(ctx, c.facilityId(), "CHAT_SEND", m.id(), "Secure message " + m.id() + " (" + fp + (m.template() == null ? "" : ", " + m.template()) + ", "
                    + refs.size() + " quoted, " + files.size() + " files) in conversation " + c.id(), AuditRecorder.Structured.after(json("conversationId", c.id(), "priority", fp, "template", m.template(), "quoted", refs.size(), "files", files.size())));
            if (patientData) disclose(ctx, c, m, accepted, purpose.code(), purposeText, at);
            return repo.findMessage(ctx.tenantId(), m.id()).orElseThrow();
        });
        List<Member> ms = tx.execute(ctx, () -> repo.members(ctx.tenantId(), saved.conversationId()));
        boolean urgent = !"routine".equals(saved.priority());
        List<String> to = ms.stream().filter(m -> !m.actorId().equals(ctx.actorId())).filter(m -> urgent || !m.muted()).map(Member::actorId).toList();
        if (!to.isEmpty()) push.push(ctx, to, "message." + ("stat".equals(saved.priority()) ? "stat" : urgent ? "urgent" : "new"));
        return withFiles(ctx, saved, List.of());
    }

    public int markRead(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            loadAsMember(ctx, id);
            Instant at = now();
            if (disclosures != null) disclosures.markViewed(ctx.tenantId(), id, null, ctx.actorId(), at);
            return repo.markRead(ctx.tenantId(), id, ctx.actorId(), at);
        });
    }

    public MessageView acknowledge(TenantContext ctx, String messageId) { return acknowledgeWithWorklist(ctx, messageId).view(); }

    public AckResult acknowledgeWithWorklist(TenantContext ctx, String messageId) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Message m = repo.findMessage(ctx.tenantId(), messageId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
            Conversation c = loadVisible(ctx, m);
            if (!m.requiresAck()) throw new EngagementException(Kind.CONFLICT, "this message does not require acknowledgement");
            if (m.senderActor().equals(ctx.actorId())) throw new EngagementException(Kind.CONFLICT, "the sender cannot acknowledge their own message");
            Instant at = now();
            repo.markRead(ctx.tenantId(), c.id(), ctx.actorId(), at);
            List<String> items;
            if (repo.acknowledge(ctx.tenantId(), messageId, ctx.actorId(), memberName(ctx, c.id()), at)) {
                repo.clearEscalation(ctx.tenantId(), messageId);
                audit.record(ctx, c.facilityId(), "CHAT_ACK", messageId, "Acknowledged secure message " + messageId, AuditRecorder.Structured.after(json("conversationId", c.id())));
                // same transaction, NEW receipt only: worklist upsert (deduplicated per source while open) and, when allowed, the result acknowledgement
                boolean counts = repo.settings(ctx.tenantId()).map(Settings::chatAckCountsAsResultAck).orElse(true);
                items = worklist.chatAcknowledged(ctx, new MessagingPorts.ChatAck(m.id(), c.id(), c.facilityId(), c.patientId(), m.priority(), m.template(),
                        m.items().stream().map(r -> new MessagingPorts.QuotedRef(r.type(), r.id(), r.version())).toList(), counts));
            } else {
                // replay (retry, double tap, second device): the producer does NOT run again, so an item since completed or handed over is never re-created;
                // the caller gets the item(s) this message was linked to the first time
                items = worklist.linked(ctx, m.id());
            }
            if (disclosures != null) disclosures.markAcknowledged(ctx.tenantId(), messageId, ctx.actorId(), at);
            Message fresh = repo.findMessage(ctx.tenantId(), messageId).orElseThrow();
            return new AckResult(withFiles(ctx, fresh, repo.receipts(ctx.tenantId(), List.of(messageId))), items);
        });
    }

    /** Delete for me: hides the message for the caller only; the record is retained (retention policy / legal hold). */
    public void hide(TenantContext ctx, String messageId) {
        authorize(ctx);
        tx.execute(ctx, () -> {
            Message m = repo.findMessage(ctx.tenantId(), messageId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
            Conversation c = loadVisible(ctx, m);
            repo.hide(ctx.tenantId(), messageId, ctx.actorId(), now());
            audit.record(ctx, c.facilityId(), "CHAT_HIDE", messageId, "Secure message hidden for its reader (record retained) " + messageId, AuditRecorder.Structured.after(json("conversationId", c.id())));
            return null;
        });
    }

    /** Opens quoted item {@code position} of a message: membership checked here, then re-authorised for THIS reader by the source module. */
    public QuotedItems.Opened openItem(TenantContext ctx, String messageId, int position) {
        authorize(ctx);
        ItemRef ref = tx.execute(ctx, () -> {
            Message m = repo.findMessage(ctx.tenantId(), messageId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
            loadVisible(ctx, m);
            ItemRef r0 = m.items().stream().filter(r -> r.position() == position).findFirst().orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "quoted item not found"));
            if (disclosures != null) disclosures.markViewed(ctx.tenantId(), null, messageId, ctx.actorId(), now());
            return r0;
        });
        return quotes.openStaff(ctx, new QuotedItems.Ref(ref.type(), ref.id(), ref.version(), ref.label()), messageId);
    }

    /** Save to chart: a clinician files the message (or consult reply) into the patient's record as a progress-note draft through the clinical module. Links back both ways. */
    public MessageView saveToChart(TenantContext ctx, String messageId, String key) {
        authorizeChart(ctx);
        requireKey(key);
        if (chart == null) throw new EngagementException(Kind.NOT_FOUND, "chart filing is not available");
        record Ctx(Message m, Conversation c) {}
        Ctx x = tx.execute(ctx, () -> {
            Message m = repo.findMessage(ctx.tenantId(), messageId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
            Conversation c = loadVisible(ctx, m);
            if (c.patientId() == null) throw new EngagementException(Kind.CONFLICT, "only a message in a patient conversation can be saved to the chart");
            if (!"user".equals(m.kind())) throw new EngagementException(Kind.CONFLICT, "system messages cannot be saved to the chart");
            if (m.chartedNoteId() != null) throw new EngagementException(Kind.CONFLICT, "already saved to the chart");
            return new Ctx(m, c);
        });
        String text = chartText(x.m());
        String noteId = chart.fileProgressNote(ctx, x.c().patientId(), text, "cm-chart|" + key);
        return tx.execute(ctx, () -> {
            repo.markCharted(ctx.tenantId(), messageId, noteId, ctx.actorId(), now());
            audit.record(ctx, x.c().facilityId(), "CHAT_SAVE_TO_CHART", x.c().patientId(), "Secure message " + messageId + " saved to chart as progress note " + noteId,
                    AuditRecorder.Structured.after(json("messageId", messageId, "conversationId", x.c().id(), "progressNoteId", noteId)));
            Message fresh = repo.findMessage(ctx.tenantId(), messageId).orElseThrow();
            return withFiles(ctx, fresh, repo.receipts(ctx.tenantId(), List.of(messageId)));
        });
    }

    // ---- settings ----
    public Settings settings(TenantContext ctx) {
        authorizeDirectory(ctx);
        return tx.execute(ctx, () -> repo.settings(ctx.tenantId()).orElse(new Settings(null, null, null, null, 0)));
    }

    public Settings putSettings(TenantContext ctx, int version, Integer urgentMinutes, Integer statMinutes) { return putSettings(ctx, version, urgentMinutes, statMinutes, null); }

    /** {@code chatAckCountsAsResultAck} null keeps the current value (default true). */
    public Settings putSettings(TenantContext ctx, int version, Integer urgentMinutes, Integer statMinutes, Boolean chatAckCountsAsResultAck) {
        authorizeAdmin(ctx);
        for (Integer v : new Integer[] {urgentMinutes, statMinutes}) if (v != null && (v < 1 || v > 1440)) throw invalid("escalation minutes must be 1-1440 or null (no escalation)");
        return tx.execute(ctx, () -> {
            Settings cur = repo.settings(ctx.tenantId()).orElse(new Settings(null, null, null, null, 0));
            if (cur.version() != version) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            boolean counts = chatAckCountsAsResultAck == null ? cur.chatAckCountsAsResultAck() : chatAckCountsAsResultAck;
            Settings s = new Settings(urgentMinutes, statMinutes, ctx.actorId(), now(), version + 1, counts);
            repo.upsertSettings(ctx.tenantId(), s);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "clinical-messaging-settings", "Secure messaging escalation: urgent=" + urgentMinutes + " stat=" + statMinutes + " minutes; chat ack counts as result ack=" + counts);
            return s;
        });
    }

    // ---- escalation sweep (tenant job) ----
    /** Escalates overdue unacknowledged urgent/STAT messages to the next on-call. Runs as the tenant job (system context); returns the number escalated. */
    public int escalateOverdue(TenantContext ctx, int limit) {
        List<String[]> pushes = new ArrayList<>();
        int n = tx.execute(ctx, () -> {
            Instant at = now();
            int count = 0;
            for (Message m : repo.dueForEscalation(ctx.tenantId(), at, limit)) {
                Conversation c = repo.findConversation(ctx.tenantId(), m.conversationId()).orElse(null);
                if (c == null) continue;
                Set<String> scope = c.facilityId() == null ? Set.of(TenantContext.ALL_FACILITIES) : Set.of(c.facilityId());
                List<OnCall> on = c.department() == null ? List.of() : comms.onCallAt(ctx.tenantId(), at, c.department(), scope);
                if (on.isEmpty()) on = comms.onCallAt(ctx.tenantId(), at, null, scope);
                List<Member> members = repo.members(ctx.tenantId(), c.id());
                OnCall target = on.stream().filter(o -> !o.staffActor().equals(m.senderActor())).filter(o -> c.facilityId() == null || o.facilityId() == null || c.facilityId().equals(o.facilityId()))
                        .findFirst().orElse(null);
                if (target == null) { repo.clearEscalation(ctx.tenantId(), m.id()); continue; }   // nobody entered as on-call: nothing invented; stays visible as unacknowledged
                Escalation e = new Escalation(UUID.randomUUID().toString(), c.facilityId(), null, target.id(), null,
                        "Unacknowledged " + m.priority() + " secure message " + m.id(), target.staffActor(), target.staffName(), SYSTEM_ACTOR, at, null, null, null, 1);
                comms.insertEscalation(ctx.tenantId(), e);
                if (members.stream().noneMatch(x -> x.actorId().equals(target.staffActor())))
                    repo.addMember(ctx.tenantId(), c.id(), new Member(target.staffActor(), target.staffName(), at, "escalation", false, null));
                repo.markEscalated(ctx.tenantId(), m.id(), e.id(), at);
                repo.insertMessage(ctx.tenantId(), new Message(UUID.randomUUID().toString(), c.id(), c.facilityId(), 0, SYSTEM_ACTOR, "Medicabria", "system",
                        "escalated:" + target.staffName(), "routine", null, null, false, at, null, null, null, null, null, null, List.of()));
                audit.record(ctx, c.facilityId(), "CHAT_ESCALATE", m.id(), "Escalated unacknowledged secure message " + m.id() + " to on-call (escalation " + e.id() + ")",
                        AuditRecorder.Structured.after(json("conversationId", c.id(), "escalationId", e.id(), "onCallActor", target.staffActor())));
                pushes.add(new String[] {target.staffActor(), m.priority()});
                count++;
            }
            return count;
        });
        for (String[] p : pushes) push.push(ctx, List.of(p[0]), "message." + ("stat".equals(p[1]) ? "stat" : "urgent"));
        return n;
    }

    // ---- helpers ----
    private Conversation load(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new EngagementException(Kind.NOT_FOUND, "conversation not found");
        Conversation c = repo.findConversation(ctx.tenantId(), id).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "conversation not found"));
        if (c.facilityId() != null && !ctx.canAccessFacility(c.facilityId())) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return c;
    }

    /** Members only (admins are NOT exempt: clinical conversations are need-to-know; audit/legal hold access is through the audit trail). */
    private Conversation loadAsMember(TenantContext ctx, String id) {
        Conversation c = load(ctx, id);
        if (repo.members(ctx.tenantId(), id).stream().noneMatch(m -> m.actorId().equals(ctx.actorId()))) throw new EngagementException(Kind.NOT_FOUND, "conversation not found");
        return c;
    }

    /** Member of the message's conversation AND the message is inside their visible history (else 404, no existence leak). */
    private Conversation loadVisible(TenantContext ctx, Message m) {
        Conversation c = load(ctx, m.conversationId());
        Member me = repo.members(ctx.tenantId(), c.id()).stream().filter(x -> x.actorId().equals(ctx.actorId())).findFirst().orElse(null);
        if (me == null || !me.sees(m)) throw new EngagementException(Kind.NOT_FOUND, "message not found");
        return c;
    }

    /** A member to add must be a messageable staff member for this caller (workforce directory, tenant + facility scope); the directory's name is used. */
    private String messageableName(TenantContext ctx, String actorId, String facilityId) {
        StaffEntry e = staff.messageable(ctx, actorId).orElseThrow(() -> invalid("member " + actorId + " is not a staff member you can message"));
        // internal-only: every member must work at the conversation's facility (tenant-wide staff, facility null, qualify everywhere)
        if (facilityId != null && e.facilityId() != null && !facilityId.equals(e.facilityId())) throw invalid("member " + actorId + " does not work at this conversation's facility");
        return e.displayName();
    }

    /** The caller's only facility, or null when they hold several or all. */
    private static String singleFacility(TenantContext ctx) {
        Set<String> f = ctx.allowedFacilityIds();
        return f.size() == 1 && !f.contains(TenantContext.ALL_FACILITIES) ? f.iterator().next() : null;
    }

    // ---- disclosure log ----
    private List<ChatDisclosures.Purpose> activePurposes(String tenantId) {
        List<ChatDisclosures.Purpose> configured = disclosures == null ? List.of() : disclosures.purposes(tenantId);
        return (configured.isEmpty() ? DEFAULT_PURPOSES : configured).stream().filter(ChatDisclosures.Purpose::active).toList();
    }

    /** One disclosure row per recipient per shared item, plus one hash-chained CHAT_SHARE_PATIENT_DATA entry (purpose text: length and SHA-256 only). */
    private void disclose(TenantContext ctx, Conversation c, Message m, List<Accepted> accepted, String purposeCode, String purposeText, Instant at) {
        List<String[]> items = new ArrayList<>();
        for (Accepted a : accepted) if (a.patientId() != null) items.add(new String[] {a.ref().type(), a.ref().id(), a.patientId()});
        if (items.isEmpty()) items.add(new String[] {ChatDisclosures.CONTEXT, null, c.patientId()});
        String role = String.join(",", new java.util.TreeSet<>(ctx.roles()));
        List<Member> recipients = repo.members(ctx.tenantId(), c.id()).stream().filter(x -> !x.actorId().equals(ctx.actorId())).filter(x -> x.sees(m)).toList();
        if (disclosures != null)
            for (Member r : recipients) {
                String rRole = recipientRole(ctx, r.actorId());
                for (String[] it : items)
                    disclosures.insert(ctx.tenantId(), new ChatDisclosures.Disclosure(UUID.randomUUID().toString(), c.facilityId(), c.id(), m.id(), ctx.actorId(), role.length() > 200 ? role.substring(0, 200) : role,
                            r.actorId(), rRole, it[2], it[0], it[1], purposeCode, purposeText, at, null, null, null, "open", null, null, null));
            }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("messageId", m.id()); after.put("conversationId", c.id()); after.put("purposeCode", purposeCode);
        after.put("purposeTextLength", purposeText == null ? 0 : purposeText.length());
        after.put("purposeTextSha256", purposeText == null ? null : IdempotencyKeys.sha256(purposeText));
        after.put("recipients", recipients.size()); after.put("items", items.size());
        after.put("itemTypes", items.stream().map(i -> i[0]).distinct().sorted().toList());
        after.put("patientIds", items.stream().map(i -> i[2]).distinct().sorted().toList());
        String patient = items.get(0)[2];
        audit.record(ctx, c.facilityId(), "CHAT_SHARE_PATIENT_DATA", patient, "Patient data shared in Health Chat message " + m.id() + " with " + recipients.size() + " recipients",
                AuditRecorder.Structured.after(JSON.writeValueAsString(after)));
    }

    /** A member invited WITH history now sees earlier shares: they become recipients of those disclosures (discloser = the inviter). */
    private void discloseHistory(TenantContext ctx, Conversation c, String member, Instant at) {
        if (disclosures == null) return;
        String role = String.join(",", new java.util.TreeSet<>(ctx.roles()));
        String rRole = recipientRole(ctx, member);
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Message m : repo.messages(ctx.tenantId(), c.id(), member, null, null, 100))
            for (ChatDisclosures.Disclosure d : disclosures.forMessage(ctx.tenantId(), m.id()))
                if (seen.add(d.messageId() + "|" + d.itemType() + "|" + d.itemId()))
                    disclosures.insert(ctx.tenantId(), new ChatDisclosures.Disclosure(UUID.randomUUID().toString(), c.facilityId(), c.id(), d.messageId(), ctx.actorId(), role.length() > 200 ? role.substring(0, 200) : role,
                            member, rRole, d.patientId(), d.itemType(), d.itemId(), d.purposeCode(), d.purposeText(), at, null, null, null, "open", null, null, null));
    }

    private String recipientRole(TenantContext ctx, String actor) {
        try { return staff.byActor(ctx, actor).map(StaffEntry::title).map(t -> t.length() > 120 ? t.substring(0, 120) : t).orElse(null); } catch (RuntimeException e) { return null; }
    }

    /** Sender or recipient marks the purpose of a share resolved (or not needed), with an optional note. Returns the message's disclosures after the change. */
    public List<ChatDisclosures.Disclosure> resolveDisclosure(TenantContext ctx, String messageId, String status, String note) {
        authorize(ctx);
        String st = status == null ? "resolved" : status;
        if (!RESOLUTION_STATUSES.contains(st)) throw invalid("status must be resolved or not_needed");
        String n = blank(note);
        if (n != null && n.length() > PURPOSE_TEXT_MAX) throw invalid("note is at most " + PURPOSE_TEXT_MAX + " characters");
        if (disclosures == null) throw new EngagementException(Kind.NOT_FOUND, "no disclosure for this message");
        return tx.execute(ctx, () -> {
            Message m = repo.findMessage(ctx.tenantId(), messageId).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "message not found"));
            Conversation c = loadVisible(ctx, m);
            List<ChatDisclosures.Disclosure> all = disclosures.forMessage(ctx.tenantId(), messageId);
            if (all.isEmpty()) throw new EngagementException(Kind.NOT_FOUND, "no disclosure for this message");
            boolean sender = m.senderActor().equals(ctx.actorId());
            boolean recipient = all.stream().anyMatch(d -> d.recipientActor().equals(ctx.actorId()));
            if (!sender && !recipient) throw new EngagementException(Kind.FORBIDDEN, "only the sender or a recipient can resolve a share");
            int changed = disclosures.resolve(ctx.tenantId(), messageId, sender ? null : ctx.actorId(), st, ctx.actorId(), n, now());
            if (changed == 0) throw new EngagementException(Kind.CONFLICT, "already resolved");
            audit.record(ctx, c.facilityId(), "CHAT_DISCLOSURE_RESOLVE", messageId, "Health Chat share " + messageId + " marked " + st + " (" + changed + " rows)",
                    AuditRecorder.Structured.change(json("status", "open"), json("status", st, "rows", changed, "noteLength", n == null ? 0 : n.length())));
            return disclosures.forMessage(ctx.tenantId(), messageId);
        });
    }

    /** Worklist link: a completed worklist item that came from a chat message resolves that message's open shares (system context, tenant job). */
    public int resolveFromWorklist(TenantContext ctx, int limit) {
        if (disclosures == null) return 0;
        return tx.execute(ctx, () -> {
            var after = disclosures.cursor(ctx.tenantId()).orElse(null);
            var done = disclosures.completionsAfter(ctx.tenantId(), after, limit);
            int n = 0;
            for (var d : done) {
                String status = "not_needed".equals(d.status()) ? "not_needed" : "resolved";
                String note = "not_needed".equals(status) ? "worklist item cancelled" : "worklist item completed";
                for (String mid : d.messageIds())
                    if (mid != null && !mid.isBlank() && mid.length() <= 120)
                        n += disclosures.resolve(ctx.tenantId(), mid, null, status, d.actorId() == null ? SYSTEM_ACTOR : d.actorId(), note, now());
            }
            if (!done.isEmpty()) { var last = done.get(done.size() - 1); disclosures.saveCursor(ctx.tenantId(), new ChatDisclosures.Position(last.at(), last.eventId()), now()); }
            return n;
        });
    }

    /** The purpose list senders choose from (tenant list, or the built-in one). */
    public PurposeList purposes(TenantContext ctx) {
        authorizeDirectory(ctx);
        return tx.execute(ctx, () -> {
            List<ChatDisclosures.Purpose> configured = disclosures == null ? List.of() : disclosures.purposes(ctx.tenantId());
            return new PurposeList(configured.isEmpty() ? DEFAULT_PURPOSES : configured, disclosures == null ? 0 : disclosures.purposesVersion(ctx.tenantId()), !configured.isEmpty());
        });
    }

    /** Admin: replaces the tenant purpose list (If-Match version; 0 = never configured). */
    public PurposeList putPurposes(TenantContext ctx, int version, List<ChatDisclosures.Purpose> list) {
        authorizeAdmin(ctx);
        if (list == null || list.isEmpty() || list.size() > 30) throw invalid("1-30 purposes are required");
        java.util.Set<String> codes = new java.util.HashSet<>();
        List<ChatDisclosures.Purpose> clean = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            var p = list.get(i);
            if (p == null || p.code() == null || !p.code().matches("[a-z_]{2,40}")) throw invalid("purpose code must be 2-40 of a-z and _");
            if (!codes.add(p.code())) throw invalid("duplicate purpose code " + p.code());
            String label = blank(p.label());
            if (label == null || label.length() > 120) throw invalid("purpose label is required and at most 120 characters");
            clean.add(new ChatDisclosures.Purpose(p.code(), label, p.requiresText(), p.active(), i));
        }
        if (clean.stream().noneMatch(ChatDisclosures.Purpose::active)) throw invalid("at least one purpose must be active");
        if (disclosures == null) throw new EngagementException(Kind.NOT_FOUND, "purposes are not configurable here");
        return tx.execute(ctx, () -> {
            int cur = disclosures.purposesVersion(ctx.tenantId());
            if (cur != version) throw new EngagementException(Kind.IDEMPOTENCY_CONFLICT, "If-Match version is stale");
            disclosures.replacePurposes(ctx.tenantId(), clean, cur + 1, ctx.actorId(), now());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "clinical-messaging-purposes", "Health Chat share purposes replaced (" + clean.size() + ")",
                    AuditRecorder.Structured.after(json("codes", clean.stream().map(ChatDisclosures.Purpose::code).toList(), "version", cur + 1)));
            return new PurposeList(clean, cur + 1, true);
        });
    }

    /** Compact JSON object of ids/codes for the structured audit fields (null values kept: they say "none"). */
    static String json(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return JSON.writeValueAsString(m);
    }

    private record PatientSummaryRef(String facilityId) {}

    /** The patient through the patient_access public API AS THE CALLER; a caller who may not read patients gets 404 (no existence leak). */
    private PatientSummaryRef patientOf(TenantContext ctx, String patientId) {
        try {
            return patients.find(ctx, patientId).map(p -> new PatientSummaryRef(p.facilityId())).orElseThrow(() -> new EngagementException(Kind.NOT_FOUND, "patient not found"));
        } catch (EngagementException e) {
            if (e.kind() == Kind.FORBIDDEN) throw new EngagementException(Kind.NOT_FOUND, "patient not found");
            throw e;
        }
    }

    private Detail detail(TenantContext ctx, Conversation c, List<OnCall> routed) {
        List<Member> ms = repo.members(ctx.tenantId(), c.id());
        boolean muted = ms.stream().anyMatch(m -> m.actorId().equals(ctx.actorId()) && m.muted());
        return new Detail(c, ms, muted, routed);
    }

    private MessageView withFiles(TenantContext ctx, Message m, List<Receipt> rs) {
        List<ChatAttachmentService.View> files = attachments == null ? List.of()
                : tx.execute(ctx, () -> attachments.forMessages(ctx, List.of(m.id())).getOrDefault(m.id(), List.of()));
        return view(ctx, m, rs, files);
    }

    private MessageView view(TenantContext ctx, Message m, List<Receipt> rs, List<ChatAttachmentService.View> files) {
        Map<String, String> fields = null;
        if (m.structuredJson() != null) {
            fields = new LinkedHashMap<>();
            var node = JSON.readTree(m.structuredJson());
            for (String k : node.propertyNames()) fields.put(k, node.get(k).asString());
        }
        int reads = (int) rs.stream().filter(r -> !r.actorId().equals(m.senderActor())).count();
        List<ReceiptView> acks = rs.stream().filter(r -> r.ackAt() != null).map(r -> new ReceiptView(r.actorId(), r.ackName(), r.readAt(), r.ackAt())).toList();
        Receipt mine = rs.stream().filter(r -> r.actorId().equals(ctx.actorId())).findFirst().orElse(null);
        return new MessageView(m, fields, m.senderActor().equals(ctx.actorId()), reads, acks, mine == null ? null : mine.readAt(), mine == null ? null : mine.ackAt(), files);
    }

    private String memberName(TenantContext ctx, String conversationId) {
        return repo.members(ctx.tenantId(), conversationId).stream().filter(m -> m.actorId().equals(ctx.actorId())).map(Member::displayName).findFirst().orElse(ctx.actorId());
    }

    private String selfName(TenantContext ctx) {
        try { return staff.byActor(ctx, ctx.actorId()).map(StaffEntry::displayName).orElse(ctx.actorId()); } catch (RuntimeException e) { return ctx.actorId(); }
    }

    static Map<String, String> template(String template, Map<String, String> fields) {
        if (template == null || template.isBlank()) {
            if (fields != null && !fields.isEmpty()) throw invalid("fields need a template");
            return null;
        }
        List<String> allowed = TEMPLATES.get(template);
        if (allowed == null) throw invalid("template must be one of sbar, consult_request, result_notification, handover_note, callback_request");
        Map<String, String> out = new LinkedHashMap<>();
        Map<String, String> in = fields == null ? Map.of() : fields;
        for (String k : in.keySet()) if (!allowed.contains(k)) throw invalid("unknown field " + k + " for template " + template);
        for (String k : allowed) {
            String v = blank(in.get(k));
            if (v != null && v.length() > FIELD_MAX) throw invalid(k + " is at most " + FIELD_MAX + " characters");
            if (v != null) out.put(k, v);
        }
        for (String k : REQUIRED.get(template)) if (!out.containsKey(k)) throw invalid(k + " is required for template " + template);
        return out;
    }

    private static String chartText(Message m) {
        StringBuilder sb = new StringBuilder("Filed from secure message ").append(m.id()).append(" (").append(m.senderName()).append(", ").append(m.sentAt()).append(")\n");
        if (m.structuredJson() != null) {
            var node = JSON.readTree(m.structuredJson());
            sb.append(m.template()).append('\n');
            for (String k : node.propertyNames()) sb.append(k).append(": ").append(node.get(k).asString()).append('\n');
        }
        if (m.body() != null) sb.append(m.body());
        String s = sb.toString();
        return s.length() > 4000 ? s.substring(0, 4000) : s;
    }

    private static int rank(String p) { return "stat".equals(p) ? 2 : "urgent".equals(p) ? 1 : 0; }
    private static void requireKey(String key) { if (key == null || key.isBlank() || key.length() > 200) throw invalid("Idempotency-Key header is required"); }
    private static int bound(int limit, int max) { return Math.max(1, Math.min(limit, max)); }
    private static EngagementException invalid(String m) { return new EngagementException(Kind.INVALID, m); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void role(TenantContext ctx, Set<String> roles) { if (ctx.roles().stream().noneMatch(roles::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted"); }
}
