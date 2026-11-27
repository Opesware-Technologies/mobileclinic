# Patient and Health ID

Product slug: `patient-health-id`. 52 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/patient-access/duplicate-candidates` | listDuplicateCandidates |
| POST | `/api/v1/patient-access/gateway/mpi/import-check` | checkMpiImport |
| POST | `/api/v1/patient-access/gateway/mpi/search` | searchMpiLocal |
| GET | `/api/v1/patient-access/gateway/nodes` | listGatewayNodes |
| POST | `/api/v1/patient-access/gateway/nodes` | createGatewayNode |
| PUT | `/api/v1/patient-access/gateway/nodes/{id}` | updateGatewayNode |
| DELETE | `/api/v1/patient-access/gateway/nodes/{id}` | deleteGatewayNode |
| GET | `/api/v1/patient-access/gateway/nodes/{id}/test-runs` | listInteropTestRuns |
| POST | `/api/v1/patient-access/gateway/nodes/{id}/test-runs` | recordInteropTestRun |
| GET | `/api/v1/patient-access/health-id-tags` | listHealthIdTags |
| POST | `/api/v1/patient-access/health-id-tags` | issueHealthIdTag |
| POST | `/api/v1/patient-access/health-id-tags/resolve` | resolveHealthIdTag |
| POST | `/api/v1/patient-access/health-id-tags/{id}/revocation` | revokeHealthIdTag |
| GET | `/api/v1/patient-access/merge-requests` | listMergeRequests |
| POST | `/api/v1/patient-access/merge-requests` | requestPatientMerge |
| GET | `/api/v1/patient-access/merge-requests/{id}` | getMergeRequest |
| POST | `/api/v1/patient-access/merge-requests/{id}/decision` | decideMergeRequest |
| POST | `/api/v1/patient-access/migrations` | runPatientAccessMigration |
| GET | `/api/v1/patient-access/numbering/{id}` | getPatientNumbering |
| PUT | `/api/v1/patient-access/numbering/{id}` | updatePatientNumbering |
| GET | `/api/v1/patient-access/patient-lookup` | lookupPatients |
| GET | `/api/v1/patient-access/patients` | listPatients |
| POST | `/api/v1/patient-access/patients` | registerPatient |
| GET | `/api/v1/patient-access/patients/age-bracket-stats` | getPatientAgeBracketStats |
| GET | `/api/v1/patient-access/patients/{id}` | getPatient |
| PUT | `/api/v1/patient-access/patients/{id}` | updatePatient |
| POST | `/api/v1/patient-access/patients/{id}/archive` | archivePatient |
| GET | `/api/v1/patient-access/patients/{id}/banner` | getPatientBanner |
| PUT | `/api/v1/patient-access/patients/{id}/clinic-number` | changePatientClinicNumber |
| PUT | `/api/v1/patient-access/patients/{id}/date-of-birth` | setPatientDateOfBirth |
| GET | `/api/v1/patient-access/patients/{id}/emergency-contacts` | listEmergencyContacts |
| POST | `/api/v1/patient-access/patients/{id}/emergency-contacts` | addEmergencyContact |
| POST | `/api/v1/patient-access/patients/{id}/emergency-contacts/{contactId}/remove` | removeEmergencyContact |
| GET | `/api/v1/patient-access/patients/{id}/precautions` | listPatientPrecautions |
| POST | `/api/v1/patient-access/patients/{id}/precautions` | startPatientPrecaution |
| POST | `/api/v1/patient-access/patients/{id}/precautions/{precautionId}/end` | endPatientPrecaution |
| POST | `/api/v1/patient-access/patients/{id}/wristbands` | issuePatientWristband |
| GET | `/api/v1/patient-access/portal-links` | listPortalLinks |
| POST | `/api/v1/patient-access/portal-links` | linkPortalAccount |
| POST | `/api/v1/patient-access/portal-links/{id}/revoke` | revokePortalLink |
| GET | `/api/v1/patient-access/portal-policy` | getPortalPolicy |
| PUT | `/api/v1/patient-access/portal-policy` | setPortalPolicy |
| GET | `/api/v1/patient-access/portal/patients` | listMyPortalPatients |
| GET | `/api/v1/patient-access/portal/patients/{id}` | getMyPortalPatient |
| GET | `/api/v1/patient-access/portal/patients/{id}/access-log` | getMyPatientAccessLog |
| GET | `/api/v1/patient-access/portal/patients/{id}/contact` | getMyPortalContact |
| PUT | `/api/v1/patient-access/portal/patients/{id}/contact` | updateMyPortalContact |
| GET | `/api/v1/patient-access/portal/patients/{id}/emergency-contacts` | listMyPortalEmergencyContacts |
| GET | `/api/v1/patient-access/portal/patients/{id}/links` | listLinksOnMyRecord |
| POST | `/api/v1/patient-access/portal/patients/{id}/links/{linkId}/revoke` | revokeLinkOnMyRecord |
| POST | `/api/v1/patient-access/registrations` | registerPatientWithDetails |
| GET | `/api/v1/patient-access/wristbands/{code}` | lookupPatientWristband |

### `GET /api/v1/patient-access/duplicate-candidates`

Operation: `listDuplicateCandidates`  
Tag: patient_access

Read only. admin|clinician. Only pairs where BOTH patients are inside the caller's facility scope; unarchived patients only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of candidate pairs | DuplicateCandidatePage |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/mpi/import-check`

