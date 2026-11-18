package com.opeshealth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Boundaries of the 15 domain modules (stack spec: "ArchUnit + Spring Modulith tests; modules talk only via APIs and domain events,
 * never each other's tables"). Applies to the hexagonal packages com.opeshealth.&lt;module&gt;.{api,application,domain,infrastructure}; the
 * legacy com.opeshealth.mobileclinic package is covered by OpesModularArchitectureAndIntegrationTest.
 *
 * <p>Rules: (1) a module may use another module only through that module's {@code application} package (its public API: services,
 * ports, summary types) - never its {@code domain}, {@code infrastructure} or {@code api} classes; (2) the {@code platform} module is the
 * shared kernel and must not depend on any domain module; (3) inside a module the hexagon holds: {@code domain} depends on nothing
 * outside {@code domain} and the JDK, {@code application} does not depend on {@code infrastructure} or {@code api}.
 */
class ModuleBoundariesTest {
    private static final List<String> MODULES = List.of("patient_access", "outpatient_clinical", "orders_medication", "diagnostics", "inpatient_acute", "specialties",
            "public_health", "patient_engagement", "revenue_cycle", "hospital_operations", "workforce", "governance", "research_ctms", "analytics_ai", "platform", "control_plane", "registers", "modules_c", "operations_pack", "specialty_pack", "behavioural_health", "rehabilitation", "clinical_nutrition", "dermatology_wound_care", "fertility_ivf", "sports_pain_integrative", "transplant_management", "home_health_palliative", "occupational_health", "forensic_medico_legal", "chw_mobile", "contact_centre", "clinical_coding_cdi", "budgeting_treasury_assets", "charity_donor_grants", "device_interop");

    private static final JavaClasses CLASSES = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.opeshealth");

    @Test
    void theRulesSeeTheModulePackages() {
        // allowEmptyShould would let an empty scan pass silently, so prove the classes are really imported
        org.assertj.core.api.Assertions.assertThat(CLASSES.contain(com.opeshealth.patient_access.application.PatientService.class)).isTrue();
        org.assertj.core.api.Assertions.assertThat(CLASSES.contain(com.opeshealth.platform.application.SyncService.class)).isTrue();
        org.assertj.core.api.Assertions.assertThat(CLASSES.stream().filter(c -> c.getPackageName().startsWith("com.opeshealth.patient_access.domain")).count()).isGreaterThan(3);
    }

    @Test
    void modulesOnlyUseEachOthersApplicationPackage() {
        for (String source : MODULES) {
            if (source.equals("platform")) continue;
            for (String target : MODULES) {
                if (source.equals(target) || target.equals("platform")) continue;
                for (String hidden : List.of("domain", "infrastructure", "api")) {
                    noClasses().that().resideInAPackage("com.opeshealth." + source + "..")
                            .should().dependOnClassesThat().resideInAPackage("com.opeshealth." + target + "." + hidden + "..")
                            .because(source + " may only use " + target + "'s public application API (or domain events), not its " + hidden + " package")
                            .allowEmptyShould(true).check(CLASSES);
                }
            }
        }
    }

    @Test
    void platformKernelDependsOnNoDomainModule() {
        for (String module : MODULES) {
            if (module.equals("platform")) continue;
            noClasses().that().resideInAPackage("com.opeshealth.platform..")
                    .should().dependOnClassesThat().resideInAPackage("com.opeshealth." + module + "..")
                    .because("the platform kernel is shared by all modules and must not know any of them").allowEmptyShould(true).check(CLASSES);
        }
    }

    @Test
    void hexagonalLayersHoldInsideEveryModule() {
        for (String module : MODULES) {
            String base = "com.opeshealth." + module;
            noClasses().that().resideInAPackage(base + ".domain..")
                    .should().dependOnClassesThat().resideInAnyPackage(base + ".application..", base + ".infrastructure..", base + ".api..", "org.springframework..", "java.sql..", "javax.sql..", "jakarta.persistence..", "org.flywaydb..")
                    .because("the domain is pure (no Spring, JDBC or persistence imports)").allowEmptyShould(true).check(CLASSES);
            noClasses().that().resideInAPackage(base + ".application..")
                    .should().dependOnClassesThat().resideInAnyPackage(base + ".infrastructure..", base + ".api..")
                    .because("application code depends on ports, never on adapters or controllers").allowEmptyShould(true).check(CLASSES);
        }
    }

    @Test
    void everyModuleIsActuallyScannedByTheRules() {
        for (String module : MODULES) {
            org.assertj.core.api.Assertions.assertThat(CLASSES.stream().filter(c -> c.getPackageName().startsWith("com.opeshealth." + module + ".")).count())
                    .as("module %s has classes in the scan", module).isGreaterThan(0);
        }
    }

    @Test
    void noModuleReachesAnotherModulesInfrastructureOrTheKernelAdaptersFromItsCoreLayers() {
        for (String module : MODULES) {
            String base = "com.opeshealth." + module;
            noClasses().that().resideInAnyPackage(base + ".domain..", base + ".application..", base + ".api..")
                    .should().dependOnClassesThat().resideInAPackage("com.opeshealth.platform.infrastructure..")
                    .because("only a module's own infrastructure (wiring) may use the platform adapters; domain/application/api use platform ports")
                    .allowEmptyShould(true).check(CLASSES);
        }
    }

    @Test
    void infrastructureIsNeverReferencedFromOutsideItsOwnModule() {
        for (String module : MODULES) {
            if (module.equals("platform")) continue;   // platform adapters are shared wiring; their use is limited to infrastructure layers by the rule above
            String base = "com.opeshealth." + module;
            noClasses().that().resideOutsideOfPackages(base + "..")
                    .and().resideOutsideOfPackages("com.opeshealth.mobileclinic..", "com.opeshealth")
                    .should().dependOnClassesThat().resideInAPackage(base + ".infrastructure..")
                    .because(module + ".infrastructure holds adapters and wiring; nothing outside the module may reference it")
                    .allowEmptyShould(true).check(CLASSES);
        }
    }
}
