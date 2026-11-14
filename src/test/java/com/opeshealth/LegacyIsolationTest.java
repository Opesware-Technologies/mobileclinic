package com.opeshealth;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

/**
 * D233 / BLOCKERS E2E-1: the legacy H2-era `com.opeshealth.mobileclinic` controllers (/api/v1/domain-*, CORS *) must be switchable OFF with
 * opes.legacy.enabled=false (the production profile does that). This ratchet fails when a new legacy controller or service is added without the switch.
 */
class LegacyIsolationTest {
    private static final com.tngtech.archunit.core.domain.JavaClasses MAIN = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.opeshealth.mobileclinic");

    private static com.tngtech.archunit.base.DescribedPredicate<com.tngtech.archunit.core.domain.JavaClass> switchedByLegacyFlag() {
        return new com.tngtech.archunit.base.DescribedPredicate<>("annotated with @ConditionalOnProperty(opes.legacy.enabled)") {
            @Override
            public boolean test(com.tngtech.archunit.core.domain.JavaClass c) {
                return c.tryGetAnnotationOfType(org.springframework.boot.autoconfigure.condition.ConditionalOnProperty.class)
                        .map(a -> java.util.Arrays.asList(a.name()).contains("opes.legacy.enabled") && "true".equals(a.havingValue()) && a.matchIfMissing()).orElse(false);
            }
        };
    }

    @Test
    void everyLegacyRestControllerAndTheLegacyOutboxServiceCanBeSwitchedOff() {
        ArchRule controllers = classes().that().areAnnotatedWith(org.springframework.web.bind.annotation.RestController.class).should(com.tngtech.archunit.lang.conditions.ArchConditions.be(switchedByLegacyFlag()));
        controllers.check(MAIN);
        ArchRule service = classes().that().haveSimpleName("OutboxEventService").should(com.tngtech.archunit.lang.conditions.ArchConditions.be(switchedByLegacyFlag()));
        service.check(MAIN);
    }

    @Test
    void thereAreLegacyControllersToProtect() {
        org.assertj.core.api.Assertions.assertThat(MAIN.stream().filter(c -> c.isAnnotatedWith(org.springframework.web.bind.annotation.RestController.class)).count()).isGreaterThanOrEqualTo(15);
    }
}
