# Architecture Decision Record (ADR) Log — OPES Health Platform

**Project:** OPES Health Platform (Cameroon & CEMAC)  
**Blueprint Reference:** Part 7 — Architecture checklist (Java, API-first)  
**Last Updated:** Nov 12, 2026

---

## ADR-001: Modular Monolith in Java / Spring Boot 3 with 15 Bounded Contexts
- **Status:** Accepted & Implemented
- **Context:** Part 7 of the Master Blueprint specifies a modular monolith in Java (Spring Boot 3), API-first, with each of the 15 domains (`A` through `O`) isolated in its own bounded context package, enforced by ArchUnit tests, while preserving the React 19 + TypeScript UI and offline-first edge resilience.
- **Decision:**
  - Package all 15 domains under `com.opeshealth.mobileclinic.domains.<domain_name>`.
  - Shared code is strictly confined to `com.opeshealth.mobileclinic.kernel` (`DomainEvent`, `OutboxEventEntity`, `OutboxEventService`, `BilingualProblemExceptionHandler`).
  - Enforce zero cross-domain class/table dependencies via `OpesModularArchitectureAndIntegrationTest` using ArchUnit.
- **Consequences:** Any of the 15 domains can be extracted into a standalone microservice in the future without changing domain code or breaking APIs.

---

## ADR-002: Transactional Outbox Pattern for Cross-Domain Event Integration
- **Status:** Accepted & Implemented
- **Context:** Modules must react to domain events (`PatientRegistered`, `EncounterRecorded`, `OrderPlaced`, `ResultVerified`, `PriseEnChargeIssued`, `PayrollSlipGenerated`) without coupling to each other's database tables.
- **Decision:** Every state-mutating domain command writes a `DomainEvent` to `opes_transactional_outbox` within the same ACID transaction via `OutboxEventService`.

---

## ADR-003: OpenAPI 3.1 Contract-First & RFC 9457 Bilingual Problem Details
- **Status:** Accepted & Implemented
- **Context:** Part 7.2 mandates OpenAPI 3 specification generation (`/v3/api-docs` and `/swagger-ui.html`) and RFC 9457 Problem Details error payloads with French and English messages.
- **Decision:** `springdoc-openapi-starter-webmvc-ui` exposes live interactive OpenAPI 3.1 documentation, and `BilingualProblemExceptionHandler` returns standardized RFC 9457 `ProblemDetail` responses with `messageEn` and `messageFr`.

---

## ADR-004: Hybrid Edge-Resilient React 19 Client + Spring Boot 3 Backend
- **Status:** Accepted & Implemented
- **Context:** Clinics in Cameroon/CEMAC require zero-downtime offline charting (`offlineSqlEngine.ts`) alongside enterprise server-side Java persistence and HIPAA Safe Harbor de-identification.
- **Decision:** Maintain the React 19 + Vite frontend and offline SQLite/localStorage synchronization queue while routing `/api/v1/domain-a` through `/api/v1/domain-o` and `/api/*` endpoints to the Spring Boot 3 modular monolith.
