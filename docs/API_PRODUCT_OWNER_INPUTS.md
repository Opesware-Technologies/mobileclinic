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
