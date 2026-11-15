# Demo defaults removed

Real tenants must never see or store invented values. Changes:

- Offline consultation (`DoctorConsultation.tsx`): no demo vitals 120/80/72/37.0 stored when triage vitals are missing; vitals stay empty (not recorded).
- `ClinicalIntakeWizard.tsx`: nursing vitals no longer pre-filled 120/80/76/37.0/98 (and RR/weight/glucose); empty until measured.
- `SaasProgressAuditor.tsx`: 375000 XAF MRR and "3 tenants" fallbacks replaced by "MRR not recorded" / "tenant count not recorded".
- `PaymentGatewayManager.tsx`: test amounts 5000/75000 removed; the tester must enter an amount (invalid amount does nothing).
- `initialHospitalData.ts`: demo lab results no longer name a demo doctor as verifier (`verifiedBy` empty = not verified).
- `offlineSqlEngine.ts`: fabricated fallback vitals history for unknown patients removed (empty list); fresh-state seeds for patients, preconsults, vitals, encounters, inventory, follow-ups, admissions, nursing notes, pregnancy/HIV/radiology, remote consults, lab orders, gateway configs/logs, payer conventions, letters of guarantee, cashier shifts and documents now go through `demoOnly()`.

Gate: `src/db/demoMode.ts` (`isDemoSeedEnabled`): on when `VITE_DEMO_SEED=true`, or unset with no API runtime; off with `VITE_DEMO_SEED=false` or an API runtime. Production builds must set `VITE_DEMO_SEED=false`. Demo mode and its tests are unchanged.

Not changed (follow-up): demo prices in enterpriseFacilityData.ts tariffs/journal and wave1 payroll slips are already gated by `demoOnly`; staff roster (`INITIAL_STAFF_EMPLOYEES`), wards/beds, messages/alerts, tenant hospitals and the TriageStation 1-click preset button (explicit user action) remain ungated/unchanged.
