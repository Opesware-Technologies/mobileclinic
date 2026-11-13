# Gap analysis and delivery plan for the two owner specs (2026-11-13)

Status legend: DONE (on main or in an open PR) / PARTIAL / TODO. "Evidence" points to code or PRs. Nothing here is a commitment of dates: each row is one or more reviewable draft PRs.

## A. Stack spec (PLATFORM_STACK.md) vs repository

| Spec item | Status | Evidence / note |
|---|---|---|
| Java 21, Spring Boot 4.1.2, Maven single project | DONE | pom.xml; 4.2.x upgrade stays a separate PR after 4.2.1 |
| Spring Web MVC, Security OAuth2 Resource Server | DONE | `platform.infrastructure.security` (Keycloak JWT converter, tenant filter) |
| Spring Modulith 2.1.2 + ArchUnit boundaries | DONE | pom; `OpesModularArchitectureAndIntegrationTest` (new module code passes it) |
| 15 modules, `com.opeshealth.<module>.{api,application,domain,infrastructure}` | DONE (structure) | module packages exist; domain code is being filled per module (Pass 3) |
| Spring Data JPA | **DEVIATION** | on the classpath, used only by the legacy kernel (`OutboxEventEntity`). All new module code (and the merged `platform` kernel) persists through ports with `JdbcTemplate` adapters, because every statement runs in a tenant-bound transaction (`SET LOCAL app.tenant_id`) and uses PostgreSQL-specific SQL (upserts, keyset cursors, `ON CONFLICT`). Ports isolate persistence, so JPA adapters can replace JDBC per module later. **Owner to confirm** (D26). |
| OpenAPI 3.1 (Springdoc), /api/v1, RFC 9457, cursor pagination, Idempotency-Key | PARTIAL | spec file is generated and is the contract (`openapi/opes-v1.json`); `springdoc` is a dependency; typed `patient_access` endpoints in progress; contract tests in CI TODO (API plan 7.7) |
| FHIR R4 (HAPI FHIR) | TODO | not in pom; today a hand-written FHIR bundle builder exists in TypeScript (`generateFhirBundle`) and server.ts. Plan 7.4 |
| Keycloak OIDC, RBAC + ABAC, MFA, step-up MFA | PARTIAL | resource server, `allowed_facility_ids` ABAC, `StepUpMfaService` (PR #3); realm export; role model per Part 11 TODO (Pass 5) |
| PostgreSQL 16, schema per module, tenant_id + facility_id, RLS forced USING+WITH CHECK | DONE | `platform.enable_tenant_rls`; verified by RLS tests in every module PR |
| Flyway, one folder per module | DONE | `db/migration/<module>` |
| Pub/Sub behind outbox port, GCS behind storage port | DONE (adapters) | emulator tests deferred to CI (BLOCKERS) |
| Redis, OpenSearch | TODO | not present. Plan: Redis for rate limiting/quotas/idempotency fast path (7.2) and sessions/cache; OpenSearch for patient/clinical search read models (CQRS) after the typed modules exist |
| Micrometer + OpenTelemetry, structured logs with tenant/request IDs | TODO | actuator present; no tracing/log correlation yet (Pass 6 + 7.2 metering) |
| Tests: JUnit 5, Testcontainers / embedded PostgreSQL, ArchUnit, Pub/Sub emulator | PARTIAL | embedded PostgreSQL (Zonky) + ArchUnit in use (no Docker in the dev VM); Testcontainers/emulator in CI |
| Jib (temurin:21-jre, non-root), no Dockerfile | DONE | pom + CI (PR #1) |
| GitHub Actions + WIF | DONE | `.github/workflows` |
| Cloud Run, Cloud SQL HA + PITR, Artifact Registry, Secret Manager, Monitoring, Terraform | DONE (written, never applied) | `infra/terraform` |
| React 19 + Vite + TS + Tailwind kept; generated TS client | PARTIAL | `src/api/opesClient.ts` + generated types; flag wiring per module is Pass 4 |

## B. API as a product (API_AS_A_PRODUCT.md): capability map

Placement: partner/control-plane concerns live in `platform` (partners, products, plans, keys, usage, webhooks, status); consent in `patient_access` (checklist 4, consent & e-signature) exposed to the gateway through a public API; analytics in `analytics_ai`. All tables tenant-scoped or control-plane (no patient data) as applicable.

| Spec capability | Status | Plan item |
|---|---|---|
| OpenAPI 3.1 single source of truth; docs/SDKs/TS client generated | PARTIAL | spec generator exists; add typed schemas per module (in progress), SDK generation (TS done, Java/Python via openapi-generator), docs site build: 7.6 |
| API products with scopes (Patient & Health ID, Scheduling, Clinical records FHIR R4, Lab & imaging, e-Prescribing & pharmacy, Billing & claims, Payments, Public health reporting, De-identified research data) | TODO | 7.1: product catalogue table + scope names; map every `/api/v1` operation to exactly one product (OpenAPI `x-opes-product`, enforced by a CI test) |
| OAuth 2.0 client credentials + SMART on FHIR scopes per partner | TODO | 7.1 (clients/keys in Keycloak via admin API, scopes from product catalogue), 7.4 (SMART scopes with HAPI FHIR) |
| Per-tenant patient consent checked on every partner call | TODO | 7.2: `ConsentPort` (patient_access) consulted by the partner gateway filter; deny by default; consent versions + withdrawal (checklist 4) |
| Every call audited | PARTIAL | domain audit via outbox exists; 7.2 adds immutable per-call partner audit (partner, product, scope, tenant, patient ref, outcome, latency) |
| Plans, quotas, rate limits, usage metering -> Opesware billing | TODO | 7.2: plans table (names/units configurable, never hard-coded), Redis token bucket, usage events via outbox to revenue_cycle/billing |
| Versioning /api/v1, /api/v2, Deprecation + Sunset headers, notice period, migration guides | TODO | 7.5: `ApiVersionPolicy` (min notice configurable, placeholder), response header filter, deprecation registry, docs |
| Webhooks signed, retried, with delivery logs | TODO | 7.3: outbox -> webhook dispatcher (HMAC-SHA256 signature, exponential retry, dead-letter, delivery log), partner endpoint verification |
| Partner lifecycle: application/approval, legal terms + DPA, certification test, suspension, offboarding | TODO | 7.1: state machine `applied -> approved -> sandbox -> certified -> production -> suspended -> offboarded`, each transition audited with actor |
| Developer portal (sign-up, reference, FR/EN guides, sandbox with synthetic data, key/client mgmt, usage dashboard, changelog, status page) | TODO | 7.6 (frontend + docs) with sandbox tenant `ten_opes_demo_sandbox` synthetic data only (no real patient/staff data) |
| Reliability: SLA per plan, uptime/latency targets, status page, incident notifications | TODO | 7.6 (status page data model + notifications) + Pass 6 (alerting/runbooks); SLA values are plan placeholders |
| Quality: contract tests in CI, no breaking change without new version | TODO | 7.7: OpenAPI diff check (breaking-change detector) + response contract tests against the generated spec in `mvn verify` |
| Analytics per product and per partner; feedback loop | TODO | 7.2 metering + `analytics_ai` read model (CQRS) |
| Support channel, response targets per plan, community/FAQ | TODO | 7.6 (docs/FAQ content, support-request model); response targets are plan placeholders |

## C. Order of work (updated master plan)

1. Finish Pass 3 module conversions (3A -> 3D) with typed APIs: they are the products' content.
2. Pass 4: sync, data migration, frontend switch-over, OIDC.
3. Pass 5: checklist gaps (onboarding, RBAC, dashboards, subscriptions).
4. **Pass 7 (new): API as a product**: 7.1 products/scopes/partners/clients -> 7.2 gateway (consent, audit, quotas, metering) -> 7.3 webhooks -> 7.4 FHIR R4 + SMART (HAPI FHIR) -> 7.5 versioning/deprecation -> 7.6 developer portal, docs, sandbox, status page -> 7.7 contract tests in CI.
   Some items must precede wide partner exposure: 7.1, 7.2 and 7.7 are gates before any partner receives production credentials.
5. Pass 6 hardening (security review, load tests, observability, DR) covers Micrometer/OpenTelemetry and Redis/OpenSearch operations.

## D. Hard limits that still apply to the API product

No real partner credentials, legal terms or real patient data are created by the agent; partner onboarding, legal terms/DPA text, SLA numbers, prices and quotas are **configurable placeholders** listed in `docs/CLINICAL_REVIEW_TODO.md` for the owner and legal. Nothing is deployed or published to partners; the developer portal is built and tested locally only.
