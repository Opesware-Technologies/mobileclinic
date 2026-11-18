# Public health reporting

Product slug: `public-health-surveillance`. 54 operations.

| Method | Path | Operation |
|---|---|---|
| GET | `/api/v1/chw-mobile/catalogue-entries` | listChwMobileCatalogueEntries |
| POST | `/api/v1/chw-mobile/catalogue-entries` | createChwMobileCatalogueEntry |
| GET | `/api/v1/chw-mobile/records` | listChwMobileRecords |
| POST | `/api/v1/chw-mobile/records` | createChwMobileRecord |
| GET | `/api/v1/chw-mobile/records/{id}` | getChwMobileRecord |
| PATCH | `/api/v1/chw-mobile/records/{id}` | updateChwMobileRecord |
| GET | `/api/v1/chw-mobile/reports/counts` | getChwMobileCounts |
| GET | `/api/v1/disease-surveillance/alerts` | getDiseaseSurveillanceAlerts |
| GET | `/api/v1/disease-surveillance/case-reports` | listDiseaseSurveillanceCaseReports |
| POST | `/api/v1/disease-surveillance/case-reports` | createDiseaseSurveillanceCaseReport |
| GET | `/api/v1/disease-surveillance/case-reports/{id}` | getDiseaseSurveillanceCaseReport |
| PATCH | `/api/v1/disease-surveillance/case-reports/{id}` | updateDiseaseSurveillanceCaseReport |
| GET | `/api/v1/disease-surveillance/catalogue` | getDiseaseSurveillanceCatalogue |
| GET | `/api/v1/disease-surveillance/reports/weekly` | getDiseaseSurveillanceWeeklyReport |
| PUT | `/api/v1/disease-surveillance/thresholds/{diseaseCode}` | putDiseaseSurveillanceThreshold |
| GET | `/api/v1/immunisation-cold-chain/catalogue-entries` | listImmunisationColdChainCatalogueEntries |
| POST | `/api/v1/immunisation-cold-chain/catalogue-entries` | createImmunisationColdChainCatalogueEntry |
| POST | `/api/v1/immunisation-cold-chain/due-calculation` | calculateImmunisationDue |
| GET | `/api/v1/immunisation-cold-chain/records` | listImmunisationColdChainRecords |
| POST | `/api/v1/immunisation-cold-chain/records` | createImmunisationColdChainRecord |
| GET | `/api/v1/immunisation-cold-chain/records/{id}` | getImmunisationColdChainRecord |
| PATCH | `/api/v1/immunisation-cold-chain/records/{id}` | updateImmunisationColdChainRecord |
| GET | `/api/v1/immunisation-cold-chain/reports/counts` | getImmunisationColdChainCounts |
| GET | `/api/v1/immunisation-cold-chain/schedule` | getImmunisationSchedule |
| GET | `/api/v1/immunisation-cold-chain/stock-balance` | getImmunisationStockBalance |
| GET | `/api/v1/immunisation-cold-chain/stock-log` | listImmunisationStockLog |
| POST | `/api/v1/immunisation-cold-chain/stock-log` | createImmunisationStockLogEntry |
| GET | `/api/v1/immunisation-cold-chain/vaccinations` | listImmunisationVaccinations |
| POST | `/api/v1/immunisation-cold-chain/vaccinations` | createImmunisationVaccination |
| GET | `/api/v1/malaria-register/cases` | listMalariaRegisterCases |
| POST | `/api/v1/malaria-register/cases` | createMalariaRegisterCase |
| GET | `/api/v1/malaria-register/cases/{id}` | getMalariaRegisterCase |
| PATCH | `/api/v1/malaria-register/cases/{id}` | updateMalariaRegisterCase |
| GET | `/api/v1/malaria-register/catalogue` | getMalariaRegisterCatalogue |
| GET | `/api/v1/malaria-register/reports/monthly` | getMalariaRegisterMonthlyReport |
| GET | `/api/v1/ncd-register/catalogue` | getNcdRegisterCatalogue |
| GET | `/api/v1/ncd-register/enrolments` | listNcdRegisterEnrolments |
| POST | `/api/v1/ncd-register/enrolments` | createNcdRegisterEnrolment |
| GET | `/api/v1/ncd-register/enrolments/{id}` | getNcdRegisterEnrolment |
| PATCH | `/api/v1/ncd-register/enrolments/{id}` | updateNcdRegisterEnrolment |
| GET | `/api/v1/ncd-register/enrolments/{id}/visits` | listNcdRegisterVisits |
| POST | `/api/v1/ncd-register/enrolments/{id}/visits` | createNcdRegisterVisit |
| GET | `/api/v1/ncd-register/reports/control-status` | getNcdRegisterControlStatus |
| PUT | `/api/v1/ncd-register/settings` | putNcdRegisterSettings |
| PATCH | `/api/v1/ncd-register/visits/{id}` | updateNcdRegisterVisit |
| POST | `/api/v1/public-health/migrations` | runPublicHealthMigration |
| GET | `/api/v1/public-health/public-health-alerts` | listPublicHealthAlerts |
| POST | `/api/v1/public-health/public-health-alerts` | createPublicHealthAlert |
| GET | `/api/v1/public-health/public-health-alerts/{id}` | getPublicHealthAlert |
| GET | `/api/v1/standards-pack/chw-mobile/assessments` | listChwMobileAssessments |
| POST | `/api/v1/standards-pack/chw-mobile/assessments` | recordChwMobileAssessment |
| GET | `/api/v1/standards-pack/chw-mobile/assessments/{id}` | getChwMobileAssessment |
| POST | `/api/v1/standards-pack/chw-mobile/assessments/{id}/review` | reviewChwMobileAssessment |
| GET | `/api/v1/standards-pack/chw-mobile/standards` | listChwMobileStandards |

