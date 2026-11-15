# Production readiness audit, group G4 (modules 85, 86, 87, 89, 90, 91, 92, 95)

Audited against origin/main f984eba. Vocabulary: MIGRATING = exact port of existing TypeScript; BUILDING = greenfield from the blueprint. Anything touching privacy, consent, retention, external partners or money is configurable, default-deny, and listed in `docs/CLINICAL_REVIEW_TODO.md` (section "G4"). Flyway range reserved for this group: V35600 to V35799 (none used yet). Decision numbers reserved: D975 to D999.

Status: AUDIT AND PLAN ONLY. No module in this group has been finished by this PR. See "Honest status" at the end.

## 85 Multi-tenant admin and subscription
Done (Java): tenants, per-tenant flags, control plane (`platform/control-plane/*`: tenants, plans, usage, health, impersonation with audit, first admin), platform price catalogue and overrides, readiness and CSV (D850-D857), tenant offboarding export doc.
TypeScript with no Java home (MIGRATING):
- `recordPlatformSubscription` / `getPlatformSubscriptions` (src/db/offlineSqlEngine.ts ~3330): payment record per hospital (hospitalName, planName, amount, provider), id `sub-<ms>`, newest first, audit `UPDATE_SYSTEM_CONFIG`. The amount is payer-entered data, not a price; keep it a typed record with no literal amounts.
- `toggleFacilityStatus` (~4241): subscription status transition with global audit `STATUS_TOGGLED` (previous to new status). Java has tenant suspend/activate in the control plane; parity of the status vocabulary and audit text must be checked before closing.
- `getOmniscientMasterRecords` (~4360): cross-facility patient and encounter observatory. Cross-tenant PHI read: NOT to be ported as written (it round-robins demo patients to tenants). Owner/legal decision; default-deny, platform admin only, aggregate counts at most.
- `deleteTenantHospital`: already decided, see CLINICAL_REVIEW_TODO "Hard tenant delete" (not built; deactivate instead).
Beyond TypeScript (BUILDING): nothing required.
Plan: typed `platform.subscription_payment` (tenant-first index, forced RLS), POST/GET under `api.platform_admin`, Idempotency-Key, audit, outbox `subscription.payment.recorded`, importer for legacy records, golden vectors from the TS (ordering, audit text).

## 86 Interoperability and API gateway
Done: OpenAPI contract, generated TS types, developer docs and SDK (D115-D119), API keys, scopes, rate limits, metering (D110-D114), outbound webhooks with retry policy and dispatcher (V1750, `WebhookDispatcher`, `WebhookRetryPolicy`), FHIR R4 bundle export port with golden vectors (D592, `FhirBundleController`), `ApiProducts`.
TypeScript with no Java home (MIGRATING): FHIR ingest, `runMockInteropTest`, dead-letter replay (BR-021, Firestore based; Java has webhook retries but a replay endpoint is unconfirmed).
Beyond TypeScript (BUILDING): HL7 v2 and DICOM adapters need an external partner and owner decision (HAPI not in build, BLOCKERS). Build only a partner endpoint registry, default-deny, empty by default.
Plan: confirm webhook dead-letter table and add replay endpoint; FHIR ingest as dry-run validator first (no writes); real ingest only behind a per-tenant partner allow-list.

## 87 Security, privacy and compliance
Done: forced RLS and RlsTenantIsolationTest, Keycloak JWT converter, ProductionSecurityGuard, StepUpMfaService, hash-chained audit with verify, audit-log-entries API, role catalogue, user memberships.
TypeScript with no Java home: RBAC matrix and server permission map BR-023 (largely replaced by `expected-roles.json` and the role catalogue; line-by-line parity check owed), zero-PHI client isolation flag (frontend), biometrics/login (replaced by Keycloak, identity bridge decision).
Beyond TypeScript (BUILDING, legal): data subject access and erasure workflow, retention schedules, break-glass access. All policy: configurable and default-deny only after owner sign-off.
Plan: BR-023 parity audit; retention-policy table (empty, no durations); read-only access-review report.

## 89 Developer marketplace and white-label
Done: API keys and scopes, metering, webhooks, developer docs, SDK, sandbox seeder.
TypeScript: none. BUILDING: partner registry, plugin catalogue, white-label settings (display name, logo reference, colours; no legal text), per-plan quotas. Quota and billing numbers are UNSET placeholders. Inputs: `docs/API_PRODUCT_OWNER_INPUTS.md`.

## 90 Terminology service
Done: `governance.terminology_concept` typed, API, generic owner-file importer (D444, `TerminologyImportsController`).
TypeScript: nothing further. BUILDING: code system and version records, concept search (tenant-first prefix index), concept maps between systems (data, empty by default). No code lists bundled (licensing, clinical content).

## 91 Form builder and workflow/rules engine
Done: versioned forms, submissions, rule registry, sync handlers.
TypeScript only records and toggles rules (`triggerCount` never moves); nothing to port. BUILDING: validation of submissions against the stored form version. A rule EVALUATOR would encode clinical or business rules and is NOT built until the owner supplies semantics.

## 92 Notification and messaging engine
Done: templates with render parity, dispatch log, provider port that fails closed, retries with backoff, scheduling (D441-D443).
Remaining: real provider adapters are owner-supplied (no secrets in repo); consent and quiet hours are policy (no send without recorded consent, default deny); delivery receipts; outbox event on dispatch.

## 95 Observability, backup and DR
Done: health probes, graceful shutdown, log-redaction test, Micrometer (`MicrometerOpesMetrics`, `ObservabilityConfig`), OPERATIONS.md, backup rehearsal doc, preflight script, Dockerfile.
Not possible here: Terraform validation, DR drills, status page (infrastructure; forbidden). BUILDING (safe): metrics for outbox lag, sync backlog and webhook failures; alert-rule documentation.

## Honest status
This pass delivered the audit, the plan and the policy list only. Nothing was migrated or built in Java; no migration V35600+ was added; no tests were added. Suggested PR order, at most three modules each: (1) 85 + 89 + 90, (2) 86 + 91 + 92, (3) 87 + 95.
