# OPES PLATFORM — JAVA / SPRING BOOT STACK (owner spec, binding)

Language:        Java 21 LTS
Framework:       Spring Boot 4.1.2 (upgrade to 4.2.x after 4.2.1 is released)
Spring modules:  Spring Web MVC, Spring Security (OAuth2 Resource Server),
                 Spring Data JPA, Spring Modulith 2.1.2
Build:           Maven (single project)
Architecture:    Modular monolith, 15 domain modules, hexagonal structure:
                 com.opeshealth.<module>.{api, application, domain, infrastructure}
Modules:         patient_access, outpatient_clinical, orders_medication,
                 diagnostics, inpatient_acute, specialties, public_health,
                 patient_engagement, revenue_cycle, hospital_operations,
                 workforce, governance, research_ctms, analytics_ai, platform
Boundaries:      ArchUnit + Spring Modulith tests; modules talk only via APIs
                 and domain events, never each other's tables
Patterns:        Domain-driven design, transactional outbox, CQRS read models
                 (dashboards/reports only), sagas, anti-corruption layers,
                 strangler fig migration
API:             OpenAPI 3.1 (Springdoc), /api/v1, RFC 9457 errors, cursor
                 pagination, Idempotency-Key; FHIR R4 (HAPI FHIR)
Auth:            Keycloak (OAuth2 / OpenID Connect) JWTs, RBAC + ABAC,
                 MFA for staff, step-up MFA for sensitive actions
Database:        PostgreSQL 16, one schema per module, tenant_id + facility_id,
                 Row-Level Security (USING + WITH CHECK, FORCED)
Migrations:      Flyway, one folder per module
Messaging:       Google Cloud Pub/Sub behind an outbox port
Storage:         Google Cloud Storage behind a storage port (tenant-keyed)
Cache / search:  Redis, OpenSearch
Observability:   Micrometer + OpenTelemetry, structured logs with tenant/request IDs
Tests:           JUnit 5, Testcontainers / embedded PostgreSQL, ArchUnit,
                 Pub/Sub emulator
Container:       Jib (eclipse-temurin:21-jre, non-root), no Dockerfile
CI/CD:           GitHub + GitHub Actions, Workload Identity Federation (no key files)
Hosting:         Google Cloud Run + Cloud SQL (HA + point-in-time recovery),
                 Artifact Registry, Secret Manager, Cloud Monitoring, Terraform
Frontend:        React 19 + Vite + TypeScript + Tailwind (kept), calls the Java API
                 through a generated TypeScript client