### `GET /api/v1/chw-mobile/catalogue-entries`

Operation: `listChwMobileCatalogueEntries`  
Tag: chw_mobile

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChwMobileCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chw-mobile/catalogue-entries`

Operation: `createChwMobileCatalogueEntry`  
Tag: chw_mobile

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChwMobileCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ChwMobileCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/records`

Operation: `listChwMobileRecords`  
Tag: chw_mobile

Blueprint module 44. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (chw_field_form, household_registration, verbal_autopsy) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChwMobileRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/chw-mobile/records`

Operation: `createChwMobileRecord`  
Tag: chw_mobile

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChwMobileRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (chw_field_form, household_registration, verbal_autopsy) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ChwMobileRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/records/{id}`

Operation: `getChwMobileRecord`  
Tag: chw_mobile

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChwMobileRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/chw-mobile/records/{id}`

Operation: `updateChwMobileRecord`  
Tag: chw_mobile

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ChwMobileRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ChwMobileRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/chw-mobile/reports/counts`

Operation: `getChwMobileCounts`  
Tag: chw_mobile

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ChwMobileCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/disease-surveillance/alerts`

Operation: `getDiseaseSurveillanceAlerts`  
Tag: disease_surveillance

Alert/epidemic threshold evaluation per disease for the week (NORMAL, ALERT, EPIDEMIC, INSUFFICIENT_DATA). WHO IDSR Technical Guidelines, 3rd edition (2019), catalogue WHO-IDSR-3rd-2019.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `isoYear` | query | yes | integer |
| `isoWeek` | query | yes | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/disease-surveillance/case-reports`

Operation: `listDiseaseSurveillanceCaseReports`  
Tag: disease_surveillance

Newest first, facility scoped. Roles admin, clinician, saas_admin.

| Parameter | In | Required | Type |
|---|---|---|---|
| `diseaseCode` | query | no | string |
| `classification` | query | no | string (suspected, probable, confirmed) |
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/disease-surveillance/case-reports`

Operation: `createDiseaseSurveillanceCaseReport`  
Tag: disease_surveillance

Admin or clinician. Idempotent. Classification must be defined for the disease in WHO IDSR Technical Guidelines, 3rd edition (2019), catalogue WHO-IDSR-3rd-2019.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/disease-surveillance/case-reports/{id}`

