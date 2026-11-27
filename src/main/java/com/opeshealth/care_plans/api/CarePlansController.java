package com.opeshealth.care_plans.api;

import static com.opeshealth.care_plans.api.CarePlanJson.*;

import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.care_plans.application.CarePlanPorts.Chat;
import com.opeshealth.care_plans.application.CarePlanService;
import com.opeshealth.care_plans.application.CarePlanService.*;
import com.opeshealth.care_plans.domain.CarePlans;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Care plans, staff API (flag api.care_plans, default OFF => 404). The flag and role are checked before any header, query or body is read; bodies are parsed
 * after. Creates need Idempotency-Key; state changes need If-Match (the version).
 */
@RestController
@RequestMapping("/api/v1/care-plans")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CarePlansController {
    public record TemplateBody(String code, String nameEn, String nameFr, String conditionTag, String visibility, DefinitionBody definition, List<CarePlans.Check> checks) {}
    public record VersionBody(DefinitionBody definition, List<CarePlans.Check> checks) {}
    public record NoteBody(String note) {}
    public record ActionBody(String action, String reason) {}
    public record OfferingBody(String facilityId, Long priceXaf, String billingPeriod, String visitTypeCode, Integer slotMinutes, Integer missedGraceDays, List<CarePlans.EscalationStep> escalationSteps, Integer capacity) {}
    public record SettingBody(String value) {}
    public record EnrolBody(String patientId, String templateId, String facilityId, String primaryClinicianId, List<String> careTeam, DayRuleBody dayRule, String startDate, String registryKind, String registryRef) {}
    public record AcceptBody(String primaryClinicianId, List<String> careTeam, DayRuleBody dayRule, String startDate) {}
    public record DayBody(DayRuleBody dayRule, String from) {}
    public record CheckValueBody(String code, BigDecimal valueNum, String valueText, String source, String sourceRef) {}
    public record ChecksBody(String visitId, List<CheckValueBody> values) {}
    public record ReviewBody(String period) {}
    public record SignBody(String summary, String decisions, String followUpDue, String followUpReason) {}
    public record RefillBody(String dispenseRef) {}
    public record MessageBody(String body) {}
    public record Items<T>(List<T> items) {}

    private final CarePlanService service;

    public CarePlansController(CarePlanService service) { this.service = service; }

    private TenantContext gate(Set<String> roles) {
        TenantContext ctx = TenantContextHolder.require();
        service.authorize(ctx, roles);
        return ctx;
    }

    // ---- templates
    @GetMapping("/templates")
    public Page<Template> templates(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.templates(gate(CarePlanService.READ_ROLES), status, cursor, limit);
    }

    @PostMapping("/templates") @ResponseStatus(HttpStatus.CREATED)
    public TemplateDetail createTemplate(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.TEMPLATE_WRITE_ROLES);
        TemplateBody b = body(raw, TemplateBody.class);
        return service.createTemplate(ctx, new TemplateInput(b.code(), b.nameEn(), b.nameFr(), b.conditionTag(), b.visibility(), b.definition() == null ? null : b.definition().toDomain(), b.checks()), key);
    }

    @GetMapping("/templates/{id}")
    public TemplateDetail template(@PathVariable String id) { return service.template(gate(CarePlanService.READ_ROLES), id); }

    @PostMapping("/templates/{id}/versions")
    public TemplateDetail addVersion(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.TEMPLATE_WRITE_ROLES);
        VersionBody b = body(raw, VersionBody.class);
        return service.addVersion(ctx, id, ifMatch(ifMatch), b.definition() == null ? null : b.definition().toDomain(), b.checks());
    }

    @PostMapping("/templates/{id}/versions/{versionNo}/verification")
    public TemplateVersion verify(@PathVariable String id, @PathVariable("versionNo") String versionNoRaw, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.VERIFY_ROLES);   // role before the path is parsed
        int versionNo;
        try { versionNo = Integer.parseInt(versionNoRaw); } catch (NumberFormatException e) { throw new com.opeshealth.care_plans.application.CarePlanException(com.opeshealth.care_plans.application.CarePlanException.Kind.NOT_FOUND, "template version not found"); }
        NoteBody b = raw == null || raw.isBlank() ? new NoteBody(null) : body(raw, NoteBody.class);
        return service.verify(ctx, id, versionNo, b.note());
    }

    @PostMapping("/templates/{id}/transitions")
    public TemplateDetail templateTransition(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.TEMPLATE_WRITE_ROLES);
        return service.templateTransition(ctx, id, ifMatch(ifMatch), body(raw, ActionBody.class).action());
    }

    @GetMapping("/templates/{id}/offerings")
    public Items<Offering> offerings(@PathVariable String id) { return new Items<>(service.offerings(gate(CarePlanService.READ_ROLES), id)); }

    @PutMapping("/templates/{id}/offering")
    public Offering putOffering(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.TEMPLATE_WRITE_ROLES);
        OfferingBody b = body(raw, OfferingBody.class);
        return service.putOffering(ctx, id, ifMatch(ifMatch), new OfferingInput(b.facilityId(), b.priceXaf(), b.billingPeriod(), b.visitTypeCode(), b.slotMinutes(), b.missedGraceDays(), b.escalationSteps(), b.capacity()));
    }

    @PostMapping("/offerings/{id}/transitions")
    public Offering offeringTransition(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.TEMPLATE_WRITE_ROLES);
        return service.offeringTransition(ctx, id, ifMatch(ifMatch), body(raw, ActionBody.class).action());
    }

    // ---- settings
    @GetMapping("/settings")
    public Items<Setting> settings(@RequestParam(required = false) String facilityId) {
        var ctx = gate(CarePlanService.SETTINGS_ROLES);
        return new Items<>(service.settings(ctx, facilityId));
    }

    @PutMapping("/settings/{key}")
    public Setting putSetting(@PathVariable String key, @RequestParam(required = false) String facilityId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.SETTINGS_ROLES);
        return service.putSetting(ctx, facilityId, key, ifMatch(ifMatch), body(raw, SettingBody.class).value());
    }

    // ---- enrolments
    @GetMapping("/enrolments")
    public Page<Enrolment> enrolments(@RequestParam(required = false) String status, @RequestParam(defaultValue = "true") boolean mine, @RequestParam(required = false) String patientId,
                                      @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.enrolments(gate(CarePlanService.READ_ROLES), status, mine, patientId, cursor, limit);
    }

    @PostMapping("/enrolments") @ResponseStatus(HttpStatus.CREATED)
    public EnrolmentDetail enrol(@RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.ENROL_ROLES);
        EnrolBody b = body(raw, EnrolBody.class);
        return service.enrol(ctx, new EnrolInput(b.patientId(), b.templateId(), b.facilityId(), b.primaryClinicianId(), b.careTeam(), rule(b.dayRule()), date(b.startDate(), "startDate"), b.registryKind(), b.registryRef()), key);
    }

    @GetMapping("/enrolments/{id}")
    public EnrolmentDetail enrolment(@PathVariable String id) { return service.enrolment(gate(CarePlanService.READ_ROLES), id); }

    @PostMapping("/enrolments/{id}/acceptance")
    public EnrolmentDetail accept(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(Set.of("clinician"));
        AcceptBody b = body(raw, AcceptBody.class);
        return service.accept(ctx, id, ifMatch(ifMatch), b.primaryClinicianId(), b.careTeam(), rule(b.dayRule()), date(b.startDate(), "startDate"));
    }

    @PostMapping("/enrolments/{id}/transitions")
    public EnrolmentDetail transition(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.ENROL_ROLES);
        ActionBody b = body(raw, ActionBody.class);
        return service.transition(ctx, id, ifMatch(ifMatch), b.action(), b.reason());
    }

    @PutMapping("/enrolments/{id}/day")
    public EnrolmentDetail changeDay(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.DAY_ROLES);
        DayBody b = body(raw, DayBody.class);
        return service.changeDay(ctx, id, ifMatch(ifMatch), rule(b.dayRule()), date(b.from(), "from"));
    }

    @GetMapping("/enrolments/{id}/visits")
    public Items<Visit> visits(@PathVariable String id) { return new Items<>(service.visits(gate(CarePlanService.READ_ROLES), id)); }

    @PostMapping("/enrolments/{id}/visits/{visitId}/transitions")
    public Visit visitTransition(@PathVariable String id, @PathVariable String visitId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.VISIT_ROLES);
        return service.visitTransition(ctx, id, visitId, ifMatch(ifMatch), body(raw, ActionBody.class).action());
    }

    @PostMapping("/enrolments/{id}/checks") @ResponseStatus(HttpStatus.CREATED)
    public Items<CheckResult> checks(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.VISIT_ROLES);
        ChecksBody b = body(raw, ChecksBody.class);
        List<CheckValue> vs = b.values() == null ? List.of() : b.values().stream().map(v -> new CheckValue(v.code(), v.valueNum(), v.valueText(), v.source(), v.sourceRef())).toList();
        return new Items<>(service.recordChecks(ctx, id, b.visitId(), vs, key));
    }

    @GetMapping("/enrolments/{id}/progress")
    public Progress progress(@PathVariable String id) { return service.progress(gate(CarePlanService.READ_ROLES), id); }

    @GetMapping("/enrolments/{id}/reviews")
    public Items<Review> reviews(@PathVariable String id) { return new Items<>(service.reviewsOf(gate(CarePlanService.READ_ROLES), id)); }

    @PostMapping("/enrolments/{id}/reviews")
    public Review openReview(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.REVIEW_SIGN_ROLES);
        ReviewBody b = raw == null || raw.isBlank() ? new ReviewBody(null) : body(raw, ReviewBody.class);
        return service.openReview(ctx, id, b.period());
    }

    @PostMapping("/reviews/{reviewId}/sign")
    public Review sign(@PathVariable String reviewId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.REVIEW_SIGN_ROLES);
        SignBody b = body(raw, SignBody.class);
        return service.signReview(ctx, reviewId, ifMatch(ifMatch), b.summary(), b.decisions(), date(b.followUpDue(), "followUpDue"), b.followUpReason());
    }

    @GetMapping("/reviews/due")
    public Items<Review> dueReviews(@RequestParam(defaultValue = "false") boolean all) { return new Items<>(service.dueReviews(gate(CarePlanService.READ_ROLES), all)); }

    // ---- caseload
    @GetMapping("/caseload/due")
    public Items<CaseloadItem> due(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(defaultValue = "false") boolean all) {
        var ctx = gate(CarePlanService.READ_ROLES);
        return new Items<>(service.due(ctx, instant(from, "from"), instant(to, "to"), all));
    }

    @GetMapping("/caseload/overdue")
    public Items<CaseloadItem> overdue(@RequestParam(defaultValue = "false") boolean all) { return new Items<>(service.overdue(gate(CarePlanService.READ_ROLES), all)); }

    @GetMapping("/caseload/summary")
    public CaseloadSummary summary() { return service.summary(gate(CarePlanService.READ_ROLES)); }

    // ---- refills
    @GetMapping("/enrolments/{id}/refills")
    public Items<Refill> refills(@PathVariable String id) { return new Items<>(service.refills(gate(CarePlanService.REFILL_READ_ROLES), id)); }

    @PostMapping("/enrolments/{id}/refills/{refillId}/collection")
    public Refill collect(@PathVariable String id, @PathVariable String refillId, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.REFILL_WRITE_ROLES);
        RefillBody b = raw == null || raw.isBlank() ? new RefillBody(null) : body(raw, RefillBody.class);
        return service.collectRefill(ctx, id, refillId, ifMatch(ifMatch), b.dispenseRef());
    }

    // ---- Health Chat (care team)
    @PostMapping("/enrolments/{id}/chat")
    public ChatView openChat(@PathVariable String id) { return service.openChat(gate(Set.of("clinician")), id); }

    @GetMapping("/enrolments/{id}/chat/messages")
    public ChatView chat(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.chatThread(gate(CarePlanService.CHAT_ROLES), id, cursor, limit);
    }

    @PostMapping("/enrolments/{id}/chat/messages") @ResponseStatus(HttpStatus.CREATED)
    public Chat.Message post(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate(CarePlanService.CHAT_ROLES);
        return service.chatPost(ctx, id, body(raw, MessageBody.class).body(), key);
    }

    // ---- billing (cashier)
    @GetMapping("/subscriptions")
    public Page<Subscription> subscriptions(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.subscriptions(gate(CarePlanService.BILLING_ROLES), status, cursor, limit);
    }
}
