# de-identified-research-data

Product slug: `de-identified-research-data`. 37 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/research-ctms/deid-exports` | listDeidExports |
| POST | `/api/v1/research-ctms/deid-exports` | createDeidExport |
| GET | `/api/v1/research-ctms/deid-exports/{id}` | getDeidExport |
| GET | `/api/v1/research-ctms/fhir/dead-letters` | listFhirDeadLetters |
| GET | `/api/v1/research-ctms/fhir/dead-letters/{id}` | getFhirDeadLetter |
| POST | `/api/v1/research-ctms/fhir/dead-letters/{id}/dismissal` | dismissFhirDeadLetter |
| POST | `/api/v1/research-ctms/fhir/dead-letters/{id}/replay` | replayFhirDeadLetter |
| POST | `/api/v1/research-ctms/fhir/ingest` | ingestFhirBundle |
| GET | `/api/v1/research-ctms/interop-partners` | listInteropPartners |
| POST | `/api/v1/research-ctms/interop-partners` | createInteropPartner |
| POST | `/api/v1/research-ctms/interop-partners/fhir-dry-run` | dryRunFhirBundle |
| GET | `/api/v1/research-ctms/interop-partners/{id}` | getInteropPartner |
| PUT | `/api/v1/research-ctms/interop-partners/{id}` | updateInteropPartner |
| GET | `/api/v1/research-ctms/licensing-agreements` | listLicensingAgreements |
| POST | `/api/v1/research-ctms/licensing-agreements` | createLicensingAgreement |
| GET | `/api/v1/research-ctms/licensing-agreements/{facilityId}` | getLicensingAgreement |
| PUT | `/api/v1/research-ctms/licensing-agreements/{facilityId}` | updateLicensingAgreement |
| POST | `/api/v1/research-ctms/licensing-agreements/{facilityId}/cash-payouts` | recordCashPayout |
| POST | `/api/v1/research-ctms/licensing-agreements/{facilityId}/in-kind-claims` | claimInKindCompensation |
| GET | `/api/v1/research-ctms/licensing-agreements/{facilityId}/ledger` | listLicensingLedger |
| POST | `/api/v1/research-ctms/licensing-agreements/{facilityId}/signature` | signLicensingAgreement |
| POST | `/api/v1/research-ctms/migrations` | runResearchMigration |
| POST | `/api/v1/research-ctms/pharmacy-dispensations/ingest` | ingestPharmacyDispensations |
| GET | `/api/v1/research-ctms/pharmacy-exports` | listPharmacyExports |
| POST | `/api/v1/research-ctms/pharmacy-exports` | createPharmacyExport |
| GET | `/api/v1/research-ctms/pharmacy-exports/preview` | previewPharmacyExport |
| POST | `/api/v1/research-ctms/pharmacy-exports/privacy-audit` | generatePharmacyPrivacyAudit |
| GET | `/api/v1/research-ctms/pharmacy-exports/{id}` | getPharmacyExport |
| GET | `/api/v1/research-ctms/pipelines` | listDeidPipelines |
| POST | `/api/v1/research-ctms/pipelines` | createDeidPipeline |
| GET | `/api/v1/research-ctms/pipelines/{id}` | getDeidPipeline |
| PUT | `/api/v1/research-ctms/pipelines/{id}` | updateDeidPipeline |
| POST | `/api/v1/research-ctms/pipelines/{id}/retirement` | retireDeidPipeline |
| GET | `/api/v1/research-ctms/scrubbing-logs` | listScrubbingLogs |
| POST | `/api/v1/research-ctms/scrubbing-logs` | recordScrubbingLog |
| GET | `/api/v1/research-ctms/scrubbing-logs/export` | exportScrubbingLogs |
| POST | `/api/v1/research-ctms/study-salts/{protocolId}/rotation` | rotateStudySalt |

### `GET /api/v1/research-ctms/deid-exports`

Operation: `listDeidExports`  
Tag: research_ctms

Holders of RESEARCH_DEID_EXPORT. Only jobs whose facilities the caller may access.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (queued, running, completed, failed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DeidExportJobPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/deid-exports`

Operation: `createDeidExport`  
Tag: research_ctms

