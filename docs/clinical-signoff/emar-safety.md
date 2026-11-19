# eMAR bedside safety: clinical sign-off checklist

Each rule below is enforced by the server (`EmarService`) and shown on the mobile eMAR screen. Nothing marked "verification required" may be
switched on for live patients until the **clinical lead (doctor)** and the **nurse lead** have each approved it. Record name, date and any change requested.

| # | Rule (as built) | Source / status | Clinical lead (doctor) | Nurse lead |
|---|---|---|---|---|
| 1 | Right patient: wristband QR scan resolved by the server; a revoked or unknown band is refused. Manual identification only with a written reason, audited as `manual_override`. | ISMP BCMA; NPSG.01.01.01 | [ ] | [ ] |
| 2 | Two identifiers: before giving, the nurse confirms name **and** date of birth (or MRN) with the patient against the banner; the server refuses without this confirmation. | NPSG.01.01.01 | [ ] | [ ] |
| 3 | Right drug: the pack/unit-dose barcode (GS1 GTIN, lot, expiry) is mapped to a drug by the server; wrong drug, unregistered barcode or expired pack = hard stop. Pack not scannable: written reason, audited. | ISMP BCMA | [ ] | [ ] |
| 4 | Product barcode mappings are maintained by admin or pharmacist. | Clinic policy | [ ] | [ ] |
| 5 | **Allergy check (verification required):** an allergy entry naming the drug itself (name or code) = hard stop; an entry naming the drug's class = warning that needs a written override reason; a class match whose entry records a severe reaction (anaphylaxis, severe, angioedema, Stevens-Johnson/SJS, TEN) = hard stop. Entries "none / NKA / NKDA" ignored. Free-text matching, minimum 3 characters. | Written from general practice, **not** from a cited source: verification required | [ ] | [ ] |
| 6 | High-alert drugs come from the clinic's list (ISMP 2024 classes importable, editable by admin) and need an independent double check. | ISMP high-alert list 2024 | [ ] | [ ] |
| 7 | Second checker = **doctor or nurse only** (clinician, triage_nurse), active account in this clinic, works at the dose's facility, not the person giving. Authenticates with their own PIN on the giver's device. | Owner decision 2026-11-19 | [ ] | [ ] |
| 8 | Witness PIN: 6-12 digits; 5 wrong attempts lock it for 15 minutes; admin can reset. Online, a correct PIN gives a one-time authorisation valid 5 minutes for that dose and that giver. | Security parameters (not clinical numbers) | [ ] | [ ] |
| 9 | Offline high-alert dose: the second checker types their PIN at the bedside; it is kept encrypted on the device and verified by the server at sync. The dose is recorded with the bedside time of the check, marked as recorded offline. If the PIN fails at sync the dose is **not** recorded, the item stays in "Needs review" on the device and admins are notified. | Owner decision 2026-11-19 | [ ] | [ ] |
| 10 | Administration window: clinic-configured, defaults 60 min / time-critical 30 min; outside it a late reason is required. | CMS 42 CFR 482.23(c); ISMP timing guideline | [ ] | [ ] |
| 11 | Patient banner on the give screen: name, date of birth (or "not recorded"), age, sex, MRN, allergies, precautions. | NPSG.01.01.01; WHO Patient Safety Solution 2 | [ ] | [ ] |

Approved by (clinical lead, doctor): ____________________ date: ________

Approved by (nurse lead): ____________________ date: ________
