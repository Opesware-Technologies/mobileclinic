# HR and payroll

Product slug: `hr-payroll`. 135 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/medical-education/catalogue` | listMedicalEducationTypes |
| POST | `/api/v1/medical-education/catalogue` | createMedicalEducationType |
| PUT | `/api/v1/medical-education/catalogue/{id}` | updateMedicalEducationType |
| GET | `/api/v1/medical-education/records` | listMedicalEducationRecords |
| POST | `/api/v1/medical-education/records` | createMedicalEducationRecord |
| GET | `/api/v1/medical-education/records/{id}` | getMedicalEducationRecord |
| PUT | `/api/v1/medical-education/records/{id}` | updateMedicalEducationRecord |
| GET | `/api/v1/medical-education/records/{id}/history` | getMedicalEducationRecordHistory |
| POST | `/api/v1/medical-education/records/{id}/transitions` | moveMedicalEducationRecord |
| GET | `/api/v1/medical-education/reports/status-times` | listMedicalEducationStatusTimes |
| GET | `/api/v1/medical-education/reports/summary` | getMedicalEducationSummary |
| GET | `/api/v1/operations-pack/medical-education/assessments` | listOpsPackMedicalEducationAssessments |
| POST | `/api/v1/operations-pack/medical-education/assessments` | recordOpsPackMedicalEducationAssessment |
| GET | `/api/v1/operations-pack/medical-education/assessments/{id}` | getOpsPackMedicalEducationAssessment |
| POST | `/api/v1/operations-pack/medical-education/assessments/{id}/review` | reviewOpsPackMedicalEducationAssessment |
| PUT | `/api/v1/operations-pack/medical-education/rule-config/{ruleCode}` | setOpsPackMedicalEducationRuleConfig |
| GET | `/api/v1/operations-pack/medical-education/standards` | listOpsPackMedicalEducationStandards |
| GET | `/api/v1/operations-pack/staff-learning/assessments` | listOpsPackStaffLearningAssessments |
| POST | `/api/v1/operations-pack/staff-learning/assessments` | recordOpsPackStaffLearningAssessment |
| GET | `/api/v1/operations-pack/staff-learning/assessments/{id}` | getOpsPackStaffLearningAssessment |
| POST | `/api/v1/operations-pack/staff-learning/assessments/{id}/review` | reviewOpsPackStaffLearningAssessment |
| PUT | `/api/v1/operations-pack/staff-learning/rule-config/{ruleCode}` | setOpsPackStaffLearningRuleConfig |
| GET | `/api/v1/operations-pack/staff-learning/standards` | listOpsPackStaffLearningStandards |
| GET | `/api/v1/staff-learning/catalogue` | listStaffLearningTypes |
| POST | `/api/v1/staff-learning/catalogue` | createStaffLearningType |
| PUT | `/api/v1/staff-learning/catalogue/{id}` | updateStaffLearningType |
| GET | `/api/v1/staff-learning/records` | listStaffLearningRecords |
| POST | `/api/v1/staff-learning/records` | createStaffLearningRecord |
| GET | `/api/v1/staff-learning/records/{id}` | getStaffLearningRecord |
| PUT | `/api/v1/staff-learning/records/{id}` | updateStaffLearningRecord |
| GET | `/api/v1/staff-learning/records/{id}/history` | getStaffLearningRecordHistory |
| POST | `/api/v1/staff-learning/records/{id}/transitions` | moveStaffLearningRecord |
| GET | `/api/v1/staff-learning/reports/status-times` | listStaffLearningStatusTimes |
| GET | `/api/v1/staff-learning/reports/summary` | getStaffLearningSummary |
| POST | `/api/v1/workforce/migrations` | runWorkforceMigration |
| POST | `/api/v1/workforce/migrations/staff-shifts` | runShiftMigration |
| GET | `/api/v1/workforce/my-achievements` | getMyAchievements |
| GET | `/api/v1/workforce/my-achievements/shares` | listMyAchievementShares |
| POST | `/api/v1/workforce/my-achievements/shares` | createMyAchievementShare |
| POST | `/api/v1/workforce/my-achievements/shares/{id}/revocation` | revokeMyAchievementShare |
| GET | `/api/v1/workforce/my-shifts` | listMyShifts |
| GET | `/api/v1/workforce/my-shifts/hours` | getMyShiftHours |
| GET | `/api/v1/workforce/my-shifts/today` | getMyShiftToday |
| GET | `/api/v1/workforce/my-shifts/{id}` | getMyShift |
| POST | `/api/v1/workforce/my-shifts/{id}/clock-in` | clockInMyShift |
| POST | `/api/v1/workforce/my-shifts/{id}/clock-out` | clockOutMyShift |
| GET | `/api/v1/workforce/my-shifts/{id}/swap-options` | listMyShiftSwapOptions |
| POST | `/api/v1/workforce/my-shifts/{id}/swap-requests` | requestMyShiftSwap |
| GET | `/api/v1/workforce/my-time-off` | listMyTimeOff |
| POST | `/api/v1/workforce/my-time-off` | requestMyTimeOff |
| POST | `/api/v1/workforce/my-time-off/{id}/cancellation` | cancelMyTimeOff |
| GET | `/api/v1/workforce/my-unavailability` | listMyUnavailability |
| POST | `/api/v1/workforce/my-unavailability` | markMyUnavailability |
| POST | `/api/v1/workforce/my-unavailability/{id}/withdrawal` | withdrawMyUnavailability |
| GET | `/api/v1/workforce/pay-changes` | listPayChanges |
| GET | `/api/v1/workforce/pay-changes/{id}` | getPayChange |
| POST | `/api/v1/workforce/pay-changes/{id}/approve` | approvePayChange |
| POST | `/api/v1/workforce/pay-changes/{id}/reject` | rejectPayChange |
| GET | `/api/v1/workforce/pay-configurations` | listPayConfigurations |
| GET | `/api/v1/workforce/pay-configurations/employees/{employeeId}` | getEmployeePayConfiguration |
| PUT | `/api/v1/workforce/pay-configurations/employees/{employeeId}` | putEmployeePayConfiguration |
| PUT | `/api/v1/workforce/pay-configurations/employees/{employeeId}/login-link` | linkEmployeeLogin |
| GET | `/api/v1/workforce/pay-configurations/export` | exportPayConfigurations |
| POST | `/api/v1/workforce/pay-configurations/import` | importPayConfigurations |
| GET | `/api/v1/workforce/pay-configurations/me` | getMyPayConfiguration |
| GET | `/api/v1/workforce/pay-configurations/readiness` | getPayConfigurationReadiness |
| GET | `/api/v1/workforce/pay-period-settings` | getPayPeriodSettings |
| PUT | `/api/v1/workforce/pay-period-settings` | putPayPeriodSettings |
| GET | `/api/v1/workforce/pay-scales` | listPayScales |
| PUT | `/api/v1/workforce/pay-scales/{gradeCode}` | putPayScale |
| GET | `/api/v1/workforce/payroll-runs` | listPayrollRuns |
| POST | `/api/v1/workforce/payroll-runs` | createPayrollRun |
| GET | `/api/v1/workforce/payroll-runs/{id}` | getPayrollRun |
| POST | `/api/v1/workforce/payroll-runs/{id}/approval` | approvePayrollRun |
| POST | `/api/v1/workforce/payroll-runs/{id}/payment` | markPayrollRunPaid |
| GET | `/api/v1/workforce/payroll-runs/{id}/payslips` | listPayrollRunPayslips |
| POST | `/api/v1/workforce/payroll-runs/{id}/rejection` | rejectPayrollRun |
| POST | `/api/v1/workforce/payroll-runs/{id}/submission` | submitPayrollRun |
| GET | `/api/v1/workforce/payroll-summary` | getPayrollSummary |
| GET | `/api/v1/workforce/payslips` | listPayslips |
| POST | `/api/v1/workforce/payslips` | generatePayslip |
| GET | `/api/v1/workforce/payslips/{id}` | getPayslip |
| POST | `/api/v1/workforce/payslips/{id}/approval` | approvePayslip |
| POST | `/api/v1/workforce/payslips/{id}/dipe-declaration` | declarePayslipDipe |
| GET | `/api/v1/workforce/payslips/{id}/pay-source` | getPayslipPaySource |
| POST | `/api/v1/workforce/payslips/{id}/payment` | markPayslipPaid |
| POST | `/api/v1/workforce/payslips/{id}/rejection` | rejectPayslip |
| POST | `/api/v1/workforce/payslips/{id}/submission` | submitPayslip |
| GET | `/api/v1/workforce/payslips/{payslipId}/adjustments` | listPayslipAdjustments |
| POST | `/api/v1/workforce/payslips/{payslipId}/adjustments` | addPayslipAdjustment |
| POST | `/api/v1/workforce/payslips/{payslipId}/adjustments/{adjustmentId}/removal` | removePayslipAdjustment |
| GET | `/api/v1/workforce/shift-self-service-config` | getShiftSelfServiceConfig |
| PUT | `/api/v1/workforce/shift-self-service-config` | setShiftSelfServiceConfig |
| GET | `/api/v1/workforce/shift-swaps` | listShiftSwaps |
| GET | `/api/v1/workforce/shift-swaps/{id}` | getShiftSwap |
| POST | `/api/v1/workforce/shift-swaps/{id}/acceptance` | acceptShiftSwap |
| POST | `/api/v1/workforce/shift-swaps/{id}/approval` | approveShiftSwap |
| POST | `/api/v1/workforce/shift-swaps/{id}/cancellation` | cancelShiftSwap |
| POST | `/api/v1/workforce/shift-swaps/{id}/declination` | declineShiftSwap |
| POST | `/api/v1/workforce/shift-swaps/{id}/rejection` | rejectShiftSwap |
| GET | `/api/v1/workforce/staff-credentials` | listStaffCredentials |
| POST | `/api/v1/workforce/staff-credentials` | registerStaffCredential |
| GET | `/api/v1/workforce/staff-credentials/expiring` | listExpiringStaffCredentials |
| GET | `/api/v1/workforce/staff-credentials/{id}` | getStaffCredential |
| POST | `/api/v1/workforce/staff-credentials/{id}/renewal` | renewStaffCredential |
| POST | `/api/v1/workforce/staff-credentials/{id}/status` | changeStaffCredentialStatus |
| GET | `/api/v1/workforce/staff-employees` | listStaffEmployees |
| POST | `/api/v1/workforce/staff-employees` | onboardStaffEmployee |
| GET | `/api/v1/workforce/staff-employees/{id}` | getStaffEmployee |
| PUT | `/api/v1/workforce/staff-employees/{id}` | updateStaffEmployee |
| POST | `/api/v1/workforce/staff-employees/{id}/offboard` | offboardStaffEmployee |
| GET | `/api/v1/workforce/staff-id-prefixes` | listStaffIdPrefixes |
| PUT | `/api/v1/workforce/staff-id-prefixes/{roleCode}` | setStaffIdPrefix |
| GET | `/api/v1/workforce/staff-profile-settings` | getStaffProfileSettings |
| PUT | `/api/v1/workforce/staff-profile-settings` | saveStaffProfileSettings |
| GET | `/api/v1/workforce/staff-profiles` | listStaffProfileCards |
| GET | `/api/v1/workforce/staff-profiles/me` | getMyStaffProfile |
| PUT | `/api/v1/workforce/staff-profiles/me` | updateMyStaffProfile |
| GET | `/api/v1/workforce/staff-profiles/me/photo` | getMyStaffPhoto |
| PUT | `/api/v1/workforce/staff-profiles/me/photo` | putMyStaffPhoto |
| GET | `/api/v1/workforce/staff-profiles/{employeeId}` | getStaffProfile |
| PUT | `/api/v1/workforce/staff-profiles/{employeeId}/admin` | updateStaffProfileAdmin |
| GET | `/api/v1/workforce/staff-profiles/{employeeId}/assignment-history` | getStaffAssignmentHistory |
| GET | `/api/v1/workforce/staff-profiles/{employeeId}/photo` | getStaffPhoto |
| PUT | `/api/v1/workforce/staff-profiles/{employeeId}/photo` | putStaffPhoto |
| GET | `/api/v1/workforce/staff-shifts` | listStaffShifts |
| POST | `/api/v1/workforce/staff-shifts` | scheduleStaffShift |
| GET | `/api/v1/workforce/staff-shifts/{id}` | getStaffShift |
| POST | `/api/v1/workforce/staff-shifts/{id}/absence` | markStaffShiftAbsent |
| POST | `/api/v1/workforce/staff-shifts/{id}/completion` | completeStaffShift |
| POST | `/api/v1/workforce/staff-shifts/{id}/start` | startStaffShift |
| GET | `/api/v1/workforce/staff-unavailability` | listStaffUnavailability |
| GET | `/api/v1/workforce/time-off-requests` | listTimeOffRequests |
| POST | `/api/v1/workforce/time-off-requests/{id}/approval` | approveTimeOffRequest |
| POST | `/api/v1/workforce/time-off-requests/{id}/rejection` | rejectTimeOffRequest |

### `GET /api/v1/medical-education/catalogue`

Operation: `listMedicalEducationTypes`  
Tag: medical_education

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-education/catalogue`

