# API as a product: owner inputs (part 1: keys, rate limits, metering)

Everything below is a configurable PLACEHOLDER, not a decision. Nothing is enabled: the platform flag `opes.api-keys.enabled` defaults to false (no beans, filter or endpoints exist) and the per-tenant flag `api.keys` defaults to OFF (404 for admins, 401 for keys).

| Input | Placeholder (property) | Owner decision needed |
|---|---|---|
| Rate limit per key | 60 per minute (`opes.api-keys.per-key-per-minute`); per-client override column | Plan values (free sandbox vs paid tiers) |
| Rate limit per tenant | 600 per minute (`opes.api-keys.per-tenant-per-minute`) | Plan values |
| Key lifetime | default 90 days, max 365 (`default-ttl-days`, `max-ttl-days`) | Security policy |
| Rotation overlap | default 7 days, max 30 (`rotation-overlap-days`, `max-overlap-days`) | Security policy |
| Role of a key per product | none (`opes.api-keys.product-roles.<product>`) | Which staff-equivalent role, if any, each product scope acts as. Until set, role-gated endpoints answer 403 to keys. |
| Scope vocabulary | `<x-opes-product>` with read (GET/HEAD) or write (all methods); SMART on FHIR scopes come with plan 7.4 | Confirm read/write granularity |
| Product catalogue names | the `x-opes-product` values of openapi/opes-v1.json (platform excluded) | Map to the commercial product names in the spec (Patient & Health ID, Scheduling, ...) |
| Who may manage keys | tenant `admin` role only | A dedicated API-admin role? Separate approver? |
| Consent and per-call audit | not implemented | `ConsentPort` and immutable partner audit (plan 7.2) before any real patient data is exposed |
| Multi-instance limits | in-memory per instance | Redis (plan 7.2) before production traffic |
| Usage retention | events kept forever | Retention period; export to billing |
| Partner lifecycle (application, approval, DPA, certification) | not implemented | Legal text and process (plan 7.1) |
| Sensitive reads inside a product | `platform-governance` includes the governance audit-log and platform-audit entries; `analytics-ai` includes AI decisions | Confirm these may ever be granted to a partner key (they stay refused by role-gated services while product roles are unset) |
# API product: owner inputs (placeholders; nothing here is decided)

Part 2 of the API-as-a-product pass (webhooks, developer docs, SDK, sandbox). Part 1 (API keys, rate limiting, metering) may add its own rows to this file; the parent merges them.
Every value below exists in code as a configurable placeholder or is simply not built. Do not treat any number as an approved commercial or security term.

| # | Item | Placeholder / current behaviour | Property or place | Owner / reviewer |
|---|---|---|---|---|
| W1 | Who may manage webhooks | role `admin` only for every webhook operation (including reading deliveries) | `WebhookService.ROLES` | Product owner, security |
| W2 | Retry schedule and dead-letter | 8 attempts, 30 s base, doubling, 6 h cap | `opes.webhooks.retry-max-attempts / -base-seconds / -max-seconds` | Product owner (partner SLA) |
| W3 | Receiver timeout, batch, lease, fan-out lag | 10 s, 50, 300 s, 30 s | `opes.webhooks.http-timeout-seconds / batch / lease-seconds / fan-out-lag-seconds` | Engineering |
| W4 | Signing-secret key custody | AES-256-GCM key (base64, 32 bytes) from configuration; without it webhook creation fails (503) | `opes.webhooks.secret-key` (Secret Manager) | Security |
| W5 | Secret rotation | old secret stops immediately; no overlap window | `WebhookService.rotateSecret` | Product owner |
| W6 | Worker tenant directory | static list; RLS stops the worker discovering tenants | `opes.webhooks.worker.tenant-ids`, `opes.jobs.webhooks.enabled=false` | Platform/ops |
| W7 | Network egress | URL policy re-checks DNS before each send, but DNS can still change before the connection; production must restrict egress (egress proxy / VPC rules) | infra | Security, infra |
| W8 | Which event types a partner may receive | any catalogue type for any admin of the tenant; no per-partner allow-list, no consent check | n/a | Privacy officer (see CLINICAL_REVIEW_TODO) |
| W9 | Delivery-log retention / purge | kept indefinitely (attempts table is append-only) | n/a | Compliance |
| W10 | Endpoint verification handshake, custom headers, mTLS | not built | n/a | Product owner |
| D1 | Developer docs languages | English only generated; French/English guides required by the spec need translation | `scripts/generate-developer-docs.py` | Product owner |
| D2 | Docs hosting, changelog, status page, FAQ | not built (docs are Markdown in `docs/developer/`) | n/a | Product owner |
| S1 | SDK publishing | `sdk/typescript` is `private: true`; package name `@opeshealth/opes-api-sdk`, registry, licence and versioning policy are placeholders | `scripts/generate-typescript-sdk.py` | Product owner, legal |
| S2 | Java / Python SDKs | not built (openapi-generator not added) | n/a | Product owner |
| X1 | Sandbox lifecycle | one shared demo tenant `ten_opes_demo_sandbox`, seeded on demand with synthetic data when `opes.sandbox.seed.enabled=true` in demo/test/local only; no self-service sign-up, reset or per-partner sandbox | `SandboxSeeder`, `db/demo/platform/V1900-V1901` | Product owner |
| X2 | Partner credentials for the docs | authentication page describes bearer JWT only; partner OAuth clients / API keys come from part 1 | `docs/developer/authentication.md` | Product owner |
