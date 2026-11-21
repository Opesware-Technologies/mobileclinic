package com.opeshealth.workforce.api.achievements;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.achievements.AchievementRepository.MetricCount;
import com.opeshealth.workforce.application.achievements.AchievementRepository.Share;
import com.opeshealth.workforce.application.achievements.AchievementService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * "My achievements" for staff (mobile; flag api.mobile_practitioner, default OFF => 404). Self only: every route acts on the verified caller and has no
 * parameter naming another person. Every staff role. The role check runs before any header, path or body validation (a refused role always gets 403).
 */
@RestController
@RequestMapping("/api/v1/workforce/my-achievements")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MyAchievementsController {
    public static final String FLAG = "api.mobile_practitioner";

    public record PeriodView(String key, String from, String to, String previousFrom, String previousTo) {}
    public record MetricView(String key, String kind, List<String> roles, String source, long count, long previousCount) {}
    public record TextView(String en, String fr) {}
    public record MilestoneView(String kind, long threshold, boolean reachedInPeriod, TextView message) {}
    public record StaffView(String displayName, String roleLabel, String department, String staffNumber) {}
    public record StreakView(int currentDays, int activeDaysInPeriod) {}
    public record SummaryView(String generatedAt, String zone, PeriodView period, List<String> roles, StaffView staff, List<MetricView> metrics, long distinctPatients,
                              long previousDistinctPatients, long tasks, long previousTasks, StreakView streak, List<MilestoneView> milestones, TextView thankYou) {}
    public record CountView(String key, long count) {}
    public record ShareView(String id, String code, String verificationUrl, String displayName, boolean nameVerified, String roleLabel, String department, String staffNumber,
                            String organisationName, String period, String periodFrom, String periodTo, String zone, List<CountView> metrics, TextView message, String createdAt,
                            String status, String revokedAt, long version) {}
    public record ShareList(List<ShareView> items) {}

    private final AchievementService service;
    private final TenantFeatureFlags flags;

    public MyAchievementsController(AchievementService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @GetMapping
    public SummaryView summary(@RequestParam(required = false) String period) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        var s = service.summary(ctx, period);
        var p = s.period();
        return new SummaryView(s.generatedAt().toString(), s.zone(), new PeriodView(p.key(), p.from().toString(), p.to().toString(), p.previousFrom().toString(), p.previousTo().toString()),
                s.roles(), s.staff() == null ? null : new StaffView(s.staff().displayName(), s.staff().roleLabel(), s.staff().department(), s.staff().staffNumber()),
                s.metrics().stream().map(m -> new MetricView(m.key(), m.kind().name().toLowerCase(java.util.Locale.ROOT), m.roles(), m.source(), m.count(), m.previousCount())).toList(),
                s.distinctPatients(), s.previousDistinctPatients(), s.tasks(), s.previousTasks(), new StreakView(s.streak().currentDays(), s.streak().activeDaysInPeriod()),
                s.milestones().stream().map(m -> new MilestoneView(m.kind(), m.threshold(), m.reachedInPeriod(), new TextView(m.message().en(), m.message().fr()))).toList(),
                new TextView(s.thankYou().en(), s.thankYou().fr()));
    }

    @GetMapping("/shares")
    public ShareList shares() {
        TenantContext ctx = gate();
        service.authorize(ctx);
        return new ShareList(service.shares(ctx).stream().map(MyAchievementsController::view).toList());
    }

    @PostMapping("/shares")
    @ResponseStatus(HttpStatus.CREATED)
    public ShareView createShare(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String body) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        return view(service.createShare(ctx, input(body), key));
    }

    @PostMapping("/shares/{id}/revocation")
    public ShareView revoke(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        TenantContext ctx = gate();
        service.authorize(ctx);
        return view(service.revoke(ctx, id, ifMatch));
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** {"period", "metricKeys": [..], "includeStaffNumber", "includeOrganisation", "displayName"?}, parsed only after the role check. */
    static AchievementService.ShareInput input(String raw) {
        if (raw == null || raw.isBlank()) throw new Failure(Kind.INVALID, "body is required");
        JsonNode b;
        try { b = JSON.readTree(raw); } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "request body is not valid JSON"); }
        if (b == null || !b.isObject()) throw new Failure(Kind.INVALID, "request body must be a JSON object");
        JsonNode keys = b.get("metricKeys");
        if (keys == null || !keys.isArray()) throw new Failure(Kind.INVALID, "metricKeys must be an array of strings");
        List<String> k = new ArrayList<>();
        for (JsonNode n : keys) { if (!n.isString()) throw new Failure(Kind.INVALID, "metricKeys must be an array of strings"); k.add(n.asString()); }
        return new AchievementService.ShareInput(string(b, "period"), k, bool(b, "includeStaffNumber"), bool(b, "includeOrganisation"), string(b, "displayName"));
    }

    private static String string(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new Failure(Kind.INVALID, f + " must be a string");
        return n.asString();
    }

    private static boolean bool(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return false;
        if (!n.isBoolean()) throw new Failure(Kind.INVALID, f + " must be a boolean");
        return n.asBoolean();
    }

    private static String s(Instant i) { return i == null ? null : i.toString(); }

    static ShareView view(Share s) {
        return new ShareView(s.id(), s.code(), AchievementService.verificationUrl(s.code()), s.displayName(), s.nameVerified(), s.roleLabel(), s.department(), s.staffNumber(),
                s.organisationName(), s.period(), s(s.periodFrom()), s(s.periodTo()), s.zone(), s.metrics().stream().map((MetricCount m) -> new CountView(m.key(), m.count())).toList(),
                new TextView(s.messageEn(), s.messageFr()), s(s.createdAt()), s.revoked() ? "revoked" : "active", s(s.revokedAt()), s.version());
    }
}
