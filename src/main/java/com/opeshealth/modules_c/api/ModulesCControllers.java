package com.opeshealth.modules_c.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.modules_c.application.ModulesCService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One thin controller per blueprint module (path + flag only); the behaviour is {@link ModulesCController}. */
public final class ModulesCControllers {
    private ModulesCControllers() {}

    @RestController @RequestMapping("/api/v1/linen-laundry") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class LinenLaundry extends ModulesCController { public LinenLaundry(ModulesCService s, TenantFeatureFlags f) { super("linen_laundry", s, f); } }

    @RestController @RequestMapping("/api/v1/housekeeping") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Housekeeping extends ModulesCController { public Housekeeping(ModulesCService s, TenantFeatureFlags f) { super("housekeeping", s, f); } }

    @RestController @RequestMapping("/api/v1/cssd") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Cssd extends ModulesCController { public Cssd(ModulesCService s, TenantFeatureFlags f) { super("cssd", s, f); } }

    @RestController @RequestMapping("/api/v1/budgeting-treasury-assets") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class BudgetingTreasuryAssets extends ModulesCController { public BudgetingTreasuryAssets(ModulesCService s, TenantFeatureFlags f) { super("budgeting_treasury_assets", s, f); } }
}
