package com.opeshealth.registers.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.registers.application.RegistersService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One thin controller per blueprint module (path + flag only); the behaviour is {@link RegistersController}. */
public final class RegisterModuleControllers {
    private RegisterModuleControllers() {}

    @RestController @RequestMapping("/api/v1/data-master") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DataMaster extends RegistersController { public DataMaster(RegistersService s, TenantFeatureFlags f) { super("data_master", s, f); } }

    @RestController @RequestMapping("/api/v1/clinical-media") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class ClinicalMedia extends RegistersController { public ClinicalMedia(RegistersService s, TenantFeatureFlags f) { super("clinical_media", s, f); } }

    @RestController @RequestMapping("/api/v1/health-information-mgmt") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class HealthInformationMgmt extends RegistersController { public HealthInformationMgmt(RegistersService s, TenantFeatureFlags f) { super("health_information_mgmt", s, f); } }

    @RestController @RequestMapping("/api/v1/long-term-care") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class LongTermCare extends RegistersController { public LongTermCare(RegistersService s, TenantFeatureFlags f) { super("long_term_care", s, f); } }

    @RestController @RequestMapping("/api/v1/school-health") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class SchoolHealth extends RegistersController { public SchoolHealth(RegistersService s, TenantFeatureFlags f) { super("school_health", s, f); } }

    @RestController @RequestMapping("/api/v1/correctional-health") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class CorrectionalHealth extends RegistersController { public CorrectionalHealth(RegistersService s, TenantFeatureFlags f) { super("correctional_health", s, f); } }

    @RestController @RequestMapping("/api/v1/committees-policies") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class CommitteesPolicies extends RegistersController { public CommitteesPolicies(RegistersService s, TenantFeatureFlags f) { super("committees_policies", s, f); } }

    @RestController @RequestMapping("/api/v1/patient-relations") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class PatientRelations extends RegistersController { public PatientRelations(RegistersService s, TenantFeatureFlags f) { super("patient_relations", s, f); } }

    @RestController @RequestMapping("/api/v1/infection-control") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class InfectionControl extends RegistersController { public InfectionControl(RegistersService s, TenantFeatureFlags f) { super("infection_control", s, f); } }

    @RestController @RequestMapping("/api/v1/medico-legal-roi") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class MedicoLegalRoi extends RegistersController { public MedicoLegalRoi(RegistersService s, TenantFeatureFlags f) { super("medico_legal_roi", s, f); } }

    @RestController @RequestMapping("/api/v1/document-services") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DocumentServices extends RegistersController { public DocumentServices(RegistersService s, TenantFeatureFlags f) { super("document_services", s, f); } }

    @RestController @RequestMapping("/api/v1/vigilance") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Vigilance extends RegistersController { public Vigilance(RegistersService s, TenantFeatureFlags f) { super("vigilance", s, f); } }

    @RestController @RequestMapping("/api/v1/analytics-bi") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class AnalyticsBi extends RegistersController { public AnalyticsBi(RegistersService s, TenantFeatureFlags f) { super("analytics_bi", s, f); } }
}
