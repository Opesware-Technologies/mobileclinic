# Certification register

Rules implemented from PUBLISHED standards (owner instruction: use published industry standards; do not leave placeholders where one exists). Each row names the standard and edition the code cites. Certification status stays `pending` until a named clinical lead signs; every gate below is per tenant. Rows added by several branches merge by keeping both sides.

| Rule | Standard | Version | Source | Module | Flag / gate | Certification status |
|---|---|---|---|---|---|---|
| EMERG-CODES: emergency colour-code vocabulary (blue, red, yellow, black, pink, trauma). Names are the TypeScript `EmergencyCode` values; meanings and response checklists are clinic configuration, none ship. **Verification required: hospital emergency colour codes are not one universal standard; regional schemes (for example the Hospital Association of Southern California / Ontario Hospital Association "Standardized Emergency Codes") differ, written from memory, edition not verified.** | Regional hospital association emergency-code schemes | not verified | `outpatient_clinical/domain/emergency/Broadcast.java` | emergency (outpatient_clinical) | api.emergency | pending |
