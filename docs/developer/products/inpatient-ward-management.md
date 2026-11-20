# Inpatient and ward management

Product slug: `inpatient-ward-management`. 57 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/inpatient-acute/admission-policy` | getAdmissionPolicy |
| PUT | `/api/v1/inpatient-acute/admission-policy` | setAdmissionPolicy |
| GET | `/api/v1/inpatient-acute/admissions` | listAdmissions |
| POST | `/api/v1/inpatient-acute/admissions` | admitPatient |
| GET | `/api/v1/inpatient-acute/admissions/{id}` | getAdmission |
| POST | `/api/v1/inpatient-acute/admissions/{id}/discharge` | dischargePatient |
| GET | `/api/v1/inpatient-acute/admissions/{id}/discharge-summary` | getDischargeSummary |
| GET | `/api/v1/inpatient-acute/admissions/{id}/nursing-notes` | listNursingNotes |
| POST | `/api/v1/inpatient-acute/admissions/{id}/nursing-notes` | addNursingNote |
| POST | `/api/v1/inpatient-acute/admissions/{id}/structured-discharge` | dischargeAdmissionSigned |
| POST | `/api/v1/inpatient-acute/admissions/{id}/transfer` | transferAdmission |
| GET | `/api/v1/inpatient-acute/admissions/{id}/transfers` | listAdmissionTransfers |
| GET | `/api/v1/inpatient-acute/bed-reservations` | listBedReservations |
| POST | `/api/v1/inpatient-acute/bed-reservations` | reserveBed |
| POST | `/api/v1/inpatient-acute/bed-reservations/expire` | expireBedReservations |
| POST | `/api/v1/inpatient-acute/bed-reservations/{id}/cancel` | cancelBedReservation |
| GET | `/api/v1/inpatient-acute/beds` | listBeds |
| POST | `/api/v1/inpatient-acute/beds/{id}/clean` | markBedClean |
| GET | `/api/v1/inpatient-acute/census` | getCensus |
| POST | `/api/v1/inpatient-acute/census-signoffs` | signCensus |
| GET | `/api/v1/inpatient-acute/critical-care/form-records` | listCriticalCareFormRecords |
| POST | `/api/v1/inpatient-acute/critical-care/form-records` | createCriticalCareFormRecord |
| GET | `/api/v1/inpatient-acute/critical-care/form-records/{id}` | getCriticalCareFormRecord |
| PUT | `/api/v1/inpatient-acute/critical-care/form-records/{id}` | updateCriticalCareFormRecord |
| GET | `/api/v1/inpatient-acute/icu-flowsheets` | listIcuFlowsheets |
| POST | `/api/v1/inpatient-acute/icu-flowsheets` | recordIcuFlowsheet |
| GET | `/api/v1/inpatient-acute/icu-flowsheets/{id}` | getIcuFlowsheet |
| POST | `/api/v1/inpatient-acute/migrations` | runInpatientMigration |
| GET | `/api/v1/inpatient-acute/neonatal/form-records` | listNeonatalFormRecords |
| POST | `/api/v1/inpatient-acute/neonatal/form-records` | createNeonatalFormRecord |
| GET | `/api/v1/inpatient-acute/neonatal/form-records/{id}` | getNeonatalFormRecord |
| PUT | `/api/v1/inpatient-acute/neonatal/form-records/{id}` | updateNeonatalFormRecord |
| GET | `/api/v1/inpatient-acute/news2/escalation-levels` | listNews2EscalationLevels |
| PUT | `/api/v1/inpatient-acute/news2/escalation-levels` | setNews2EscalationLevel |
| POST | `/api/v1/inpatient-acute/news2/evaluations` | evaluateNews2 |
| GET | `/api/v1/inpatient-acute/nursing/form-records` | listNursingFormRecords |
| POST | `/api/v1/inpatient-acute/nursing/form-records` | createNursingFormRecord |
| GET | `/api/v1/inpatient-acute/nursing/form-records/{id}` | getNursingFormRecord |
| PUT | `/api/v1/inpatient-acute/nursing/form-records/{id}` | updateNursingFormRecord |
| GET | `/api/v1/inpatient-acute/paediatrics/growth-references` | listPaediatricGrowthReferences |
| POST | `/api/v1/inpatient-acute/paediatrics/growth-references` | importPaediatricGrowthReference |
| POST | `/api/v1/inpatient-acute/paediatrics/growth-zscores` | calculatePaediatricZScore |
| POST | `/api/v1/inpatient-acute/paediatrics/immunisation-assessments` | assessPaediatricImmunisation |
| GET | `/api/v1/inpatient-acute/paediatrics/immunisation-schedules` | listPaediatricImmunisationSchedules |
| POST | `/api/v1/inpatient-acute/paediatrics/immunisation-schedules` | importPaediatricImmunisationSchedule |
| GET | `/api/v1/inpatient-acute/theatre/cases` | listTheatreCases |
| POST | `/api/v1/inpatient-acute/theatre/cases` | createTheatreCase |
| GET | `/api/v1/inpatient-acute/theatre/cases/{id}` | getTheatreCase |
| PUT | `/api/v1/inpatient-acute/theatre/cases/{id}` | updateTheatreCase |
| POST | `/api/v1/inpatient-acute/theatre/cases/{id}/transition` | transitionTheatreCase |
| GET | `/api/v1/inpatient-acute/theatre/form-records` | listTheatreFormRecords |
| POST | `/api/v1/inpatient-acute/theatre/form-records` | createTheatreFormRecord |
| GET | `/api/v1/inpatient-acute/theatre/form-records/{id}` | getTheatreFormRecord |
| PUT | `/api/v1/inpatient-acute/theatre/form-records/{id}` | updateTheatreFormRecord |
| GET | `/api/v1/inpatient-acute/wards` | listWards |
| POST | `/api/v1/inpatient-acute/wards` | createWard |
| POST | `/api/v1/inpatient-acute/wards/{id}/beds` | addBed |

### `GET /api/v1/inpatient-acute/admission-policy`

Operation: `getAdmissionPolicy`  
Tag: inpatient_acute

The facility's limit of overlapping ACTIVE admissions per patient (default 1). Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | AdmissionPolicy |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/admission-policy`