Operation: `checkMpiImport`  
Tag: patient_access

Reports whether an MPI patient would duplicate a local one. Creates nothing; import dispatch is configuration only.

Request body: `MpiQuery`

| Field | Type | Required |
|---|---|---|
| `nationalHealthId` | string or null | no |
| `phone` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | MpiImportCheck |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/mpi/search`

Operation: `searchMpiLocal`  
Tag: patient_access

Searches the LOCAL registry with the existing duplicate rule (national health id or phone). No external call.

Request body: `MpiQuery`

| Field | Type | Required |
|---|---|---|
| `nationalHealthId` | string or null | no |
| `phone` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Matches | array of MpiMatch |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/gateway/nodes`

Operation: `listGatewayNodes`  
Tag: patient_access

Admin only.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Nodes | array of GatewayNode |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/nodes`

Operation: `createGatewayNode`  
Tag: patient_access

Admin only. Metadata only; the server never calls the endpoint. Idempotent per Idempotency-Key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `GatewayNodeInput`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | no |
| `endpointUrl` | string | yes |
| `kind` | string (mpi, fhir, hl7v2, other) | yes |
| `name` | string | yes |
| `secretRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | GatewayNode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/gateway/nodes/{id}`

Operation: `updateGatewayNode`  
Tag: patient_access

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `GatewayNodeInput`

| Field | Type | Required |
|---|---|---|
| `enabled` | boolean | no |
| `endpointUrl` | string | yes |
| `kind` | string (mpi, fhir, hl7v2, other) | yes |
| `name` | string | yes |
| `secretRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | GatewayNode |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `DELETE /api/v1/patient-access/gateway/nodes/{id}`

Operation: `deleteGatewayNode`  
Tag: patient_access

Admin only. 412 when the version differs or runs reference the node (disable it instead).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Deleted |  |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/gateway/nodes/{id}/test-runs`

Operation: `listInteropTestRuns`  
Tag: patient_access

Admin only. Newest first, at most 100.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Runs | array of InteropTestRun |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/gateway/nodes/{id}/test-runs`

Operation: `recordInteropTestRun`  
Tag: patient_access

Admin only. Insert-only log of an operator-supplied result; nothing is dispatched.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `InteropTestRunInput`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `outcome` | string (passed, failed, skipped) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | InteropTestRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/health-id-tags`

Operation: `listHealthIdTags`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. A patient's NFC health ID tags, newest first (tokens are never listed). Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | HealthIdTagPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/health-id-tags`