Operation: `getDiseaseSurveillanceCaseReport`  
Tag: disease_surveillance

Facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/disease-surveillance/case-reports/{id}`

Operation: `updateDiseaseSurveillanceCaseReport`  
Tag: disease_surveillance

Admin or clinician. If-Match = record version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PhsRecordPatch`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/disease-surveillance/catalogue`

Operation: `getDiseaseSurveillanceCatalogue`  
Tag: disease_surveillance

Versioned priority-disease catalogue with suspected/probable/confirmed case definitions and the effective alert/epidemic thresholds. Standard: WHO IDSR Technical Guidelines, 3rd edition (2019), catalogue WHO-IDSR-3rd-2019.1. Roles admin, clinician, saas_admin.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/disease-surveillance/reports/weekly`

Operation: `getDiseaseSurveillanceWeeklyReport`  
Tag: disease_surveillance

Weekly IDSR aggregate (ISO 8601 week): cases (suspected/probable/confirmed) and deaths per disease and IDSR age band under5/over5. WHO IDSR Technical Guidelines, 3rd edition (2019), catalogue WHO-IDSR-3rd-2019.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `isoYear` | query | yes | integer |
| `isoWeek` | query | yes | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/disease-surveillance/thresholds/{diseaseCode}`

Operation: `putDiseaseSurveillanceThreshold`  
Tag: disease_surveillance

Admin only. Per-disease override of the IDSR threshold approach (FIXED_COUNT, HISTORICAL = third quartile alert and mean + 2 SD epidemic, INCIDENCE_PER_100K). WHO IDSR Technical Guidelines, 3rd edition (2019), catalogue WHO-IDSR-3rd-2019.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `diseaseCode` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PhsConfigRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/catalogue-entries`

Operation: `listImmunisationColdChainCatalogueEntries`  
Tag: immunisation_cold_chain

Clinic-configurable catalogue (nothing is seeded).

| Parameter | In | Required | Type |
|---|---|---|---|
| `catalogueKey` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ImmunisationColdChainCataloguePage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/catalogue-entries`

Operation: `createImmunisationColdChainCatalogueEntry`  
Tag: immunisation_cold_chain

Admin only. A code is unique per catalogue (case-insensitive).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ImmunisationColdChainCatalogueRequest`

| Field | Type | Required |
|---|---|---|
| `catalogueKey` | string | yes |
| `code` | string | yes |
| `labelEn` | string | yes |
| `labelFr` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ImmunisationColdChainCatalogueEntry |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/due-calculation`

Operation: `calculateImmunisationDue`  
Tag: immunisation_cold_chain

Due/overdue per dose (GIVEN, UPCOMING, DUE, OVERDUE) of the imported schedule from date of birth, as-of date and doses given; subjectRef also reads the vaccination register. Same arithmetic as assessPaediatricImmunisation. Read-only. 422 when no schedule has been imported. WHO routine immunization schedule as imported by the clinic (module 24 reference data, source and version recorded; no schedule is built in); WHO vaccine storage range +2 to +8 C

Request body: `PhsReport`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/records`

Operation: `listImmunisationColdChainRecords`  
Tag: immunisation_cold_chain

Blueprint module 43. Newest first, facility scoped. Roles admin, clinician, saas_admin (placeholder).

| Parameter | In | Required | Type |
|---|---|---|---|
| `formKey` | query | no | string (vaccination_register, vaccine_stock_wastage_ledger, international_vaccination_certificate, fridge_temperature_log) |
| `status` | query | no | string (recorded) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ImmunisationColdChainRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/records`

Operation: `createImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