Operation: `setAdmissionPolicy`  
Tag: inpatient_acute

Admin only (role before body). Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | yes | string |

Request body: `AdmissionPolicyRequest`

| Field | Type | Required |
|---|---|---|
| `maxActivePerPatient` | integer | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Saved | AdmissionPolicy |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/admissions`

Operation: `listAdmissions`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `status` | query | no | string (admitted, discharged, transferred) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | AdmissionPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/admissions`

Operation: `admitPatient`  
Tag: inpatient_acute

CLINICAL-RISK. Only an available bed can be taken (one active admission per bed, enforced by the database). With the tenant gate inpatient_bed_controls ON: clinician only; one active admission per patient (409), a signed current census (422 NOT_CONFIGURED), a recorded ward capacity that is not exceeded, and a reserved bed only for its reserved patient.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `AdmissionRequest`

| Field | Type | Required |
|---|---|---|
| `admittedBy` | string or null | no |
| `bedId` | string | yes |
| `patientId` | string | yes |
| `provisionalDiagnosis` | string | yes |
| `wardId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Admitted | Admission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/admissions/{id}`

Operation: `getAdmission`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Admission |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/admissions/{id}/discharge`

Operation: `dischargePatient`  
Tag: inpatient_acute

CLINICAL-RISK. Summary required; the bed moves to cleaning. With the tenant gate inpatient_bed_controls ON this is refused (400): use structured-discharge.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `DischargeRequest`

| Field | Type | Required |
|---|---|---|
| `summary` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Discharged | Admission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/admissions/{id}/discharge-summary`

Operation: `getDischargeSummary`  
Tag: inpatient_acute

The signed structured discharge summary. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | DischargeSummary |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/admissions/{id}/nursing-notes`

Operation: `listNursingNotes`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | NursingNotePage |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/admissions/{id}/nursing-notes`

Operation: `addNursingNote`  
Tag: inpatient_acute

Append-only bedside round.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `NursingNoteRequest`

| Field | Type | Required |
|---|---|---|
| `interventions` | string or null | no |
| `nurseName` | string or null | no |
| `observation` | string | yes |
| `vitals` | object or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | NursingNote |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/admissions/{id}/structured-discharge`

Operation: `dischargeAdmissionSigned`  
Tag: inpatient_acute

CLINICAL-RISK. Clinician only. Every section is required (write none explicitly); the summary is signed and never edited; the bed moves to cleaning. With the gate ON the plain discharge is refused (400). Idempotent; If-Match is the admission version. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `StructuredDischargeRequest`

| Field | Type | Required |
|---|---|---|
| `alerts` | string | yes |
| `condition` | string | yes |
| `course` | string | yes |
| `diagnosis` | string | yes |
| `followUp` | string | yes |
| `medicationReconciliation` | string | yes |
| `procedures` | string | yes |
| `referrals` | string | yes |
| `signed` | boolean | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Discharged admission | Admission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/admissions/{id}/transfer`