Operation: `createMedicalEducationType`  
Tag: medical_education

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/medical-education/catalogue/{id}`

Operation: `updateMedicalEducationType`  
Tag: medical_education

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-education/records`

Operation: `listMedicalEducationRecords`  
Tag: medical_education

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-education/records`

Operation: `createMedicalEducationRecord`  
Tag: medical_education

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-education/records/{id}`

Operation: `getMedicalEducationRecord`  
Tag: medical_education

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/medical-education/records/{id}`

Operation: `updateMedicalEducationRecord`  
Tag: medical_education

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-education/records/{id}/history`

Operation: `getMedicalEducationRecordHistory`  
Tag: medical_education

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/medical-education/records/{id}/transitions`

Operation: `moveMedicalEducationRecord`  
Tag: medical_education

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-education/reports/status-times`

Operation: `listMedicalEducationStatusTimes`  
Tag: medical_education

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/medical-education/reports/summary`

Operation: `getMedicalEducationSummary`  
Tag: medical_education

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/medical-education/assessments`

Operation: `listOpsPackMedicalEducationAssessments`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OpsPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/medical-education/assessments`

Operation: `recordOpsPackMedicalEducationAssessment`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OpsPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/medical-education/assessments/{id}`

Operation: `getOpsPackMedicalEducationAssessment`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/medical-education/assessments/{id}/review`

Operation: `reviewOpsPackMedicalEducationAssessment`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/operations-pack/medical-education/rule-config/{ruleCode}`

