package com.opeshealth.specialty_pack.api;

import com.opeshealth.specialty_pack.application.SpecialtyPackService;
import com.opeshealth.specialty_pack.domain.SpecialtyPack;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Assessment;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.RuleConfig;
import com.opeshealth.specialty_pack.domain.SpecialtyPack.Status;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Standards-based typed depth (D5400) for one existing module: the per-tenant flag api.&lt;module&gt; is the module's own (default OFF => 404). The role is checked in the service BEFORE any body or path value
 * is interpreted: a refused role gets 403, never 400. One thin subclass per module ({@link SpecialtyPackControllers}) supplies path and flag.
 */
public abstract class SpecialtyPackController {
    public record AssessmentBody(String facilityId, String ruleCode, String subjectRef, Map<String, Object> inputs) {}
    public record ReviewBody(String note) {}
    public record ConfigBody(Map<String, String> params) {}

    public record RuleView(String module, String code, String title, String standard, String edition, String citation, List<String> inputs, List<String> params) {}
    public record ConfigView(String module, String ruleCode, Map<String, String> params, String updatedBy, String updatedAt, long version) {}
    public record ChecklistView(String code, String protocol, String protocolVersion, String importedBy, String importedAt, long version) {}
    public record ChecklistDetail(String code, String protocol, String protocolVersion, Map<String, Object> definition, String importedBy, String importedAt, long version) {}
    public record StandardsView(String banner, List<RuleView> items, List<ConfigView> configs, List<ChecklistView> checklists) {}
    public record AssessmentView(String id, String facilityId, String module, String ruleCode, String subjectRef, Map<String, Object> inputs, Map<String, String> paramsUsed, java.math.BigDecimal score, String band,
                                 List<String> flags, Map<String, Object> details, String ruleEdition, String status, String recordedBy, String recordedAt, String reviewedBy, String reviewedAt, String reviewNote,
                                 String updatedAt, long version) {}
    public record AssessmentPage(List<AssessmentView> items, String nextCursor) {}

    private final String module;
    private final SpecialtyPackService service;
    private final TenantFeatureFlags flags;

    protected SpecialtyPackController(String module, SpecialtyPackService service, TenantFeatureFlags flags) { this.module = module; this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, "api." + module)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static AssessmentView view(Assessment a) {
        return new AssessmentView(a.id(), a.facilityId(), a.module(), a.ruleCode(), a.subjectRef(), a.inputs(), a.paramsUsed(), a.score(), a.band(), a.flags(), a.details(), a.ruleEdition(), a.status().db(), a.recordedBy(),
                s(a.recordedAt()), a.reviewedBy(), s(a.reviewedAt()), a.reviewNote(), s(a.updatedAt()), a.version());
    }

    static ConfigView view(RuleConfig c) { return new ConfigView(c.module(), c.ruleCode(), c.params(), c.updatedBy(), s(c.updatedAt()), c.version()); }

    @GetMapping("/standards")
    public StandardsView standards() {
        var st = service.standards(gate(), module);
        return new StandardsView(SpecialtyPack.VERIFICATION_BANNER,
                st.rules().stream().map(r -> new RuleView(r.module(), r.code(), r.title(), r.standard(), r.edition(), r.citation(), r.inputs(), r.params())).toList(), st.configs().stream().map(SpecialtyPackController::view).toList(),
                st.checklists().stream().map(c -> new ChecklistView(c.code(), c.protocol(), c.protocolVersion(), c.importedBy(), s(c.importedAt()), c.version())).toList());
    }

    /** Checklist import (module 13 only: the subclass maps it). Body = the definition object ({@link com.opeshealth.specialty_pack.domain.CapChecklist}). */
    protected ChecklistDetail importChecklist(String code, Long ifMatch, Map<String, Object> definition) {
        TenantContext ctx = gate();
        service.authorizeConfig(ctx);
        var c = service.importChecklist(ctx, code, ifMatch, definition);
        return new ChecklistDetail(c.code(), c.protocol(), c.protocolVersion(), c.definition(), c.importedBy(), s(c.importedAt()), c.version());
    }

    @PutMapping("/rule-config/{ruleCode}")
    public ConfigView configure(@PathVariable String ruleCode, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) ConfigBody in) {
        TenantContext ctx = gate();
        service.authorizeConfig(ctx);
        return view(service.configure(ctx, module, ruleCode, ifMatch, in == null ? null : in.params()));
    }

    @PostMapping("/assessments")
    @ResponseStatus(HttpStatus.CREATED)
    public AssessmentView record(@RequestBody(required = false) AssessmentBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeWrite(ctx);
        return view(service.record(ctx, module, in == null ? null : new SpecialtyPackService.AssessmentInput(in.facilityId(), in.ruleCode(), in.subjectRef(), in.inputs()), key));
    }

    @GetMapping("/assessments")
    public AssessmentPage list(@RequestParam(required = false) String ruleCode, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        service.authorizeRead(ctx);
        Status st;
        try { st = status == null ? null : Status.fromDb(status); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid status"); }
        var p = service.list(ctx, module, ruleCode, st, cursor, limit);
        return new AssessmentPage(p.items().stream().map(SpecialtyPackController::view).toList(), p.nextCursor());
    }

    @GetMapping("/assessments/{id}")
    public AssessmentView get(@PathVariable String id) { return view(service.get(gate(), module, id)); }

    @PostMapping("/assessments/{id}/review")
    public AssessmentView review(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) ReviewBody in) {
        TenantContext ctx = gate();
        service.authorizeReview(ctx);
        return view(service.review(ctx, module, id, ifMatch, in == null ? null : in.note()));
    }
}