CLINICAL-RISK. Runs the de-identification, consent gate, k-anonymity and residual-identifier scan in one transaction and records the payload artefact and its checksum. Never transmits or releases data. A gate that fails after acceptance leaves a failed job with a code and stores no payload.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DeidExportRequest`

| Field | Type | Required |
|---|---|---|
| `facilityIds` | array of string | yes |
| `intendedUse` | string | yes |
| `irbProtocol` | string | yes |
| `kAnonymityThreshold` | integer | yes |
| `pipelineId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created (completed or failed) | DeidExportJob |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/deid-exports/{id}`

Operation: `getDeidExport`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DeidExportJob |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/fhir/dead-letters`

Operation: `listFhirDeadLetters`  
Tag: interop_partners

FHIR_INGEST role. Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending_replay, replayed, dismissed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FhirDeadLetterPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/fhir/dead-letters/{id}`

Operation: `getFhirDeadLetter`  
Tag: interop_partners

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FhirDeadLetter |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/fhir/dead-letters/{id}/dismissal`

Operation: `dismissFhirDeadLetter`  
Tag: interop_partners

FHIR_INGEST role. Dismisses a pending entry and clears its stored payload.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Dismissed | FhirDeadLetter |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/fhir/dead-letters/{id}/replay`

Operation: `replayFhirDeadLetter`  
Tag: interop_partners

FHIR_INGEST role. Replays a pending entry (stored or corrected bundle). Success clears the stored payload; a still-invalid bundle leaves the entry pending (400).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FhirReplayRequest`

| Field | Type | Required |
|---|---|---|
| `bundle` | object | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Replayed | FhirIngestResult |
| 400 | Rejected bundle (OperationOutcome); kept in the dead-letter queue | FhirOperationOutcome |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/fhir/ingest`

Operation: `ingestFhirBundle`  
Tag: interop_partners

CLINICAL-RISK. FHIR_INGEST role. Ingests MedicationDispense resources idempotently (key facility::id). A bundle that fails validation is stored whole in the dead-letter queue and answers 400 with an OperationOutcome; nothing is invented for missing fields.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FhirIngestRequest`

| Field | Type | Required |
|---|---|---|
| `bundle` | object | yes |
| `facilityId` | string | yes |
| `facilityRegion` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Ingested | FhirIngestResult |
| 400 | Rejected bundle (OperationOutcome); kept in the dead-letter queue | FhirOperationOutcome |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/interop-partners`

Operation: `listInteropPartners`  
Tag: interop_partners

Admin only; flag api.interop_partners.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | InteropPartnerPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/interop-partners`

Operation: `createInteropPartner`  
Tag: interop_partners

Admin only. Records a partner endpoint; nothing is called.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InteropPartnerCreateRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `baseUrl` | string | yes |
| `name` | string | yes |
| `protocol` | string (HL7-FHIR-R4, DHIS2-REST, MINSANTE-MPI-SOAP/REST) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | InteropPartnerView |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/interop-partners/fhir-dry-run`

Operation: `dryRunFhirBundle`  
Tag: interop_partners

Admin only. DRY RUN: validates the structure of a FHIR R4 Bundle; stores nothing, calls nothing.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Validation result | FhirDryRunResult |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/interop-partners/{id}`

Operation: `getInteropPartner`  
Tag: interop_partners

Admin only. ETag carries the version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Partner | InteropPartnerView |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/interop-partners/{id}`

Operation: `updateInteropPartner`  
Tag: interop_partners

Admin only; If-Match required (409 on mismatch).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `InteropPartnerUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `baseUrl` | string | yes |
| `name` | string | yes |
| `protocol` | string (HL7-FHIR-R4, DHIS2-REST, MINSANTE-MPI-SOAP/REST) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | InteropPartnerView |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/licensing-agreements`

Operation: `listLicensingAgreements`  
Tag: research_ctms

Admin, research officer, platform admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LicensingAgreementPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/licensing-agreements`

Operation: `createLicensingAgreement`  
Tag: research_ctms

FINANCE/LEGAL-RISK. Admin only. Starts pending_signature with zero balance (TypeScript invented 4,200 records and 21,000 XAF). One agreement per facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `LicensingAgreementRequest`