Operation: `transferAdmission`  
Tag: inpatient_acute

CLINICAL-RISK. Clinician or triage_nurse. Releases the old bed (cleaning) and occupies the new one in ONE transaction on the SAME admission; the target must be available (or reserved for this patient), in the same facility, inside the ward capacity. Idempotent; If-Match is the admission version. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |
| `Idempotency-Key` | header | yes | string |

Request body: `BedTransferRequest`

| Field | Type | Required |
|---|---|---|
| `reason` | string | yes |
| `toBedId` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Transferred admission | Admission |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/admissions/{id}/transfers`

Operation: `listAdmissionTransfers`  
Tag: inpatient_acute

The linked transfer history of one admission. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BedTransferList |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/bed-reservations`

Operation: `listBedReservations`  
Tag: inpatient_acute

Newest first, at most 200. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `activeOnly` | query | no | boolean |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | BedReservationList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/bed-reservations`

Operation: `reserveBed`  
Tag: inpatient_acute

Clinician or triage_nurse. An available bed becomes reserved for one patient until expiresAt; only that patient can take it. Lapsed reservations expire when the bed is touched or through the sweep; each is audited. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `BedReservationRequest`

| Field | Type | Required |
|---|---|---|
| `bedId` | string | yes |
| `expiresAt` | string (date-time) | yes |
| `patientId` | string | yes |
| `reason` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Reserved | BedReservation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/bed-reservations/expire`

Operation: `expireBedReservations`  
Tag: inpatient_acute

Expires every lapsed reservation of the caller's facilities (admin, clinician, triage_nurse). Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Count | ExpiredReservations |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/bed-reservations/{id}/cancel`

Operation: `cancelBedReservation`  
Tag: inpatient_acute

Clinician or triage_nurse. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Cancelled | BedReservation |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/beds`

Operation: `listBeds`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `wardId` | query | no | string |
| `status` | query | no | string (available, occupied, reserved, cleaning) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | BedPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/beds/{id}/clean`

Operation: `markBedClean`  
Tag: inpatient_acute

Sanitised -> available. An occupied bed is rejected (TypeScript allowed it, orphaning the admission).

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Bed | Bed |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/census`

Operation: `getCensus`  
Tag: inpatient_acute

The facility's ward and bed census status: signed or not, current or stale. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `facilityId` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | Census |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/census-signoffs`

Operation: `signCensus`  
Tag: inpatient_acute

Admin, clinician or triage_nurse (role before body). The server snapshots the wards, capacities and bed labels; admission is refused until a current census is signed. Refused with FEATURE_NOT_ENABLED (403) while the tenant gate inpatient_bed_controls is OFF (the default).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CensusSignoffRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `reference` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Signed | Census |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/critical-care/form-records`

Operation: `listCriticalCareFormRecords`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Module 21 (blueprint 2.6). SOFA, APACHE II, RASS and CAM-ICU are stored as entered: nothing is scored and no escalation is triggered. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (sofa_apache_score_sheet, sedation_delirium_chart, ventilator_weaning_flow_sheet, abg_log, central_arterial_line_record, tele_icu_escalation_log, icu_admission_discharge_criteria) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/critical-care/form-records`

Operation: `createCriticalCareFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Module 21 (blueprint 2.6). SOFA, APACHE II, RASS and CAM-ICU are stored as entered: nothing is scored and no escalation is triggered.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `CriticalCareFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (sofa_apache_score_sheet, sedation_delirium_chart, ventilator_weaning_flow_sheet, abg_log, central_arterial_line_record, tele_icu_escalation_log, icu_admission_discharge_criteria) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/critical-care/form-records/{id}`

Operation: `getCriticalCareFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/critical-care/form-records/{id}`

Operation: `updateCriticalCareFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/icu-flowsheets`

Operation: `listIcuFlowsheets`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `patientId` | query | no | string |
| `unitType` | query | no | string (ICU, HDU, NICU) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | IcuFlowsheetPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/icu-flowsheets`

