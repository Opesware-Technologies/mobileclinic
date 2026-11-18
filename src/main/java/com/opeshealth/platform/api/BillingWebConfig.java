package com.opeshealth.platform.api;

import com.opeshealth.platform.application.BillingStandingService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class BillingWebConfig implements WebMvcConfigurer {
    private final ObjectProvider<BillingStandingService> standing;

    public BillingWebConfig(ObjectProvider<BillingStandingService> standing) { this.standing = standing; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        BillingStandingService s = standing.getIfAvailable();
        if (s != null) registry.addInterceptor(new BillingReadOnlyInterceptor(s)).addPathPatterns("/api/**");
    }
}
