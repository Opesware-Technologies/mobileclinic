package com.opeshealth.outpatient_clinical.api.mobile;

import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Acknowledgement;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerService;
import com.opeshealth.outpatient_clinical.application.mobile.ResultLoopService;
import java.time.Instant;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Mobile practitioner app: role home dashboard and lab-result acknowledgement. Flag api.mobile_practitioner (default OFF => 404). Headers and body are read
 * only after the role check, so a refused role always gets 403 first.
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PractitionerController {
    public static final String FLAG = "api.mobile_practitioner";

    public record TileView(String key, String role, Long count, String status, String note, int order, String severity) {}
    public record AlertView(String kind, String severity, String refType, String refId, String facilityId, String at) {}
    public record DashboardView(String generatedAt, String facilityId, List<String> roles, Integer emarWindowMinutes, List<TileView> tiles, List<AlertView> alerts) {}
    public record News2SettingRequest(Integer alertWindowMinutes, Integer observationIntervalMinutes) {}
    public record News2SettingView(String status, Integer alertWindowMinutes, Integer observationIntervalMinutes, String updatedBy, String updatedAt, Long version,
                                   List<String> escalationTriggers) {}
    public record AckView(String id, String labOrderId, long orderVersion, String facilityId, String patientId, String acknowledgedBy, String acknowledgedAt, String note, String actingAs) {}
    public record AckList(List<AckView> items) {}
    public record CoverView(String id, String principal, String coverActor, String kind, String validFrom, String validTo, String createdBy, String createdAt, String endedBy,
                            String endedAt, long version, boolean active) {}
    public record CoverList(List<CoverView> items) {}
    public record CoverRequest(String principal, String coverActor, String kind, String validFrom, String validTo) {}
    public record CommunicationView(String id, int resultVersionNo, String recordedBy, String calledPersonName, String calledPersonRole, String method, String calledAt,
                                    boolean readBackConfirmed, String recordedAt) {}
    public record RoutingView(long orderVersion, int level, String recipient, String routedAt) {}
    public record EscalationView(String status, String dueAt) {}
    public record ResultLoopView(String labOrderId, long orderVersion, String status, boolean critical, String testName, String accessionNumber, String patientId, String facilityId,
                                 String orderingClinician, String releasedAt, List<CoverView> activeCovers, List<AckView> acknowledgements, boolean acknowledged, boolean canAcknowledge,
                                 String actingAs, List<CommunicationView> communications, boolean communicated, EscalationView escalation, List<RoutingView> routings) {}
    public record SettingRequest(Integer criticalAckMinutes, String escalateToActor, Boolean active, String escalateToRole, Integer nextLevelDelayMinutes, String chargeActor,
                                 Integer chargeDelayMinutes) {}
    public record SettingView(String status, Integer criticalAckMinutes, String escalateToActor, Boolean active, String updatedBy, String updatedAt, Long version,
                              String escalateToRole, Integer nextLevelDelayMinutes, String chargeActor, Integer chargeDelayMinutes) {}

    private final PractitionerService service;
    private final ResultLoopService loop;
    private final TenantFeatureFlags flags;

    public PractitionerController(PractitionerService service, ResultLoopService loop, TenantFeatureFlags flags) { this.service = service; this.loop = loop; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Body {"note": string|null}, optional; parsed only after the role check. */
    static String note(String raw) {
        if (raw == null || raw.isBlank()) return null;
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || b.isNull()) return null;
        if (!b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        JsonNode n = b.get("note");
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, "note must be a string");
        return n.asString();
    }

    static AckView view(Acknowledgement a) {
        return new AckView(a.id(), a.labOrderId(), a.orderVersion(), a.facilityId(), a.patientId(), a.acknowledgedBy(), a.acknowledgedAt().toString(), a.note(), a.actingAs());
    }

    private static String str(Instant i) { return i == null ? null : i.toString(); }

    static CoverView view(PractitionerReadModel.Cover c, Instant now) {
        return new CoverView(c.id(), c.principal(), c.coverActor(), c.kind(), str(c.validFrom()), str(c.validTo()), c.createdBy(), str(c.createdAt()), c.endedBy(), str(c.endedAt()),
                c.version(), c.activeAt(now));
    }

    static Instant instant(String v, String field) {
        if (v == null || v.isBlank()) return null;
        try { return Instant.parse(v); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, field + " must be an ISO-8601 instant"); }
    }

    static <T> T body(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "request body is required");
        try { return JSON.readValue(raw, type); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON for this operation"); }
    }

    static SettingView view(ResultLoopService.SettingView v) {
        var s = v.setting();
        return s == null ? new SettingView(v.status(), null, null, null, null, null, null, null, null, null, null)
                : new SettingView(v.status(), s.criticalAckMinutes(), s.escalateToActor(), s.active(), s.updatedBy(), str(s.updatedAt()), s.version(), s.escalateToRole(),
                        s.nextLevelDelayMinutes(), s.chargeActor(), s.chargeDelayMinutes());
    }

    @GetMapping("/practitioner-dashboard")
    public DashboardView dashboard(@RequestParam(required = false) String facilityId) {
        TenantContext ctx = gate();
        service.authorizeDashboard(ctx);
        var d = service.dashboard(ctx, facilityId);
        return new DashboardView(d.generatedAt().toString(), d.facilityId(), d.roles(), d.emarWindowMinutes(),
                d.tiles().stream().map(t -> new TileView(t.key(), t.role(), t.count(), t.status().db(), t.note(), t.order(), t.severity())).toList(),
                d.alerts().stream().map(a -> new AlertView(a.kind(), a.severity(), a.refType(), a.refId(), a.facilityId(), str(a.at()))).toList());
    }

    static News2SettingView view(PractitionerService.News2SettingView v) {
        var s = v.setting();
        return s == null ? new News2SettingView(v.status(), null, null, null, null, null, v.escalationTriggers())
                : new News2SettingView(v.status(), s.alertWindowMinutes(), s.observationIntervalMinutes(), s.updatedBy(), str(s.updatedAt()), s.version(), v.escalationTriggers());
    }

    /** NEWS2 alert window for the early-warning tiles and the alert strip; the thresholds are the inpatient-acute NEWS2 escalation levels (read-only here). */
    @GetMapping("/news2-alert-settings")
    public News2SettingView news2Setting() {
        TenantContext ctx = gate();
        service.authorizeNews2SettingRead(ctx);
        return view(service.news2Setting(ctx));
    }

    @PutMapping("/news2-alert-settings")
    public News2SettingView putNews2Setting(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        service.authorizeNews2SettingWrite(ctx);
        News2SettingRequest in = body(raw, News2SettingRequest.class);
        return view(service.putNews2Setting(ctx, new PractitionerService.News2SettingInput(in.alertWindowMinutes(), in.observationIntervalMinutes()), ifMatch));
    }

    @PostMapping("/lab-results/{labOrderId}/acknowledgements")
    @ResponseStatus(HttpStatus.CREATED)
    public AckView acknowledge(@PathVariable String labOrderId, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                               @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorizeAcknowledge(ctx);
        return view(service.acknowledge(ctx, labOrderId, ifMatch, key, note(body)));
    }

    @GetMapping("/lab-results/{labOrderId}/acknowledgements")
    public AckList acknowledgements(@PathVariable String labOrderId) {
        return new AckList(service.acknowledgements(gate(), labOrderId).stream().map(PractitionerController::view).toList());
    }

    /** Closed-loop view of one result (C-12/C-13): routing, acknowledgements, critical-call log, escalation state, and whether the caller may acknowledge. */
    @GetMapping("/lab-results/{labOrderId}/loop")
    public ResultLoopView resultLoop(@PathVariable String labOrderId) {
        TenantContext ctx = gate();
        loop.authorizeRead(ctx);
        var l = loop.loop(ctx, labOrderId);
        Instant now = Instant.now();
        return new ResultLoopView(l.labOrderId(), l.orderVersion(), l.status(), l.critical(), l.testName(), l.accessionNumber(), l.patientId(), l.facilityId(), l.orderingClinician(),
                str(l.releasedAt()), l.activeCovers().stream().map(c -> view(c, now)).toList(), l.acknowledgements().stream().map(PractitionerController::view).toList(),
                l.acknowledgedAtCurrentVersion(), l.canAcknowledge(), l.actingAs(),
                l.communications().stream().map(c -> new CommunicationView(c.id(), c.resultVersionNo(), c.recordedBy(), c.calledPersonName(), c.calledPersonRole(), c.method(),
                        str(c.calledAt()), c.readBackConfirmed(), str(c.recordedAt()))).toList(), l.communicated(),
                new EscalationView(l.escalation().status(), str(l.escalation().dueAt())),
                l.routings().stream().map(r -> new RoutingView(r.orderVersion(), r.level(), r.recipient(), str(r.routedAt()))).toList());
    }

    @GetMapping("/result-covers")
    public CoverList covers() {
        TenantContext ctx = gate();
        loop.authorizeCovers(ctx);
        Instant now = Instant.now();
        return new CoverList(loop.covers(ctx).stream().map(c -> view(c, now)).toList());
    }

    @PostMapping("/result-covers")
    @ResponseStatus(HttpStatus.CREATED)
    public CoverView createCover(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        loop.authorizeCovers(ctx);
        CoverRequest in = body(raw, CoverRequest.class);
        var c = loop.createCover(ctx, new ResultLoopService.CoverInput(in.principal(), in.coverActor(), in.kind(), instant(in.validFrom(), "validFrom"), instant(in.validTo(), "validTo")), key);
        return view(c, Instant.now());
    }

    @PostMapping("/result-covers/{id}/end")
    public CoverView endCover(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        loop.authorizeCovers(ctx);
        return view(loop.endCover(ctx, id, ifMatch), Instant.now());
    }

    @GetMapping("/result-escalation-settings")
    public SettingView escalationSetting() {
        TenantContext ctx = gate();
        loop.authorizeRead(ctx);
        return view(loop.setting(ctx));
    }

    @PutMapping("/result-escalation-settings")
    public SettingView putEscalationSetting(@RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        loop.authorizeSettingWrite(ctx);
        SettingRequest in = body(raw, SettingRequest.class);
        return view(loop.putSetting(ctx, new ResultLoopService.SettingInput(in.criticalAckMinutes(), in.escalateToActor(), in.active(), in.escalateToRole(),
                in.nextLevelDelayMinutes(), in.chargeActor(), in.chargeDelayMinutes()), ifMatch));
    }
}