Operation: `recordIcuFlowsheet`  
Tag: inpatient_acute

CLINICAL-RISK. Append-only critical-care entry (admin or clinician). Patient name, author and time are the server's. Idempotent on the key.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `IcuFlowsheetRequest`

| Field | Type | Required |
|---|---|---|
| `apacheIiScore` | integer | yes |
| `bedCode` | string | yes |
| `fio2Pct` | integer | yes |
| `fluidBalanceMl24h` | integer | yes |
| `kangarooMotherCare` | boolean | no |
| `nicuPhototherapyActive` | boolean | no |
| `patientId` | string | yes |
| `peepCmH2o` | number | yes |
| `rassSedationScore` | integer | yes |
| `sofaScore` | integer | yes |
| `unitType` | string (ICU, HDU, NICU) | yes |
| `ventilatorMode` | string (SIMV, CPAP, HFNC, ROOM_AIR) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Recorded | IcuFlowsheet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/icu-flowsheets/{id}`

Operation: `getIcuFlowsheet`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | IcuFlowsheet |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/migrations`

Operation: `runInpatientMigration`  
Tag: inpatient_acute

Admin only; flag api.inpatient_acute. Idempotent. Bed occupancy is validated across records: an occupied bed must point at an imported or existing admitted admission naming that bed and ward, otherwise the bed is rejected; a second active admission for one bed is rejected. Wards, beds, admissions and nursing notes keep their ids and timestamps; patients resolve through patient_access only.

Request body: `InpatientMigrationRequest`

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

### `GET /api/v1/inpatient-acute/neonatal/form-records`

Operation: `listNeonatalFormRecords`  
Tag: inpatient_acute

Flag api.neonatal (default OFF => 404). Read: admin|clinician; write: clinician. Module 24 (blueprint 2.9 + NICU part of 2.6). Answers stored as entered: nothing is scored or plotted. linkedPatientId links a newborn to the mother. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (newborn_assessment_apgar, birth_notification, live_birth_certificate, newborn_discharge_exam, immunisation_record, growth_curve, developmental_milestones, imci_sick_child, perinatal_death_notification, nicu_flow_sheet, phototherapy_bilirubin_chart, kangaroo_mother_care_log, neonatal_feeding_chart) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/neonatal/form-records`

Operation: `createNeonatalFormRecord`  
Tag: inpatient_acute

Flag api.neonatal (default OFF => 404). Read: admin|clinician; write: clinician. Module 24 (blueprint 2.9 + NICU part of 2.6). Answers stored as entered: nothing is scored or plotted. linkedPatientId links a newborn to the mother.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NeonatalFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (newborn_assessment_apgar, birth_notification, live_birth_certificate, newborn_discharge_exam, immunisation_record, growth_curve, developmental_milestones, imci_sick_child, perinatal_death_notification, nicu_flow_sheet, phototherapy_bilirubin_chart, kangaroo_mother_care_log, neonatal_feeding_chart) | yes |
| `linkedPatientId` | string or null | no |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/neonatal/form-records/{id}`

Operation: `getNeonatalFormRecord`  
Tag: inpatient_acute

