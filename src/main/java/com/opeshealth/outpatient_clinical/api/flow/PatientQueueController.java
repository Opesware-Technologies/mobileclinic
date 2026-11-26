package com.opeshealth.outpatient_clinical.api.flow;

import static com.opeshealth.outpatient_clinical.api.flow.FlowGate.*;

import com.opeshealth.outpatient_clinical.application.flow.*;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Scope;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ServicePoint;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 3 Queue & Patient Flow (D1306-D1309). Flag api.outpatient_clinical (default OFF => 404); role check before the body. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/patient-queue")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PatientQueueController {
    public record TransitionBody(String action, String servicePointCode, String reason, String assignedClinicianId) {}
    public record SettingBody(String value, String decisionReference) {}
    public record TicketPage(List<QueueService.TicketView> items, String nextCursor) {}
    public record SummaryView(List<QueueRepository.Count> counts) {}

    private final QueueService service;
    private final FlowSettingsService settings;
    private final TenantFeatureFlags flags;

    public PatientQueueController(QueueService service, FlowSettingsService settings, TenantFeatureFlags flags) { this.service = service; this.settings = settings; this.flags = flags; }

    @GetMapping("/settings") public List<FlowSettingsService.Item> settings() { return settings.list(gate(flags), Scope.QUEUE, java.util.Set.of("admin", "clinician", "triage_nurse")); }

    @PutMapping("/settings/{key}")
    public FlowSettingsService.Item putSetting(@PathVariable String key, @RequestBody(required = false) SettingBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags);
        settings.authorizeConfig(ctx);
        return settings.put(ctx, Scope.QUEUE, parse(key, Key::fromDb, "setting key"), b == null ? null : b.value(), b == null ? null : b.decisionReference(), ifMatch);
    }

    @GetMapping("/service-points") public List<ServicePoint> servicePoints() { return service.servicePoints(gate(flags)); }

    @PostMapping("/service-points") @ResponseStatus(HttpStatus.CREATED)
    public ServicePoint createPoint(@RequestBody(required = false) QueueService.ServicePointInput b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); settings.authorizeConfig(ctx); return service.createServicePoint(ctx, b, key);
    }

    @PutMapping("/service-points/{code}")
    public ServicePoint updatePoint(@PathVariable String code, @RequestBody(required = false) QueueService.ServicePointInput b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); settings.authorizeConfig(ctx); return service.updateServicePoint(ctx, code, b, ifMatch);
    }

    @PostMapping("/tickets") @ResponseStatus(HttpStatus.CREATED)
    public QueueService.TicketView checkIn(@RequestBody(required = false) QueueService.CheckInInput b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx); return service.checkIn(ctx, b, key);
    }

    @GetMapping("/tickets")
    public TicketPage list(@RequestParam(required = false) String facilityId, @RequestParam(required = false) String servicePointCode, @RequestParam(required = false) String status,
                           @RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        TenantContext ctx = gate(flags);
        String[] next = new String[1];
        var items = service.list(ctx, new QueueRepository.Filter(facilityId, servicePointCode, parse(status, QueueTicket.Status::fromDb, "status"), patientId), cursor, limit, next);
        return new TicketPage(items, next[0]);
    }

    @GetMapping("/tickets/summary") public SummaryView summary() { return new SummaryView(service.counts(gate(flags))); }

    @GetMapping("/tickets/{id}") public QueueService.TicketView get(@PathVariable String id) { return service.get(gate(flags), id); }

    @PostMapping("/tickets/{id}/transitions")
    public QueueService.TicketView transition(@PathVariable String id, @RequestBody(required = false) TransitionBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeOperate(ctx);
        return service.transition(ctx, id, b == null ? null : parse(b.action(), QueueTicket.Action::fromDb, "action"), b == null ? null : b.servicePointCode(), b == null ? null : b.reason(), b == null ? null : b.assignedClinicianId(), ifMatch);
    }

    /** Waiting-room display feed: token labels only, no patient data. */
    @GetMapping("/board") public List<QueueService.BoardRow> board(@RequestParam String facilityId, @RequestParam(required = false) String servicePointCode) { return service.board(gate(flags), facilityId, servicePointCode); }
}
