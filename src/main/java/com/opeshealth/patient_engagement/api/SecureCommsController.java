package com.opeshealth.patient_engagement.api;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.application.SecureCommsService;
import com.opeshealth.patient_engagement.application.SecureCommsService.*;
import com.opeshealth.patient_engagement.domain.SecureComms.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Module 74 secure clinical communication. Flag api.secure_comms (default OFF => 404); the messaging gate applies by path prefix (TrialScopeRoutes). Roles are checked in the service
 * before the body is validated. Mutations need Idempotency-Key; state changes need If-Match (the record version). Nothing is sent externally.
 */
@RestController
@RequestMapping("/api/v1/patient-engagement/secure-comms")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class SecureCommsController extends EngagementApi {
    static final String FLAG = "api.secure_comms";
    public record OnCallRequest(String facilityId, String roleLabel, String staffActor, String staffName, String contactNote, String startsAt, String endsAt) {}
    public record OnCallView(String id, String facilityId, String roleLabel, String staffActor, String staffName, String contactNote, String startsAt, String endsAt, String recordedBy, String recordedAt, boolean active, String retiredBy, String retiredAt) {}
    public record OnCallLookup(String at, List<OnCallView> items) {}
    public record MemberDto(String actorId, String displayName) {}
    public record ThreadRequest(String facilityId, String title, List<MemberDto> members) {}
    public record ThreadView(String id, String facilityId, String title, String channelId, String createdBy, String createdAt, boolean open, String closedBy, String closedAt, int version, List<MemberDto> members) {}
    public record ThreadPage(List<ThreadView> items, String nextCursor) {}
    public record PostRequest(String text) {}
    public record PostView(String id, String threadId, String senderActor, String senderName, String text, String sentAt) {}
    public record PostPage(List<PostView> items, String nextCursor) {}
    public record EscalationRequest(String threadId, String onCallEntryId, String escalatedFrom, String subject, String pagedActor, String pagedName) {}
    public record AckRequest(String note) {}
    public record EscalationView(String id, String facilityId, String threadId, String onCallEntryId, String escalatedFrom, String subject, String pagedActor, String pagedName, String pagedBy, String pagedAt,
                                 boolean acknowledged, String ackBy, String ackAt, String ackNote, int version) {}
    public record EscalationPage(List<EscalationView> items, String nextCursor) {}

    private final SecureCommsService service;
    private final TenantFeatureFlags flagService;

    public SecureCommsController(SecureCommsService service, TenantFeatureFlags flags) { super(flags); this.service = service; this.flagService = flags; }

    @Override
    com.opeshealth.platform.domain.TenantContext gate() {
        var ctx = com.opeshealth.platform.application.TenantContextHolder.require();
        if (!flagService.isEnabled(ctx, FLAG)) throw new EngagementException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static int version(String ifMatch) {
        try { return Integer.parseInt(ifMatch == null ? "" : ifMatch.replace("\"", "").replace("W/", "").strip()); }
        catch (NumberFormatException e) { throw new EngagementException(Kind.INVALID, "If-Match header with the record version is required"); }
    }
    static String s(Instant i) { return i == null ? null : i.toString(); }
    static OnCallView view(OnCall o) { return new OnCallView(o.id(), o.facilityId(), o.roleLabel(), o.staffActor(), o.staffName(), o.contactNote(), s(o.startsAt()), s(o.endsAt()), o.recordedBy(), s(o.recordedAt()), o.active(), o.retiredBy(), s(o.retiredAt())); }
    static ThreadView view(CommThread t, List<Member> ms) { return new ThreadView(t.id(), t.facilityId(), t.title(), t.channelId(), t.createdBy(), s(t.createdAt()), t.open(), t.closedBy(), s(t.closedAt()), t.version(), ms == null ? null : ms.stream().map(m -> new MemberDto(m.actorId(), m.displayName())).toList()); }
    static EscalationView view(Escalation e) { return new EscalationView(e.id(), e.facilityId(), e.threadId(), e.onCallEntryId(), e.escalatedFrom(), e.subject(), e.pagedActor(), e.pagedName(), e.pagedBy(), s(e.pagedAt()), e.acknowledged(), e.ackBy(), s(e.ackAt()), e.ackNote(), e.version()); }
    static Instant instant(String v, String what) { return v == null ? null : parse(v, Instant::parse, what); }
    private static PostView view(String threadId, com.opeshealth.patient_engagement.domain.Engagement.Message m) { return new PostView(m.id(), threadId, m.senderActor(), m.senderName(), m.text(), s(m.sentAt())); }

    // ---- on-call ----
    @GetMapping("/on-call")
    public OnCallLookup lookup(@RequestParam(required = false) String at, @RequestParam(required = false) String roleLabel) {
        var ctx = gate();
        Instant when = instant(at, "at");
        return new OnCallLookup(s(when), service.lookup(ctx, when, roleLabel).stream().map(SecureCommsController::view).toList());
    }

    @PostMapping("/on-call")
    @ResponseStatus(HttpStatus.CREATED)
    public OnCallView addOnCall(@RequestBody(required = false) OnCallRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.addOnCall(ctx, in == null ? null : new OnCallInput(in.facilityId(), in.roleLabel(), in.staffActor(), in.staffName(), in.contactNote(), instant(in.startsAt(), "startsAt"), instant(in.endsAt(), "endsAt")), key));
    }

    @PostMapping("/on-call/{id}/retirements")
    public OnCallView retire(@PathVariable String id) { return view(service.retireOnCall(gate(), id)); }

    // ---- threads ----
    @GetMapping("/threads")
    public ThreadPage threads(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.threads(gate(), cursor, bounded(limit));
        return new ThreadPage(page.items().stream().map(t -> view(t, null)).toList(), page.nextCursor());
    }

    @PostMapping("/threads")
    public ResponseEntity<ThreadView> createThread(@RequestBody(required = false) ThreadRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var d = service.createThread(ctx, in == null ? null : new ThreadInput(in.facilityId(), in.title(), in.members() == null ? null : in.members().stream().map(m -> new Member(m.actorId(), m.displayName())).toList()), key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + d.thread().version() + "\"").body(view(d.thread(), d.members()));
    }

    @GetMapping("/threads/{id}")
    public ResponseEntity<ThreadView> thread(@PathVariable String id) {
        var d = service.getThread(gate(), id);
        return ResponseEntity.ok().eTag("\"" + d.thread().version() + "\"").body(view(d.thread(), d.members()));
    }

    @PostMapping("/threads/{id}/closures")
    public ThreadView close(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        int v = version(ifMatch);
        return view(service.close(ctx, id, v), null);
    }

    @GetMapping("/threads/{id}/messages")
    public PostPage messages(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.messages(gate(), id, cursor, bounded(limit));
        return new PostPage(page.items().stream().map(m -> view(id, m)).toList(), page.nextCursor());
    }

    @PostMapping("/threads/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public PostView post(@PathVariable String id, @RequestBody(required = false) PostRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(id, service.post(ctx, id, in == null ? null : in.text(), key));
    }

    // ---- escalations ----
    @GetMapping("/escalations")
    public EscalationPage escalations(@RequestParam(required = false) Boolean acknowledged, @RequestParam(required = false) String pagedActor, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.escalations(gate(), acknowledged, pagedActor, cursor, bounded(limit));
        return new EscalationPage(page.items().stream().map(SecureCommsController::view).toList(), page.nextCursor());
    }

    @PostMapping("/escalations")
    public ResponseEntity<EscalationView> page(@RequestBody(required = false) EscalationRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var e = service.page(ctx, in == null ? null : new EscalationInput(in.threadId(), in.onCallEntryId(), in.escalatedFrom(), in.subject(), in.pagedActor(), in.pagedName()), key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + e.version() + "\"").body(view(e));
    }

    @GetMapping("/escalations/{id}")
    public ResponseEntity<EscalationView> escalation(@PathVariable String id) {
        var e = service.getEscalation(gate(), id);
        return ResponseEntity.ok().eTag("\"" + e.version() + "\"").body(view(e));
    }

    @PostMapping("/escalations/{id}/acknowledgements")
    public EscalationView acknowledge(@PathVariable String id, @RequestBody(required = false) AckRequest in, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        int v = version(ifMatch);
        return view(service.acknowledge(ctx, id, v, in == null ? null : in.note()));
    }
}