Flag api.neonatal (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/neonatal/form-records/{id}`

Operation: `updateNeonatalFormRecord`  
Tag: inpatient_acute

Flag api.neonatal (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/news2/escalation-levels`

Operation: `listNews2EscalationLevels`  
Tag: inpatient_acute

At most four rows (one per trigger); empty by default (UNSET).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Configured levels | News2EscalationLevelList |
| 403 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/news2/escalation-levels`

Operation: `setNews2EscalationLevel`  
Tag: inpatient_acute

Admin only (role before body). Needs a sign-off reference. Optimistic concurrency on If-Match; audited.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | integer (int64) |

Request body: `News2EscalationRequest`

| Field | Type | Required |
|---|---|---|
| `notifyResponsibleClinician` | boolean or null | no |
| `responder` | string | yes |
| `responseTime` | string | yes |
| `signoffReference` | string | yes |
| `triggerCode` | string (LOW, RED_SINGLE_PARAMETER, MEDIUM, HIGH) | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Level | News2EscalationLevel |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/news2/evaluations`

Operation: `evaluateNews2`  
Tag: inpatient_acute

CLINICAL-RISK (BR-003). Stateless, adults only. Refused with FEATURE_NOT_ENABLED while news2_scoring is OFF. Reports the published single-parameter red score; the responder per trigger comes from the clinic's configured levels (UNSET by default). Admin or clinician.

Request body: `News2Request`

| Field | Type | Required |
|---|---|---|
| `ageYears` | integer | yes |
| `avpu` | string (A, V, P, U) | yes |
| `heartRate` | number | yes |
| `onSupplementalO2` | boolean | yes |
| `respiratoryRate` | number | yes |
| `spo2Pct` | number | yes |
| `spo2Scale` | string (SCALE_1, SCALE_2) | yes |
| `systolicBp` | number | yes |
| `temperatureCelsius` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Score | News2Result |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/nursing/form-records`

Operation: `listNursingFormRecords`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Module 19 (blueprint 2.5). Answers stored as entered: no Braden, Morse, GCS, pain, VTE or high-alert rule is computed or enforced. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (inpatient_admission_assessment, nursing_care_plan, sbar_handover, intake_output_chart, blood_glucose_insulin_chart, iv_infusion_cannula_chart, patient_education_record, discharge_planning_checklist, inpatient_discharge_summary, braden_scale, morse_fall_risk, neuro_observation_gcs, pain_assessment, vte_risk_assessment, pressure_injury_wound, medication_administration_record, controlled_substance_count_log, high_alert_double_check, blood_transfusion_monitoring) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/nursing/form-records`

Operation: `createNursingFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Module 19 (blueprint 2.5). Answers stored as entered: no Braden, Morse, GCS, pain, VTE or high-alert rule is computed or enforced.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `NursingFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (inpatient_admission_assessment, nursing_care_plan, sbar_handover, intake_output_chart, blood_glucose_insulin_chart, iv_infusion_cannula_chart, patient_education_record, discharge_planning_checklist, inpatient_discharge_summary, braden_scale, morse_fall_risk, neuro_observation_gcs, pain_assessment, vte_risk_assessment, pressure_injury_wound, medication_administration_record, controlled_substance_count_log, high_alert_double_check, blood_transfusion_monitoring) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/nursing/form-records/{id}`

Operation: `getNursingFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/nursing/form-records/{id}`

Operation: `updateNursingFormRecord`  
Tag: inpatient_acute

Flag api.inpatient_acute (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/paediatrics/growth-references`

Operation: `listPaediatricGrowthReferences`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, at most 200, without the rows.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaediatricReferenceSetList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/paediatrics/growth-references`

Operation: `importPaediatricGrowthReference`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin. Imports one LMS table (indicator + sex) with its source and version; becomes the active set, the earlier one is kept inactive. Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PaediatricGrowthImportRequest`

| Field | Type | Required |
|---|---|---|
| `ageUnit` | string (days, months) | yes |
| `indicator` | string (weight_for_age, length_for_age, height_for_age, bmi_for_age, head_circumference_for_age) | yes |
| `rows` | array of PaediatricGrowthRow | yes |
| `sex` | string (female, male) | yes |
| `source` | string | yes |
| `tailAdjustment` | boolean | no |
| `version` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Imported | PaediatricReferenceSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/paediatrics/growth-zscores`

Operation: `calculatePaediatricZScore`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin|clinician|triage_nurse. LMS z-score from the active imported table; stores nothing. Age is interpolated between rows and refused outside the table.

Request body: `PaediatricZScoreRequest`

| Field | Type | Required |
|---|---|---|
| `dateOfBirth` | string (date) | yes |
| `indicator` | string (weight_for_age, length_for_age, height_for_age, bmi_for_age, head_circumference_for_age) | yes |
| `measuredOn` | string (date) | yes |
| `sex` | string (female, male) | yes |
| `value` | number | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaediatricZScore |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/paediatrics/immunisation-assessments`

Operation: `assessPaediatricImmunisation`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin|clinician|triage_nurse. Due / overdue / upcoming / given per scheduled dose against the date of birth; stores nothing.

Request body: `PaediatricAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `asOf` | string (date) | yes |
| `dateOfBirth` | string (date) | yes |
| `given` | array of PaediatricGivenDose | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaediatricAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/paediatrics/immunisation-schedules`

Operation: `listPaediatricImmunisationSchedules`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin|clinician; newest first, at most 200.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PaediatricReferenceSetList |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/paediatrics/immunisation-schedules`

Operation: `importPaediatricImmunisationSchedule`  
Tag: neonatal

Flag api.neonatal (default OFF => 404). CLINICAL-RISK: decision support only; the reference table is imported by the clinic (nothing numeric is shipped), 422 NOT_CONFIGURED until then. admin. Imports the clinic's immunisation schedule (the WHO EPI schedule as the clinic adopts it) with source and version. Audited UPDATE_SYSTEM_CONFIG.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PaediatricScheduleImportRequest`

| Field | Type | Required |
|---|---|---|
| `doses` | array of PaediatricDose | yes |
| `source` | string | yes |
| `version` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Imported | PaediatricReferenceSet |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/theatre/cases`

Operation: `listTheatreCases`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Module 22 theatre case (13.5): created in state booked; audited BOOK_RESOURCE. No theatre fee or consumable is charged (no tariff exists). Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (theatre_case) |
| `patientId` | query | no | string |
| `status` | query | no | string (booked, pre_op, safety_checklist, operation, pacu, transferred) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/theatre/cases`

Operation: `createTheatreCase`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Module 22 theatre case (13.5): created in state booked; audited BOOK_RESOURCE. No theatre fee or consumable is charged (no tariff exists).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TheatreCaseRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (theatre_case) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/theatre/cases/{id}`

Operation: `getTheatreCase`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/theatre/cases/{id}`

Operation: `updateTheatreCase`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/theatre/cases/{id}/transition`

Operation: `transitionTheatreCase`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Forward only, to the next state of: booked -> pre_op -> safety_checklist -> operation -> pacu -> transferred. Final state requires outcome (ward, home) and records its time.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordTransitionRequest`

| Field | Type | Required |
|---|---|---|
| `outcome` | string or null | no |
| `outcomeAt` | string or null (date-time) | no |
| `to` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Moved | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/theatre/form-records`

Operation: `listTheatreFormRecords`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Module 22 (blueprint 2.7). ASA/Aldrete/checklist answers stored as entered: nothing is scored. Newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `kind` | query | no | string (preop_anaesthesia_airway_assessment, preop_nursing_checklist, surgical_site_marking, who_surgical_safety_checklist, intraop_anaesthesia_chart, intraop_nursing_count_sheet, operative_procedure_report, implant_prosthesis_log, pacu_aldrete_recovery, day_surgery_discharge) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ClinicalRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/theatre/form-records`

Operation: `createTheatreFormRecord`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Module 22 (blueprint 2.7). ASA/Aldrete/checklist answers stored as entered: nothing is scored.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `TheatreFormRecordRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `facilityId` | string or null | no |
| `kind` | string (preop_anaesthesia_airway_assessment, preop_nursing_checklist, surgical_site_marking, who_surgical_safety_checklist, intraop_anaesthesia_chart, intraop_nursing_count_sheet, operative_procedure_report, implant_prosthesis_log, pacu_aldrete_recovery, day_surgery_discharge) | yes |
| `notes` | string or null | no |
| `patientId` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/theatre/form-records/{id}`

Operation: `getTheatreFormRecord`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ClinicalRecord |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/inpatient-acute/theatre/form-records/{id}`

Operation: `updateTheatreFormRecord`  
Tag: inpatient_acute

Flag api.theatre (default OFF => 404). Read: admin|clinician; write: clinician. Kind, patient and status are not changed here.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `ClinicalRecordUpdateRequest`

| Field | Type | Required |
|---|---|---|
| `answers` | object | no |
| `notes` | string or null | no |
| `reference` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ClinicalRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/inpatient-acute/wards`

Operation: `listWards`  
Tag: inpatient_acute

| Parameter | In | Required | Type |
|---|---|---|---|
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | WardPage |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/wards`

Operation: `createWard`  
Tag: inpatient_acute

Admin only (configuration).

Request body: `WardRequest`

| Field | Type | Required |
|---|---|---|
| `capacity` | integer | yes |
| `category` | string (general, pediatric, maternity, surgical, icu) | yes |
| `facilityId` | string | yes |
| `name` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Ward |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/inpatient-acute/wards/{id}/beds`

Operation: `addBed`  
Tag: inpatient_acute

Admin only. Bed labels are unique per ward.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `BedRequest`

| Field | Type | Required |
|---|---|---|
| `label` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | Bed |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
