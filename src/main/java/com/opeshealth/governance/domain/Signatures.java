package com.opeshealth.governance.domain;

import java.time.Instant;

/** Module 4 (electronic signature) and module 87 (access review) value types. */
public final class Signatures {
    private Signatures() {}

    public static final String GENESIS = "0".repeat(64);

    /** One signature record. recordHash = SHA-256 over prevHash and every signed field (canonical, pipe-separated, length-prefixed). */
    public record ESignature(long seq, String id, String documentType, String documentRef, String documentHash, String signerId, String signerRoles, String intentText,
                             String signatureLevel, Instant signedAt, String prevHash, String recordHash) {}

    public record Verification(String id, boolean valid, boolean chainLinked, boolean documentMatches, String reason) {}

    public record ChainVerification(boolean intact, long checked, String firstBrokenId, String headHash) {}

    public record AccessSubject(String subjectId, String roleKey, String roleName, Instant grantedAt, String grantedBy, java.util.List<String> permissions) {}

    public record AccessReport(Instant generatedAt, int subjectCount, int assignmentCount, String reportHash, java.util.List<AccessSubject> rows) {}

    public record Attestation(long seq, String id, String reviewerId, String decision, String comment, String reportHash, int subjectCount, int assignmentCount, Instant attestedAt) {}
}
