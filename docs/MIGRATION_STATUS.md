# MIGRATION STATUS (Java coverage of the 100 blueprint modules)

As of 2026-11-18, `origin/main` (b2e99076). Per-module evidence (controller, migration) is in `docs/CHECKLIST_GAP_REPORT.md`; every path there was verified on main. Recently merged: #246 (scheduling and patient queue), #289 (operations pack 60-69, 72, 73, 75), #286 (specialty 13, 15, 25-27, 30, 31; standards 32-41, 44, 49, 54, 56, 57; governance 77-80, 82, 83, 93, 96-99), and before them #247, #248, #288, #241, #243, #237, #235, #242.

## Counts on main
| Class | Count | Modules |
|---|---|---|
| TYPED | 93 | 1-19, 21, 23-28, 30-57, 60-93, 95-99 |
| REGISTER | 6 | 20, 22, 29, 58-59, 100 |
| OUT | 1 | 94 |

`ApiModules.ALL` on main has 92 module flags.

## Open PR, not on main (queued to merge)
| PR | Adds | Modules |
|---|---|---|
| #255 | W3: lab/radiology, inpatient controls, consultation records | 5, 12, 14, 18, 19 |
| #232 | Keycloak SPA PKCE login | 87 |
| #249 | patient-scoped invoice list | 51 |
| #230 | provider delivery receipts | 92 |
| #239 | sync review health, If-Match/Idempotency-Key | 88 |
| #250 | IDSR, malaria, NCD, EPI standards | 42, 43, 45 |
| #258 | inbox task-creation rules | 6 |
| #266 | KDIGO CKD staging | 29 |
| #294 | FHIR ingest dead-letter replay (BR-021), pharmacy | 16, 86 |
| #251 | telehealth video, AI port, clinical media registry | 47, 84, 100 |
| #292 | master-record counts, RBAC If-Match | 85, 87 |
| #252 | MoMo/Orange collections, SMS/WhatsApp adapters | 48, 53, 92 |
| #253 | lab analyser interface, DICOMweb, device interop | 12, 14, 86 |

Other open PRs:
- #244 (payments, patient invoices): superseded by #249 for the invoice list.
- Drafts #259, #261-#264, #268-#284: per-module drafts whose content landed on main through #286; nothing further to merge.
- #256, #285: gap-report refreshes, folded into this rewrite.