Operation: `issueHealthIdTag`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. 404 when OPES_NFC_TAG_KEY / opes.nfc.enabled is not configured on the server. Issues a signed NFC tag token for the patient and revokes the previous tag; returns the NDEF payload to write (URI or external type opeshealth.net:hid). Idempotency-Key required; audited ISSUE_HEALTH_ID_TAG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `HealthIdTagIssueRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | HealthIdTagIssued |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/health-id-tags/resolve`

Operation: `resolveHealthIdTag`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician. 404 when OPES_NFC_TAG_KEY / opes.nfc.enabled is not configured on the server. Verifies the scanned tag (HMAC, constant time) and returns the minimum-necessary patient banner; 409 for a revoked tag (lost / replaced card); 404 for an unknown, expired, forged or other-facility tag. A valid tag not registered here is delegated to the OPES Health Network (outcome network) or answers outcome network_not_configured. Rate limited per user (429); every call audited NFC_RESOLVE.

Request body: `HealthIdTagResolveRequest`

| Field | Type | Required |
|---|---|---|
| `payload` | string | yes |
| `purposeOfUse` | string or null (treatment, emergency, None) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Resolution | HealthIdTagResolution |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 429 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/health-id-tags/{id}/revocation`

Operation: `revokeHealthIdTag`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. Revokes a tag (lost, damaged, other); the card stops resolving at once. If-Match = tag version (412); 409 when already revoked. Audited REVOKE_HEALTH_ID_TAG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `HealthIdTagRevokeRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string or null (lost, damaged, other, None) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | HealthIdTag |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/merge-requests`

Operation: `listMergeRequests`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending_review, approved, rejected) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MergeRequestPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/merge-requests`

Operation: `requestPatientMerge`  
Tag: patient_access

Records a pending_review request for a matching pair (re-verified server-side). No data is merged. Idempotent by Idempotency-Key; one request per pair.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MergeRequestInput`

| Field | Type | Required |
|---|---|---|
| `patientIdA` | string | yes |
| `patientIdB` | string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | MergeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/merge-requests/{id}`

Operation: `getMergeRequest`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | MergeRequest |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/merge-requests/{id}/decision`

Operation: `decideMergeRequest`  
Tag: patient_access

Admin only; never the requester (separation of duties). Records the decision; merge execution is an owner decision and is not implemented.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `MergeDecisionInput`

| Field | Type | Required |
|---|---|---|
| `decision` | string (approved, rejected) | yes |
| `note` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Decided | MergeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/migrations`

Operation: `runPatientAccessMigration`  
Tag: patient_access

Admin only. Idempotent: existing ids are skipped, never overwritten; legacy clinic numbers and registration times are preserved. Each run is audited.

Request body: `MigrationRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `dryRun` | boolean | no |
| `facilityId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reconciliation report | MigrationReport |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/numbering/{id}`

Operation: `getPatientNumbering`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Numbering | Numbering |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/numbering/{id}`

Operation: `updatePatientNumbering`  
Tag: patient_access

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `NumberingRequest`

| Field | Type | Required |
|---|---|---|
| `prefix` | string | yes |
| `start` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Numbering |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patient-lookup`

Operation: `lookupPatients`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer. Minimum-necessary patient search for floor and desk roles: identity fields only (no phone, address or clinical data), unarchived, facility-scoped, newest registered first. q is required (2-100 characters).

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientLookupPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients`

Operation: `listPatients`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `ageBracket` | query | no | string (all, pediatric, adult, geriatric) |
| `includeArchived` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients`

Operation: `registerPatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PatientInput`

| Field | Type | Required |
|---|---|---|
| `age` | integer | yes |
| `chronicConditions` | array of string | no |
| `coordinates` | object | no |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | yes |
| `fullName` | string | yes |
| `gender` | string (male, female, other) | yes |
| `healthDistrict` | string or null | no |
| `knownAllergies` | array of string | no |
| `nationalHealthId` | string or null | no |
| `phone` | string | yes |
| `preferredLanguage` | string or null (en, fr, es, pidgin, fulfulde, None) | no |
| `region` | string or null | no |
| `village` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | Patient |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/age-bracket-stats`

