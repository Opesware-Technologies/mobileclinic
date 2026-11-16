# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 78 | Accounting of disclosures: date, recipient, description, purpose recorded for every release; the accounting can be requested for any period | HIPAA Privacy Rule 45 CFR 164.528 (2013 omnibus text) | `RoiService.release`, `disclosures` | pending |
| 78 | Release needs a recorded verification of the requester's authority before approval | 45 CFR 164.514(h) (verification) and 164.508 (authorization) | `RoiService.checkAuthority` | pending |
| 78 | Minimum necessary: parts withheld are recorded with a reason; denials carry a reason | 45 CFR 164.502(b) | `RoiService.addRedaction`, `deny` | pending |
| 79 | Retention is a schedule by record class, versioned and configured by the clinic (ships empty); the due date is closure date plus the configured period | ISO 15489-1:2016 clause 9 (records processes, retention) | `HimService.putRule`, `register` | pending |
| 79 | Destruction only after the due date, with an authorising person and a certificate reference recorded | ISO 15489-1:2016 (disposition); local statute decides the period, so it is configuration | `HimService.destroy` | pending |
| 79 | Every chart movement (out, in) is logged with who and why | ISO 15489-1:2016 (tracking/controls) | `HimService.checkOut`, `checkIn` | pending |
