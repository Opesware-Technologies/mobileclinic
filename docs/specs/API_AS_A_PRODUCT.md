# API AS A PRODUCT (owner spec, binding)

Positioning:     The OPES API is a product in its own right, offered to partners
                 (insurers, mutuelles, labs, pharmacies, imaging centres, EMR/HIS
                 vendors, NGOs, government programmes, Opescare network apps).
Contract:        OpenAPI 3.1 is the single source of truth; public docs, SDKs and
                 the TypeScript client are generated from it.
Products:        APIs grouped into products with their own docs and scopes:
                 Patient & Health ID, Scheduling, Clinical records (FHIR R4),
                 Lab & imaging results, e-Prescribing & pharmacy, Billing &
                 claims, Payments (mobile money), Public health reporting,
                 De-identified research data.
Developer portal: Self-service sign-up, API reference, guides and tutorials
                 (French/English), sandbox tenant with synthetic data, API key and
                 OAuth client management, usage dashboard, changelog, status page.
Access & security: OAuth 2.0 client credentials and SMART on FHIR scopes per partner;
                 per-tenant patient consent checked on every partner call; every
                 call audited.
Plans:           Free sandbox, paid production tiers with quotas and rate limits;
                 usage metering per partner feeding Opesware billing.
Versioning:      /api/v1, /api/v2; published deprecation policy (minimum notice
                 period), Deprecation and Sunset headers, migration guides.
Reliability:     Published SLA per plan, uptime and latency targets, status page,
                 incident notifications to partners.
Quality:         Contract tests in CI; no breaking change without a new version;
                 consistent errors (RFC 9457), pagination, idempotency and webhooks
                 (signed, retried, with delivery logs).
Partner lifecycle: Application and approval, legal terms and data-processing
                 agreement, certification test before production access,
                 suspension and offboarding.
Analytics:       Calls, errors, latency and adoption per API product and per
                 partner; feedback loop into the roadmap.
Support:         Partner support channel, response targets per plan, developer
                 community or FAQ.
