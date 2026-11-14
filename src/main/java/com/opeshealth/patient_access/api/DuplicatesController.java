package com.opeshealth.patient_access.api;

import com.opeshealth.patient_access.application.DuplicateRepository.Candidate;
import com.opeshealth.patient_access.application.DuplicateRepository.Request;
import com.opeshealth.patient_access.application.DuplicateRepository.Side;
import com.opeshealth.patient_access.application.DuplicateService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Duplicate detection (read only) and merge-request records. Gated by api.patient_access (default OFF => 404). No endpoint merges or moves
 * patient data; the decision endpoint only records a reviewer's decision (admin, never the requester).
 */
@RestController
@RequestMapping("/api/v1/patient-access")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class DuplicatesController extends PatientAccessApi {
    public record SideView(String patientId, String facilityId, String clinicNumber, String fullName) {}
    public record DuplicateCandidate(SideView a, SideView b, List<String> matchedFields) {}
    public record DuplicateCandidatePage(List<DuplicateCandidate> items, String nextCursor) {}
    public record MergeRequestInput(String patientIdA, String patientIdB, String reason) {}
    public record MergeDecisionInput(String decision, String note) {}
    public record MergeRequestView(String id, String facilityId, SideView a, SideView b, List<String> matchedFields, String reason, String requestedBy,
                                   String requestedAt, String status, String decidedBy, String decidedAt, String decisionNote) {}
    public record MergeRequestPage(List<MergeRequestView> items, String nextCursor) {}

    private final DuplicateService service;

    public DuplicatesController(DuplicateService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static SideView view(Side s) { return new SideView(s.id(), s.facilityId(), s.clinicNumber(), s.fullName()); }

    private static MergeRequestView view(Request r) {
        return new MergeRequestView(r.id(), r.facilityId(), view(r.a()), view(r.b()), r.matchedFields(), r.reason(), r.requestedBy(), r.requestedAt().toString(),
                r.status(), r.decidedBy(), r.decidedAt() == null ? null : r.decidedAt().toString(), r.decisionNote());
    }

    @GetMapping("/duplicate-candidates")
    public DuplicateCandidatePage candidates(@RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.candidates(gate(), cursor, bounded(limit));
        return new DuplicateCandidatePage(page.items().stream().map((Candidate c) -> new DuplicateCandidate(view(c.a()), view(c.b()), c.matchedFields())).toList(), page.nextCursor());
    }

    @PostMapping("/merge-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public MergeRequestView request(@RequestBody MergeRequestInput in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return view(service.requestMerge(gate(), in.patientIdA(), in.patientIdB(), in.reason(), key));
    }

    @GetMapping("/merge-requests")
    public MergeRequestPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        int l = bounded(limit);
        var rows = service.list(gate(), status, cursor, l);
        return new MergeRequestPage(rows.stream().map(DuplicatesController::view).toList(), rows.size() == l ? rows.get(rows.size() - 1).id() : null);
    }

    @GetMapping("/merge-requests/{id}")
    public MergeRequestView get(@PathVariable String id) {
        return view(service.get(gate(), id));
    }

    /** Admin only; never the requester. Records the decision only: nothing is merged. */
    @PostMapping("/merge-requests/{id}/decision")
    public MergeRequestView decide(@PathVariable String id, @RequestBody MergeDecisionInput in) {
        boolean approve = "approved".equals(in.decision());
        if (!approve && !"rejected".equals(in.decision())) {
            throw new com.opeshealth.patient_access.application.PatientAccessException(
                    com.opeshealth.patient_access.application.PatientAccessException.Kind.INVALID, "decision must be 'approved' or 'rejected'");
        }
        return view(service.decide(gate(), id, approve, in.note()));
    }
}
