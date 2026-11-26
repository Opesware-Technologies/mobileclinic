package com.opeshealth.outpatient_clinical.api;

import static com.opeshealth.outpatient_clinical.api.W3Body.*;

import com.opeshealth.outpatient_clinical.api.OutpatientDtos.FollowUpView;
import com.opeshealth.outpatient_clinical.api.OutpatientDtos.TriageOutcomeView;
import com.opeshealth.outpatient_clinical.api.OutpatientDtos.TriageRequest;
import com.opeshealth.outpatient_clinical.application.ConsultationControlsService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.application.W3OutpatientRepository.Access;
import com.opeshealth.outpatient_clinical.application.W3OutpatientRepository.Addendum;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consultation record controls (D1069-D1074; flag api.outpatient_clinical, gate consultation_record_controls default OFF => 403 FEATURE_NOT_ENABLED): addenda on signed notes, the note's
 * signature, the access log, and the nursing routes (triage and follow-up status for a nurse). Role first, then the gate, then the body (raw text).
 */
@RestController
@RequestMapping("/api/v1/outpatient-clinical")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ConsultationControlsController extends OutpatientApi {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record AddendumView(String id, String encounterId, int seq, String kind, String reason, String text, String correctsField, String author, String authorRole, String createdAt) {}
    public record AddendumList(List<AddendumView> items) {}
    public record SignatureView(String encounterId, String signedBy, String signerRole, String signedAt) {}
    public record AccessView(String id, String occurredAt, String actor, String actorRoles, String facilityId, String patientId, String recordType, String recordId, String action) {}
    public record AccessPageView(List<AccessView> items, String nextCursor) {}

    private final ConsultationControlsService service;
    private final TriageService triage;
    private final FollowUpService followUps;

    public ConsultationControlsController(ConsultationControlsService service, TriageService triage, FollowUpService followUps, TenantFeatureFlags flags) {
        super(flags);
        this.service = service; this.triage = triage; this.followUps = followUps;
    }

    @PostMapping("/encounters/{id}/addenda")
    @ResponseStatus(HttpStatus.CREATED)
    public AddendumView addendum(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx, ConsultationControlsService.ADDENDUM_ROLES);
        JsonNode b = body(raw);
        return view(service.addAddendum(ctx, id, text(b, "kind"), text(b, "reason"), text(b, "text"), text(b, "correctsField"), key));
    }

    @GetMapping("/encounters/{id}/addenda")
    public AddendumList addenda(@PathVariable String id) { return new AddendumList(service.addenda(gate(), id).stream().map(ConsultationControlsController::view).toList()); }

    @GetMapping("/encounters/{id}/signature")
    public SignatureView signature(@PathVariable String id) {
        var s = service.signature(gate(), id);
        return new SignatureView(s.encounterId(), s.signedBy(), s.signerRole(), s.signedAt().toString());
    }

    @GetMapping("/record-access-log")
    public AccessPageView accessLog(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.accessLog(gate(), patientId, cursor, bounded(limit));
        return new AccessPageView(page.items().stream().map(ConsultationControlsController::view).toList(), page.nextCursor());
    }

    /** Triage by a nurse (or a clinician): the same checks and effects as POST /preconsults, for the nursing role (D1072). Works with the consultation_record_controls gate OFF (nurse audit). */
    @PostMapping("/nursing/preconsults")
    @ResponseStatus(HttpStatus.CREATED)
    public TriageOutcomeView nursingTriage(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireNursingTriage(ctx);   // nurse audit: role first; the W3 gate is not required here (TriageService.record still requires the triage_scoring clinical gate)
        TriageRequest in;
        try { in = JSON.readValue(body(raw).toString(), TriageRequest.class); } catch (OutpatientException e) { throw e; } catch (RuntimeException e) { throw new OutpatientException(Kind.INVALID, "malformed request"); }
        return OutpatientDtos.view(triage.record(ctx, OutpatientDtos.triage(in), requireKey(key), ConsultationControlsService.NURSING_ROLES));
    }

    /** Nursing follow-up: a nurse (or a clinician) updates the status of a follow-up (D1072). */
    @PostMapping("/nursing/follow-ups/{id}/status")
    public FollowUpView nursingFollowUp(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWriter(ctx, ConsultationControlsService.NURSING_ROLES);
        JsonNode b = body(raw);
        String st = text(b, "status");
        FollowUp.Status status;
        try { status = st == null ? null : FollowUp.Status.fromDb(st); } catch (IllegalArgumentException e) { throw new OutpatientException(Kind.INVALID, "invalid status"); }
        return OutpatientDtos.view(followUps.updateStatus(ctx, id, status, text(b, "note"), ConsultationControlsService.NURSING_ROLES));
    }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }
    private static AddendumView view(Addendum a) { return new AddendumView(a.id(), a.encounterId(), a.seq(), a.kind(), a.reason(), a.body(), a.correctsField(), a.author(), a.authorRole(), s(a.createdAt())); }
    private static AccessView view(Access a) { return new AccessView(a.id(), s(a.occurredAt()), a.actor(), a.actorRoles(), a.facilityId(), a.patientId(), a.recordType(), a.recordId(), a.action()); }
}
