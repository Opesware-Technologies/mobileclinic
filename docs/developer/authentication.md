# Authentication

All endpoints require `Authorization: Bearer <JWT>` (security scheme `bearerAuth`: bearer, format JWT).

- The tenant is taken from the verified token only. A request can never select another tenant through a header or a body field; all data access is isolated per tenant by the database (row-level security).
- Facility-restricted users see only the facilities named in their token; organisation-wide records are visible to every user of the tenant.
- Roles are enforced by the server per operation (see each operation's description, for example "Admin only").
- Sensitive actions may require a recent second factor (step-up); the server answers `403` when it is missing.

## Partner credentials

Partner-specific credentials (OAuth 2.0 client credentials, SMART on FHIR scopes, API keys) are a separate workstream and are not described here until they are released. Open decisions are tracked in `docs/API_PRODUCT_OWNER_INPUTS.md`.
