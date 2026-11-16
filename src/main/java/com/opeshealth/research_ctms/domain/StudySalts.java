package com.opeshealth.research_ctms.domain;

/**
 * Study-protocol salt derivation and rotation (parity with offlineSqlEngine.getStudyProtocolSalt / rotateStudySalt, D1611). Differences from the TypeScript (defects there): the KMS master key is
 * supplied by configuration (the TypeScript hard-codes 'OPES-STUDY-KMS-MASTER'); entropy comes from SecureRandom through the caller, never Math.random; rotation is strictly version+1.
 */
public final class StudySalts {
    private StudySalts() {}

    public static final String DEFAULT_PROTOCOL = "IRB-2026-MINSANTE-084";

    public record Salt(String protocolId, String salt, int keyVersion) {}

    public static String cleanProtocol(String protocolId) {
        String c = protocolId == null ? "" : protocolId.trim();
        return c.isEmpty() ? DEFAULT_PROTOCOL : c;
    }

    private static String first24(String hex) { return hex.substring(0, 24); }

    public static Salt initial(String protocolId, String masterKey) {
        String id = cleanProtocol(protocolId);
        return new Salt(id, "OPES-HMAC-" + id + "-V1-" + first24(StudyPseudonymizer.hmacHexUpper(masterKey, id + "::V1")), 1);
    }

    /** entropyHex is 16 random bytes in lowercase hex, produced by the caller from SecureRandom. */
    public static Salt rotate(Salt current, String entropyHex) {
        if (entropyHex == null || entropyHex.length() < 32) throw new IllegalArgumentException("at least 128 bits of entropy are required");
        int next = current.keyVersion() + 1;
        return new Salt(current.protocolId(), "OPES-HMAC-" + current.protocolId() + "-V" + next + "-" + first24(StudyPseudonymizer.hmacHexUpper(current.salt(), entropyHex)), next);
    }
}
