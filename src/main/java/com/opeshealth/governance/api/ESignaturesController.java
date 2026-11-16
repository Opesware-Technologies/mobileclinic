package com.opeshealth.governance.api;

import com.opeshealth.governance.application.ESignatureService;
import com.opeshealth.governance.domain.Signatures.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Electronic signatures (module 4). Flag api.e_signature (default OFF => 404); the role check runs before the body is validated. Records are append-only; there is no update or delete. */
@RestController
@RequestMapping("/api/v1/governance/e-signatures")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ESignaturesController extends TypedModuleApi {
    public record SignRequest(String documentType, String documentRef, String documentHash, String intentText, Boolean consentElectronic) {}
    public record SignatureView(String id, long sequence, String documentType, String documentRef, String documentHash, String signerId, String signerRoles, String intentText, String signatureLevel, String signedAt, String prevHash, String recordHash) {}
    public record SignaturePage(List<SignatureView> items, String nextCursor) {}
    public record VerificationView(String id, boolean valid, boolean chainLinked, boolean documentMatches, String reason) {}
    public record ChainView(boolean intact, long checked, String firstBrokenId, String headHash) {}

    private final ESignatureService service;

    public ESignaturesController(ESignatureService service, TenantFeatureFlags flags) { super(flags, "api.e_signature"); this.service = service; }

    static SignatureView view(ESignature s) {
        return new SignatureView(s.id(), s.seq(), s.documentType(), s.documentRef(), s.documentHash(), s.signerId(), s.signerRoles(), s.intentText(), s.signatureLevel(), s.signedAt().toString(), s.prevHash(), s.recordHash());
    }

    @GetMapping
    public SignaturePage list(@RequestParam(required = false) String documentRef, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        int n = Math.max(1, Math.min(limit, 200));
        var items = service.list(gate(), documentRef, cursor(cursor), n);
        return new SignaturePage(items.stream().map(ESignaturesController::view).toList(), items.size() == n ? String.valueOf(items.get(items.size() - 1).seq()) : null);
    }

    @GetMapping("/{id}")
    public SignatureView get(@PathVariable String id) { return view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SignatureView sign(@RequestBody SignRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return view(service.sign(ctx, in.documentType(), in.documentRef(), in.documentHash(), in.intentText(), Boolean.TRUE.equals(in.consentElectronic()), key));
    }

    @GetMapping("/{id}/verification")
    public VerificationView verify(@PathVariable String id, @RequestParam(required = false) String documentHash) {
        var v = service.verify(gate(), id, documentHash);
        return new VerificationView(v.id(), v.valid(), v.chainLinked(), v.documentMatches(), v.reason());
    }

    @GetMapping("/chain-verification")
    public ChainView chain() {
        var v = service.verifyChain(gate());
        return new ChainView(v.intact(), v.checked(), v.firstBrokenId(), v.headHash());
    }
}
