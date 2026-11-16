package com.opeshealth.operations_pack.api;

import com.opeshealth.operations_pack.application.OperationsPackService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One thin controller per module (path + flag only); the behaviour is {@link OperationsPackController}. Paths are /api/v1/operations-pack/&lt;module&gt;/..., beside the module's own register routes. */
public final class OperationsPackControllers {
    private OperationsPackControllers() {}

    @RestController @RequestMapping("/api/v1/operations-pack/cssd") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Cssd extends OperationsPackController { public Cssd(OperationsPackService s, TenantFeatureFlags f) { super("cssd", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/housekeeping") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Housekeeping extends OperationsPackController { public Housekeeping(OperationsPackService s, TenantFeatureFlags f) { super("housekeeping", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/dietary-food-services") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DietaryFoodServices extends OperationsPackController { public DietaryFoodServices(OperationsPackService s, TenantFeatureFlags f) { super("dietary_food_services", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/linen-laundry") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class LinenLaundry extends OperationsPackController { public LinenLaundry(OperationsPackService s, TenantFeatureFlags f) { super("linen_laundry", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/medical-waste") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class MedicalWaste extends OperationsPackController { public MedicalWaste(OperationsPackService s, TenantFeatureFlags f) { super("medical_waste", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/mortuary") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Mortuary extends OperationsPackController { public Mortuary(OperationsPackService s, TenantFeatureFlags f) { super("mortuary", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/patient-transport") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class PatientTransport extends OperationsPackController { public PatientTransport(OperationsPackService s, TenantFeatureFlags f) { super("patient_transport", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/ambulance-fleet") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class AmbulanceFleet extends OperationsPackController { public AmbulanceFleet(OperationsPackService s, TenantFeatureFlags f) { super("ambulance_fleet", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/visitor-security") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class VisitorSecurity extends OperationsPackController { public VisitorSecurity(OperationsPackService s, TenantFeatureFlags f) { super("visitor_security", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/facility-preparedness") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class FacilityPreparedness extends OperationsPackController { public FacilityPreparedness(OperationsPackService s, TenantFeatureFlags f) { super("facility_preparedness", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/staff-learning") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class StaffLearning extends OperationsPackController { public StaffLearning(OperationsPackService s, TenantFeatureFlags f) { super("staff_learning", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/medical-education") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class MedicalEducation extends OperationsPackController { public MedicalEducation(OperationsPackService s, TenantFeatureFlags f) { super("medical_education", s, f); } }

    @RestController @RequestMapping("/api/v1/operations-pack/infection-control") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class InfectionControl extends OperationsPackController { public InfectionControl(OperationsPackService s, TenantFeatureFlags f) { super("infection_control", s, f); } }
}
