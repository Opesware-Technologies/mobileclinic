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
# Certification and standards register

Every rule implemented from a published standard is listed here with the standard and version, where it is cited in code and the OpenAPI description, and what is NOT claimed.
Owner instruction (final): use published industry standards, no placeholders where a standard exists. Nothing here is a certification or accreditation claim; it records the standard each behaviour is modelled on.
All six modules ship with their per-tenant flag `api.<module>` default OFF (404).

| Module | Behaviour | Standard and version | Where | Not claimed / limits |
|---|---|---|---|---|
| 4 e-signature (`api.e_signature`) | Signature record: intent text, consent to sign electronically, association with the record (document SHA-256), attribution to the authenticated signer, timestamp | US ESIGN Act, 15 U.S.C. 7001 (s.101(c) consent, s.106(5) electronic signature definition); UETA s.2(8), s.5, s.9 | `ESignatureService`, V40010, OpenAPI `signDocument` | Not a qualified signature |
| 4 | Signature level `simple` or `advanced` (advanced only when the session is MFA-verified) | eIDAS Regulation (EU) 910/2014 Art.3(10) simple, Art.26 advanced | `ESignatureService.sign` | Qualified (Art.3(12)) never claimed; advanced here means authenticated MFA session, not a certificate-bound key |
| 4 | Document and record hashing | FIPS 180-4 (SHA-256) | `ESignatureService.hash` | |
| 4 | Append-only, tamper-evident per-tenant hash chain, verification endpoints | Hash chain (each record covers the previous record hash); DB triggers block UPDATE/DELETE | V40010, `verifyESignature`, `verifyESignatureChain` | A table owner can bypass; the chain detects it |
| 87 access review (`api.access_review`) | Read-only report of who holds which role and permissions; reviewer attestation; CSV and JSON export | ISO/IEC 27001:2022 Annex A 5.18 Access rights; ISO/IEC 27002:2022 5.18 | `AccessReviewService`, V40020, `getAccessReviewReport` | Review frequency is the clinic's decision, not hard-coded |
| 87 | CSV format and formula-injection guard | RFC 4180; OWASP CSV injection guidance | `AccessReviewService.cell` | |
| 19 eMAR (`api.emar`) | Five rights checked by the server: patient, drug, dose, route, time | ISMP; The Joint Commission NPSG.03.06.01; WHO Medication Without Harm | `EmarService.administer`, V40100 | Barcode scanning hardware is outside scope; the caller presents the scanned values |
| 19 | Administration window defaults 60 min, time-critical 30 min; configurable per clinic (If-Match) | CMS 42 CFR 482.23(c); ISMP Timely Administration of Scheduled Medications | `Emar.DEFAULT_*`, `putEmarConfig` | Defaults apply until the clinic configures its own |
| 19 | High-alert drugs need an independent second checker who is a different person; list held as clinic data, importable | ISMP List of High-Alert Medications in Acute Care Settings (2024), class level (`Emar.ISMP_CLASSES`) | `importEmarIsmpHighAlertList` | The second checker is named by the nurse; a second authentication is not performed |
| 19 | Hold, refuse, omit need a reason code | CMS 42 CFR 482.23(c)(3) documentation of administration; ISMP | `markEmarTaskNotGiven` | |
| 7 referrals (`api.referrals`) | Referral status, intent, priority value sets | HL7 FHIR R4 (4.0.1) ServiceRequest | `ReferralService`, V40200 | Workflow requested/accepted/declined/cancelled/completed is kept separately and mapped (requested, accepted = active; declined, cancelled = revoked; completed = completed) |
| 51 credit notes (`api.credit_notes`) | Issued invoices are never edited or deleted; linked credit note or void with reason; frozen invoice snapshot; maker-checker; reversing journal on approval | Standard accounting practice; OHADA SYSCOHADA revised 2017 (no erasure of recorded entries); segregation of duties | `CreditNoteService`, V40300, `platform.approval_guard` | Chart of accounts is supplied by the clinic on each credit note |
| 52 claims register (`api.claims_register`) | Claim and ClaimResponse fields, FHIR JSON export (`application/fhir+json`) | HL7 FHIR R4 (4.0.1) Claim, ClaimResponse; claim-type, processpriority, adjudication code systems | `ClaimService`, V40400 | No real payer connector exists; `MockPayerConnector` is deterministic and offline. Currency XAF (ISO 4217) |
