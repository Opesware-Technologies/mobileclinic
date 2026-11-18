package com.opeshealth.telehealth.api;

import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.telehealth.application.IceConfig.IceServer;
import com.opeshealth.telehealth.application.VideoConsultService;
import com.opeshealth.telehealth.application.VideoConsultService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 47 video consultation (flag api.video_consultation, default OFF, 404 when OFF). Session records, roster, consent before start, single-use join tokens
 * and a WebRTC signalling relay (RFC 8825 / RFC 8829). No media passes through or is stored here.
 */
@RestController
@RequestMapping("/api/v1/telehealth")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class TelehealthController {
    public record SessionRequest(String facilityId, String patientId, String consultRef, String scheduledFor, Boolean recordingRequested) {}
    public record SessionView(String id, String facilityId, String patientId, String consultRef, String scheduledFor, String status, boolean recordingRequested, String createdBy, String startedAt, String endedAt, long version, String createdAt) {}
    public record SessionPage(List<SessionView> items, String nextCursor) {}
    public record ParticipantRequest(String role, String displayName, String userRef) {}
    public record ParticipantView(String id, String sessionId, String role, String displayName, String userRef, boolean joined, String joinedAt, String addedBy) {}
    public record ConsentRequest(Boolean consentToVideo, Boolean consentToRecording, String givenBy, String relationship, String statementVersion) {}
    public record ConsentView(String id, String sessionId, boolean consentToVideo, boolean consentToRecording, String givenBy, String relationship, String statementVersion, String capturedBy, String capturedAt) {}
    public record TokenView(String token, String sessionId, String participantId, String expiresAt) {}
    public record JoinRequest(String token) {}
    public record IceView(List<String> urls, String username, String credential) {}
    public record JoinView(SessionView session, ParticipantView participant, List<IceView> iceServers) {}
    public record SignalRequest(String toParticipantId, String kind, String payload) {}
    public record SignalView(long seq, String sessionId, String fromParticipantId, String toParticipantId, String kind, String payload, String createdAt) {}
    public record SignalList(List<SignalView> items) {}
    public record SettingsRequest(Boolean recordingAllowed) {}
    public record SettingsView(boolean recordingAllowed, String updatedBy, String updatedAt, long version) {}

    private final VideoConsultService service;

    public TelehealthController(VideoConsultService service) { this.service = service; }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }
    static SessionView view(Session x) {
        return new SessionView(x.id().toString(), x.facilityId(), x.patientId(), x.consultRef(), s(x.scheduledFor()), x.status(), x.recordingRequested(), x.createdBy(), s(x.startedAt()), s(x.endedAt()), x.version(), s(x.createdAt()));
    }
    static ParticipantView view(Participant p) {
        return new ParticipantView(p.id().toString(), p.sessionId().toString(), p.role(), p.displayName(), p.userRef(), p.joinedActor() != null, s(p.joinedAt()), p.addedBy());
    }
    static ConsentView view(Consent c) {
        return new ConsentView(c.id().toString(), c.sessionId().toString(), c.video(), c.recording(), c.givenBy(), c.relationship(), c.statementVersion(), c.capturedBy(), s(c.capturedAt()));
    }
    static SignalView view(Signal g) {
        return new SignalView(g.seq(), g.sessionId().toString(), g.from().toString(), g.to().toString(), g.kind(), g.payload(), s(g.createdAt()));
    }
    private static UUID uuid(String id, String what) {
        try { return UUID.fromString(id); } catch (RuntimeException e) { throw new DocumentStoreException(Kind.NOT_FOUND, what + " not found"); }
    }
    /** Strong or weak ETag or a bare number. */
    static Long ifMatch(String h) {
        if (h == null || h.isBlank()) return null;
        String v = h.strip();
        if (v.startsWith("W/")) v = v.substring(2);
        try { return Long.parseLong(v.replace("\"", "")); } catch (NumberFormatException e) { return -1L; }
    }
    private static <T> T body(T in) { if (in == null) throw new DocumentStoreException(Kind.INVALID, "request body is required"); return in; }

    @PostMapping("/sessions") @ResponseStatus(HttpStatus.CREATED)
    public SessionView create(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) SessionRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new SessionRequest(null, null, null, null, null) : in;
        return view(service.create(ctx, key, r.facilityId(), r.patientId(), r.consultRef(), r.scheduledFor(), Boolean.TRUE.equals(r.recordingRequested())));
    }

    @GetMapping("/sessions")
    public SessionPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(TenantContextHolder.require(), patientId, cursor, limit);
        return new SessionPage(p.items().stream().map(TelehealthController::view).toList(), p.nextCursor());
    }

    @GetMapping("/sessions/{id}")
    public SessionView get(@PathVariable String id) { return view(service.get(TenantContextHolder.require(), uuid(id, "video session"))); }

    @PostMapping("/sessions/{id}/participants") @ResponseStatus(HttpStatus.CREATED)
    public ParticipantView addParticipant(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) ParticipantRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new ParticipantRequest(null, null, null) : in;
        return view(service.addParticipant(ctx, uuid(id, "video session"), key, r.role(), r.displayName(), r.userRef()));
    }

    @GetMapping("/sessions/{id}/participants")
    public List<ParticipantView> roster(@PathVariable String id) { return service.roster(TenantContextHolder.require(), uuid(id, "video session")).stream().map(TelehealthController::view).toList(); }

    @PostMapping("/sessions/{id}/consents") @ResponseStatus(HttpStatus.CREATED)
    public ConsentView consent(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) ConsentRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new ConsentRequest(null, null, null, null, null) : in;
        return view(service.captureConsent(ctx, uuid(id, "video session"), key, Boolean.TRUE.equals(r.consentToVideo()), Boolean.TRUE.equals(r.consentToRecording()), r.givenBy(), r.relationship(), r.statementVersion()));
    }

    @GetMapping("/sessions/{id}/consents")
    public List<ConsentView> consents(@PathVariable String id) { return service.consents(TenantContextHolder.require(), uuid(id, "video session")).stream().map(TelehealthController::view).toList(); }

    @PostMapping("/sessions/{id}/start")
    public SessionView start(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return view(service.start(TenantContextHolder.require(), uuid(id, "video session"), ifMatch(ifMatch)));
    }

    @PostMapping("/sessions/{id}/end")
    public SessionView end(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return view(service.end(TenantContextHolder.require(), uuid(id, "video session"), ifMatch(ifMatch)));
    }

    @PostMapping("/sessions/{id}/cancel")
    public SessionView cancel(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        return view(service.cancel(TenantContextHolder.require(), uuid(id, "video session"), ifMatch(ifMatch)));
    }

    @PostMapping("/sessions/{id}/participants/{participantId}/join-token") @ResponseStatus(HttpStatus.CREATED)
    public TokenView joinToken(@PathVariable String id, @PathVariable String participantId) {
        var t = service.issueToken(TenantContextHolder.require(), uuid(id, "video session"), uuid(participantId, "participant"));
        return new TokenView(t.token(), t.sessionId().toString(), t.participantId().toString(), t.expiresAt().toString());
    }

    @PostMapping("/join")
    public JoinView join(@RequestBody(required = false) JoinRequest in) {
        var j = service.redeem(TenantContextHolder.require(), in == null ? null : in.token());
        List<IceView> ice = j.iceServers().stream().map((IceServer x) -> new IceView(x.urls(), x.username(), x.credential())).toList();
        return new JoinView(view(j.session()), view(j.participant()), ice);
    }

    @PostMapping("/sessions/{id}/signals") @ResponseStatus(HttpStatus.CREATED)
    public SignalView send(@PathVariable String id, @RequestBody(required = false) SignalRequest in) {
        var ctx = TenantContextHolder.require();
        var r = in == null ? new SignalRequest(null, null, null) : in;
        UUID to = null;
        if (r.toParticipantId() != null) { try { to = UUID.fromString(r.toParticipantId()); } catch (RuntimeException e) { throw new DocumentStoreException(Kind.INVALID, "toParticipantId is not a valid id"); } }
        return view(service.send(ctx, uuid(id, "video session"), to, r.kind(), r.payload()));
    }

    @GetMapping("/sessions/{id}/signals")
    public SignalList receive(@PathVariable String id, @RequestParam(defaultValue = "0") long after, @RequestParam(defaultValue = "100") int limit) {
        return new SignalList(service.receive(TenantContextHolder.require(), uuid(id, "video session"), after, limit).stream().map(TelehealthController::view).toList());
    }

    @GetMapping("/settings")
    public SettingsView settings() {
        var x = service.settings(TenantContextHolder.require());
        return new SettingsView(x.recordingAllowed(), x.updatedBy(), s(x.updatedAt()), x.version());
    }

    @PutMapping("/settings")
    public SettingsView save(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) SettingsRequest in) {
        var x = service.saveSettings(TenantContextHolder.require(), ifMatch(ifMatch), in == null ? null : in.recordingAllowed());
        return new SettingsView(x.recordingAllowed(), x.updatedBy(), s(x.updatedAt()), x.version());
    }
}
