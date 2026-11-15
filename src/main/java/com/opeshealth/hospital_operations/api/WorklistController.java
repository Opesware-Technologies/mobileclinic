package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.api.WorkflowDtos.*;
import com.opeshealth.hospital_operations.application.WorkflowService;
import com.opeshealth.hospital_operations.domain.Workflow.AdminKind;
import com.opeshealth.hospital_operations.domain.Workflow.Queue;
import com.opeshealth.hospital_operations.domain.Workflow.Status;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Role worklists of the clinic workflow (D370): queues/{triage|doctor|pharmacy|lab|imaging|admission|cashier} (cursor paginated, facility scoped, oldest first), and the actions on them.
 * Gated by api.hospital_operations (default OFF => 404).
 */
@RestController
@RequestMapping("/api/v1/hospital-operations")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class WorklistController extends OperationsApi {
    private final WorkflowService service;

    public WorklistController(WorkflowService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    @GetMapping("/queues/{queue}")
    public WorkItemPage queue(@PathVariable String queue, @RequestParam(required = false) String status, @RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor,
                              @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        service.requireReadRole(ctx);
        Queue q;
        try { q = Queue.fromDb(queue); } catch (IllegalArgumentException e) { throw new com.opeshealth.hospital_operations.application.OperationsException(com.opeshealth.hospital_operations.application.OperationsException.Kind.NOT_FOUND, "unknown queue"); }
        var page = service.queue(ctx, q, parse(status, Status::fromDb, "status"), patientId, cursor, bounded(limit));
        return new WorkItemPage(page.items().stream().map(WorkflowDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/worklist-items/{id}")
    public WorkItemView get(@PathVariable String id) { return WorkflowDtos.view(service.get(gate(), id)); }

    @PostMapping("/check-ins")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkItemView checkIn(@RequestBody CheckInRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return WorkflowDtos.view(service.checkIn(ctx, in.patientId(), requireKey(key)));
    }

    @PostMapping("/admission-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkItemView requestAdmission(@RequestBody AdmissionRequestRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return WorkflowDtos.view(service.requestAdmission(ctx, in.patientId(), in.provisionalDiagnosis(), in.wardCategory(), requireKey(key)));
    }

    @PostMapping("/worklist-items/{id}/complete")
    public WorkItemView complete(@PathVariable String id) { return WorkflowDtos.view(service.complete(gate(), id)); }

    /** Dispenses a pharmacy item: stock is deducted and the charge posted, in one transaction; replays change nothing. */
    @PostMapping("/worklist-items/{id}/dispense")
    public DispenseView dispense(@PathVariable String id) { return WorkflowDtos.view(service.dispense(gate(), id)); }

    /**
     * Bed check-in (D765): puts the patient of an open admission request into a bed through inpatient_acute's own admission (nothing is duplicated here) and closes the request.
     * admin|clinician. Idempotent on the Idempotency-Key.
     */
    @PostMapping("/worklist-items/{id}/bed-assignment")
    @ResponseStatus(HttpStatus.CREATED)
    public BedAssignmentView assignBed(@PathVariable String id, @RequestBody BedAssignmentRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWorkRole(ctx);
        return WorkflowDtos.view(service.assignBed(ctx, id, in.bedId(), in.wardId(), requireKey(key)));
    }

    /** Records a treatment / procedure / service / medication given; the charge is added to the open invoice at the clinic tariff. */
    @PostMapping("/administrations")
    @ResponseStatus(HttpStatus.CREATED)
    public AdministrationView administer(@RequestBody AdministrationRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWorkRole(ctx);
        var a = service.administer(ctx, new WorkflowService.AdministrationInput(in.patientId(), parse(in.kind(), AdminKind::fromDb, "kind"), in.itemRef(), in.description(), in.quantity()), requireKey(key));
        return new AdministrationView(a.id(), a.patientId(), a.kind(), a.itemRef(), a.quantity(), a.invoiceId(), a.unpriced(), a.chargeDuplicate());
    }
}