| Field | Type | Required |
|---|---|---|
| `cashPerHundredRecordsXaf` | integer (int64) | yes |
| `compensationModel` | string (cash_xaf, medication_shipment, hospital_beds, diagnostic_equipment, hybrid_split) | yes |
| `complianceStandard` | string (HIPAA_SAFE_HARBOR, AU_DATA_CONVENTION_MINSANTE, GDPR_HEALTH_COMPLIANT) | yes |
| `enforceSafeHarborDeidentification` | boolean | no |
| `facilityCode` | string | yes |
| `facilityId` | string | yes |
| `facilityName` | string | yes |
| `hybridCashPercentage` | integer or null | no |
| `hybridInKindPercentage` | integer or null | no |
| `licenseType` | string (Academic & Clinical Research License, Public Health & Epidemiological Surveillance License, Commercial Life Sciences & AI Training License, Enterprise Research & Public Health License, Academic Non-Profit Grant, Restricted Surveillance Only) | yes |
| `preferredInKindCategory` | string or null (Medications, Beds & Furniture, Diagnostic Equipment) | no |
| `preferredPartnerId` | string or null | no |
| `prohibitReidentificationClause` | boolean | no |
| `purposesAllowed` | array of string (epidemiological_surveillance, pharmacovigilance_amr, academic_clinical_research, supply_chain_logistics, commercial_ai_training) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | LicensingAgreement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/licensing-agreements/{facilityId}`

Operation: `getLicensingAgreement`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | LicensingAgreement |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/licensing-agreements/{facilityId}`

Operation: `updateLicensingAgreement`  
Tag: research_ctms

Admin only. Partial update; the sealed terms of an active agreement are frozen.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |

Request body: `LicensingAgreementUpdate`

| Field | Type | Required |
|---|---|---|
| `compensationModel` | string or null (cash_xaf, medication_shipment, hospital_beds, diagnostic_equipment, hybrid_split) | no |
| `complianceStandard` | string or null (HIPAA_SAFE_HARBOR, AU_DATA_CONVENTION_MINSANTE, GDPR_HEALTH_COMPLIANT) | no |
| `hybridCashPercentage` | integer or null | no |
| `hybridInKindPercentage` | integer or null | no |
| `licenseType` | string or null (Academic & Clinical Research License, Public Health & Epidemiological Surveillance License, Commercial Life Sciences & AI Training License, Enterprise Research & Public Health License, Academic Non-Profit Grant, Restricted Surveillance Only) | no |
| `preferredInKindCategory` | string or null (Medications, Beds & Furniture, Diagnostic Equipment) | no |
| `preferredPartnerId` | string or null | no |
| `purposesAllowed` | array of string (epidemiological_surveillance, pharmacovigilance_amr, academic_clinical_research, supply_chain_logistics, commercial_ai_training) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | LicensingAgreement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/licensing-agreements/{facilityId}/cash-payouts`

Operation: `recordCashPayout`  
Tag: research_ctms

FINANCE-RISK. Admin only, active agreements only. Records the payout instruction against the balance; NO payment is executed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `CashPayoutRequest`

| Field | Type | Required |
|---|---|---|
| `accountDetails` | string | yes |
| `amountXaf` | integer (int64) | yes |
| `payoutMethod` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | LicensingLedgerEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/licensing-agreements/{facilityId}/in-kind-claims`

Operation: `claimInKindCompensation`  
Tag: research_ctms

FINANCE-RISK. Admin only, active agreements only. Deducts the catalogue value; out-of-stock products and non-positive quantities are rejected.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `InKindClaimRequest`

| Field | Type | Required |
|---|---|---|
| `productId` | string | yes |
| `quantity` | integer | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Claimed | LicensingLedgerEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/licensing-agreements/{facilityId}/ledger`

Operation: `listLicensingLedger`  
Tag: research_ctms

Insert-only trail of accruals, payouts and in-kind claims, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | LicensingLedgerPage |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/licensing-agreements/{facilityId}/signature`

Operation: `signLicensingAgreement`  
Tag: research_ctms

Admin only. pending_signature -> active; seals the terms with a real SHA-256 hash.

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | path | yes | string |

Request body: `LicensingSignRequest`

