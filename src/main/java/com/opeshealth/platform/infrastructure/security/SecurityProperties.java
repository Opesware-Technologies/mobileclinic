package com.opeshealth.platform.infrastructure.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** mode: disabled (legacy, permit-all; default until cut-over) | keycloak. */
@ConfigurationProperties("opes.security")
public record SecurityProperties(String mode, boolean headerAuthEnabled, String stepUpSecret, String environment) {
    public SecurityProperties {
        mode = mode == null || mode.isBlank() ? "disabled" : mode;
        environment = environment == null || environment.isBlank() ? "production" : environment;
    }
    public boolean keycloak() { return "keycloak".equals(mode); }
}
