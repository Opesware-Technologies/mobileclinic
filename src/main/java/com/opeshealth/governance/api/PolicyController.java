package com.opeshealth.governance.api;

import com.opeshealth.governance.application.policy.PolicyService;
import com.opeshealth.governance.domain.policy.Policy.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Module 77 policy document control: review dates and staff read-receipts (verification required: ISO 9001:2015 7.5, ISO 15189:2022 8.3). Gated by opes.api.v1.enabled and the per-tenant flag
 * api.committees_policies (default OFF => 404). The role is checked in the service before any body or path value is parsed.
 */
@RestController
@RequestMapping("/api/v1/committees-policies/policy-documents")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PolicyController {
    public static final String FLAG = "api.committees_policies";

    public record CreateBody(String title, String body, String ownerId, Integer reviewIntervalDays) {}
    public record PolicyView(String id, String title, String body, String ownerId, int reviewIntervalDays, int docVersion, String status, String publishedAt, String publishedBy, String nextReviewDate,
                             String createdBy, String createdAt, String updatedAt, long version) {}
    public record PolicyPage(List<PolicyView> items, String nextCursor) {}
    public record PolicyList(List<PolicyView> items) {}
    public record ReceiptView(String policyId, int docVersion, String staffId, String acknowledgedAt) {}
    public record AcknowledgementList(String policyId, int docVersion, int count, List<ReceiptView> items) {}

    private final PolicyService service;
    private final TenantFeatureFlags flags;

    public PolicyController(PolicyService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static PolicyView view(Document d) {
        return new PolicyView(d.id(), d.title(), d.body(), d.ownerId(), d.reviewIntervalDays(), d.docVersion(), d.status().db(), s(d.publishedAt()), d.publishedBy(), s(d.nextReviewDate()), d.createdBy(),
                s(d.createdAt()), s(d.updatedAt()), d.version());
    }

    static ReceiptView view(Receipt r) { return new ReceiptView(r.policyId(), r.docVersion(), r.staffId(), s(r.acknowledgedAt())); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PolicyView create(@RequestBody(required = false) CreateBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        return view(service.create(ctx, in == null ? null : new PolicyService.CreateInput(in.title(), in.body(), in.ownerId(), in.reviewIntervalDays()), key));
    }

    @GetMapping
    public PolicyPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st = null;
        if (status != null) { try { st = Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); } }
        var p = service.list(ctx, st, cursor, limit);
        return new PolicyPage(p.items().stream().map(PolicyController::view).toList(), p.nextCursor());
    }

    @GetMapping("/review-due")
    public PolicyList reviewDue(@RequestParam(required = false) String asOf) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        LocalDate d;
        try { d = asOf == null ? null : LocalDate.parse(asOf); } catch (DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid asOf"); }
        return new PolicyList(service.reviewDue(ctx, d).stream().map(PolicyController::view).toList());
    }

    @GetMapping("/{id}")
    public PolicyView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/{id}/publication")
    public PolicyView publish(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.publishDocument(gate(), id, ifMatch)); }

    @PostMapping("/{id}/revision")
    public PolicyView revise(@PathVariable String id, @RequestHeader("If-Match") long ifMatch, @RequestBody(required = false) CreateBody in) {
        TenantContext ctx = gate();
        service.authorizeManage(ctx);
        return view(service.revise(ctx, id, ifMatch, in == null ? null : new PolicyService.ReviseInput(in.title(), in.body(), in.ownerId(), in.reviewIntervalDays())));
    }

    @PostMapping("/{id}/retirement")
    public PolicyView retire(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.retire(gate(), id, ifMatch)); }

    @PostMapping("/{id}/acknowledgements")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceiptView acknowledge(@PathVariable String id, @RequestHeader(value = "Idempotency-Key", required = false) String key) { return view(service.acknowledge(gate(), id, key)); }

    @GetMapping("/{id}/acknowledgements")
    public AcknowledgementList acknowledgements(@PathVariable String id, @RequestParam(required = false) Integer docVersion) {
        var a = service.acknowledgements(gate(), id, docVersion);
        return new AcknowledgementList(a.policyId(), a.docVersion(), a.count(), a.items().stream().map(PolicyController::view).toList());
    }
}