| Field | Type | Required |
|---|---|---|
| `signatoryDirectorName` | string | yes |
| `signatoryTitle` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Signed | LicensingAgreement |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/migrations`

Operation: `runResearchMigration`  
Tag: research_ctms

Admin only; flag api.research_ctms. Idempotent (existing ids skipped, never overwritten). Licensing: whole XAF only (fractional or negative rejected, never rounded); a signed agreement's seal is re-computed with the server algorithm and a mismatch is rejected ('seal mismatch'), never re-sealed; deliveries become insert-only ledger rows. Scrubbing log: insert-only; reasons name fields, never free text. Pipelines: a pipeline without a storable salt is rejected, no salt is generated; salts never appear in reasons, events or the report.

Request body: `ResearchMigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | ReconciliationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pharmacy-dispensations/ingest`

Operation: `ingestPharmacyDispensations`  
Tag: research_ctms

Admin or research officer. Idempotent per FHIR external key (replays skip duplicates). A rejected bundle is dead-lettered. No price is invented: cost stays null unless a unit price is configured. The bundle is validated strictly against FHIR R4 JSON typing (object Bundle, string elements as JSON strings, decimals as JSON numbers, required subject / medication code and name / quantity > 0, bounded lengths); nothing is defaulted or coerced. facilityId is required unless the caller is scoped to exactly one facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PharmacyIngestRequest`

| Field | Type | Required |
|---|---|---|
| `bundle` | object | yes |
| `facilityId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ingested | PharmacyIngestResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pharmacy-exports`

Operation: `listPharmacyExports`  
Tag: research_ctms

Holders of RESEARCH_DEID_EXPORT. Newest first; only jobs whose facilities the caller may access.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PharmacyExportJobPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pharmacy-exports`

Operation: `createPharmacyExport`  
Tag: research_ctms

CLINICAL-RISK. Generates a drug-betterment or epidemiological dataset from FHIR-ingested dispensations with the study-protocol salt, k-anonymity and a residual identifier scan, in one transaction; records the artefact, the scrubbing-log entry and the audit trail. Never returns, downloads or releases the payload. AI-training and clinical-research datasets need encounters (no Java source) and are refused.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PharmacyExportRequest`

| Field | Type | Required |
|---|---|---|
| `exportCategory` | string (drug_betterment_pharmacology, epidemiological_surveillance) | yes |
| `facilityIds` | array of string | yes |
| `intendedUse` | string | yes |
| `irbProtocol` | string | yes |
| `kAnonymityThreshold` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created (completed or failed) | PharmacyExportJob |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pharmacy-exports/preview`

Operation: `previewPharmacyExport`  
Tag: research_ctms

Holders of RESEARCH_DEID_EXPORT. Aggregate counts only (cells below 5 suppressed); the TypeScript row-level preview stream is not ported (D139).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityIds` | query | yes | string |
| `drugCategory` | query | no | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Aggregates | PharmacyExportPreview |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pharmacy-exports/privacy-audit`

Operation: `generatePharmacyPrivacyAudit`  
Tag: research_ctms

Holders of RESEARCH_DEID_EXPORT. Category privacy audit with counts from the real dispensations; audited.

Request body: `PharmacyPrivacyAuditRequest`

| Field | Type | Required |
|---|---|---|
| `exportCategory` | string (clinical_medicine_research, ai_machine_learning_training, drug_betterment_pharmacology, epidemiological_surveillance, health_economics_supply_chain) | yes |
| `facilityIds` | array of string | yes |
| `irbProtocol` | string | yes |
| `outputFormat` | string (csv, json, jsonl, sql, fhir_json) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Audit report | PharmacyPrivacyAudit |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pharmacy-exports/{id}`

Operation: `getPharmacyExport`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PharmacyExportJob |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pipelines`

Operation: `listDeidPipelines`  
Tag: research_ctms

Configuration only. Retired pipelines are hidden unless includeRetired.

| Parameter | In | Required | Type |
|---|---|---|---|
| `presetOrigin` | query | no | string (hipaa_safe_harbor, strict_ai_corpus, pharmacovigilance_regional, custom) |
| `includeRetired` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | DeidPipelinePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pipelines`

Operation: `createDeidPipeline`  
Tag: research_ctms

Admin or research officer. Configuration only: running a pipeline is not part of this API.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `DeidPipelineRequest`

| Field | Type | Required |
|---|---|---|
| `ageStrategy` | string (safe_harbor_5yr_90plus, decade_10yr_90plus, broad_lifecycle_strata, suppress_age) | yes |
| `customRules` | array of object | no |
| `description` | string or null | no |
| `geoStrategy` | string (region_only, country_only, redact_all_geo) | yes |
| `name` | string | yes |
| `presetOrigin` | string (hipaa_safe_harbor, strict_ai_corpus, pharmacovigilance_regional, custom) | yes |
| `pseudonymPrefix` | string | yes |
| `pseudonymSalt` | string or null | no |
| `standardRules` | object | yes |
| `temporalStrategy` | string (year_quarter_offset, year_only, epi_week, redact_all_dates) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | DeidPipeline |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/pipelines/{id}`

Operation: `getDeidPipeline`  
Tag: research_ctms

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DeidPipeline |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/research-ctms/pipelines/{id}`

