package com.opeshealth;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.info.License;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * OPES Health Platform — Modular Monolith Application (Part 7 Architecture)
 * 15 Bounded Context Domains (A through O), 100 Modules, Cameroon & CEMAC Localization.
 */
// Fully-qualified bean names: ten modules each declare a MigrationController, which collides on the default simple name once opes.api.v1.enabled=true.
@SpringBootApplication(nameGenerator = org.springframework.context.annotation.FullyQualifiedAnnotationBeanNameGenerator.class)
@EnableAsync
@EnableScheduling
@OpenAPIDefinition(
    info = @Info(
        title = "OPES Health Platform — Enterprise API (v1 & v2)",
        version = "2.5.0",
        description = "API-First Modular Monolith for OPES Health Platform (15 Domains, 100 Modules, FHIR R4, HIPAA Safe Harbor, Cameroon CNPS/SYSCOHADA)",
        contact = @Contact(name = "Opes Health Systems", email = "engineering@opeshealth.com"),
        license = @License(name = "Apache 2.0", url = "https://www.apache.org/licenses/LICENSE-2.0")
    )
)
public class OpesHealthPlatformApplication {
    public static void main(String[] args) {
        SpringApplication.run(OpesHealthPlatformApplication.class, args);
    }
}