Operation: `setOpsPackMedicalEducationRuleConfig`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | OpsPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/medical-education/standards`

Operation: `listOpsPackMedicalEducationStandards`  
Tag: medical_education

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/staff-learning/assessments`

Operation: `listOpsPackStaffLearningAssessments`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Newest first; facility-scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | OpsPackAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/staff-learning/assessments`

Operation: `recordOpsPackStaffLearningAssessment`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. Idempotent. Score, band and flags are computed server side from the rule and the clinic parameters; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `OpsPackAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `ruleCode` | string | yes |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/staff-learning/assessments/{id}`

Operation: `getOpsPackStaffLearningAssessment`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/operations-pack/staff-learning/assessments/{id}/review`

Operation: `reviewOpsPackStaffLearningAssessment`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin or clinician. recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | OpsPackAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/operations-pack/staff-learning/rule-config/{ruleCode}`

Operation: `setOpsPackStaffLearningRuleConfig`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. Admin only. Sets (merges) the clinic parameters of one rule; If-Match is the current version, 0 when none exists yet.

| Parameter | In | Required | Type |
|---|---|---|---|
| `ruleCode` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `OpsPackConfigRequest`

| Field | Type | Required |
|---|---|---|
| `params` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | OpsPackRuleConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/operations-pack/staff-learning/standards`

Operation: `listOpsPackStaffLearningStandards`  
Tag: staff_learning

Flag api.<module> (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md); limits the standard leaves to the facility are clinic parameters, refused as not configured until set. The published rules of this module with standard, edition, citation, typed inputs, the clinic parameters each needs and the parameters currently configured. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | OpsPackStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/catalogue`

Operation: `listStaffLearningTypes`  
Tag: staff_learning

| Parameter | In | Required | Type |
|---|---|---|---|
| `active` | query | no | boolean |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTypePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/staff-learning/catalogue`

Operation: `createStaffLearningType`  
Tag: staff_learning

Admin only (placeholder). Defines a record type of this module; nothing is seeded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/staff-learning/catalogue/{id}`

Operation: `updateStaffLearningType`  
Tag: staff_learning

Admin only. The code never changes; the flow cannot change once records of the type exist.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTypeRequest`

| Field | Type | Required |
|---|---|---|
| `active` | boolean | no |
| `code` | string | yes |
| `fields` | array of RegisterField | no |
| `flow` | array of string | no |
| `maxValue` | number or null | no |
| `minValue` | number or null | no |
| `name` | string | yes |
| `requiresReleaseCheck` | boolean | no |
| `version` | integer or null (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterType |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/records`

Operation: `listStaffLearningRecords`  
Tag: staff_learning

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string |
| `status` | query | no | string |
| `flagged` | query | no | boolean |
| `subjectRef` | query | no | string |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/staff-learning/records`

Operation: `createStaffLearningRecord`  
Tag: staff_learning

Admin or clinician (placeholder). Starts in the first state of the record type's flow.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `RegisterRecordRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `kind` | string | yes |
| `linkedRecordId` | string or null | no |
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/records/{id}`

Operation: `getStaffLearningRecord`  
Tag: staff_learning

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/staff-learning/records/{id}`

Operation: `updateStaffLearningRecord`  
Tag: staff_learning

Replaces the editable content; refused once the last state of the flow is reached.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `occurredAt` | string or null (date-time) | no |
| `payload` | object | no |
| `quantity` | number or null | no |
| `subjectRef` | string or null | no |
| `title` | string | yes |
| `unit` | string or null | no |
| `version` | integer (int64) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/records/{id}/history`

Operation: `getStaffLearningRecordHistory`  
Tag: staff_learning

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterHistory |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/staff-learning/records/{id}/transitions`

Operation: `moveStaffLearningRecord`  
Tag: staff_learning

Moves the record to a later state of its flow; the time and actor are kept in the history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `RegisterTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | RegisterRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/reports/status-times`

Operation: `listStaffLearningStatusTimes`  
Tag: staff_learning

Records of the period with the time of each state they passed through.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | RegisterTimedRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/staff-learning/reports/summary`

Operation: `getStaffLearningSummary`  
Tag: staff_learning

Counts per record type and state (plain sums of recorded quantities per unit); no formula.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | RegisterSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/migrations`

Operation: `runWorkforceMigration`  
Tag: workforce

Admin only. CLINICAL-RISK (payroll): figures are recomputed with the ported rule, never trusted; no approver, payment date or CNPS matricule is invented.

Request body: `WorkforceMigrationRequest`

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

### `POST /api/v1/workforce/migrations/staff-shifts`

Operation: `runShiftMigration`  
Tag: workforce

Admin only; flag api.workforce. Idempotent. endTime must be after startTime; a shift overlapping another non-absent shift of the same person (in the database or earlier in the same file) is rejected.

Request body: `ShiftMigrationRequest`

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

### `GET /api/v1/workforce/my-achievements`

Operation: `getMyAchievements`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). Counts only of records attributed to the caller (actor columns) in each module, via read-only ports; current period (week|month|quarter|year in the clinic time zone) vs the previous full period; distinct patients as one aggregate number; streak; milestones with templated EN/FR thank-you messages.

| Parameter | In | Required | Type |
|---|---|---|---|
| `period` | query | no | string (week, month, quarter, year) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Summary | AchievementSummary |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-achievements/shares`

Operation: `listMyAchievementShares`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). The caller's own share cards, newest first (max 50).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Shares | AchievementShareList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-achievements/shares`

