# Frontend wiring status (per-tenant `api.<module>` flag pattern)

Audited against `openapi/opes-v1.json` on 2026-11-15. "Contract" = a typed path exists in the OpenAPI file. "Wired" = a screen uses it behind the flag (flag OFF = old offline path, unchanged). All data below is synthetic.

| Screen | Contract in openapi? | Wired? | Next action |
|---|---|---|---|
| DoctorConsultation prescriptions | Yes: `/api/v1/orders-medication/prescription-orders` | Yes, draft PR `fe/doctor-rx-lifecycle` (based on `fe/rx-lifecycle-fefo`, PR #206, not yet on main) | Merge #206 first |
| Staff shifts (ResourcePlanner) | Yes: `/api/v1/workforce/staff-shifts` (+ `/start`, `/completion`, `/absence`) | No: needs a typed client in `workforceApi.ts` plus a source hook; UI fields map 1:1 to `StaffShiftRequest` (userId, userName, startTime, endTime, role, assignedArea) | Frontend task, flag `api.workforce`. Gap: the UI sends a user name only; the contract also requires `userId`. |
| TB DOTS (SpecializedClinics) | Yes: `/api/v1/specialties/tb-dots-records` | No: needs client in `specialtiesApi.ts` | Frontend task, flag `api.specialties`. UI fields match `TbDotsRequest`. `phase`, `geneXpertStatus` and `status` are free `string` in the contract while the UI uses closed sets: backend should publish enums. |
| Sync review queue | Yes: `/api/v1/platform/sync-review` | Already wired (`syncReviewApi.ts`) | None |
| PaymentGatewayManager | Yes: `/api/v1/revenue-cycle/payment-gateways`, `/{id}/ping`, `/gateway-logs` | Partly (`gatewayRefusal.ts` only) | Frontend task, flag `api.revenue_cycle` |
| Vitals history (PatientVitalsTrend) | No | No | Backend, see below |
| DocumentTemplates | No (only `notification-templates` and `document-services/*`, which are different resources) | No | Backend, see below |
| IntegrationGateway | No | No | Backend, see below |
| Sync queue / health (SyncQueueDashboard, SyncHealthMonitor) | No (`/sync/push` and `/sync/pull` are the protocol, not monitoring) | No | Backend, see below |
| System recovery (SystemRecoveryModule) | No | No | Backend, see below |

## Missing backend endpoints and fields

All under `/api/v1`, tenant and facility scoped by the token, cursor pagination like the other lists, `Idempotency-Key` on POST, `If-Match` version on state changes, RFC 7807 problems.

1. **Vitals history** (module `outpatient_clinical`)
   - `GET /outpatient-clinical/patients/{patientId}/vitals?from=&to=&limit=&cursor=` returning items `{ id, patientId, encounterId|null, recordedAt, systolicBp, diastolicBp, heartRate, temperatureC, spo2?, respiratoryRate?, weightKg?, source: "triage"|"encounter"|"inpatient" }`, ordered by `recordedAt` ascending.
   - Needed so the trend chart no longer reads `offlineDb.getPatientHistoricalVitals`.
2. **DocumentTemplates** (module `governance`)
   - `GET/POST /governance/document-templates`, `GET/PUT /governance/document-templates/{id}`, `POST /governance/document-templates/{id}/retirement`.
   - Fields: `{ id, code, name, locale: "en"|"fr", category, body (with named placeholders), placeholders[] {key,label,required}, version, status: "draft"|"active"|"retired" }`.
   - `POST /governance/document-templates/{id}/render` with `{ patientId, encounterId?, values{} }` returning the rendered text and a `generated-documents` id (links to the existing `/governance/generated-documents`).
3. **IntegrationGateway** (module `platform_admin`)
   - `GET/POST /platform/integrations`, `GET/PUT /platform/integrations/{id}`, `POST /platform/integrations/{id}/test`, `GET /platform/integrations/{id}/deliveries?status=&from=&to=`.
   - Fields: `{ id, kind: "hl7"|"fhir"|"webhook"|"sms"|"email", name, endpointUrl, authType, secretRef (never the secret), enabled, lastTestAt, lastTestOutcome, version }`; delivery items `{ id, integrationId, at, status, httpStatus?, attempt, errorCode? }`.
4. **Sync queue and health** (module `platform_admin`)
   - `GET /platform/sync/devices` items `{ deviceId, facilityId, lastPushAt, lastPullAt, pendingOutbound, rejectedCount, clientVersion }`.
   - `GET /platform/sync/health` returning `{ serverTime, lagSeconds, oldestPendingAt, rejectedLast24h, conflictsOpen }`.
   - Per-device queue detail: `GET /platform/sync/devices/{deviceId}/operations?status=pending|rejected|applied`. Resolution already exists in `sync-review`.
5. **System recovery** (module `platform_admin`)
   - `GET /platform/recovery/backups` items `{ id, takenAt, sizeBytes, kind: "full"|"incremental", verified, verifiedAt }`.
   - `POST /platform/recovery/backups` (start), `POST /platform/recovery/restore-rehearsals` with `{ backupId, target: "scratch" }` returning a job `{ id, state, startedAt, finishedAt, rtoSeconds, rpoSeconds, checks[] }`, and `GET` on that job.
   - Restore into production must stay a separate, explicitly authorised operation; this screen only needs rehearsal and status.

## Frontend follow-ups once backend work lands (or now, for rows with a contract)
- Add typed clients and `useModuleApi` source hooks for staff shifts, TB DOTS and payment gateways, each with flag ON/OFF tests and EN+FR strings.
