package com.opeshealth.outpatient_clinical.api.inbox;

import com.opeshealth.outpatient_clinical.application.inbox.InboxRuleService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule.AssigneeMode;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Module 6 task-creation rules and triggers. Flag api.clinician_inbox (default OFF => 404); role before body; If-Match on change. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/clinician-inbox-rules")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicianInboxRulesController {
    public record RuleBody(String taskType, String priority, String assigneeMode, String assignee, String summaryEn, String summaryFr, Boolean active) {}
    public record TriggerBody(String patientId, String sourceId, String assignedClinician) {}
    public record RuleView(String eventType, String taskType, String priority, String assigneeMode, String assignee, String summaryEn, String summaryFr, boolean active, String updatedBy, String updatedAt, long version) {}
    public record RuleList(List<RuleView> items) {}

    private final InboxRuleService service;
    private final TenantFeatureFlags flags;

    public ClinicianInboxRulesController(InboxRuleService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, ClinicianInboxTasksController.FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    /** Flag, then role, then body: the body is bound only after the role is allowed, so a refused role never sees a 400. */
    private static <T> T bind(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) return null;
        try { return JSON.readValue(raw, type); } catch (Exception e) { throw new Failure(Kind.INVALID, "malformed request body"); }
    }

    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

    private static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    static RuleView view(InboxRule r) {
        return new RuleView(r.eventType(), r.taskType().db(), r.priority().db(), r.assigneeMode().db(), r.assignee(), r.summaryEn(), r.summaryFr(), r.active(), r.updatedBy(), r.updatedAt().toString(), r.version());
    }

    @GetMapping
    public RuleList list() { return new RuleList(service.list(gate()).stream().map(ClinicianInboxRulesController::view).toList()); }

    @PutMapping("/{eventType}")
    public RuleView put(@PathVariable String eventType, @RequestHeader(value = "If-Match", required = false) Long ifMatch, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        InboxRuleService.requireRole(ctx, InboxRuleService.CONFIGURE_ROLES);
        RuleBody in = bind(raw, RuleBody.class);
        return view(service.put(ctx, eventType, ifMatch, in == null ? null : new InboxRuleService.RuleInput(parse(in.taskType(), TaskType::fromDb, "taskType"), parse(in.priority(), Priority::fromDb, "priority"),
                parse(in.assigneeMode(), AssigneeMode::fromDb, "assigneeMode"), in.assignee(), in.summaryEn(), in.summaryFr(), in.active())));
    }

    /** 201 when a task was created, 200 when the same (event type, source id) already created one. */
    @PostMapping("/{eventType}/trigger")
    public ResponseEntity<ClinicianInboxTasksController.TaskView> trigger(@PathVariable String eventType, @RequestBody(required = false) String raw) {
        TenantContext ctx = gate();
        InboxRuleService.requireRole(ctx, InboxRuleService.TRIGGER_ROLES);
        TriggerBody in = bind(raw, TriggerBody.class);
        var r = service.trigger(ctx, eventType, in == null ? null : new InboxRuleService.TriggerInput(in.patientId(), in.sourceId(), in.assignedClinician()));
        var v = ClinicianInboxTasksController.view(r.task());
        return r.created() ? ResponseEntity.status(201).body(v) : ResponseEntity.ok(v);
    }
}
