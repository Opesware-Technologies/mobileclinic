package com.opeshealth.care_plans.api;

import static com.opeshealth.care_plans.api.CarePlanJson.*;

import com.opeshealth.care_plans.application.CarePlanModels.Subscription;
import com.opeshealth.care_plans.application.CarePlanModels.Visit;
import com.opeshealth.care_plans.application.CarePlanPortalService;
import com.opeshealth.care_plans.application.CarePlanPortalService.CatalogueItem;
import com.opeshealth.care_plans.application.CarePlanPortalService.MyPlan;
import com.opeshealth.care_plans.application.CarePlanPorts.Billing;
import com.opeshealth.care_plans.application.CarePlanPorts.Chat;
import com.opeshealth.care_plans.application.CarePlanService.ChatView;
import com.opeshealth.care_plans.application.CarePlanService.Progress;
import com.opeshealth.care_plans.domain.CarePlans.Education;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Care plans, patient portal API (role patient; the caller's OWN linked patient only, another id answers 404). Flags api.care_plans and api.patient_engagement;
 * mobile-money payment also api.provider_adapters. Role before any header or body.
 */
@RestController
@RequestMapping("/api/v1/care-plans/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class CarePlansPortalController {
    public record SubscribeBody(String offeringId) {}
    public record PayBody(String provider, String payerPhone) {}
    public record Share(String kind, String id) {}
    public record PostBody(String body, Share share) {}

    private final CarePlanPortalService service;

    public CarePlansPortalController(CarePlanPortalService service) { this.service = service; }

    private TenantContext gate() { TenantContext ctx = TenantContextHolder.require(); service.authorize(ctx); return ctx; }

    @GetMapping
    public CarePlansController.Items<MyPlan> myPlans(@PathVariable String patientId) { return new CarePlansController.Items<>(service.myPlans(gate(), patientId)); }

    @GetMapping("/catalogue")
    public CarePlansController.Items<CatalogueItem> catalogue(@PathVariable String patientId) { return new CarePlansController.Items<>(service.catalogue(gate(), patientId)); }

    @PostMapping("/subscriptions") @ResponseStatus(HttpStatus.CREATED)
    public MyPlan subscribe(@PathVariable String patientId, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate();
        return service.subscribe(ctx, patientId, body(raw, SubscribeBody.class).offeringId(), key);
    }

    @PostMapping("/subscriptions/{subscriptionId}/payments") @ResponseStatus(HttpStatus.ACCEPTED)
    public Billing.Payment pay(@PathVariable String patientId, @PathVariable String subscriptionId, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate();
        PayBody b = body(raw, PayBody.class);
        return service.pay(ctx, patientId, subscriptionId, b.provider(), b.payerPhone(), key);
    }

    @PostMapping("/subscriptions/{subscriptionId}/renewal")
    public Subscription renew(@PathVariable String patientId, @PathVariable String subscriptionId, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return service.renew(ctx, patientId, subscriptionId, key);
    }

    @PostMapping("/enrolments/{enrolmentId}/unsubscribe")
    public MyPlan unsubscribe(@PathVariable String patientId, @PathVariable String enrolmentId, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        return service.unsubscribe(ctx, patientId, enrolmentId, ifMatch(ifMatch));
    }

    @GetMapping("/enrolments/{enrolmentId}/progress")
    public Progress progress(@PathVariable String patientId, @PathVariable String enrolmentId) { return service.progress(gate(), patientId, enrolmentId); }

    @GetMapping("/enrolments/{enrolmentId}/education")
    public CarePlansController.Items<Education> education(@PathVariable String patientId, @PathVariable String enrolmentId) {
        return new CarePlansController.Items<>(service.education(gate(), patientId, enrolmentId));
    }

    @GetMapping("/enrolments/{enrolmentId}/visits")
    public CarePlansController.Items<Visit> visits(@PathVariable String patientId, @PathVariable String enrolmentId) {
        return new CarePlansController.Items<>(service.visits(gate(), patientId, enrolmentId));
    }

    @GetMapping("/enrolments/{enrolmentId}/chat")
    public ChatView chat(@PathVariable String patientId, @PathVariable String enrolmentId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.chat(gate(), patientId, enrolmentId, cursor, limit);
    }

    @PostMapping("/enrolments/{enrolmentId}/chat")
    public ChatView openChat(@PathVariable String patientId, @PathVariable String enrolmentId) { return service.openChat(gate(), patientId, enrolmentId); }

    @PostMapping("/enrolments/{enrolmentId}/chat/messages") @ResponseStatus(HttpStatus.CREATED)
    public Chat.Message post(@PathVariable String patientId, @PathVariable String enrolmentId, @RequestHeader(value = "Idempotency-Key", required = false) String key, @RequestBody(required = false) String raw) {
        var ctx = gate();
        PostBody b = body(raw, PostBody.class);
        return service.post(ctx, patientId, enrolmentId, b.body(), b.share() == null ? null : b.share().kind(), b.share() == null ? null : b.share().id(), key);
    }
}
