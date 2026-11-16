# Certification register

> **VERIFICATION REQUIRED BEFORE CERTIFICATION.** Rules below were written by the build agent from the cited published standards WITHOUT access to the licensed or printed text and have NOT been checked against it.
> A named clinical or finance authority must compare each rule, threshold and citation to the source and correct any divergence before the module flag is switched on.

Status `pending` = implemented from the cited standard and covered by golden-vector tests, not yet independently certified. All module flags default OFF.

| Rule | Standard | Version | Source | Implemented in | Module | Flag | Certification status |
|---|---|---|---|---|---|---|---|
| Restricted fund closing = opening + receipts - expenditures; negative = overspent | IPSAS 23 / FASB ASC 958-205 restricted resources | IPSAS 23 (2006; IPSAS 47 from 2026); verify | IPSASB; FASB | CharityDonorGrantsInstruments `restricted_fund_position` | charity_donor_grants (57) | api.charity_donor_grants | pending |
| Grant burn rate = spent % minus elapsed period %, against an input tolerance | 2 CFR 200.329 monitoring; grantor terms | current CFR; verify grantor terms | OMB / grantor | CharityDonorGrantsInstruments `grant_burn_rate` | charity_donor_grants (57) | api.charity_donor_grants | pending |