Operation: `getPatientAgeBracketStats`  
Tag: patient_access

Patient counts per age bracket over the caller's facility scope (the patient directory header numbers).

| Parameter | In | Required | Type |
|---|---|---|---|
| `includeArchived` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | AgeBracketStats |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/{id}`

Operation: `getPatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Patient |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/patients/{id}`

Operation: `updatePatient`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PatientInput`

| Field | Type | Required |
|---|---|---|
| `age` | integer | yes |
| `chronicConditions` | array of string | no |
| `coordinates` | object | no |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | yes |
| `fullName` | string | yes |
| `gender` | string (male, female, other) | yes |
| `healthDistrict` | string or null | no |
| `knownAllergies` | array of string | no |
| `nationalHealthId` | string or null | no |
| `phone` | string | yes |
| `preferredLanguage` | string or null (en, fr, es, pidgin, fulfulde, None) | no |
| `region` | string or null | no |
| `village` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Patient |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/archive`

Operation: `archivePatient`  
Tag: patient_access

Replaces hard delete; the record is kept.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ArchiveRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Archived |  |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/{id}/banner`

Operation: `getPatientBanner`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician. Name, age, sex, MRN, allergies and isolation status in one call. Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Banner | PatientBanner |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/patients/{id}/clinic-number`

Operation: `changePatientClinicNumber`  
Tag: patient_access

Admin only; audited with reason.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicNumberRequest`

| Field | Type | Required |
|---|---|---|
| `clinicNumber` | string | yes |
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Patient |
| 403 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/patients/{id}/date-of-birth`

Operation: `setPatientDateOfBirth`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. If-Match = patient version (412). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `DateOfBirthRequest`

| Field | Type | Required |
|---|---|---|
| `approximate` | boolean | no |
| `dateOfBirth` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Set | DateOfBirth |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/{id}/emergency-contacts`

Operation: `listEmergencyContacts`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician. Active contacts, primary first (max 20). Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Contacts | EmergencyContactList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/emergency-contacts`

Operation: `addEmergencyContact`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. At most 5 active; primary moves to this one when set (or when it is the first). Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `EmergencyContactRequest`

| Field | Type | Required |
|---|---|---|
| `fullName` | string | yes |
| `phone` | string | yes |
| `primary` | boolean | no |
| `relationship` | string (parent, spouse_partner, child, sibling, other_relative, guardian, friend, other) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | EmergencyContact |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/emergency-contacts/{contactId}/remove`

Operation: `removeEmergencyContact`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. Soft removal; If-Match = contact version (412). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `contactId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Removed | object |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/patients/{id}/precautions`

Operation: `listPatientPrecautions`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician. Active and ended, newest first (max 100).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Precautions | PatientPrecautionList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/precautions`

Operation: `startPatientPrecaution`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (audited). Transmission-based (contact, droplet, airborne) or protective precaution; one active per type (409). Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PatientPrecautionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `type` | string (contact, droplet, airborne, protective) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Started | PatientPrecaution |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/precautions/{precautionId}/end`

Operation: `endPatientPrecaution`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. clinician|triage_nurse (audited). If-Match = precaution version (412); 409 when already ended.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `precautionId` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Ended | PatientPrecaution |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/patients/{id}/wristbands`

Operation: `issuePatientWristband`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse. Issues a new random QR code (not PHI) and revokes the patient's previous one. Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Issued | PatientWristband |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal-links`

Operation: `listPortalLinks`  
Tag: patient_access

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `accountId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PortalLinkPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/portal-links`

Operation: `linkPortalAccount`  
Tag: patient_access

