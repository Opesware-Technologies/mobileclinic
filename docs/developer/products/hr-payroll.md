# HR and payroll

Product slug: `hr-payroll`. 19 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/workforce/migrations` | runWorkforceMigration |
| POST | `/api/v1/workforce/migrations/staff-shifts` | runShiftMigration |
| GET | `/api/v1/workforce/payslips` | listPayslips |
| POST | `/api/v1/workforce/payslips` | generatePayslip |
| GET | `/api/v1/workforce/payslips/{id}` | getPayslip |
| POST | `/api/v1/workforce/payslips/{id}/approval` | approvePayslip |
| POST | `/api/v1/workforce/payslips/{id}/dipe-declaration` | declarePayslipDipe |
| POST | `/api/v1/workforce/payslips/{id}/payment` | markPayslipPaid |
| GET | `/api/v1/workforce/staff-employees` | listStaffEmployees |
| POST | `/api/v1/workforce/staff-employees` | onboardStaffEmployee |
| GET | `/api/v1/workforce/staff-employees/{id}` | getStaffEmployee |
| PUT | `/api/v1/workforce/staff-employees/{id}` | updateStaffEmployee |
| POST | `/api/v1/workforce/staff-employees/{id}/offboard` | offboardStaffEmployee |
| GET | `/api/v1/workforce/staff-shifts` | listStaffShifts |
| POST | `/api/v1/workforce/staff-shifts` | scheduleStaffShift |
| GET | `/api/v1/workforce/staff-shifts/{id}` | getStaffShift |
| POST | `/api/v1/workforce/staff-shifts/{id}/absence` | markStaffShiftAbsent |
| POST | `/api/v1/workforce/staff-shifts/{id}/completion` | completeStaffShift |
| POST | `/api/v1/workforce/staff-shifts/{id}/start` | startStaffShift |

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

### `GET /api/v1/workforce/payslips`

Operation: `listPayslips`  
Tag: workforce

Admin only.

| Parameter | In | Required | Type |
|---|---|---|---|
| `employeeId` | query | no | string |
| `periodMonth` | query | no | string |
| `status` | query | no | string (draft, approved, paid) |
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

FINANCE/LEGAL-RISK. Computes a DRAFT payslip with the ported statutory rule (figures NOT validated against current law). One payslip per employee and month.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PayslipRequest`

| Field | Type | Required |
|---|---|---|
| `baseSalaryXaf` | integer (int64) | yes |
| `clinicalRiskAllowanceXaf` | integer (int64) | no |
| `employeeId` | string | yes |
| `onCallAllowanceXaf` | integer (int64) | no |
| `paymentMethod` | string | yes |
| `periodMonth` | string | yes |
| `transportHousingAllowanceXaf` | integer (int64) | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Draft generated | Payslip |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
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

Admin only. draft -> approved; the approver must differ from the person who generated it.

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

### `POST /api/v1/workforce/payslips/{id}/dipe-declaration`

Operation: `declarePayslipDipe`  
Tag: workforce

Admin only. Records the CNPS DIPE declaration (approved or paid slips only; TypeScript hard-coded it true).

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

### `POST /api/v1/workforce/payslips/{id}/payment`

Operation: `markPayslipPaid`  
Tag: workforce

Admin only. approved -> paid.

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

### `GET /api/v1/workforce/staff-shifts`

Operation: `listStaffShifts`  
Tag: workforce

Admin or clinician. Ordered by start time, newest first. from/to select shifts overlapping the window.

| Parameter | In | Required | Type |
|---|---|---|---|
| `userId` | query | no | string |
| `status` | query | no | string (scheduled, active, completed, absent) |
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