## TypeScript logic with no Java home on main
1. `server.ts` export jobs (`/api/exports/privacy-audit`, `/generate`, `/preview-stream`, `/jobs`) and category datasets; `FhirBundleController` covers the bundle export only. `/api/fhir/ingest` with dead-letter replay (BR-021) exists only in the legacy `platform_saas` scaffold (#294 queued).
2. Study-protocol salts: table V13000, no Java consumer (D460, deferred).
3. `getCoverageClusters` (FieldCoverageMap, PrivacyExposureMap): no read model. `getAgeBracketStats` is ported (`PatientsController`, #214).
4. Tenant/facility admin: `toggleFacilityStatus`, `getOmniscientMasterRecords` (#292 queued), full facility provisioning.
5. Identity: users/login/biometrics replaced by Keycloak (SPA login in #232 queued); `rbacRoles` matrix edits beyond `PermissionMap` (BR-023, partial).
6. Offline-engine tooling not ported by design: SQL/JSON dump and restore, conflict simulation, cloud-recovery simulation, demo mode.
7. No provider contracts: MoMo/Orange and SMS/WhatsApp adapters exist only in #252; HL7v2/DICOM wire protocols only in #253.

## Node server retirement (server.ts)

Every `/api/*` route in `server.ts` is marked `@deprecated` with its Java replacement. The React app now calls the Java `/api/v1`
endpoint when the tenant's module flag is ON (typed client `src/api/researchExportsApi.ts`, plus `researchOpsApi.ts`); with the flag OFF
it keeps the old Node call and its offline fallback, so nothing changes until a tenant is switched over. Static/SPA serving in
`server.ts` is not backend logic and is out of scope. Owner action after a test deploy: delete the routes below (or `server.ts` and
serve `dist/` from any static host), then remove the flag-OFF Node branches in `PharmacyDataEngineView.tsx`.

| Node route (deprecated) | Java replacement | Flag | SPA caller switched |
|---|---|---|---|
| GET /api/health | Spring Boot `/actuator/health` | none | not called |
| POST /api/auth/step-up | **removed** (D6040): identified mode uses the IdP MFA (`identity/me` mfaVerified, Keycloak `amr`) | - | yes (route deleted from server.ts; SPA never calls it) |
| GET /api/exports/preview-stream | GET /api/v1/research-ctms/pharmacy-exports/preview | research_ctms | yes (server panel in the export studio, aggregates only) |
| POST /api/exports/generate | POST /api/v1/research-ctms/export-jobs, POST /api/v1/research-ctms/deid-exports | export_jobs / research_ctms | no (best-effort upgrade of a local package; local package kept) |
| POST /api/exports/jobs | POST /api/v1/research-ctms/export-jobs | export_jobs | yes |
| GET /api/exports/jobs/:jobId | GET /api/v1/research-ctms/export-jobs/{id} | export_jobs | yes |
| GET /api/exports/jobs/:jobId/download | POST .../export-jobs/{id}/download-links, GET .../export-jobs/{id}/download | export_jobs | yes (FHIR bundle) |
| POST /api/exports/privacy-audit | POST /api/v1/research-ctms/pharmacy-exports/privacy-audit | research_ctms | yes (server record; on-screen report stays local) |
| POST /api/exports/fhir-bundle | POST /api/v1/research-ctms/export-jobs with `format: fhir` (D6041) | export_jobs | yes (job, download link, download; 409 SOURCE_NOT_MODELLED keeps the local package) |
| GET/POST /api/pipelines | GET/POST/PUT /api/v1/research-ctms/pipelines | research_ctms | yes: POST once, then PUT with If-Match (D6042) |
| GET /api/licensing-agreements | GET /api/v1/research-ctms/licensing-agreements | research_ctms | already via ResearchOpsPanels |
| POST /api/admin/rotate-study-salt | POST /api/v1/research-ctms/study-salts/{protocolId}/rotation | research_ctms | yes |
| POST /api/exports/scrub-notes-ner | POST /api/v1/analytics-ai/ner-scrub-requests | analytics_ai | yes |
| POST /api/fhir/ingest | POST /api/v1/research-ctms/fhir/ingest | research_ctms | yes |
| GET /api/fhir/dead-letters | GET /api/v1/research-ctms/fhir/dead-letters | research_ctms | not called |
| POST /api/fhir/dead-letters/:id/replay | POST /api/v1/research-ctms/fhir/dead-letters/{id}/replay | research_ctms | yes |
| GET/POST /api/scrubbing-logs | GET/POST /api/v1/research-ctms/scrubbing-logs | research_ctms | POST yes |

Owner decisions applied 2026-11-18 (docs/DECISIONS_LOG.md D6040-D6044):
- **Step-up MFA** (`/api/auth/step-up`): removed, not ported (it accepted any 4-8 digit code). Identified mode relies on the IdP MFA
  (Keycloak `amr` otp/mfa -> `identity/me` mfaVerified); without it the SPA asks the user to sign in again with two-factor.
- **Research FHIR R4 bundle export**: Java export jobs produce a de-identified Bundle (`format: fhir`): Patient (pseudonym only) and
  MedicationDispense (stored dispensations); anything without a Java source is 409 SOURCE_NOT_MODELLED.
- With the facility scope "all" the SPA asks the user to pick one facility before an export job, FHIR bundle, FHIR ingest or privacy
  audit runs against Java (EN/FR).
- The export studio's pharmacy panel uses `/api/v1/research-ctms/pharmacy-exports` (preview, privacy audit, dataset records).
