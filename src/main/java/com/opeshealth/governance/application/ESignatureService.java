package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.Signatures.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Electronic signature (module 4). Standards: US ESIGN Act 15 U.S.C. 7001 (intent, consent, association with the record, attribution) and UETA s.2(8), s.5, s.9;
 * eIDAS Regulation (EU) 910/2014 Art.3(10) simple and Art.26 advanced (advanced only when the session was MFA-verified; qualified is never claimed); SHA-256 per FIPS 180-4.
 * The signer is ALWAYS the authenticated actor (never a client-supplied identity). Roles: sign and read = admin|clinician.
 */
public class ESignatureService {
    public static final Set<String> ROLES = Set.of("admin", "clinician");
    private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final SignatureRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public ESignatureService(TenantScopedTransactions tx, SignatureRepository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public ESignatureService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public ESignature sign(TenantContext ctx, String documentType, String documentRef, String documentHash, String intentText, boolean consentElectronic, String key) {
        requireRole(ctx);
        if (blank(documentType) || documentType.length() > 60) throw new GovernanceException(Kind.INVALID, "documentType is required (max 60)");
        if (blank(documentRef) || documentRef.length() > 200) throw new GovernanceException(Kind.INVALID, "documentRef is required (max 200)");
        if (documentHash == null || !SHA256.matcher(documentHash.toLowerCase()).matches()) throw new GovernanceException(Kind.INVALID, "documentHash must be a lowercase SHA-256 hex digest (64 chars)");
        if (blank(intentText) || intentText.trim().length() < 10 || intentText.length() > 500) throw new GovernanceException(Kind.INVALID, "intentText states what the signer intends to sign (10-500 chars)");
        if (!consentElectronic) throw new GovernanceException(Kind.INVALID, "consent to sign electronically is required (ESIGN s.101(c), UETA s.5)");
        final String docHash = documentHash.toLowerCase();
        return tx.execute(ctx, () -> {
            String reqHash = null;
            if (key != null && idempotency != null) {
                reqHash = IdempotencyKeys.sha256("esign|" + documentType + "|" + documentRef + "|" + docHash + "|" + intentText + "|" + ctx.actorId());
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(reqHash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                }
            }
            String prev = repo.lockAndHead(ctx.tenantId());
            String id = UUID.randomUUID().toString();
            Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            String roles = String.join(",", new TreeSet<>(ctx.roles()));
            if (roles.length() > 300) roles = roles.substring(0, 300);
            String level = ctx.mfaVerified() ? "advanced" : "simple";
            String rh = hash(prev, id, documentType.trim(), documentRef.trim(), docHash, ctx.actorId(), roles, intentText.trim(), level, at);
            ESignature s = new ESignature(0, id, documentType.trim(), documentRef.trim(), docHash, ctx.actorId(), roles, intentText.trim(), level, at, prev, rh);
            repo.insert(ctx.tenantId(), s);
            audit.record(ctx, null, "GENERATE_DOCUMENT", id, "Electronic signature " + id + " on " + documentType.trim() + " " + documentRef.trim() + " (" + level + ")");
            if (reqHash != null) idempotency.remember(ctx.tenantId(), key, reqHash, id);
            return repo.find(ctx.tenantId(), id).orElseThrow();
        });
    }

    public ESignature get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.find(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "signature not found")));
    }

    public List<ESignature> list(TenantContext ctx, String documentRef, Long beforeSeq, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), documentRef, beforeSeq, Math.max(1, Math.min(limit, 200))));
    }

    /** Recomputes the record hash, checks the link to the previous record and (optionally) that the presented document still has the signed hash. */
    public Verification verify(TenantContext ctx, String id, String presentedDocumentHash) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            ESignature s = repo.find(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "signature not found"));
            boolean self = hash(s.prevHash(), s.id(), s.documentType(), s.documentRef(), s.documentHash(), s.signerId(), s.signerRoles(), s.intentText(), s.signatureLevel(), s.signedAt()).equals(s.recordHash());
            String expectedPrev = repo.previous(ctx.tenantId(), s.seq()).map(ESignature::recordHash).orElse(Signatures_GENESIS);
            boolean linked = expectedPrev.equals(s.prevHash());
            boolean docOk = presentedDocumentHash == null || presentedDocumentHash.toLowerCase().equals(s.documentHash());
            String reason = !self ? "record hash mismatch (record altered)" : !linked ? "chain link broken" : !docOk ? "document differs from the signed document" : null;
            return new Verification(id, self && linked && docOk, linked, docOk, reason);
        });
    }

    public ChainVerification verifyChain(TenantContext ctx) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            String prev = Signatures_GENESIS;
            long n = 0;
            for (ESignature s : repo.all(ctx.tenantId())) {
                String h = hash(s.prevHash(), s.id(), s.documentType(), s.documentRef(), s.documentHash(), s.signerId(), s.signerRoles(), s.intentText(), s.signatureLevel(), s.signedAt());
                if (!s.prevHash().equals(prev) || !h.equals(s.recordHash())) return new ChainVerification(false, n, s.id(), prev);
                prev = s.recordHash();
                n++;
            }
            return new ChainVerification(true, n, null, prev);
        });
    }

    private static final String Signatures_GENESIS = com.opeshealth.governance.domain.Signatures.GENESIS;

    /** Canonical form: each field length-prefixed so no field can bleed into the next. */
    public static String hash(String prev, String id, String type, String ref, String docHash, String signer, String roles, String intent, String level, Instant at) {
        StringBuilder b = new StringBuilder();
        for (String f : new String[] {prev, id, type, ref, docHash, signer, roles, intent, level, String.valueOf(at.getEpochSecond()) + "." + at.getNano()}) b.append(f.length()).append(':').append(f).append('|');
        return IdempotencyKeys.sha256(b.toString());
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
