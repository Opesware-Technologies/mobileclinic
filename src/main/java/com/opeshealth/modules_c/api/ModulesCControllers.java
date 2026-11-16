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

    @RestController @RequestMapping("/api/v1/charity-donor-grants") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class CharityDonorGrants extends ModulesCController { public CharityDonorGrants(ModulesCService s, TenantFeatureFlags f) { super("charity_donor_grants", s, f); } }

    @RestController @RequestMapping("/api/v1/clinical-coding-cdi") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ClinicalCodingCdi extends ModulesCController { public ClinicalCodingCdi(ModulesCService s, TenantFeatureFlags f) { super("clinical_coding_cdi", s, f); } }

    @RestController @RequestMapping("/api/v1/contact-centre") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ContactCentre extends ModulesCController { public ContactCentre(ModulesCService s, TenantFeatureFlags f) { super("contact_centre", s, f); } }

    @RestController @RequestMapping("/api/v1/chw-mobile") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ChwMobile extends ModulesCController { public ChwMobile(ModulesCService s, TenantFeatureFlags f) { super("chw_mobile", s, f); } }

    @RestController @RequestMapping("/api/v1/immunisation-cold-chain") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ImmunisationColdChain extends ModulesCController { public ImmunisationColdChain(ModulesCService s, TenantFeatureFlags f) { super("immunisation_cold_chain", s, f); } }

    @RestController @RequestMapping("/api/v1/dermatology-wound-care") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DermatologyWoundCare extends ModulesCController { public DermatologyWoundCare(ModulesCService s, TenantFeatureFlags f) { super("dermatology_wound_care", s, f); } }

    @RestController @RequestMapping("/api/v1/sports-pain-integrative") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class SportsPainIntegrative extends ModulesCController { public SportsPainIntegrative(ModulesCService s, TenantFeatureFlags f) { super("sports_pain_integrative", s, f); } }

    @RestController @RequestMapping("/api/v1/occupational-health") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class OccupationalHealth extends ModulesCController { public OccupationalHealth(ModulesCService s, TenantFeatureFlags f) { super("occupational_health", s, f); } }

    @RestController @RequestMapping("/api/v1/fertility-ivf") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class FertilityIvf extends ModulesCController { public FertilityIvf(ModulesCService s, TenantFeatureFlags f) { super("fertility_ivf", s, f); } }

    @RestController @RequestMapping("/api/v1/forensic-medico-legal") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ForensicMedicoLegal extends ModulesCController { public ForensicMedicoLegal(ModulesCService s, TenantFeatureFlags f) { super("forensic_medico_legal", s, f); } }

    @RestController @RequestMapping("/api/v1/transplant-management") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class TransplantManagement extends ModulesCController { public TransplantManagement(ModulesCService s, TenantFeatureFlags f) { super("transplant_management", s, f); } }

    @RestController @RequestMapping("/api/v1/clinical-nutrition") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ClinicalNutrition extends ModulesCController { public ClinicalNutrition(ModulesCService s, TenantFeatureFlags f) { super("clinical_nutrition", s, f); } }

    @RestController @RequestMapping("/api/v1/home-health-palliative") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class HomeHealthPalliative extends ModulesCController { public HomeHealthPalliative(ModulesCService s, TenantFeatureFlags f) { super("home_health_palliative", s, f); } }

    @RestController @RequestMapping("/api/v1/dietary-food-services") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DietaryFoodServices extends ModulesCController { public DietaryFoodServices(ModulesCService s, TenantFeatureFlags f) { super("dietary_food_services", s, f); } }

    @RestController @RequestMapping("/api/v1/biomedical-equipment") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class BiomedicalEquipment extends ModulesCController { public BiomedicalEquipment(ModulesCService s, TenantFeatureFlags f) { super("biomedical_equipment", s, f); } }

    @RestController @RequestMapping("/api/v1/inventory-procurement") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class InventoryProcurement extends ModulesCController { public InventoryProcurement(ModulesCService s, TenantFeatureFlags f) { super("inventory_procurement", s, f); } }
}
