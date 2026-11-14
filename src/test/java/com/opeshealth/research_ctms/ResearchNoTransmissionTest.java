package com.opeshealth.research_ctms;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.opeshealth.research_ctms.domain.ExportJobs;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/**
 * Structural proof that the research module cannot transmit or release data (D139, owner decision): no class of the module may use a network client, mail or file-transfer API, and the release port has exactly one
 * implementation, the disabled one. A new transmission path would have to add such a dependency and fail here.
 */
class ResearchNoTransmissionTest {
    private static final JavaClasses CLASSES = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS).importPackages("com.opeshealth.research_ctms");

    @Test
    void noNetworkMailOrTransferApiIsUsedByTheResearchModule() {
        noClasses().should().dependOnClassesThat().resideInAnyPackage("java.net.http..", "org.springframework.web.client..", "org.springframework.web.reactive..", "org.springframework.mail..", "jakarta.mail..", "javax.mail..",
                        "org.apache.http..", "org.apache.hc..", "okhttp3..", "com.jcraft..", "org.apache.commons.net..", "com.google.cloud..", "com.google.firebase..")
                .orShould().dependOnClassesThat().areAssignableTo(java.net.Socket.class)
                .orShould().dependOnClassesThat().areAssignableTo(java.net.URLConnection.class)
                .because("a de-identified export is recorded, never sent; release is a disabled port").check(CLASSES);
    }

    @Test
    void theReleasePortHasOnlyTheDisabledImplementation() {
        classes().that().implement(ExportJobs.ReleasePort.class).should().haveSimpleName("DisabledExportRelease").check(CLASSES);
    }

    @Test
    void theExportServiceDoesNotDependOnTheReleasePort() {
        noClasses().that().haveSimpleName("ExportService").should().dependOnClassesThat().areAssignableTo(ExportJobs.ReleasePort.class).check(CLASSES);
    }
}