Admin or clinician (placeholder). Idempotent.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ImmunisationColdChainRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | no |
| `facilityId` | string or null | no |
| `formKey` | string (vaccination_register, vaccine_stock_wastage_ledger, international_vaccination_certificate, fridge_temperature_log) | yes |
| `subjectRef` | string or null | no |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ImmunisationColdChainRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/records/{id}`

Operation: `getImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ImmunisationColdChainRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/immunisation-cold-chain/records/{id}`

Operation: `updateImmunisationColdChainRecord`  
Tag: immunisation_cold_chain

Admin or clinician. Optimistic (expectedVersion). Status moves only to the blueprint's next state.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

Request body: `ImmunisationColdChainRecordUpdate`

| Field | Type | Required |
|---|---|---|
| `data` | object or null | no |
| `expectedVersion` | integer (int64) | yes |
| `status` | string or null (recorded) | no |
| `title` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Updated | ImmunisationColdChainRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/reports/counts`

Operation: `getImmunisationColdChainCounts`  
Tag: immunisation_cold_chain

Record counts per form and status (plain counts, no formulas).

| Response | Meaning | Schema |
|---|---|---|
| 200 | Counts | ImmunisationColdChainCounts |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/schedule`

Operation: `getImmunisationSchedule`  
Tag: immunisation_cold_chain

The clinic's active imported immunisation schedule (read-only here; imported with importPaediatricImmunisationSchedule, the only copy). 422 when none has been imported. WHO routine immunization schedule as imported by the clinic (module 24 reference data, source and version recorded; no schedule is built in); WHO vaccine storage range +2 to +8 C

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/stock-balance`

Operation: `getImmunisationStockBalance`  
Tag: immunisation_cold_chain

Balance and wastage doses per vaccine and lot.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/stock-log`

Operation: `listImmunisationStockLog`  
Tag: immunisation_cold_chain

Vaccine stock and cold-chain log, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `vaccine` | query | no | string |
| `status` | query | no | string (recorded, excursion) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/stock-log`

Operation: `createImmunisationStockLogEntry`  
Tag: immunisation_cold_chain

Admin or clinician. Idempotent. Lot, expiry, VVM stage 1-4, wastage reason, storage temperature min/max with excursion outside +2 to +8 C. WHO routine immunization schedule as imported by the clinic (module 24 reference data, source and version recorded; no schedule is built in); WHO vaccine storage range +2 to +8 C

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/immunisation-cold-chain/vaccinations`

Operation: `listImmunisationVaccinations`  
Tag: immunisation_cold_chain

Newest first, facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `subjectRef` | query | no | string |
| `vaccine` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/immunisation-cold-chain/vaccinations`

Operation: `createImmunisationVaccination`  
Tag: immunisation_cold_chain

Admin or clinician. Idempotent. The vaccine must be in the clinic's imported schedule (422 when none has been imported).

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| 422 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/malaria-register/cases`

Operation: `listMalariaRegisterCases`  
Tag: malaria_register

Newest first, facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `classification` | query | no | string (suspected, uncomplicated, severe, not_malaria) |
| `species` | query | no | string |
| `from` | query | no | string (date) |
| `to` | query | no | string (date) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/malaria-register/cases`

Operation: `createMalariaRegisterCase`  
Tag: malaria_register

Admin or clinician. Idempotent. Severe/uncomplicated require a positive RDT or microscopy. Treatment is stored as data fields only; no dose is computed. WHO Guidelines for malaria and WHO Malaria surveillance, monitoring and evaluation: a reference manual (2018), catalogue WHO-Malaria-GL-2023.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/malaria-register/cases/{id}`

Operation: `getMalariaRegisterCase`  
Tag: malaria_register

Facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/malaria-register/cases/{id}`

Operation: `updateMalariaRegisterCase`  
Tag: malaria_register

Admin or clinician. If-Match = record version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PhsRecordPatch`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/malaria-register/catalogue`

Operation: `getMalariaRegisterCatalogue`  
Tag: malaria_register

