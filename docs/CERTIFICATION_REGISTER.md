# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 78 | Accounting of disclosures: date, recipient, description, purpose recorded for every release; the accounting can be requested for any period | HIPAA Privacy Rule 45 CFR 164.528 (2013 omnibus text) | `RoiService.release`, `disclosures` | pending |
| 78 | Release needs a recorded verification of the requester's authority before approval | 45 CFR 164.514(h) (verification) and 164.508 (authorization) | `RoiService.checkAuthority` | pending |
| 78 | Minimum necessary: parts withheld are recorded with a reason; denials carry a reason | 45 CFR 164.502(b) | `RoiService.addRedaction`, `deny` | pending |
| 99 | Causality is a category chosen by the assessor from the WHO-UMC system (certain, probable, possible, unlikely, conditional, unassessable), never computed | WHO-UMC causality assessment system | `VigilanceService` | pending |
| 99 | Seriousness recorded against the ICH criteria (death, life-threatening, hospitalisation, disability, congenital anomaly, other medically important) | ICH E2A (1994) | `VigilanceService` create fields | pending |
| 99 | Submission to the regulator is recorded with its reference and date (case report content per E2B(R3) is not generated here) | ICH E2B(R3) | `VigilanceService.regulatorSubmission` | pending |
