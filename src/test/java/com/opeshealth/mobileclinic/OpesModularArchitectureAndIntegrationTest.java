package com.opeshealth.mobileclinic;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Part 7.1 & 7.2 Automated Architecture & Integration Verification Suite
 * 1. Enforces strict bounded context isolation across all 15 Domains (A through O) using ArchUnit.
 * 2. Verifies REST API contracts, Cameroon CNPS Payroll, Prise en Charge, HIPAA Safe Harbor salt rotation,
 *    Clinician Inbox, Emergency Department NEWS2, ICU/NICU Flowsheets, Blood Bank, and FHIR R4 DLQ.
 */
@SpringBootTest
@AutoConfigureMockMvc
public class OpesModularArchitectureAndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private static final String[] DOMAIN_PACKAGES = {
        "patient_access",
        "outpatient_care",
        "orders_medication",
        "diagnostics",
        "inpatient_acute",
        "specialty_care",
        "public_health",
        "telehealth",
        "revenue_finance",
        "operations_supply",
        "workforce",
        "quality_governance",
        "research_ctms",
        "analytics_ai",
        "platform_saas"
    };

    @Test
    @DisplayName("Part 7.1 ArchUnit: No domain bounded context (A-O) may depend directly on another domain's classes or tables")
    void enforceFifteenDomainBoundedContextIsolation() {
        JavaClasses importedClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.opeshealth.mobileclinic");

        for (String sourceDomain : DOMAIN_PACKAGES) {
            for (String targetDomain : DOMAIN_PACKAGES) {
                if (!sourceDomain.equals(targetDomain)) {
                    ArchRule rule = noClasses()
                        .that().resideInAPackage("..domains." + sourceDomain + "..")
                        .should().dependOnClassesThat().resideInAPackage("..domains." + targetDomain + "..")
                        .because("Domain '" + sourceDomain + "' must communicate with '" + targetDomain + "' only via Shared Kernel DomainEvents / Outbox, never direct table or class coupling (Blueprint Part 7.1).");
                    rule.check(importedClasses);
                }
            }
        }
    }

    @Test
    @DisplayName("Part 7.1 ArchUnit: Shared Kernel must not depend on any Domain module")
    void sharedKernelMustRemainIndependentOfDomains() {
        JavaClasses importedClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.opeshealth.mobileclinic");

        ArchRule rule = noClasses()
            .that().resideInAPackage("..kernel..")
            .should().dependOnClassesThat().resideInAPackage("..domains..");
        rule.check(importedClasses);
    }

    @Test
    @DisplayName("Health & OpenAPI 3.1 Specification Endpoints")
    void healthAndOpenApiEndpointsWork() throws Exception {
        mockMvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("ok"))
            .andExpect(jsonPath("$.service").value("opes-mobileemr-java-spring-boot-engine"));

        mockMvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.openapi").exists())
            .andExpect(jsonPath("$.info.title").value("OPES Health Platform — Enterprise API (v1 & v2)"));
    }

    @Test
    @DisplayName("Domain A & Outbox: Register MPI Patient publishes PatientRegistered event to Transactional Outbox")
    void registerPatientPublishesOutboxEvent() throws Exception {
        String body = """
            {
              "fullName": "Dr. Samuel Eto'o Ndi",
              "age": 41,
              "gender": "male",
              "phone": "+237 690 11 22 33",
              "preferredLanguage": "fr",
              "village": "Bastos Yaoundé",
              "region": "Centre",
              "healthDistrict": "District de Santé de Djoungolo"
            }
            """;

        mockMvc.perform(post("/api/v1/domain-a/patients")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.fullName").value("Dr. Samuel Eto'o Ndi"))
            .andExpect(jsonPath("$.nationalHealthId").exists());

        mockMvc.perform(get("/api/v1/domain-o/outbox-events"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].eventType").value("PatientRegistered"));
    }

    @Test
    @DisplayName("Domain B, D & E (Wave 2): Clinician Inbox (#6), Blood Bank (#17), ED Bays (#20), ICU/NICU (#21/#24), Surgical Theatre (#22)")
    void verifyWave2ClinicalDepthEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/domain-b/inbox-tasks"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].taskType").exists());

        mockMvc.perform(post("/api/v1/domain-b/inbox-tasks/tsk-01/sign"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SIGNED"));

        mockMvc.perform(get("/api/v1/domain-d/blood-bank"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].aboRhGroup").value("O+"));

        mockMvc.perform(get("/api/v1/domain-e/ed-bays"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].news2Score").exists());

        mockMvc.perform(get("/api/v1/domain-e/icu-flowsheets"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].sofaScore").exists());

        mockMvc.perform(get("/api/v1/domain-e/surgical-cases"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].whoTimeOutVerified").value(true));
    }

    @Test
    @DisplayName("Domain I & K (Cameroon Pack): Prise en Charge (#52), Cashier Shift (#53) & CNPS/DIPE Statutory Payroll (#71)")
    void verifyCameroonPackFinanceAndCnpsPayroll() throws Exception {
        mockMvc.perform(get("/api/v1/domain-i/conventions"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].payerName").value("ASCOMA Cameroun S.A."));

        mockMvc.perform(get("/api/v1/domain-i/cashier-shifts"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].openingFloatXaf").value(50000));

        // Generate a payslip with 900,000 XAF base salary -> CNPS employee capped at 4.2% of 750,000 = 31,500 XAF
        String payrollJson = """
            {
              "employeeName": "Dr. Alain Ndi",
              "role": "Anaesthetist",
              "cnpsMatricule": "CNPS-CM-999-11223",
              "periodMonth": "2026-11",
              "baseSalaryXaf": 900000,
              "allowancesXaf": 100000
            }
            """;

        mockMvc.perform(post("/api/v1/domain-k/payslips")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payrollJson))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.grossSalaryXaf").value(1000000))
            .andExpect(jsonPath("$.cnpsEmployeeXaf").value(31500))
            .andExpect(jsonPath("$.dipeDeclared").value(true));
    }

    @Test
    @DisplayName("Domain M & O: HIPAA Safe Harbor Salt Rotation (#81), NER Scrubbing, and FHIR R4 Dead-Letter Queue (#86)")
    void verifyHipaaDeidentificationAndFhirDlq() throws Exception {
        mockMvc.perform(post("/api/study-salts/IRB-2026-MINSANTE-084/rotate"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.keyVersion").value(2));

        mockMvc.perform(post("/api/exports/generate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"category\":\"clinical_medicine_research\",\"format\":\"csv\",\"studyProtocolId\":\"IRB-2026-MINSANTE-084\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kAnonymitySatisfied").value(true))
            .andExpect(jsonPath("$.saltKeyVersion").value(2));

        // Send malformed FHIR payload -> Quarantined to DLQ (422)
        mockMvc.perform(post("/api/fhir/ingest")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"resourceType\":\"InvalidResource\"}"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.status").value("quarantined_to_dlq"));
    }
}