Operation: `createMyAchievementShare`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). Freezes 1-6 of the caller's counts (recomputed by the server) with display name, role/department, optional staff number and organisation name under a signed code for the QR (https://medicabria.com/verify/achievement/<code>). No patient data. Audited; Idempotency-Key required.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AchievementShareRequest`

| Field | Type | Required |
|---|---|---|
| `displayName` | string or null | no |
| `includeOrganisation` | boolean | no |
| `includeStaffNumber` | boolean | no |
| `metricKeys` | array of string | yes |
| `period` | string (week, month, quarter, year) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | AchievementShare |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-achievements/shares/{id}/revocation`

Operation: `revokeMyAchievementShare`  
Tag: mobile_practitioner

Flag api.mobile_practitioner (default OFF => 404). The role check runs before any header, path or body validation. admin|clinician|triage_nurse|pharmacist|lab_technician|radiographer|cashier|accountant|hr_payroll (every staff role; self only, no parameter names another person). The owner revokes their card (404 for anyone else's); If-Match = version (412); 409 when already revoked. The public verification then answers revoked. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Revoked | AchievementShare |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-shifts`

Operation: `listMyShifts`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. when=upcoming (default, soonest first), past (newest first) or range (from/to required, at most 62 days, for the calendar). Cancelled and reassigned shifts are left out of upcoming and range.

| Parameter | In | Required | Type |
|---|---|---|---|
| `when` | query | no | string (upcoming, past, range) |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | MyShiftPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-shifts/hours`

Operation: `getMyShiftHours`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Scheduled and worked minutes of shifts overlapping [from, to) (at most 62 days), clipped to the window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Totals | MyShiftHours |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-shifts/today`

