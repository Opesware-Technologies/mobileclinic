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
