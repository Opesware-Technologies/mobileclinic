package com.opeshealth.platform;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlatformKernelTest {

    private static final JavaClasses PLATFORM = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.opeshealth.platform");

    @Test
    void tenantIdIsRequired() {
        assertThatThrownBy(() -> new TenantContext(" ", Set.of(), "u", Set.of(), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TenantContext("t", Set.of(), null, Set.of(), true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void facilityAccessIsAttributeBased() {
        TenantContext limited = new TenantContext("t", Set.of("fac1"), "u", Set.of("clinician"), true);
        assertThat(limited.canAccessFacility("fac1")).isTrue();
        assertThat(limited.canAccessFacility("fac2")).isFalse();
        assertThat(limited.canAccessFacility(null)).as("organisation-wide record").isTrue();
        TenantContext wide = new TenantContext("t", Set.of("*"), "u", Set.of("admin"), true);
        assertThat(wide.canAccessFacility("anything")).isTrue();
        assertThat(new TenantContext("t", null, "u", null, false).canAccessFacility("fac1")).isFalse();
    }

    @Test
    void domainLayerHasNoFrameworkDependencies() {
        noClasses().that().resideInAPackage("com.opeshealth.platform.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..", "jakarta.persistence..", "..infrastructure..", "..application..", "..api..")
                .check(PLATFORM);
    }

    @Test
    void applicationAndApiDoNotDependOnInfrastructure() {
        noClasses().that().resideInAnyPackage("com.opeshealth.platform.application..", "com.opeshealth.platform.api..")
                .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
                .check(PLATFORM);
    }
}
