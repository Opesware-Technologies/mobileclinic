package com.opeshealth.platform.application.identity;

import java.util.Map;

/**
 * What a {@link TokenVerifier} proved about a bearer token: who issued it and for which subject. {@code claims} are the verified
 * payload claims, kept only for mappers that are allowed to read them (signed-claim mode); the membership mapper ignores them
 * except to detect a conflicting tenant claim.
 */
public record ExternalIdentity(String issuer, String subject, boolean secondFactor, Map<String, Object> claims) {
    public ExternalIdentity {
        if (issuer == null || issuer.isBlank()) throw new IllegalArgumentException("issuer is required");
        if (subject == null || subject.isBlank()) throw new IllegalArgumentException("subject is required");
        claims = claims == null ? Map.of() : Map.copyOf(claims);
    }
}