Admin only. Links a portal account (the subject of a patient token) to a patient; idempotent (an active link is returned unchanged). Without a link a patient token reads nothing.

Request body: `PortalLinkRequest`

| Field | Type | Required |
|---|---|---|
| `accountId` | string | yes |
| `patientId` | string | yes |
| `relationship` | string (self, guardian, caregiver) | no |
| `scopes` | array or null | no |
| `validUntil` | string or null (date-time) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Linked | PortalLink |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/portal-links/{id}/revoke`

Operation: `revokePortalLink`  
Tag: patient_access

Admin only. The link stays as history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | PortalLink |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal-policy`

Operation: `getPortalPolicy`  
Tag: patient_access

Admin only. The tenant's portal policy (age of majority for guardian links).

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPolicy |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/portal-policy`

Operation: `setPortalPolicy`  
Tag: patient_access

Admin only (checked before the body). Audited. New guardian links use the new age.

Request body: `PortalPolicyRequest`

| Field | Type | Required |
|---|---|---|
| `ageOfMajority` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPolicy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients`

Operation: `listMyPortalPatients`  
Tag: patient_access

Role patient only: the patients linked to the caller's account.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPatientList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients/{id}`

Operation: `getMyPortalPatient`  
Tag: patient_access

Role patient only. A patient that is not linked to the caller answers 404, the same as one that does not exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalPatient |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients/{id}/access-log`

Operation: `getMyPatientAccessLog`  
Tag: patient_access

Role patient, linked to the patient. Who viewed or recorded on my record and with whom it was shared in Health Chats: role, facility and time only, never staff names or ids. 404 unless the tenant setting patient_access_log_visible is on (default off). Flag api.patient_access.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PatientAccessLogPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients/{id}/contact`

Operation: `getMyPortalContact`  
Tag: patient_access

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Own contact details with version. Flag api.patient_access.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalContact |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/patient-access/portal/patients/{id}/contact`

Operation: `updateMyPortalContact`  
Tag: patient_access

Role patient only (checked before any header or body); the patient must be linked to the caller's account, otherwise 404. Updates own contact details only (identity and clinical fields never change here); If-Match; audited; outbox event.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PortalContactChange`

| Field | Type | Required |
|---|---|---|
| `emergencyContact` | string or null | no |
| `phone` | string | yes |
| `preferredLanguage` | string or null (en, fr, es, pidgin, fulfulde, None) | no |
| `region` | string or null | no |
| `village` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalContact |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients/{id}/emergency-contacts`

Operation: `listMyPortalEmergencyContacts`  
Tag: patient_access

Flag api.patient_access. patient only, linked patients only (404 otherwise). The patient's own emergency contacts (read-only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Contacts | EmergencyContactList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/portal/patients/{id}/links`

Operation: `listLinksOnMyRecord`  
Tag: patient_access

Role patient only; the caller must hold a self link and be an adult. Who else can see the record (no account ids).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PortalLinkSummaryList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/portal/patients/{id}/links/{linkId}/revoke`

Operation: `revokeLinkOnMyRecord`  
Tag: patient_access

Role patient only; an adult patient revokes a guardian/caregiver link on their own record. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `linkId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | PortalLinkSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/registrations`

Operation: `registerPatientWithDetails`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician. Registers a patient with date of birth (required; approximate = estimated year) and 1-5 emergency contacts in ONE transaction; the age is computed from the date of birth. Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `MobileRegistrationRequest`

| Field | Type | Required |
|---|---|---|
| `dateOfBirth` | string (date) | yes |
| `dateOfBirthApproximate` | boolean | no |
| `emergencyContacts` | array of EmergencyContactRequest | yes |
| `patient` | PatientInput | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | MobileRegistration |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/wristbands/{code}`

Operation: `lookupPatientWristband`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician. Resolves a scanned wristband code to the patient banner. 409 for a revoked code (a newer wristband exists). Facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `code` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Patient | PatientWristbandLookup |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
