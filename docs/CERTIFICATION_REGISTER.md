# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 77 | Documented information is controlled: versioned, approved before use, retired not deleted | ISO 9001:2015 clause 7.5.2, 7.5.3 | `PolicyService` | pending |
| 77 | Management-system documents are reviewed on a defined cycle (the interval is typed per document, no default) | ISO 15189:2022 clause 8.3 | `PolicyService.publishDocument`, `reviewDue` | pending |
| 77 | Staff acknowledgement of the current document version is recorded per version | ISO 9001:2015 clause 7.3 (awareness), 7.5.3 | `PolicyService.acknowledge` | pending |
| 78 | Accounting of disclosures: date, recipient, description, purpose recorded for every release; the accounting can be requested for any period | HIPAA Privacy Rule 45 CFR 164.528 (2013 omnibus text) | `RoiService.release`, `disclosures` | pending |
| 78 | Release needs a recorded verification of the requester's authority before approval | 45 CFR 164.514(h) (verification) and 164.508 (authorization) | `RoiService.checkAuthority` | pending |
| 78 | Minimum necessary: parts withheld are recorded with a reason; denials carry a reason | 45 CFR 164.502(b) | `RoiService.addRedaction`, `deny` | pending |
| 79 | Retention is a schedule by record class, versioned and configured by the clinic (ships empty); the due date is closure date plus the configured period | ISO 15489-1:2016 clause 9 (records processes, retention) | `HimService.putRule`, `register` | pending |
| 79 | Destruction only after the due date, with an authorising person and a certificate reference recorded | ISO 15489-1:2016 (disposition); local statute decides the period, so it is configuration | `HimService.destroy` | pending |
| 79 | Every chart movement (out, in) is logged with who and why | ISO 15489-1:2016 (tracking/controls) | `HimService.checkOut`, `checkIn` | pending |
| 80 | Social-work case flow: referral, then psychosocial assessment, then an intervention plan with a typed review date, then closure with outcome | NASW Standards for Social Work Practice in Health Care Settings (2016) | `SocialWorkService` | pending |
| 80 | The plan review date is typed by the social worker; no review interval is built in | NASW Standards (2016), assessment and planning standards | `SocialWorkController` `plan-review-due` | pending |
| 82 | Population counts are small-cell suppressed: a cell below the minimum cell size is reported as suppressed, never as a number; the minimum and the age band width are supplied by the clinic on each call (no default) | CMS cell size suppression policy (cells of 1-10 suppressed; threshold configurable here); NCHS data presentation standards | `PopulationReadModelService.registrations` | pending |
| 82 | Only aggregates leave the read model: no patient id, name or exact age | HIPAA Privacy Rule 45 CFR 164.514(b) (de-identification, safe harbor principles) | `JdbcPopulationReadModel` | pending |
| 83 | Master data items are approved by a steward before use and retired with a reason; (domain, code) is unique per tenant | ISO 8000-110:2021; DAMA-DMBOK 2 (data stewardship) | `MasterDataService` | pending |
| 93 | Rendered text is fingerprinted with SHA-256 so a printed copy can be checked | NIST FIPS 180-4 | `DocServices.sha256` | pending |
| 93 | The verification code is carried in a QR Code drawn by the client | ISO/IEC 18004:2015 | `DocServices.newCode` | pending |
| 93 | Issued records are kept, revoked rather than deleted; every verification attempt is logged | ISO 15489-1:2016 | `DocServicesService` | pending |
| 96 | Resident care plan is reviewed on a typed schedule; the next review date is entered at each review and listed when due | US 42 CFR 483.20 (comprehensive care plan, periodic review) and WHO ICOPE (2019) | `LongTermCareService`, `review-due` | pending |
| 97 | School screening flow: findings, parent notification (date and method recorded), referral; screening thresholds are typed by the clinician, none built in | WHO and UNESCO Global standards for health-promoting schools (2021) | `SchoolHealthService` | pending |
| 98 | Sick-call requests are triaged by a clinician and seen; follow-up date typed by the clinician, no response-time target built in | UN Standard Minimum Rules for the Treatment of Prisoners (Mandela Rules, 2015) rules 24-35; NCCHC Standards for Health Services in Jails (2018) | `CorrectionalHealthService` | pending |
| 99 | Causality is a category chosen by the assessor from the WHO-UMC system (certain, probable, possible, unlikely, conditional, unassessable), never computed | WHO-UMC causality assessment system | `VigilanceService` | pending |
| 99 | Seriousness recorded against the ICH criteria (death, life-threatening, hospitalisation, disability, congenital anomaly, other medically important) | ICH E2A (1994) | `VigilanceService` create fields | pending |
| 99 | Submission to the regulator is recorded with its reference and date (case report content per E2B(R3) is not generated here) | ICH E2B(R3) | `VigilanceService.regulatorSubmission` | pending |
