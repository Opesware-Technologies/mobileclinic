package com.opeshealth.research_ctms.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.FhirIngestRepository.DeadLetter;
import com.opeshealth.research_ctms.application.FhirIngestService;
import com.opeshealth.research_ctms.application.FhirIngestService.Outcome;
import com.opeshealth.research_ctms.application.ResearchException;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Module 86: FHIR R4 Bundle ingest (BR-021) with dead-letter queue and replay. Flag {@code api.interop_partners} (default OFF => 404, the module 86 flag). Role FHIR_INGEST is checked before the body, an id or a header is read.
 * A rejected bundle answers 400 with a FHIR OperationOutcome carrying the dead-letter id (as the TypeScript); the entry is kept for replay.
 */
@RestController
@RequestMapping("/api/v1/research-ctms/fhir")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FhirIngestController {
    static final String FLAG = "api.interop_partners";

    public record IngestRequest(String facilityId, String facilityRegion, Object bundle) {}
    public record ReplayRequest(Object bundle) {}
    public record IngestView(String resourceType, int ingestedCount, int skippedDuplicatesCount, List<String> recordIds) {}
    public record Issue(String severity, String code, String diagnostics) {}
    public record OperationOutcomeView(String resourceType, String deadLetterId, List<Issue> issue) {}
    public record DeadLetterView(String id, String facilityId, Instant receivedAt, String sourceActor, List<String> errors, int payloadBytes, String status, Instant resolvedAt, String resolvedBy, long version) {}
    public record DeadLetterPage(List<DeadLetterView> items, String nextCursor) {}

    private final FhirIngestService service;
    private final TenantFeatureFlags flags;

    public FhirIngestController(FhirIngestService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new ResearchException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        FhirIngestService.requireRole(ctx);   // role check BEFORE any body, id, cursor or header is read
        return ctx;
    }

    static DeadLetterView view(DeadLetter d) { return new DeadLetterView(d.id(), d.facilityId(), d.receivedAt(), d.sourceActor(), d.errors(), d.payloadBytes(), d.status(), d.resolvedAt(), d.resolvedBy(), d.version()); }

    private static ResponseEntity<?> outcome(Outcome o, HttpStatus ok) {
        if (!o.errors().isEmpty()) return ResponseEntity.badRequest().body(new OperationOutcomeView("OperationOutcome", o.deadLetterId(), o.errors().stream().map(e -> new Issue("error", "structure", e)).toList()));
        return ResponseEntity.status(ok).body(new IngestView("OperationOutcome", o.ingestedCount(), o.skippedDuplicatesCount(), o.recordIds()));
    }

    @PostMapping("/ingest")
    public ResponseEntity<?> ingest(@RequestBody IngestRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        if (in == null) throw new ResearchException(Kind.INVALID, "request body is required");
        return outcome(service.ingest(ctx, in.facilityId(), in.facilityRegion(), in.bundle(), key), HttpStatus.CREATED);
    }

    @GetMapping("/dead-letters")
    public DeadLetterPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        if (status != null && !List.of("pending_replay", "replayed", "dismissed").contains(status)) throw new ResearchException(Kind.INVALID, "invalid status");
        int n = Math.max(1, Math.min(limit, 200));
        var items = service.list(ctx, status, cursor, n + 1);
        boolean more = items.size() > n;
        var page = more ? items.subList(0, n) : items;
        return new DeadLetterPage(page.stream().map(FhirIngestController::view).toList(), more ? page.get(page.size() - 1).id() : null);
    }

    @GetMapping("/dead-letters/{id}")
    public DeadLetterView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/dead-letters/{id}/replay")
    public ResponseEntity<?> replay(@PathVariable String id, @RequestBody(required = false) ReplayRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return outcome(service.replay(ctx, id, in == null ? null : in.bundle(), key), HttpStatus.OK);
    }

    @PostMapping("/dead-letters/{id}/dismissal")
    public DeadLetterView dismiss(@PathVariable String id) { return view(service.dismiss(gate(), id)); }
}