Allowed values: test methods, species, WHO severe-malaria criteria, case origins, treatment record fields. Standard: WHO Guidelines for malaria and WHO Malaria surveillance, monitoring and evaluation: a reference manual (2018), catalogue WHO-Malaria-GL-2023.1

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/malaria-register/reports/monthly`

Operation: `getMalariaRegisterMonthlyReport`  
Tag: malaria_register

Monthly summary: tested, confirmed, test positivity rate (confirmed / tested), uncomplicated, severe, deaths, by species, test method, age band, origin. WHO Guidelines for malaria and WHO Malaria surveillance, monitoring and evaluation: a reference manual (2018), catalogue WHO-Malaria-GL-2023.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `month` | query | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ncd-register/catalogue`

Operation: `getNcdRegisterCatalogue`  
Tag: ncd_register

Standards version, conditions, BP categories and the effective glycaemic scheme. WHO STEPS core items, WHO PEN/HEARTS, WHO/ISH 1999 BP categories, ADA Standards of Care and WHO diabetes criteria, catalogue WHO-STEPS-PEN-2020.1

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ncd-register/enrolments`

Operation: `listNcdRegisterEnrolments`  
Tag: ncd_register

Newest first, facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `condition` | query | no | string (hypertension, diabetes, both) |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ncd-register/enrolments`

Operation: `createNcdRegisterEnrolment`  
Tag: ncd_register

Admin or clinician. Idempotent. WHO STEPS core risk-factor fields; BMI and WHO BMI class are computed. WHO STEPS core items, WHO PEN/HEARTS, WHO/ISH 1999 BP categories, ADA Standards of Care and WHO diabetes criteria, catalogue WHO-STEPS-PEN-2020.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ncd-register/enrolments/{id}`

Operation: `getNcdRegisterEnrolment`  
Tag: ncd_register

Facility scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/ncd-register/enrolments/{id}`

Operation: `updateNcdRegisterEnrolment`  
Tag: ncd_register

Admin or clinician. If-Match = record version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PhsRecordPatch`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ncd-register/enrolments/{id}/visits`

Operation: `listNcdRegisterVisits`  
Tag: ncd_register

Follow-up visits of one enrolment, newest first.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecordPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/ncd-register/enrolments/{id}/visits`

Operation: `createNcdRegisterVisit`  
Tag: ncd_register

Admin or clinician. Idempotent. BP = STEPS mean of readings, WHO/ISH category; glucose/HbA1c units converted; control status (BP below 140/90; HbA1c below 7.0 %) computed. WHO STEPS core items, WHO PEN/HEARTS, WHO/ISH 1999 BP categories, ADA Standards of Care and WHO diabetes criteria, catalogue WHO-STEPS-PEN-2020.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `Idempotency-Key` | header | yes | string |

Request body: `PhsRecordRequest`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |
| `facilityId` | string or null | no |
| `parentId` | string or null | no |
| `subjectRef` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/ncd-register/reports/control-status`

Operation: `getNcdRegisterControlStatus`  
Tag: ncd_register

Control status of the latest visit per enrolment (controlled, uncontrolled, not assessed), enrolments without a visit and follow-ups overdue. WHO STEPS core items, WHO PEN/HEARTS, WHO/ISH 1999 BP categories, ADA Standards of Care and WHO diabetes criteria, catalogue WHO-STEPS-PEN-2020.1

| Parameter | In | Required | Type |
|---|---|---|---|
| `asOf` | query | no | string (date) |
| `condition` | query | no | string (hypertension, diabetes, both) |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsReport |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PUT /api/v1/ncd-register/settings`

Operation: `putNcdRegisterSettings`  
Tag: ncd_register

Admin only. glycaemicScheme WHO (impaired fasting glucose 6.1-6.9 mmol/L) or ADA (prediabetes 5.6-6.9 mmol/L, HbA1c 5.7-6.4 %). If-Match 0 creates.

| Parameter | In | Required | Type |
|---|---|---|---|
| `If-Match` | header | yes | string |

Request body: `PhsConfigRequest`


| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsConfig |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `PATCH /api/v1/ncd-register/visits/{id}`

Operation: `updateNcdRegisterVisit`  
Tag: ncd_register

Admin or clinician. If-Match = record version.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | string |

Request body: `PhsRecordPatch`

| Field | Type | Required |
|---|---|---|
| `data` | object | yes |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PhsRecord |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/public-health/migrations`

