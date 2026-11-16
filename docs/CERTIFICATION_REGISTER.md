# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 78 | Accounting of disclosures: date, recipient, description, purpose recorded for every release; the accounting can be requested for any period | HIPAA Privacy Rule 45 CFR 164.528 (2013 omnibus text) | `RoiService.release`, `disclosures` | pending |
| 78 | Release needs a recorded verification of the requester's authority before approval | 45 CFR 164.514(h) (verification) and 164.508 (authorization) | `RoiService.checkAuthority` | pending |
| 78 | Minimum necessary: parts withheld are recorded with a reason; denials carry a reason | 45 CFR 164.502(b) | `RoiService.addRedaction`, `deny` | pending |
| 80 | Social-work case flow: referral, then psychosocial assessment, then an intervention plan with a typed review date, then closure with outcome | NASW Standards for Social Work Practice in Health Care Settings (2016) | `SocialWorkService` | pending |
| 80 | The plan review date is typed by the social worker; no review interval is built in | NASW Standards (2016), assessment and planning standards | `SocialWorkController` `plan-review-due` | pending |
