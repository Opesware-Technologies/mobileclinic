# OPES Health Platform — Phase 1 Foundation Plan (Updated & Approved)

## 1. Toolchain & Open-Source Support Verification
- **Java Runtime:** **Java 21 LTS** (`Temurin-21.0.13+9`). Configured via `JAVA_HOME` locally and `actions/setup-java@v4` in GitHub Actions (zero machine-specific paths in the repository; `.mvn/` is ignored in `.gitignore`).
- **Spring Boot Version:** **`4.1.2`** (released October 23, 2026; free Open-Source Support through **July 31, 2027**, commercial support through **July 31, 2028**).
  - *Why not 3.3.x / 3.4.x / 3.5.x?* Spring Boot `3.3.x` left OSS support on June 30, 2025; `3.4.x` on December 31, 2025; and `3.5.x` on June 30, 2026 (final OSS patch `3.5.16`).
  - *Forward Upgrade Plan (`4.2.x`):* Stay on Spring Boot `4.1.2` now. Upgrade to the `4.2.x` line only **after `4.2.1` is released**, delivered as its own dedicated, isolated Pull Request.
- **Spring Modulith Version:** **`2.1.2`** (aligned with Spring Boot `4.1.x` / Spring Framework `7.0`).
- **Official Verification Links:**
  - [Spring Boot 4.1.2 Release Announcement (spring.io)](https://spring.io/blog/2026/10/23/spring-boot-4-1-2-available-now/)
  - [Spring OSS Support Policy (spring.io/support-policy)](https://spring.io/support-policy)
  - [Spring Boot Generations & Support Matrix (spring.io/projects/generations)](https://spring.io/projects/generations/)
  - [Maven Central: `spring-boot-starter-parent` Metadata](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-starter-parent/maven-metadata.xml)
  - [Maven Central: `spring-modulith-bom` Metadata](https://repo.maven.apache.org/maven2/org/springframework/modulith/spring-modulith-bom/maven-metadata.xml)

---

## 2. Tenancy, Demo Sandbox Mapping & `facility_id` Nullability Rules

### 2.1 No Invented Real-Hospital Tenants (Mandatory Change #1)
Real customer tenants (`tenant_id`) are created **exclusively through the formal tenant onboarding workflow**. Every pre-existing `facilityId` / `facilityName` and `INITIAL_USERS` record in the codebase is treated strictly as synthetic sample data and mapped into a single isolated demo/training tenant (`ten_opes_demo_sandbox`) with neutral facility names:

| Legacy Codebase Value | Target `tenant_id` | Target `facility_id` | Neutral Demo Facility Name |
| :--- | :--- | :--- | :--- |
| `FAC-DLA-01` / legacy hospital strings | `ten_opes_demo_sandbox` | `fac_demo_site_01` | `Demo District Hospital Alpha` |
| `FAC-YDE-02` / legacy CMA strings | `ten_opes_demo_sandbox` | `fac_demo_site_02` | `Demo Medical Centre Beta` |
| `FAC-BAM-03` / legacy polyclinic strings | `ten_opes_demo_sandbox` | `fac_demo_site_03` | `Demo Regional Polyclinic Gamma` |
| Legacy mobile clinic unit strings | `ten_opes_demo_sandbox` | `fac_demo_mobile_04` | `Demo Mobile Clinic Unit Delta` |
| `INITIAL_USERS` (`offlineSqlEngine.ts`) | `ten_opes_demo_sandbox` | `fac_demo_site_01` | `Demo District Hospital Alpha` |

### 2.2 PostgreSQL Row-Level Security (`USING` + `WITH CHECK` — Mandatory Change #2)
- Every tenant-owned table enforces:
  ```sql
  ALTER TABLE <schema>.<table> ENABLE ROW LEVEL SECURITY;
  ALTER TABLE <schema>.<table> FORCE ROW LEVEL SECURITY;

  CREATE POLICY tenant_isolation_policy ON <schema>.<table>
    AS RESTRICTIVE
    FOR ALL
    TO opes_app_user
    USING (tenant_id = platform.current_tenant_id())
    WITH CHECK (tenant_id = platform.current_tenant_id());
  ```
- The application database role (`opes_app_user`) is a non-owner role with `NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS`.
- Integration tests (`PostgresRlsTenantIsolationIT`) verify that a session bound to `tenant_a` cannot `SELECT`, `INSERT`, `UPDATE`, or `DELETE` rows with `tenant_id = 'tenant_b'`.

### 2.3 `facility_id` Nullability Matrix (Mandatory Change #3)
Every tenant-owned table has `tenant_id VARCHAR(64) NOT NULL`. The `facility_id VARCHAR(64)` column is **nullable** for organisation-wide records and **`NOT NULL`** for site-bound clinical/operational records:

| Scope | `facility_id` Constraint | Tables |
| :--- | :--- | :--- |
| **Organisation-Wide (Tenant-Level)** | `VARCHAR(64) NULL` (`NULL` = applies to all facilities in `tenant_id`) | `platform.tenant_settings`, `platform.tenant_ai_policies`, `workforce.staff_profiles` (multi-site staff), `workforce.staff_facility_assignments`, `revenue_cycle.tariff_catalog`, `revenue_cycle.insurance_conventions`, `governance.licensing_agreements`, `research_ctms.study_protocol_salts`, `research_ctms.deidentification_pipelines` |
| **Site-Bound (Facility-Level)** | `VARCHAR(64) NOT NULL` | `patient_access.patients`, `patient_access.encounters`, `patient_access.triage_vitals`, `patient_access.appointments`, `outpatient_clinical.consultations`, `orders_medication.prescriptions`, `orders_medication.pharmacy_dispensations`, `orders_medication.inventory_lots`, `orders_medication.fhir_dead_letters`, `diagnostics.lab_orders`, `diagnostics.imaging_orders`, `diagnostics.blood_bank_units`, `inpatient_acute.admissions`, `inpatient_acute.beds`, `inpatient_acute.surgical_cases`, `revenue_cycle.invoices`, `revenue_cycle.payments`, `revenue_cycle.cashier_shifts`, `platform.outbox_events`, `platform.audit_log_entries`, `research_ctms.export_jobs`, `research_ctms.scrubbing_logs` |

---

## 3. Keycloak Hosting & Identity Architecture on Google Cloud (Mandatory Change #6)
- **Compute:** Deployed as a dedicated **Google Cloud Run** service (`opes-keycloak`) in the same `GCP_REGION` as `opes-backend` and Cloud SQL, with `min_instance_count = 2` in production, CPU always allocated (`cpu_idle = false`), and JGroups `jdbc-ping` clustering over Cloud SQL so multi-instance Infinispan sessions remain synchronized.
- **Database & Backups:** Dedicated `keycloak_db` database on the regional High-Availability (**REGIONAL** multi-zone failover) **Cloud SQL for PostgreSQL 16** instance, protected by automated daily backups (30-day retention) and **Point-in-Time Recovery (PITR)** enabled with 7-day transaction log retention.
- **Secrets:** Keycloak admin credentials, DB password, and OIDC client secrets are injected from **Google Secret Manager**.
- **Declarative Configuration in Repo:** Realm configuration, MFA policy (`otp` / `webauthn` required for staff and `saas_admin` / `research_officer`), realm roles (`saas_admin`, `research_officer`, `admin`, `clinician`, `patient`, `fhir_partner`), and protocol mappers (`tenant_id`, `facility_id`, `allowed_facility_ids`) are version-controlled in `config/keycloak/opes-realm-export.json` and imported at startup (`--import-realm`).

---

## 4. Phase 1 Pull Request Delivery Order
1. **PR 1 (`phase-1/pr-1-build-and-ci`):** Java 21 + Spring Boot `4.1.2` + Spring Modulith `2.1.2` + Jib `3.5.2` in `pom.xml`, `.github/CODEOWNERS`, GitHub Actions CI (`ci-verify.yml` with Pub/Sub emulator & Testcontainers) and CD (`cd-cloud-run.yml` with WIF, Jib, staging auto-deploy, and gated production approval), Douala GCP region latency script (`scripts/measure-gcp-region-latency.sh`), and branch-protection automation (`scripts/configure-branch-protection.sh`).
2. **PR 2 (`phase-1/pr-2-platform-kernel-and-rls`):** 15 hexagonal domain packages (`com.opeshealth.<domain>.{api,application,domain,infrastructure}`), Spring Modulith + ArchUnit boundary tests, Flyway `V1` baseline schema with `USING` + `WITH CHECK` RLS policies, and Testcontainers PostgreSQL RLS cross-tenant read/insert/update rejection tests.
3. **PR 3 (`phase-1/pr-3-security-keycloak-rbac`):** Spring Security OAuth2 Resource Server for Keycloak JWTs, RBAC + facility ABAC enforcement, Step-Up MFA verification, RFC 9457 Problem Details, and `config/keycloak/opes-realm-export.json`.
4. **PR 4 (`phase-1/pr-4-messaging-and-storage`):** Generic `OutboxEventPublisherPort` + Google Cloud Pub/Sub adapter (`GcpPubSubOutboxRelayAdapter`) tested against the Cloud Pub/Sub emulator, and `TenantObjectStoragePort` + Google Cloud Storage adapter (`GcsTenantObjectStorageAdapter`) for tenant-keyed export payloads.
5. **PR 5 (`phase-1/pr-5-terraform-gcp-infra`):** Terraform modules under `infra/terraform/` for Artifact Registry, Cloud Run (`opes-backend-staging`, `opes-backend-prod`, `opes-keycloak`), Cloud SQL PostgreSQL (HA + PITR), Cloud Storage, Pub/Sub topics/DLQs, Secret Manager, Workload Identity Federation, least-privilege service accounts, and Cloud Monitoring alerts.
6. **PR 6a & PR 6b (`phase-1/pr-6a-firestore-claims-and-isolation`, `phase-1/pr-6b-remove-hardcoded-admin-email`):**
   - **PR 6a:** Isolate demo users/header-auth strictly out of production builds (`server.ts`, `src/middleware/auth.ts`, `src/context/AuthContext.tsx`), add script/verification for `saas_admin` custom claim, and enforce `facilityId` isolation on `/patients/{patientId}` in `firestore.rules`.
   - **PR 6b:** After PR 6a is verified, remove the hardcoded admin email from `firestore.rules`.
