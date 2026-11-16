# outpatient-clinical

Product slug: `outpatient-clinical`. 7 operations.

| Method | Path | Operation |
|---|---|---|
| POST | `/api/v1/outpatient-clinical/clinical-scores/apache-ii` | calculateApacheIi |
| POST | `/api/v1/outpatient-clinical/clinical-scores/curb-65` | calculateCurb65 |
| POST | `/api/v1/outpatient-clinical/clinical-scores/egfr/ckd-epi-2021` | calculateCkdEpi2021 |
| POST | `/api/v1/outpatient-clinical/clinical-scores/egfr/cockcroft-gault` | calculateCockcroftGault |
| POST | `/api/v1/outpatient-clinical/clinical-scores/gcs` | calculateGcs |
| POST | `/api/v1/outpatient-clinical/clinical-scores/qsofa` | calculateQsofa |
| POST | `/api/v1/outpatient-clinical/clinical-scores/sofa` | calculateSofa |

### `POST /api/v1/outpatient-clinical/clinical-scores/apache-ii`

Operation: `calculateApacheIi`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: APACHE II, Knaus et al., Crit Care Med 1985. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/curb-65`

Operation: `calculateCurb65`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: CURB-65, Lim et al., Thorax 2003; BTS 2009 grouping. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/egfr/ckd-epi-2021`

Operation: `calculateCkdEpi2021`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: CKD-EPI 2021 race-free creatinine equation, Inker et al., NEJM 2021. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | RenalFunctionResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/egfr/cockcroft-gault`

Operation: `calculateCockcroftGault`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: Cockcroft and Gault, Nephron 1976. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | RenalFunctionResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/gcs`

Operation: `calculateGcs`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: Glasgow Coma Scale, Teasdale and Jennett, Lancet 1974. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/qsofa`

Operation: `calculateQsofa`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: qSOFA, Seymour et al., JAMA 2016 (Sepsis-3). Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |

### `POST /api/v1/outpatient-clinical/clinical-scores/sofa`

Operation: `calculateSofa`  
Tag: outpatient_clinical

Gate clinical_scores. Admin or clinician. CLINICAL-RISK. Role first, then per-tenant gate clinical_scores (default OFF, 403 FEATURE_NOT_ENABLED). Standard: SOFA, Vincent et al., 1996; Singer et al., JAMA 2016 Table 1. Certification status: pending (docs/CERTIFICATION_REGISTER.md). Clinician review required.

Request body: `object`


| Response | Meaning | Schema |
|---|---|---|
| 200 | Result | ClinicalScoreResult |
| 400 | RFC 9457 problem details | ProblemDetail |
| 403 | RFC 9457 problem details | ProblemDetail |
| 404 | RFC 9457 problem details | ProblemDetail |
| default | RFC 9457 problem details | ProblemDetail |
