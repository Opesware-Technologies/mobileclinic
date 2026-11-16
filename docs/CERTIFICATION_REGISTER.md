# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 78 | Accounting of disclosures: date, recipient, description, purpose recorded for every release; the accounting can be requested for any period | HIPAA Privacy Rule 45 CFR 164.528 (2013 omnibus text) | `RoiService.release`, `disclosures` | pending |
| 78 | Release needs a recorded verification of the requester's authority before approval | 45 CFR 164.514(h) (verification) and 164.508 (authorization) | `RoiService.checkAuthority` | pending |
| 78 | Minimum necessary: parts withheld are recorded with a reason; denials carry a reason | 45 CFR 164.502(b) | `RoiService.addRedaction`, `deny` | pending |
| 82 | Population counts are small-cell suppressed: a cell below the minimum cell size is reported as suppressed, never as a number; the minimum and the age band width are supplied by the clinic on each call (no default) | CMS cell size suppression policy (cells of 1-10 suppressed; threshold configurable here); NCHS data presentation standards | `PopulationReadModelService.registrations` | pending |
| 82 | Only aggregates leave the read model: no patient id, name or exact age | HIPAA Privacy Rule 45 CFR 164.514(b) (de-identification, safe harbor principles) | `JdbcPopulationReadModel` | pending |