Operation: `updateDeidPipeline`  
Tag: research_ctms

Admin or research officer (role checked before the body). Full replacement of the editable fields in place; the origin never changes and an omitted salt keeps the stored one. If-Match (the pipeline version) is required: 428 without it, 412 when it is stale. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `DeidPipelineRequest`

| Field | Type | Required |
|---|---|---|
| `ageStrategy` | string (safe_harbor_5yr_90plus, decade_10yr_90plus, broad_lifecycle_strata, suppress_age) | yes |
| `customRules` | array of object | no |
| `description` | string or null | no |
| `geoStrategy` | string (region_only, country_only, redact_all_geo) | yes |
| `name` | string | yes |
| `presetOrigin` | string (hipaa_safe_harbor, strict_ai_corpus, pharmacovigilance_regional, custom) | yes |
| `pseudonymPrefix` | string | yes |
| `pseudonymSalt` | string or null | no |
| `standardRules` | object | yes |
| `temporalStrategy` | string (year_quarter_offset, year_only, epi_week, redact_all_dates) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | DeidPipeline |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | Stale If-Match |  |
| 428 | If-Match missing |  |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/pipelines/{id}/retirement`

Operation: `retireDeidPipeline`  
Tag: research_ctms

Replaces the TypeScript hard delete. Only custom pipelines can be retired.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Retired | DeidPipeline |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/scrubbing-logs`

Operation: `listScrubbingLogs`  
Tag: research_ctms

Holders of the RESEARCH_DEID_EXPORT permission. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (clinical_medicine_research, ai_machine_learning_training, drug_betterment_pharmacology, epidemiological_surveillance, health_economics_supply_chain, pharmacy_safe_harbor, pharmacy_authorized_identified, batch_custom_pipeline) |
| `operationType` | query | no | string (RESEARCH_EXPORT_DOWNLOAD, RESEARCH_EXPORT_CLIPBOARD, PHARMACY_DATASET_DOWNLOAD, BATCH_PIPELINE_DOWNLOAD) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ScrubbingLogPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/scrubbing-logs`

Operation: `recordScrubbingLog`  
Tag: research_ctms

Appends a non-sensitive audit entry; entries are never changed or removed. No PHI is stored.

Request body: `ScrubbingLogRequest`

| Field | Type | Required |
|---|---|---|
| `categoryLabel` | string | yes |
| `certificateDigestShort` | string | yes |
| `complianceStandard` | string | yes |
| `operationType` | string (RESEARCH_EXPORT_DOWNLOAD, RESEARCH_EXPORT_CLIPBOARD, PHARMACY_DATASET_DOWNLOAD, BATCH_PIPELINE_DOWNLOAD) | yes |
| `outputFormat` | string (json, csv, sql, jsonl, fhir_json) | yes |
| `piiFieldsScrubbedCount` | integer (int64) | yes |
| `recordCount` | integer (int64) | yes |
| `rulesApplied` | array of string | no |
| `schemaValidationStatus` | string (VERIFIED, NOT_APPLICABLE) | yes |
| `selectedCategory` | string (clinical_medicine_research, ai_machine_learning_training, drug_betterment_pharmacology, epidemiological_surveillance, health_economics_supply_chain, pharmacy_safe_harbor, pharmacy_authorized_identified, batch_custom_pipeline) | yes |
| `timestamp` | string or null (date-time) | no |
| `zeroPhiAttested` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | ScrubbingLogEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/research-ctms/scrubbing-logs/export`

Operation: `exportScrubbingLogs`  
Tag: research_ctms

Holders of the RESEARCH_DEID_EXPORT permission. Non-sensitive ledger metadata only (CSV or JSON).

| Parameter | In | Required | Type |
|---|---|---|---|
| `format` | query | no | string (csv, json) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Export | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/research-ctms/study-salts/{protocolId}/rotation`

Operation: `rotateStudySalt`  
Tag: research_ctms

Admin only. Starts a new salt version: new pseudonyms are unlinkable to earlier versions by design; issued pseudonyms stay tied to their version. The salt value is never returned.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |
| `protocolId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rotated | StudySaltRotation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
