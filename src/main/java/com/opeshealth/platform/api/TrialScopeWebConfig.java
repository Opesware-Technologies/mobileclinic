package com.opeshealth.platform.api;

import com.opeshealth.platform.application.ClinicalGates;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the W4 trial-scope gate on every API route; with no gate store wired everything gated is OFF (fail closed). */
@Configuration
public class TrialScopeWebConfig implements WebMvcConfigurer {
    private final ObjectProvider<ClinicalGates> gates;

    public TrialScopeWebConfig(ObjectProvider<ClinicalGates> gates) { this.gates = gates; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new TrialScopeGateInterceptor(gates.getIfAvailable(() -> ClinicalGates.ALL_OFF))).addPathPatterns("/api/**");
    }
}
