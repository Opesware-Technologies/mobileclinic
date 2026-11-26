# OPES Health Network: assumed contract (stub)

Status: **placeholder**. The OPES Health Network documentation has not been delivered yet. This file records what the
platform currently ASSUMES so that the owner's documentation can replace it section by section. Nothing here calls a real
network: the shipped adapter is `DisabledHealthNetworkAdapter` (`configured() = false`).

## Where it plugs in

- Port: `com.opeshealth.patient_access.application.network.HealthNetworkPort`
  - `configured()`: false until a real adapter exists.
  - `resolveHealthId(healthIdRef, NetworkRequest)` -> `Optional<NetworkPatientSummary>`: a patient ID carried by an NFC
    health ID card that is NOT registered in this tenant.
  - `fetchSummary(networkPatientId, NetworkRequest)` -> FHIR R4 `Bundle` JSON (type `collection`) with `Patient`,
    `AllergyIntolerance`, `Condition`, `MedicationStatement`, `Immunization`. Not exposed over the API yet.
- Caller: `HealthIdTagService.resolve` (`POST /api/v1/patient-access/health-id-tags/resolve`). A card whose signature is
  valid but whose reference is unknown locally goes to the network; with the disabled adapter the API answers
  `outcome: network_not_configured`.
- Test double: `src/test/java/com/opeshealth/mobile/FakeHealthNetworkAdapter.java` (tests only). The mobile demo mode answers
  on-device (`mobile/src/demo/demo.ts`).

## Configuration

| Property | Env | Default | Notes |
|---|---|---|---|
| `opes.health-network.enabled` | `OPES_HEALTH_NETWORK_ENABLED` | `false` | When true today, only a warning is logged (no adapter yet). |
| `opes.health-network.base-url` | `OPES_HEALTH_NETWORK_BASE_URL` | empty | https only. |
| `opes.health-network.client-id` | `OPES_HEALTH_NETWORK_CLIENT_ID` | empty | Not a secret. |
| (secret) | `OPES_HEALTH_NETWORK_CLIENT_SECRET` or mTLS key material | none | Environment / secret manager only, never in YAML. |

## Assumptions to confirm or replace

1. **Patient ID.** The network identifies a person by an opaque reference. We assume the 128-bit `healthIdRef` written on the
   NFC card (inside the signed token `v1.<healthIdRef>.<keyId>.<sig>`) is either the network ID itself or resolvable by the
   network. Open question: who mints the reference (the issuing facility or the network) and how cards issued by another
   facility are verified (today the HMAC key is per deployment, so a card from another deployment fails signature checks
   and never reaches the network; a network-wide signature scheme, e.g. an asymmetric network key, is needed).
2. **Interoperability format.** FHIR R4 JSON (`application/fhir+json`), resources listed above, IPS-like summary.
3. **Purpose of use.** Every request carries a purpose of use (`treatment` or `emergency`, mapped to HL7 v3 `TREAT` /
   `ETREAT`), the requesting tenant, facility and actor. The API accepts `purposeOfUse` on resolve (default `treatment`).
4. **Consent.** TODO: the network's consent model (patient opt-in, break-glass for `emergency`, consent receipts).
5. **Authentication.** TODO: OAuth 2.0 client credentials (`client-id` + secret from env) or mutual TLS; token audience and
   scopes to be defined by the network.
6. **Audit.** Every network lookup is written to the governance audit trail as `NFC_RESOLVE` (ids and outcome only, never the
   token or clinical content). The network is expected to keep its own access log.
7. **No silent copy.** Network data is displayed, never stored. Importing it into the local record is an explicit clinician
   action that is NOT built yet (TODO: import with provenance, reconciliation of allergies and medications).
8. **Errors and latency.** TODO: timeouts, retries, circuit breaker, and how "patient not found" differs from "network down".

## Replacing the stub

Implement `HealthNetworkPort` in `patient_access/infrastructure/network/`, register it as a bean (the default bean in
`MobilePatientConfig` is `@ConditionalOnMissingBean`), keep secrets in the environment, add contract tests against the
network's sandbox, then update this file.
