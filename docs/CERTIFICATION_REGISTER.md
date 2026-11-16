# Certification register

> **Verification required.** Rules below were written from memory of the published standards named in each row. None has been checked against the licensed text, and none has been certified or independently reviewed. Every rule is `pending` until a named reviewer verifies the cited clause and version and records the date here.

Policy (owner decision, final): rules follow published industry standards, cite standard and version in the code comment, and are configurable per tenant where a value would otherwise be hard-coded. Behaviour sits behind the per-tenant flag `api.<module>` (default OFF).

| Module | Rule (what the code does) | Standard and version | Code | Status |
|---|---|---|---|---|
| 93 | Rendered text is fingerprinted with SHA-256 so a printed copy can be checked | NIST FIPS 180-4 | `DocServices.sha256` | pending |
| 93 | The verification code is carried in a QR Code drawn by the client | ISO/IEC 18004:2015 | `DocServices.newCode` | pending |
| 93 | Issued records are kept, revoked rather than deleted; every verification attempt is logged | ISO 15489-1:2016 | `DocServicesService` | pending |
