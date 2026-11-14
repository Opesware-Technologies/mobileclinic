package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.RemoteConsultService;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import java.util.function.Function;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RemoteConsultsController extends OutpatientApi {
    public record RemoteConsultRequest(String patientId, String requestingClinician, String consultantName, String priority, String consultationType, String reason, String meetingUrl) {}
    public record ConsultStatusRequest(String status, String notes, Integer durationMinutes) {}
    public record EscalateRequest(String consultantName, String meetingUrl) {}
    public record RemoteConsultView(String id, String facilityId, String patientId, String patientName, String clinicNumber, String requestingClinician, String consultantName, String priority,
                                    String status, String reason, String meetingUrl, String consultationType, Integer durationMinutes, String consultationNotes, String followUpId, String requestedAt,
                                    String completedAt, long version) {}
    public record RemoteConsultPage(List<RemoteConsultView> items, String nextCursor) {}
    public record EscalationView(RemoteConsultView consult, OutpatientDtos.FollowUpView followUp) {}

    private final RemoteConsultService service;

    public RemoteConsultsController(RemoteConsultService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static <E> E parse(String s, Function<String, E> f, String what) {
        try {
            return s == null ? null : f.apply(s);
        } catch (IllegalArgumentException e) {
            throw new OutpatientException(Kind.INVALID, "invalid " + what);
        }
    }

    static RemoteConsultView view(RemoteConsult c) {
        return new RemoteConsultView(c.id(), c.facilityId(), c.patientId(), c.patientName(), c.clinicNumber(), c.requestingClinician(), c.consultantName(), c.priority().db(), c.status().db(), c.reason(),
                c.meetingUrl(), c.consultationType() == null ? null : c.consultationType().db(), c.durationMinutes(), c.consultationNotes(), c.followUpId(), c.requestedAt().toString(),
                c.completedAt() == null ? null : c.completedAt().toString(), c.version());
    }

    /** The clinician inbox is the queue: status=queued (priority is returned; the TypeScript defines no routing or ordering by priority). */
    @GetMapping("/remote-consults")
    public RemoteConsultPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor,
                                  @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), parse(status, RemoteConsult.Status::fromDb, "status"), patientId, cursor, bounded(limit));
        return new RemoteConsultPage(page.items().stream().map(RemoteConsultsController::view).toList(), page.nextCursor());
    }

    @GetMapping("/remote-consults/{id}")
    public RemoteConsultView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/remote-consults")
    @ResponseStatus(HttpStatus.CREATED)
    public RemoteConsultView create(@RequestBody RemoteConsultRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.create(ctx, new RemoteConsultService.CreateInput(in.patientId(), in.requestingClinician(), in.consultantName(), parse(in.priority(), RemoteConsult.Priority::fromDb, "priority"),
                parse(in.consultationType(), RemoteConsult.Type::fromDb, "consultationType"), in.reason(), in.meetingUrl()), requireKey(key)));
    }

    /** Any status can follow any other (as in the TypeScript app). */
    @PostMapping("/remote-consults/{id}/status")
    public RemoteConsultView updateStatus(@PathVariable String id, @RequestBody ConsultStatusRequest in) {
        var ctx = gate();
        return view(service.updateStatus(ctx, id, parse(in.status(), RemoteConsult.Status::fromDb, "status"), in.notes(), in.durationMinutes()));
    }

    @PostMapping("/follow-ups/{id}/escalate-to-consult")
    @ResponseStatus(HttpStatus.CREATED)
    public EscalationView escalate(@PathVariable String id, @RequestBody EscalateRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        var r = service.escalateFollowUp(ctx, id, in.consultantName(), in.meetingUrl(), requireKey(key));
        return new EscalationView(view(r.consult()), OutpatientDtos.view(r.followUp()));
    }
}
