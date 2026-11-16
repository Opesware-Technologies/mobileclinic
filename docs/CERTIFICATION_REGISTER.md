# Certification register

> **VERIFICATION REQUIRED BEFORE CERTIFICATION.** Rules below were written by the build agent from the cited published standards WITHOUT access to the licensed or printed text and have NOT been checked against it.
> A named clinical or finance authority must compare each rule, threshold and citation to the source and correct any divergence before the module flag is switched on.

Status `pending` = implemented from the cited standard and covered by golden-vector tests, not yet independently certified. All module flags default OFF.

| Rule | Standard | Version | Source | Implemented in | Module | Flag | Certification status |
|---|---|---|---|---|---|---|---|
| MUST score: BMI >20 = 0, 18.5-20 = 1, <18.5 = 2; weight loss <5 % = 0, 5-10 % = 1, >10 % = 2; acute disease effect = 2; total 0 low, 1 medium, 2+ high | BAPEN MUST | 2003 (2011 review) | BAPEN, Elia M 2003 | ClinicalNutritionInstruments `must` | clinical_nutrition (34) | api.clinical_nutrition | pending |
| Adult BMI classes: <18.5, 18.5-24.9, 25-29.9, 30-34.9, 35-39.9, 40+ | WHO BMI classification | TRS 894 (2000) | WHO | ClinicalNutritionInstruments `bmi_who` | clinical_nutrition (34) | api.clinical_nutrition | pending |
