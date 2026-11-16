package com.opeshealth.patient_access.domain;

import java.time.Instant;
import java.util.Set;

/** Integration gateway node: endpoint METADATA only. {@code secretRef} is the NAME of a secret held elsewhere, never a value. The server never calls the endpoint. */
public record GatewayNode(String id, String name, String kind, String endpointUrl, String secretRef, boolean enabled, long version, Instant updatedAt) {
    public static final Set<String> KINDS = Set.of("mpi", "fhir", "hl7v2", "other");
    public static final Set<String> OUTCOMES = Set.of("passed", "failed", "skipped");

    /** @return an error message, or null when valid. */
    public static String validate(String name, String kind, String endpointUrl, String secretRef) {
        if (name == null || name.isBlank() || name.length() > 120) return "name is required (max 120)";
        if (kind == null || !KINDS.contains(kind)) return "kind must be one of mpi, fhir, hl7v2, other";
        if (endpointUrl == null || endpointUrl.length() > 500 || !endpointUrl.startsWith("https://")) return "endpointUrl must be https (max 500)";
        if (endpointUrl.matches("(?s)https://[^/?#]*@.*") || endpointUrl.toLowerCase().matches("(?s).*[?&](token|key|secret|password|apikey|api_key)=.*"))
            return "endpointUrl must not embed credentials";
        if (secretRef != null && !secretRef.matches("[A-Za-z0-9_.:/-]{1,120}")) return "secretRef must be a reference name, not a secret value";
        return null;
    }
}
