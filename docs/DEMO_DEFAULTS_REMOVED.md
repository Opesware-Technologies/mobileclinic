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

## Follow-up (same PR)

- `demoOnly()` now also gates staff employees, wards, beds, messages, SMS logs, alerts, tenant hospitals and global audit logs (fresh state, reset and top-up paths).
- `getPatientHistoricalVitals`: hardcoded p-101/p-102/p-103 histories return only in demo mode; otherwise `[]`.
- `TriageStation.tsx`: the 1-Click Presets buttons render only when `isDemoSeedEnabled()`.
- Literal audit: removed the `500 XAF / 100 de-id records` rate (now "not configured"), the 43700 collected fallback in SaasProgressAuditor and the 48200 snapshot-size fallback in SystemRecoveryModule ("not recorded").
- Production builds: `deploy/compose/Dockerfile.web` and docker-compose already set `VITE_DEMO_SEED=false`. Plain `npm run build` (CI) leaves it unset, so added `npm run build:prod` and a `.env.example` entry. The root `Dockerfile` is the API image.
