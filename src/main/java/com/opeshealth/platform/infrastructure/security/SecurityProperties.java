package com.opeshealth.platform.infrastructure.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * mode: disabled (legacy, permit-all; default until cut-over) | keycloak | firebase.
 * firebase (D230): the backend verifies Firebase Auth ID tokens itself (issuer and audience pinned to {@code firebaseProjectId}) and maps the
 * server-set custom claims tenant_id / allowed_facility_ids / roles. See docs/IDENTITY_BRIDGE_DECISION.md.
 */
@ConfigurationProperties("opes.security")
public record SecurityProperties(String mode, boolean headerAuthEnabled, String stepUpSecret, String environment, String firebaseProjectId, String firebaseJwksUri) {
    public static final String FIREBASE_JWKS = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

    @ConstructorBinding
    public SecurityProperties {
        mode = mode == null || mode.isBlank() ? "disabled" : mode;
        environment = environment == null || environment.isBlank() ? "production" : environment;
        firebaseJwksUri = firebaseJwksUri == null || firebaseJwksUri.isBlank() ? FIREBASE_JWKS : firebaseJwksUri;
    }

    public SecurityProperties(String mode, boolean headerAuthEnabled, String stepUpSecret, String environment) {
        this(mode, headerAuthEnabled, stepUpSecret, environment, null, null);
    }

    public boolean keycloak() { return "keycloak".equals(mode); }

    public boolean firebase() { return "firebase".equals(mode); }

    /** Any mode that authenticates with a verified bearer JWT (everything except the legacy permit-all mode). */
    public boolean jwt() { return keycloak() || firebase(); }
}