Operation: `runPublicHealthMigration`  
Tag: public_health

Admin only; flag api.public_health. Idempotent (existing ids skipped, never overwritten). Alerts keep their ids and publishedDate (publishedAt = that date 00:00 UTC) and are scoped to facilityId.

Request body: `PublicHealthMigrationRequest`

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

### `GET /api/v1/public-health/public-health-alerts`

Operation: `listPublicHealthAlerts`  
Tag: public_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `category` | query | no | string (epidemic, vaccination, ministry_notice) |
| `severity` | query | no | string (low, medium, high, critical) |
| `region` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | PublicHealthAlertPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/public-health/public-health-alerts`

Operation: `createPublicHealthAlert`  
Tag: public_health

Admin only (placeholder). Published once; the published date is set by the server.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `PublicHealthAlertRequest`

| Field | Type | Required |
|---|---|---|
| `actionRequired` | string or null | no |
| `category` | string (epidemic, vaccination, ministry_notice) | yes |
| `description` | string | yes |
| `facilityId` | string or null | no |
| `region` | string or null | no |
| `severity` | string (low, medium, high, critical) | yes |
| `title` | string | yes |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | PublicHealthAlert |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/public-health/public-health-alerts/{id}`

Operation: `getPublicHealthAlert`  
Tag: public_health

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | PublicHealthAlert |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/chw-mobile/assessments`

Operation: `listChwMobileAssessments`  
Tag: chw_mobile

Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Newest first; facility-scoped.

| Parameter | In | Required | Type |
|---|---|---|---|
| `instrument` | query | no | string |
| `status` | query | no | string (recorded, reviewed) |
| `patientId` | query | no | string |
| `cursor` | query | no | string |
| `limit` | query | no | integer |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Page | ChwMobileAssessmentPage |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/chw-mobile/assessments`

Operation: `recordChwMobileAssessment`  
Tag: chw_mobile

Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). Score and band are computed server side from the instrument; never client values.

| Parameter | In | Required | Type |
|---|---|---|---|
| `Idempotency-Key` | header | yes | string |

Request body: `ChwMobileAssessmentRequest`

| Field | Type | Required |
|---|---|---|
| `facilityId` | string | yes |
| `inputs` | object | yes |
| `instrument` | string | yes |
| `patientId` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 201 | Created | ChwMobileAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/chw-mobile/assessments/{id}`

Operation: `getChwMobileAssessment`  
Tag: chw_mobile

Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). 

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChwMobileAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/standards-pack/chw-mobile/assessments/{id}/review`

Operation: `reviewChwMobileAssessment`  
Tag: chw_mobile

Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). recorded -> reviewed, once; a flagged assessment needs a note.

| Parameter | In | Required | Type |
|---|---|---|---|
| `id` | path | yes | string |
| `If-Match` | header | yes | integer (int64) |

Request body: `ChwMobileReviewRequest`

| Field | Type | Required |
|---|---|---|
| `note` | string or null | no |

| Response | Meaning | Schema |
|---|---|---|
| 200 | Reviewed | ChwMobileAssessment |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `GET /api/v1/standards-pack/chw-mobile/standards`

Operation: `listChwMobileStandards`  
Tag: chw_mobile

Flag api.chw_mobile (default OFF => 404). Rules are published standards pending certification (docs/CERTIFICATION_REGISTER.md). The published rules applied, with standard, edition and citation.

| Response | Meaning | Schema |
|---|---|---|
| 200 | OK | ChwMobileStandards |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| 409 | RFC 9457 problem details | ProblemDetail |
| 412 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
