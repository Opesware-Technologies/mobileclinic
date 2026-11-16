# Certification register

Rules implemented from PUBLISHED standards (owner instruction: use published industry standards; do not leave placeholders where one exists). Each row names the standard and edition the code cites. Certification status stays `pending` until a named clinical lead signs; every gate below is per tenant and default OFF, and every output says "clinician review required". The repository has no versioned rule-policy framework yet; when one exists these rows should be bound to it (follow-up).

| Rule | Standard | Version | Source | Module | Flag / gate | Certification status |
|---|---|---|---|---|---|---|
| Glasgow Coma Scale (3-15) and severity banding | Teasdale G, Jennett B | Lancet 1974;2:81-84; banding ATLS 10th ed. 2018 | `outpatient_clinical/domain/scores/ClinicalScores.java` | outpatient_clinical | api.outpatient_clinical + gate `clinical_scores` | pending |
| qSOFA | Seymour CW et al. (Sepsis-3) | JAMA 2016;315:762-774 | same | outpatient_clinical | same | pending |
| CURB-65 and risk groups | Lim WS et al.; BTS guideline | Thorax 2003;58:377-382; BTS 2009 | same | outpatient_clinical | same | pending |
| SOFA | Vincent JL et al.; Singer M et al. Table 1 | Intensive Care Med 1996;22:707-710; JAMA 2016;315:801-810 | same | outpatient_clinical | same | pending |
| APACHE II (APS, age, chronic health; no mortality prediction) | Knaus WA et al. | Crit Care Med 1985;13:818-829 | same | outpatient_clinical | same | pending |
| Cockcroft-Gault creatinine clearance | Cockcroft DW, Gault MH | Nephron 1976;16:31-41 | same | outpatient_clinical | same | pending |
| CKD-EPI 2021 eGFR (race-free) | Inker LA et al. | N Engl J Med 2021;385:1737-1749 | same | outpatient_clinical | same | pending |
| Medication safety engine: allergy, interaction, duplicate therapy, maximum daily dose, renal hooks; interchange codes RxNorm (NLM), ATC (WHO CC), UNII (FDA), SNOMED CT; severity contraindicated/major/moderate/minor, optional NCC MERP harm category A-I | NCC MERP Index for Categorizing Medication Errors; FDA interaction severity labelling classes; dataset licensed and imported by the clinic | NCC MERP 2001; dataset schema `opes.medication-safety.dataset/1` | `orders_medication/domain/safety/` | orders_medication | api.orders_medication + gate `medication_safety` | pending (engine only; no pharmacology data ships) |
| ABO/Rh red cell and plasma compatibility; crossmatch decision record | AABB Technical Manual; AABB Standards for Blood Banks and Transfusion Services | 21st ed. (2023); 33rd ed. (2022) | `diagnostics/domain/BloodCompatibility.java` | blood_bank (diagnostics) | api.blood_bank + gate `blood_compatibility` | pending |

Notes: boundaries the publications leave as a gap between printed ranges (for example SOFA bilirubin 12.0, APACHE II temperature 38.4/38.5) use "at or above the lower bound of the higher band" and are stated in the result notes. Rh-D positive red cells for a D-negative recipient is reported as a medical-director decision, never allowed silently.
