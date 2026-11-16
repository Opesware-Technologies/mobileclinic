# Certification register

> **VERIFICATION REQUIRED BEFORE CERTIFICATION.** Rules below were written by the build agent from the cited published standards WITHOUT access to the licensed or printed text and have NOT been checked against it.
> A named clinical or finance authority must compare each rule, threshold and citation to the source and correct any divergence before the module flag is switched on.

Status `pending` = implemented from the cited standard and covered by golden-vector tests, not yet independently certified. All module flags default OFF.

| Rule | Standard | Version | Source | Implemented in | Module | Flag | Certification status |
|---|---|---|---|---|---|---|---|
| Noise dose = 100 x exposure time / (8 h / 2^((L-85)/3)); REL 85 dBA with 3 dB exchange rate | NIOSH Criteria for a Recommended Standard: Occupational Noise Exposure | Publication 98-126 (1998) | NIOSH | OccupationalHealthInstruments `noise_dose_niosh` | occupational_health (40) | api.occupational_health | pending |
| Noise dose with PEL 90 dBA, 5 dB exchange rate (Table G-16); action level 50 percent | OSHA 29 CFR 1910.95 | current CFR | OSHA | OccupationalHealthInstruments `noise_dose_osha` | occupational_health (40) | api.occupational_health | pending |
| Standard threshold shift: average shift at 2000, 3000, 4000 Hz of 10 dB or more | OSHA 29 CFR 1910.95(g)(10) | current CFR | OSHA | OccupationalHealthInstruments `osha_standard_threshold_shift` | occupational_health (40) | api.occupational_health | pending |
