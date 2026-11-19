package com.opeshealth.governance.api;

import com.opeshealth.governance.application.GeneratedDocumentService;
import com.opeshealth.governance.application.GovernanceException;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.GeneratedDocuments.Document;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Generated clinical documents (D593; flag api.governance, default OFF => 404): save, list, get, void (the TypeScript delete, kept for retention). */
@RestController
@RequestMapping("/api/v1/governance/generated-documents")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class GeneratedDocumentsController extends GovernanceApi {
    /** Public verification page encoded in the printed QR code. */
    public static final String VERIFY_BASE = "https://medicabria.com/verify/";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final GeneratedDocumentService service;

    public GeneratedDocumentsController(GeneratedDocumentService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    public record SaveRequest(String templateType, String title, String patientId, String nationalHealthId, String facilityName, String clinicianName, String minSanteId,
                              String issuedDate, JsonNode contentData, String facilityId) {}

    public record VoidRequest(String reason, Long expectedVersion) {}

    public record View(String id, String facilityId, String templateType, String title, String patientId, String patientName, String nationalHealthId, String facilityName,
                       String clinicianName, String minSanteId, String issuedDate, JsonNode contentData, String verificationCode, String createdAt, String createdBy,
                       String voidedAt, String voidedBy, String voidReason, long version, String contentSha256, String verificationUrl) {}

    public record Page(List<View> items, String nextCursor) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public View save(@RequestBody SaveRequest r, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        return view(service.save(ctx, r == null ? null : new GeneratedDocumentService.SaveInput(r.templateType(), r.title(), r.patientId(), r.nationalHealthId(), r.facilityName(),
                r.clinicianName(), r.minSanteId(), r.issuedDate(), r.contentData(), r.facilityId()), key));
    }

    @GetMapping
    public Page list(@RequestParam(required = false) String patientId, @RequestParam(defaultValue = "false") boolean includeVoided, @RequestParam(required = false) String cursor,
                     @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(gate(), patientId, includeVoided, cursor, bounded(limit));
        return new Page(p.items().stream().map(GeneratedDocumentsController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public View get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping("/{id}/void")
    public View voidDocument(@PathVariable String id, @RequestBody VoidRequest r) {
        var ctx = gate();
        return view(service.voidDocument(ctx, id, r == null ? null : r.reason(), r == null ? null : r.expectedVersion()));
    }

    static View view(Document d) {
        JsonNode content;
        try { content = JSON.readTree(d.contentData()); } catch (RuntimeException e) { throw new GovernanceException(Kind.INVALID, "stored contentData is not JSON"); }
        return new View(d.id(), d.facilityId(), d.templateType(), d.title(), d.patientId(), d.patientName(), d.nationalHealthId(), d.facilityName(), d.clinicianName(),
                d.minSanteId(), d.issuedDate(), content, d.verificationCode(), d.createdAt().toString(), d.createdBy(), d.voidedAt() == null ? null : d.voidedAt().toString(),
                d.voidedBy(), d.voidReason(), d.version(), d.contentSha256(), VERIFY_BASE + d.verificationCode());
    }
}
