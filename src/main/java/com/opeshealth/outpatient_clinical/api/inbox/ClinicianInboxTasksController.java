package com.opeshealth.outpatient_clinical.api.inbox;

import com.opeshealth.outpatient_clinical.application.inbox.InboxRepository;
import com.opeshealth.outpatient_clinical.application.inbox.InboxService;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 6 inbox (D505). Gated by property opes.api.v1.enabled and per-tenant flag api.clinician_inbox (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/clinician-inbox-tasks")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicianInboxTasksController {
    public static final String FLAG = "api.clinician_inbox";

    public record CreateBody(String patientId, String taskType, String priority, String assignedClinician, String taskCode, String summaryEn, String summaryFr) {}
    public record TaskView(String id, String facilityId, String taskCode, String taskType, String priority, String patientId, String assignedClinician, String summaryEn, String summaryFr,
                           String status, String signedBy, String signedAt, String createdBy, String createdAt, String updatedAt, long version) {}
    public record TaskPage(List<TaskView> items, String nextCursor) {}
    public record SummaryView(List<InboxRepository.Count> counts) {}

    private final InboxService service;
    private final TenantFeatureFlags flags;

    public ClinicianInboxTasksController(InboxService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    private static <E> E parse(String v, Function<String, E> f, String what) {
        if (v == null) return null;
        try { return f.apply(v); } catch (IllegalArgumentException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }

    private static String s(Object o) { return o == null ? null : o.toString(); }

    static TaskView view(InboxTask t) {
        return new TaskView(t.id(), t.facilityId(), t.taskCode(), t.taskType().db(), t.priority().db(), t.patientId(), t.assignedClinician(), t.summaryEn(), t.summaryFr(), t.status().db(),
                t.signedBy(), s(t.signedAt()), t.createdBy(), s(t.createdAt()), s(t.updatedAt()), t.version());
    }

    @GetMapping
    public TaskPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String assignedClinician, @RequestParam(required = false) String status,
                         @RequestParam(required = false) String taskType, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate();
        var f = new InboxRepository.Filter(patientId, assignedClinician, parse(status, Status::fromDb, "status"), parse(taskType, TaskType::fromDb, "taskType"));
        var p = service.list(ctx, f, cursor, limit);
        return new TaskPage(p.items().stream().map(ClinicianInboxTasksController::view).toList(), p.nextCursor());
    }

    @GetMapping("/summary")
    public SummaryView summary() { return new SummaryView(service.counts(gate())); }

    @GetMapping("/{id}")
    public TaskView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskView create(@RequestBody(required = false) CreateBody in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate();
        service.authorizeCreate(ctx);
        if (key == null || key.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        InboxService.CreateInput ci = in == null ? null : new InboxService.CreateInput(in.patientId(), parse(in.taskType(), TaskType::fromDb, "taskType"),
                parse(in.priority(), Priority::fromDb, "priority"), in.assignedClinician(), in.taskCode(), in.summaryEn(), in.summaryFr());
        return view(service.create(ctx, ci, key));
    }

    @PostMapping("/{id}/sign")
    public TaskView sign(@PathVariable String id, @RequestHeader("If-Match") long ifMatch) { return view(service.sign(gate(), id, ifMatch)); }
}
