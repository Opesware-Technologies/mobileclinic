# Billing and claims

Product slug: `billing-claims`. 5 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/patient-access/insurance-policies` | listInsurancePolicies |
| POST | `/api/v1/patient-access/insurance-policies` | enrollInsurancePolicy |
| GET | `/api/v1/patient-access/insurance-policies/{id}` | getInsurancePolicy |
| GET | `/api/v1/patient-access/insurance-policies/{id}/verifications` | listInsuranceVerifications |
| POST | `/api/v1/patient-access/insurance-policies/{id}/verify` | verifyInsurancePolicy |

### `GET /api/v1/patient-access/insurance-policies`

Operation: `listInsurancePolicies`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page of the patient's policies | InsurancePolicyPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/insurance-policies`

Operation: `enrollInsurancePolicy`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `InsurancePolicyInput`

| Field | Type | Required |
|---|---|---|
| `coverageLevel` | string (Standard, Premium, VIP) | yes |
| `expiryDate` | string (date) | yes |
| `groupNumber` | string or null | no |
| `patientId` | string | yes |
| `policyNumber` | string | yes |
| `provider` | string (CNPS, AXA Mansard, Orange Assurance, MTN Save, Allianz, NSIA, Chanas) | yes |
| `status` | string (active, expired, suspended, pending_verification) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Enrolled | InsurancePolicy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/insurance-policies/{id}`

Operation: `getInsurancePolicy`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | InsurancePolicy |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/patient-access/insurance-policies/{id}/verifications`

Operation: `listInsuranceVerifications`  
Tag: patient_access

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page, newest first | InsuranceVerificationPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/patient-access/insurance-policies/{id}/verify`

Operation: `verifyInsurancePolicy`  
Tag: patient_access

Without an insurer integration the result is 'error' (never an invented success); manual override needs a reason.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `VerifyRequest`

| Field | Type | Required |
|---|---|---|
| `offlineOverrideReason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Verification recorded | InsuranceVerification |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
