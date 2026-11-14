# Platform governance

Product slug: `platform-governance`. 19 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/governance/change-requests` | listChangeRequests |
| POST | `/api/v1/governance/change-requests` | logChangeRequest |
| GET | `/api/v1/governance/change-requests/{id}` | getChangeRequest |
| POST | `/api/v1/governance/change-requests/{id}/transitions` | transitionChangeRequest |
| GET | `/api/v1/governance/form-submissions/{id}` | getFormSubmission |
| GET | `/api/v1/governance/forms` | listForms |
| POST | `/api/v1/governance/forms` | createForm |
| GET | `/api/v1/governance/forms/{id}` | getForm |
| GET | `/api/v1/governance/forms/{id}/submissions` | listFormSubmissions |
| POST | `/api/v1/governance/forms/{id}/submissions` | submitForm |
| GET | `/api/v1/governance/forms/{id}/versions` | listFormVersions |
| POST | `/api/v1/governance/forms/{id}/versions` | reviseForm |
| GET | `/api/v1/governance/terminology-concepts` | listTerminologyConcepts |
| POST | `/api/v1/governance/terminology-concepts` | addTerminologyConcept |
| GET | `/api/v1/governance/terminology-concepts/{id}` | getTerminologyConcept |
| GET | `/api/v1/governance/workflow-rules` | listWorkflowRules |
| POST | `/api/v1/governance/workflow-rules` | registerWorkflowRule |
| GET | `/api/v1/governance/workflow-rules/{id}` | getWorkflowRule |
| POST | `/api/v1/governance/workflow-rules/{id}/toggle` | toggleWorkflowRule |

### `GET /api/v1/governance/change-requests`

Operation: `listChangeRequests`  
Tag: governance

Admin or platform staff.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, pending_approval, approved_deployed, rolled_back) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChangeRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/change-requests`

Operation: `logChangeRequest`  
Tag: governance

Admin only. Starts as draft or pending_approval; deployedAt is set only on approval (TypeScript stamped it at creation).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChangeRequestRequest`

| Field | Type | Required |
|---|---|---|
| `additiveOnlyVerified` | boolean | no |
| `backupSnapshotId` | string or null | no |
| `featureFlagKey` | string or null | no |
| `modulesAffected` | array of integer | no |
| `pilotTenantId` | string or null | no |
| `rollbackPlan` | string | yes |
| `submit` | boolean | no |
| `title` | string | yes |
| `waveOrPhase` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Logged | ChangeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/change-requests/{id}`

Operation: `getChangeRequest`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChangeRequest |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/change-requests/{id}/transitions`

Operation: `transitionChangeRequest`  
Tag: governance

draft -> pending_approval -> approved_deployed (the approver must differ from the requester and additive-only must be verified) -> rolled_back. No other move.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ChangeRequestTransition`

| Field | Type | Required |
|---|---|---|
| `status` | string (pending_approval, approved_deployed, rolled_back) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | ChangeRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/form-submissions/{id}`

Operation: `getFormSubmission`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | FormSubmission |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms`

Operation: `listForms`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, published, archived) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FormPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms`

Operation: `createForm`  
Tag: governance

Admin only. Publishes version 1.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `FormRequest`

| Field | Type | Required |
|---|---|---|
| `blueprintSection` | string | yes |
| `changelogNote` | string or null | no |
| `fields` | array of FormField | yes |
| `formCode` | string | yes |
| `moduleNumber` | integer | yes |
| `titleEn` | string | yes |
| `titleFr` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Published | Form |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}`

Operation: `getForm`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Current version | Form |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}/submissions`

Operation: `listFormSubmissions`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | FormSubmissionPage |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms/{id}/submissions`

Operation: `submitForm`  
Tag: governance

CLINICAL-RISK. Clinician or admin. Values are validated against the form and sealed with a SHA-256 hash; submissions are never edited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `FormSubmissionRequest`

| Field | Type | Required |
|---|---|---|
| `patientId` | string | yes |
| `values` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Sealed | FormSubmission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/forms/{id}/versions`

Operation: `listFormVersions`  
Tag: governance

Every version, oldest first; versions are immutable. The cursor is the last version number seen.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Versions | FormVersionList |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/forms/{id}/versions`

Operation: `reviseForm`  
Tag: governance

Admin only. Releases the next version (the form code is fixed); earlier submissions stay locked to their version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `FormRequest`

| Field | Type | Required |
|---|---|---|
| `blueprintSection` | string | yes |
| `changelogNote` | string or null | no |
| `fields` | array of FormField | yes |
| `formCode` | string | yes |
| `moduleNumber` | integer | yes |
| `titleEn` | string | yes |
| `titleFr` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Released | Form |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology-concepts`

Operation: `listTerminologyConcepts`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `domain` | query | no | string (diagnosis, laboratory, medication, procedure) |
| `system` | query | no | string (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC, CENAME-EML) |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TerminologyConceptPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/terminology-concepts`

Operation: `addTerminologyConcept`  
Tag: governance

Admin only. A code is unique within its system.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TerminologyConceptRequest`

| Field | Type | Required |
|---|---|---|
| `displayEn` | string | yes |
| `displayFr` | string | yes |
| `domain` | string (diagnosis, laboratory, medication, procedure) | yes |
| `mappings` | array of TerminologyMapping | no |
| `minsanteCategory` | string | yes |
| `primaryCode` | string | yes |
| `primarySystem` | string (ICD-10, ICD-11, SNOMED-CT, LOINC, ATC, CENAME-EML) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | TerminologyConcept |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/terminology-concepts/{id}`

Operation: `getTerminologyConcept`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | TerminologyConcept |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/workflow-rules`

Operation: `listWorkflowRules`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `enabled` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WorkflowRulePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/workflow-rules`

Operation: `registerWorkflowRule`  
Tag: governance

Admin only. Registry entry: no engine evaluates the condition or runs the action.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `WorkflowRuleRequest`

| Field | Type | Required |
|---|---|---|
| `actionTarget` | string | yes |
| `actionType` | string | yes |
| `conditionExpression` | string | yes |
| `isEnabled` | boolean | no |
| `moduleNumber` | integer | yes |
| `nameEn` | string | yes |
| `nameFr` | string | yes |
| `ruleCode` | string | yes |
| `triggerEvent` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | WorkflowRule |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/governance/workflow-rules/{id}`

Operation: `getWorkflowRule`  
Tag: governance

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | WorkflowRule |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/governance/workflow-rules/{id}/toggle`

Operation: `toggleWorkflowRule`  
Tag: governance

Admin only. Flips isEnabled.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Toggled | WorkflowRule |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
