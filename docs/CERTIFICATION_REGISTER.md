# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 77 | Documented information is controlled: versioned, approved before use, retired not deleted | ISO 9001:2015 clause 7.5.2, 7.5.3 | `PolicyService` | pending |
| 77 | Management-system documents are reviewed on a defined cycle (the interval is typed per document, no default) | ISO 15189:2022 clause 8.3 | `PolicyService.publishDocument`, `reviewDue` | pending |
| 77 | Staff acknowledgement of the current document version is recorded per version | ISO 9001:2015 clause 7.3 (awareness), 7.5.3 | `PolicyService.acknowledge` | pending |