Operation: `getMyShiftToday`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. The in-progress or next shift overlapping [from, to) (the device's local day), with colleagues on the same shift (names only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Today | MyShiftToday |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-shifts/{id}`

Operation: `getMyShift`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Detail with attendance, late / early flags (only when the tenant set grace periods) and colleagues (names only).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Detail | MyShiftDetail |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-shifts/{id}/clock-in`

Operation: `clockInMyShift`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Only when the tenant enabled clock in / out (409 otherwise). Records the device time and the server time; scheduled -> active. Audited CLOCK_IN_SHIFT.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ClockRequest`

| Field | Type | Required |
|---|---|---|
| `deviceTime` | string or null (date-time) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MyShiftDetail |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-shifts/{id}/clock-out`

Operation: `clockOutMyShift`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. active -> completed; device and server time. Audited CLOCK_OUT_SHIFT.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ClockRequest`

| Field | Type | Required |
|---|---|---|
| `deviceTime` | string or null (date-time) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | MyShiftDetail |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-shifts/{id}/swap-options`

Operation: `listMyShiftSwapOptions`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Colleagues of the same role at the shift's facility (names only) and their upcoming scheduled shifts within 14 days.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Options | SwapOptions |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-shifts/{id}/swap-requests`

Operation: `requestMyShiftSwap`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Swap (with a colleague's shift) or cover request for an upcoming scheduled shift; same role only; one open request per shift. The colleague is notified. Audited REQUEST_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ShiftSwapRequestBody`

| Field | Type | Required |
|---|---|---|
| `kind` | string (swap, cover) | yes |
| `reason` | string or null | no |
| `targetShiftId` | string or null | no |
| `targetUserId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Requested | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-time-off`

Operation: `listMyTimeOff`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Newest first. No leave module exists: requests are stored for HR approval.

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TimeOffRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-time-off`

Operation: `requestMyTimeOff`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Request time off (at most 366 days). HR notified. Audited REQUEST_TIME_OFF.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TimeOffRequestBody`

| Field | Type | Required |
|---|---|---|
| `endDate` | string (date) | yes |
| `reason` | string or null | no |
| `startDate` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Requested | TimeOffRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-time-off/{id}/cancellation`

Operation: `cancelMyTimeOff`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Cancels a pending request. Audited CANCEL_TIME_OFF.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | TimeOffRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/my-unavailability`

Operation: `listMyUnavailability`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Active unavailable days in [from, to] (dates, at most 92 days).

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Days | UnavailabilityList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-unavailability`

Operation: `markMyUnavailability`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Marks a day unavailable for HR planning (one active per day). Audited RECORD_UNAVAILABILITY.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `UnavailabilityBody`

| Field | Type | Required |
|---|---|---|
| `day` | string (date) | yes |
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | Unavailability |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/my-unavailability/{id}/withdrawal`

Operation: `withdrawMyUnavailability`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. Withdraws (never deletes). Audited WITHDRAW_UNAVAILABILITY.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Unavailability |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-changes`

Operation: `listPayChanges`  
Tag: workforce

Admin and hr_payroll. Proposed, approved and rejected pay-scale and pay-configuration changes, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (draft, approved, rejected) |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Changes | PayChangeList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-changes/{id}`

Operation: `getPayChange`  
Tag: workforce

Admin and hr_payroll.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Change | PayChange |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/pay-changes/{id}/approve`

Operation: `approvePayChange`  
Tag: workforce

Admin and hr_payroll, and NOT the proposer (409 SEPARATION_OF_DUTIES; the database refuses it too). Applies the proposal as a new insert-only version carrying the approval id; only then can a payslip use it. 409 when already decided. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PayChangeDecision`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Approved and applied | PayChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/pay-changes/{id}/reject`

Operation: `rejectPayChange`  
Tag: workforce

Admin and hr_payroll, not the proposer. A reason is required. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `PayChangeDecision`

| Field | Type | Required |
|---|---|---|
| `note` | string | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Rejected | PayChange |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-configurations`

Operation: `listPayConfigurations`  
Tag: workforce

Admin and hr_payroll. Every active employee with the configuration in force on asOf (current.config is null where none).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Employees | EmployeePayList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-configurations/employees/{employeeId}`

Operation: `getEmployeePayConfiguration`  
Tag: workforce

Admin and hr_payroll. The configuration in force on asOf and the full version history.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Record | EmployeePay |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/pay-configurations/employees/{employeeId}`

Operation: `putEmployeePayConfiguration`  
Tag: workforce

PROPOSES a new version effective from a date (maker-checker, D1090): nothing reaches a payslip until a DIFFERENT person approves it at /pay-changes/{id}/approve. The same values as the approved version for that date are a no-op (created=false). Writes: admin and hr_payroll. The role is checked before the body is read. Audited. 409 on a stale expectedVersion; 400 for an unknown grade or an offboarded employee.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |

Request body: `PayConfigRequest`

| Field | Type | Required |
|---|---|---|
| `baseSalaryXaf` | integer or null (int64) | no |
| `bonusXaf` | integer (int64) | no |
| `clinicalRiskAllowanceXaf` | integer (int64) | no |
| `effectiveFrom` | string (date) | yes |
| `expectedVersion` | integer or null (int64) | no |
| `fixedDeductionsXaf` | integer (int64) | no |
| `gradeCode` | string or null | no |
| `note` | string or null | no |
| `onCallAllowanceXaf` | integer (int64) | no |
| `otherAllowancesXaf` | integer (int64) | no |
| `overtimeRatePerHourXaf` | integer (int64) | no |
| `transportHousingAllowanceXaf` | integer (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Nothing to approve (same as the approved version or a waiting proposal) | PayConfigUpsert |
| 202 | Proposed as a draft; a different person approves it (D1090) | PayConfigUpsert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/pay-configurations/employees/{employeeId}/login-link`

Operation: `linkEmployeeLogin`  
Tag: workforce

Names the login subject that IS this employee, so they can read their own record at /pay-configurations/me. Writes: admin and hr_payroll. The role is checked before the body is read. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |

Request body: `EmployeeLoginLinkRequest`

| Field | Type | Required |
|---|---|---|
| `subjectId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 204 | Linked |  |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-configurations/export`

Operation: `exportPayConfigurations`  
Tag: workforce

Admin and hr_payroll. CSV, one row per active employee (header employeeNumber,fullName,effectiveFrom,gradeCode,baseSalaryXaf,onCallAllowanceXaf,clinicalRiskAllowanceXaf,transportHousingAllowanceXaf,otherAllowancesXaf,bonusXaf,fixedDeductionsXaf,overtimeRatePerHourXaf,note); blank cells where unconfigured. Audited (EXPORT_DATA).

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | CSV | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/pay-configurations/import`

Operation: `importPayConfigurations`  
Tag: workforce

Imports the export format back: employeeNumber and effectiveFrom required; gradeCode or baseSalaryXaf required; blank amount = 0; whole XAF only. dryRun=true lists per-row rejection reasons and writes nothing; apply is all or nothing (any rejected row aborts it, 400) and idempotent; every new version is audited. Writes: admin and hr_payroll. The role is checked before the body is read.

Request body: `PayCsvRequest`

| Field | Type | Required |
|---|---|---|
| `csv` | string | yes |
| `dryRun` | boolean or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | PayCsvResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-configurations/me`

Operation: `getMyPayConfiguration`  
Tag: workforce

The caller's OWN pay record: the employee whose login link names the caller (any staff role). 404 when no employee is linked; never another person's record.

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Own record | EmployeePay |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-configurations/readiness`

Operation: `getPayConfigurationReadiness`  
Tag: workforce

Admin and hr_payroll. Active employees with no pay configuration (or none that yields a base salary) on asOf, with counts.

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Readiness | PayReadiness |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-period-settings`

Operation: `getPayPeriodSettings`  
Tag: workforce

Admin and hr_payroll. Version 0 and null fields until the clinic saves its settings.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | PayPeriodSettings |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/pay-period-settings`

Operation: `putPayPeriodSettings`  
Tag: workforce

Pay day and default payment method (the period is monthly). Writes: admin and hr_payroll. The role is checked before the body is read. Audited. 409 on a stale expectedVersion.

Request body: `PayPeriodSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `defaultPaymentMethod` | string or null | no |
| `expectedVersion` | integer or null (int64) | no |
| `payDayOfMonth` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | PayPeriodSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/pay-scales`

Operation: `listPayScales`  
Tag: workforce

Admin and hr_payroll. The clinic's own grades: the scale in force on asOf per grade, or every version with history=true. Empty until the clinic defines grades.

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |
| `history` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Scales | PayScaleList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/pay-scales/{gradeCode}`

Operation: `putPayScale`  
Tag: workforce

PROPOSES a new version of a grade (maker-checker, D1090); a different person approves it. The same values again are a no-op. Writes: admin and hr_payroll. The role is checked before the body is read. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `gradeCode` | path | yes | string |

Request body: `PayScaleRequest`

| Field | Type | Required |
|---|---|---|
| `baseSalaryXaf` | integer (int64) | yes |
| `effectiveFrom` | string (date) | yes |
| `expectedVersion` | integer or null (int64) | no |
| `label` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Nothing to approve (same as the approved scale or a waiting proposal) | PayScaleUpsert |
| 202 | Proposed as a draft; a different person approves it (D1090) | PayScaleUpsert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payroll-runs`

Operation: `listPayrollRuns`  
Tag: workforce

admin, hr_payroll, accountant. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `periodMonth` | query | no | string |
| `status` | query | no | string (draft, submitted, approved, paid) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PayrollRunPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payroll-runs`

Operation: `createPayrollRun`  
Tag: workforce

admin or hr_payroll (preparer). Creates the DRAFT run of a period and facility (one per period and facility; 409 otherwise) and puts every unassigned draft payslip of the period into it; payslips generated later for the period join the open draft run. Audited CREATE_PAYROLL_RUN.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PayrollRunRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string or null | no |
| `periodMonth` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Draft run | PayrollRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payroll-runs/{id}`

Operation: `getPayrollRun`  
Tag: workforce

admin, hr_payroll, accountant.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PayrollRun |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payroll-runs/{id}/approval`

Operation: `approvePayrollRun`  
Tag: workforce

admin or accountant. submitted -> approved: approves and locks every payslip of the run. Audited APPROVE_PAYROLL_RUN. Maker-checker: the person who prepared or submitted the run, or who generated or adjusted one of its payslips, cannot approve or pay it (409 SEPARATION_OF_DUTIES; the database also refuses it). Every payslip of the run moves in the same transaction (checked by the database at commit). The role is checked before the headers or body (403). Audited with the actor and published to the outbox.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PayrollRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payroll-runs/{id}/payment`

Operation: `markPayrollRunPaid`  
Tag: workforce

admin or accountant. approved -> paid: payment release for every payslip of the run. Audited PAY_PAYROLL_RUN. Maker-checker: the person who prepared or submitted the run, or who generated or adjusted one of its payslips, cannot approve or pay it (409 SEPARATION_OF_DUTIES; the database also refuses it). Every payslip of the run moves in the same transaction (checked by the database at commit). The role is checked before the headers or body (403). Audited with the actor and published to the outbox.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PayrollRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payroll-runs/{id}/payslips`

Operation: `listPayrollRunPayslips`  
Tag: workforce

admin, hr_payroll, accountant. Every payslip of the run (bounded by the headcount; not paginated). An accountant-only reader gets the minimum-necessary projection.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Payslips | PayslipPage |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payroll-runs/{id}/rejection`

Operation: `rejectPayrollRun`  
Tag: workforce

admin or accountant. submitted -> draft with a reason; every payslip goes back to draft. Audited REJECT_PAYROLL_RUN. Maker-checker: the person who prepared or submitted the run, or who generated or adjusted one of its payslips, cannot approve or pay it (409 SEPARATION_OF_DUTIES; the database also refuses it). Every payslip of the run moves in the same transaction (checked by the database at commit). The role is checked before the headers or body (403). Audited with the actor and published to the outbox.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PayrollRunRejectionRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PayrollRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payroll-runs/{id}/submission`

Operation: `submitPayrollRun`  
Tag: workforce

admin or hr_payroll. draft -> submitted: freezes the run totals and submits every payslip. Audited SUBMIT_PAYROLL_RUN. Maker-checker: the person who prepared or submitted the run, or who generated or adjusted one of its payslips, cannot approve or pay it (409 SEPARATION_OF_DUTIES; the database also refuses it). Every payslip of the run moves in the same transaction (checked by the database at commit). The role is checked before the headers or body (403). Audited with the actor and published to the outbox.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | PayrollRun |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payroll-summary`

Operation: `getPayrollSummary`  
Tag: workforce

admin, hr_payroll or accountant (role checked before any parameter). Read-only. Payslip totals per month and status, or per month, status and cost centre (department) with groupBy=costCentre: the payroll journal totals finance posts (what the payroll rule computed; nothing recalculated). Totals only: no individual's amounts or identifiers (minimum necessary). format=csv exports RFC 4180 CSV (formula-injection safe).

| Parameter | In | Required | Type |
|---|---|---|---|
| `fromMonth` | query | no | string |
| `toMonth` | query | no | string |
| `groupBy` | query | no | string (status, costCentre) |
| `format` | query | no | string (json, csv) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Report | string |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payslips`

Operation: `listPayslips`  
Tag: workforce

admin, hr_payroll, accountant. For an accountant without an HR role the personal identifiers (cnpsMatricule) are withheld (redacted=true): minimum necessary.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | query | no | string |
| `periodMonth` | query | no | string |
| `status` | query | no | string (draft, submitted, approved, paid) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PayslipPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips`

Operation: `generatePayslip`  
Tag: workforce

FINANCE/LEGAL-RISK. Computes a DRAFT payslip from the employee's OWN pay configuration in force on the first day of the month (D834) and the statutory parameter set in force that day (statutory figures NOT validated against current law). 422 when no pay configuration or no base salary exists (nothing is written). The payslip records the pay-configuration version and statutory set it used (GET /payslips/{id}/pay-source). One payslip per employee and month.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PayslipRequest`

| Field | Type | Required |
|---|---|---|
| `employeeId` | string | yes |
| `paymentMethod` | string | no |
| `periodMonth` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Draft generated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payslips/{id}`

Operation: `getPayslip`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Payslip |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{id}/approval`

Operation: `approvePayslip`  
Tag: workforce

admin or accountant (finance checker). submitted -> approved. Audited APPROVE_PAYSLIP. Segregation of duties (maker-checker): the preparer is the person who generated the payslip; approval, rejection and payment must be done by a DIFFERENT person (409 SEPARATION_OF_DUTIES). The role is checked before the headers or body (403). Audited with the actor.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{id}/dipe-declaration`

Operation: `declarePayslipDipe`  
Tag: workforce

admin or hr_payroll. Records the CNPS DIPE declaration (approved or paid slips only; TypeScript hard-coded it true).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payslips/{id}/pay-source`

Operation: `getPayslipPaySource`  
Tag: workforce

Admin only. Which pay-configuration version and statutory parameter set produced the payslip. 404 for a payslip generated by a legacy path.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaySource |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{id}/payment`

Operation: `markPayslipPaid`  
Tag: workforce

admin or accountant (payment release). approved -> paid. Audited PAY_PAYSLIP. Segregation of duties (maker-checker): the preparer is the person who generated the payslip; approval, rejection and payment must be done by a DIFFERENT person (409 SEPARATION_OF_DUTIES). The role is checked before the headers or body (403). Audited with the actor.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{id}/rejection`

Operation: `rejectPayslip`  
Tag: workforce

admin or accountant. submitted -> draft with a reason; the preparer corrects and resubmits. Audited REJECT_PAYSLIP. Segregation of duties (maker-checker): the preparer is the person who generated the payslip; approval, rejection and payment must be done by a DIFFERENT person (409 SEPARATION_OF_DUTIES). The role is checked before the headers or body (403). Audited with the actor.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PayslipRejectionRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{id}/submission`

Operation: `submitPayslip`  
Tag: workforce

admin or hr_payroll (preparer). draft -> submitted for approval. Audited SUBMIT_PAYSLIP. Segregation of duties (maker-checker): the preparer is the person who generated the payslip; approval, rejection and payment must be done by a DIFFERENT person (409 SEPARATION_OF_DUTIES). The role is checked before the headers or body (403). Audited with the actor.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/payslips/{payslipId}/adjustments`

Operation: `listPayslipAdjustments`  
Tag: workforce

admin, hr_payroll, accountant. Every adjustment line, removed ones included (with who removed them and why).

| Parameter | In | Required | Type |
|---|---|---|---|
| `payslipId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Adjustments | PayrollAdjustmentList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{payslipId}/adjustments`

Operation: `addPayslipAdjustment`  
Tag: workforce

admin or hr_payroll, while the payslip is DRAFT (409 once submitted: reject it before payment, or adjust the next run after payment). Adds a typed earning or deduction and recomputes the payslip. Audited ADD_PAYROLL_ADJUSTMENT with the actor and reason. Role before headers and body.

| Parameter | In | Required | Type |
|---|---|---|---|
| `payslipId` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PayrollAdjustmentRequest`

| Field | Type | Required |
|---|---|---|
| `amountXaf` | integer (int64) | yes |
| `kind` | string (earning, deduction) | yes |
| `reason` | string | yes |
| `relatedPayslipId` | string or null | no |
| `type` | string (bonus, overtime, allowance, advance_recovery, loan_repayment, correction, reversal, other) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Added | PayrollAdjustment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/payslips/{payslipId}/adjustments/{adjustmentId}/removal`

Operation: `removePayslipAdjustment`  
Tag: workforce

admin or hr_payroll, while the payslip is DRAFT. Records the removal (never deletes) with a reason and recomputes the payslip. Audited REMOVE_PAYROLL_ADJUSTMENT. Role before headers and body.

| Parameter | In | Required | Type |
|---|---|---|---|
| `payslipId` | path | yes | string |
| `adjustmentId` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PayrollAdjustmentRemovalRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Removed | PayrollAdjustment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/shift-self-service-config`

Operation: `getShiftSelfServiceConfig`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. The tenant's settings (version 0 = never set: everything off).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | ShiftSelfServiceConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/shift-self-service-config`

Operation: `setShiftSelfServiceConfig`  
Tag: workforce

admin or hr_payroll. If-Match = current version (0 the first time). Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `ShiftSelfServiceConfigBody`

| Field | Type | Required |
|---|---|---|
| `clockEnabled` | boolean | no |
| `clockInOpensMinutes` | integer or null | no |
| `earlyLeaveGraceMinutes` | integer or null | no |
| `lateGraceMinutes` | integer or null | no |
| `reminderLeadMinutes` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | ShiftSelfServiceConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/shift-swaps`

Operation: `listShiftSwaps`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. box=mine (default) or incoming; box=approvals: admin or hr_payroll (maker-checker: never a party to the request). (default status pending_approval, within the caller's facilities).

| Parameter | In | Required | Type |
|---|---|---|---|
| `box` | query | no | string (mine, incoming, approvals) |
| `status` | query | no | string (pending_colleague, pending_approval, approved, rejected, declined, cancelled) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ShiftSwapPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/shift-swaps/{id}`

Operation: `getShiftSwap`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. A party to the request, or an approver of its facility.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Request | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/shift-swaps/{id}/acceptance`

Operation: `acceptShiftSwap`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. The colleague accepts: pending_colleague -> pending_approval (approvers notified). Audited RESPOND_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/shift-swaps/{id}/approval`

Operation: `approveShiftSwap`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). pending_approval -> approved: the original shift(s) become reassigned and the colleague's new shift(s) are created (409 on overlap). Audited APPROVE_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `DecisionNote`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/shift-swaps/{id}/cancellation`

Operation: `cancelShiftSwap`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. The requester withdraws an open request. Audited CANCEL_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/shift-swaps/{id}/declination`

Operation: `declineShiftSwap`  
Tag: workforce

Every staff role (admin, clinician, triage_nurse, pharmacist, cashier, lab_technician, radiographer, hr_payroll, accountant, research_officer), own records only. The colleague declines. Audited RESPOND_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/shift-swaps/{id}/rejection`

Operation: `rejectShiftSwap`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). Rejects with a note. Audited REJECT_SHIFT_SWAP.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `DecisionNote`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ShiftSwap |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-credentials`

Operation: `listStaffCredentials`  
Tag: workforce

Admin or clinician. Ordered by id.

| Parameter | In | Required | Type |
|---|---|---|---|
| `staffId` | query | no | string |
| `status` | query | no | string (active, suspended, revoked) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StaffCredentialPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-credentials`

Operation: `registerStaffCredential`  
Tag: workforce

Admin only. Created active. 400 when the same staff/kind/number exists.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StaffCredentialRequest`

| Field | Type | Required |
|---|---|---|
| `expiresOn` | string or null (date) | no |
| `facilityId` | string or null | no |
| `issuedOn` | string (date) | yes |
| `issuer` | string | yes |
| `kind` | string | yes |
| `note` | string or null | no |
| `number` | string | yes |
| `staffId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Registered | StaffCredential |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-credentials/expiring`

Operation: `listExpiringStaffCredentials`  
Tag: workforce

Admin or clinician. Active credentials expiring on or before today + withinDays (UTC), soonest first, already expired included. The window is the caller's choice; there is no default.

| Parameter | In | Required | Type |
|---|---|---|---|
| `withinDays` | query | yes | integer |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StaffCredentialPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-credentials/{id}`

Operation: `getStaffCredential`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StaffCredential |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-credentials/{id}/renewal`

Operation: `renewStaffCredential`  
Tag: workforce

Admin only. Sets a new expiry date; revoked credentials cannot be renewed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `StaffCredentialRenewalRequest`

| Field | Type | Required |
|---|---|---|
| `expiresOn` | string (date) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Renewed | StaffCredential |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-credentials/{id}/status`

Operation: `changeStaffCredentialStatus`  
Tag: workforce

Admin only. active <-> suspended, or revoked (terminal).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `StaffCredentialStatusRequest`

| Field | Type | Required |
|---|---|---|
| `status` | string (active, suspended, revoked) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffCredential |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-employees`

Operation: `listStaffEmployees`  
Tag: workforce

Admin only (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (onboarding, active, leave, appraisal, offboarded) |
| `department` | query | no | string (Clinical OPD, Inpatient IPD, Pharmacy, Laboratory, Revenue & Administration, Outreach Van) |
| `q` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StaffEmployeePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-employees`

Operation: `onboardStaffEmployee`  
Tag: workforce

Admin only. The employee number is assigned by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StaffEmployeeRequest`

| Field | Type | Required |
|---|---|---|
| `annualLeaveDaysRemaining` | integer | no |
| `assignedWard` | string or null | no |
| `cnpsMatricule` | string or null | no |
| `contractType` | string (Permanent (CDI), Fixed-Term (CDD), Ministry Civil Servant, Community Volunteer) | yes |
| `department` | string (Clinical OPD, Inpatient IPD, Pharmacy, Laboratory, Revenue & Administration, Outreach Van) | yes |
| `email` | string (email) | yes |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | no |
| `fullName` | string | yes |
| `hireDate` | string (date) | yes |
| `lastAppraisalScore` | integer or null | no |
| `licenseExpiryDate` | string or null (date) | no |
| `onmcLicenseNumber` | string | yes |
| `phone` | string | yes |
| `role` | string (Medical Director, Senior Clinician, Triage Nurse, Head Pharmacist, Lab Scientist, Billing & Cashier, Ward Matron, Community Agent) | yes |
| `staffRoleCode` | string or null | no |
| `status` | string (onboarding, active, leave, appraisal, offboarded) | no |
| `systemAppRole` | string (clinician, admin) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Onboarded | StaffEmployee |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-employees/{id}`

Operation: `getStaffEmployee`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StaffEmployee |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-employees/{id}`

Operation: `updateStaffEmployee`  
Tag: workforce

Replaces the editable fields; an offboarded record cannot be changed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `StaffEmployeeRequest`

| Field | Type | Required |
|---|---|---|
| `annualLeaveDaysRemaining` | integer | no |
| `assignedWard` | string or null | no |
| `cnpsMatricule` | string or null | no |
| `contractType` | string (Permanent (CDI), Fixed-Term (CDD), Ministry Civil Servant, Community Volunteer) | yes |
| `department` | string (Clinical OPD, Inpatient IPD, Pharmacy, Laboratory, Revenue & Administration, Outreach Van) | yes |
| `email` | string (email) | yes |
| `emergencyContact` | string or null | no |
| `facilityId` | string or null | no |
| `fullName` | string | yes |
| `hireDate` | string (date) | yes |
| `lastAppraisalScore` | integer or null | no |
| `licenseExpiryDate` | string or null (date) | no |
| `onmcLicenseNumber` | string | yes |
| `phone` | string | yes |
| `role` | string (Medical Director, Senior Clinician, Triage Nurse, Head Pharmacist, Lab Scientist, Billing & Cashier, Ward Matron, Community Agent) | yes |
| `staffRoleCode` | string or null | no |
| `status` | string (onboarding, active, leave, appraisal, offboarded) | no |
| `systemAppRole` | string (clinician, admin) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffEmployee |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-employees/{id}/offboard`

Operation: `offboardStaffEmployee`  
Tag: workforce

Replaces the TypeScript hard delete: the record is kept and marked offboarded.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Offboarded | StaffEmployee |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-id-prefixes`

Operation: `listStaffIdPrefixes`  
Tag: workforce

admin or hr_payroll. Effective role code -> prefix mapping (defaults + tenant overrides).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Prefixes | StaffIdPrefixList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-id-prefixes/{roleCode}`

Operation: `setStaffIdPrefix`  
Tag: workforce

admin or hr_payroll. Applies to staff IDs issued from now on; issued IDs never change. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `roleCode` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: `StaffIdPrefixRequest`

| Field | Type | Required |
|---|---|---|
| `prefix` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Prefixes | StaffIdPrefixList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profile-settings`

Operation: `getStaffProfileSettings`  
Tag: workforce

admin or hr_payroll.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | StaffProfileSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-profile-settings`

Operation: `saveStaffProfileSettings`  
Tag: workforce

admin or hr_payroll. Licence-expiry reminder window to HR (1-365 days; no default). Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: `StaffProfileSettingsRequest`

| Field | Type | Required |
|---|---|---|
| `licenseReminderDays` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Settings | StaffProfileSettings |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles`

Operation: `listStaffProfileCards`  
Tag: workforce

Every staff login role. Colleague cards in the caller's facility scope; search by name or staff ID.

| Parameter | In | Required | Type |
|---|---|---|---|
| `q` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cards | StaffProfileCards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles/me`

Operation: `getMyStaffProfile`  
Tag: workforce

Every staff login role. Own full profile; 404 when no staff record is linked to the login.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Profile | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-profiles/me`

Operation: `updateMyStaffProfile`  
Tag: workforce

Every staff login role. Own about, education, work history, languages, years of experience. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: `StaffProfileSelfRequest`

| Field | Type | Required |
|---|---|---|
| `about` | string or null | no |
| `education` | array of StaffEducation | no |
| `languages` | array of string | no |
| `workHistory` | array of StaffWork | no |
| `yearsOfExperience` | integer or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles/me/photo`

Operation: `getMyStaffPhoto`  
Tag: workforce

Every staff login role.

| Response | Meaning | Schema |
|---|---|---|
| 200 | Photo | string (binary) |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-profiles/me/photo`

Operation: `putMyStaffPhoto`  
Tag: workforce

Every staff login role. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: raw `image/jpeg` or `image/png`

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles/{employeeId}`

Operation: `getStaffProfile`  
Tag: workforce

Every staff login role. Full for self and admin/hr_payroll; card for a colleague whose facility is in scope; 404 otherwise.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Profile | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-profiles/{employeeId}/admin`

Operation: `updateStaffProfileAdmin`  
Tag: workforce

admin or hr_payroll. Department, specialty, date of birth, licence, role code; a department change keeps the staff ID and is recorded. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: `StaffProfileAdminRequest`

| Field | Type | Required |
|---|---|---|
| `dateOfBirth` | string or null (date) | no |
| `department` | string or null | no |
| `licenseExpiresOn` | string or null (date) | no |
| `licenseIssuingBody` | string or null | no |
| `licenseNumber` | string or null | no |
| `specialty` | string or null | no |
| `staffRoleCode` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles/{employeeId}/assignment-history`

Operation: `getStaffAssignmentHistory`  
Tag: workforce

admin or hr_payroll.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | History | StaffAssignmentHistory |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-profiles/{employeeId}/photo`

Operation: `getStaffPhoto`  
Tag: workforce

Every staff login role. Same visibility as the card.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Photo | string (binary) |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/workforce/staff-profiles/{employeeId}/photo`

Operation: `putStaffPhoto`  
Tag: workforce

admin or hr_payroll. Audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | no | string |

Request body: raw `image/jpeg` or `image/png`

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffProfile |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-shifts`

Operation: `listStaffShifts`  
Tag: workforce

Admin or clinician. Ordered by start time, newest first. from/to select shifts overlapping the window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `userId` | query | no | string |
| `status` | query | no | string (scheduled, active, completed, absent, reassigned) |
| `from` | query | no | string (date-time) |
| `to` | query | no | string (date-time) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | StaffShiftPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-shifts`

Operation: `scheduleStaffShift`  
Tag: workforce

Admin only (placeholder). Created as scheduled. 409 when the person already has a non-absent shift overlapping the period (TypeScript allowed it).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `StaffShiftRequest`

| Field | Type | Required |
|---|---|---|
| `assignedArea` | string | yes |
| `endTime` | string (date-time) | yes |
| `facilityId` | string or null | no |
| `role` | string | yes |
| `startTime` | string (date-time) | yes |
| `userId` | string | yes |
| `userName` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Scheduled | StaffShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-shifts/{id}`

Operation: `getStaffShift`  
Tag: workforce

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | StaffShift |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-shifts/{id}/absence`

Operation: `markStaffShiftAbsent`  
Tag: workforce

Admin only. scheduled or active -> absent. Replaces deletion: the shift is kept and frees the person's slot.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-shifts/{id}/completion`

Operation: `completeStaffShift`  
Tag: workforce

Admin only. active -> completed.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/staff-shifts/{id}/start`

Operation: `startStaffShift`  
Tag: workforce

Admin only. scheduled -> active.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | StaffShift |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/staff-unavailability`

Operation: `listStaffUnavailability`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). Everyone's active unavailable days in [from, to] for planning.

| Parameter | In | Required | Type |
|---|---|---|---|
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Days | UnavailabilityList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/workforce/time-off-requests`

Operation: `listTimeOffRequests`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `status` | query | no | string (pending, approved, rejected, cancelled) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | TimeOffRequestPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/time-off-requests/{id}/approval`

Operation: `approveTimeOffRequest`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). Decides a pending request (a rejection needs a note). Audited DECIDE_TIME_OFF.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `DecisionNote`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | TimeOffRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/workforce/time-off-requests/{id}/rejection`

Operation: `rejectTimeOffRequest`  
Tag: workforce

admin or hr_payroll (maker-checker: never a party to the request). Decides a pending request (a rejection needs a note). Audited DECIDE_TIME_OFF.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `DecisionNote`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | TimeOffRequest |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
