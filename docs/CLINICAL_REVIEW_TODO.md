
## Behaviour quirks frozen by characterization tests (src/db/__tests__/offlineEngineCharacterization.test.ts)
Need clinical/finance decision before the Java services replicate or fix them (Java must NOT silently change them):
- Billing: overpayment accepted, balance clamped to 0 (no refund/credit record).
- Billing: negative payment amounts accepted (increase balanceDue).
- Billing: payment for unknown invoice recorded without referential check.
- Inpatient: admitting to an already-occupied bed is not rejected.

## Sync conflict rules (placeholder)
Per-entity conflict policy for /api/v1/sync is currently reject-on-mismatch; review queue entities configurable via SyncService.DEFAULT_REVIEW_ENTITIES. Clinical owners to confirm which entities are never auto-merged (allergies, results, medication, billing amounts suggested).

## Domain modules (item 10): typed models still to be defined by clinical/finance owners
All module resources currently store free-form JSON (data). Required before enabling any api.<module> flag in a real tenant: typed fields, validation rules, status workflows, medication safety checks (allergy/interaction/dose limits), result critical-value handling, billing amount/tariff/tax/discount rules, insurance coverage rules, bed/ward capacity rules, public-health notification rules. None were invented.

## Pass 2 findings needing clinical / financial / security review (no code changed)
- CLINICAL-RISK BR-001/BR-002: triage scores, CDS thresholds (sepsis/dehydration/hypoxia/glucose/BP) - confirm with clinical lead before porting; port exactly first.
- CLINICAL-RISK BR-003: NEWS2 lacks the "any single parameter = 3" escalation of the RCP specification.
- CLINICAL-RISK BR-008/BR-009: all weight-based dosing regimens are in `PrescriptionHelper.tsx`; need pharmacist sign-off; add configurable max-dose guards as placeholders.
- CLINICAL-RISK: there is NO allergy check, drug interaction check, duplicate therapy check, or FEFO/expiry enforcement anywhere (BR-006/007).
- CLINICAL-RISK BR-011: beds can be double-booked; discharge has no clearance.
- BILLING BR-010/015/016: payment/overpayment behaviour, payer split (coveragePct unused), cashier totals not linked; need finance owner decisions.
- BILLING BR-017: Cameroon payroll rates are hard-coded and labelled "simplified"; needs payroll/legal validation and configurable rate tables.
- SECURITY: BR-018 login accepts any 4+ char password (demo only); BR-023 hard-coded fallback secret in auth.ts; WF-17 patient portal exposes any patient by name/phone substring; Clinician menu exposes SaaS admin/payroll/licensing screens.
## Pass 3A-1a patient_access placeholders (CONFIGURABLE, need owner confirmation)
- Clinic number: prefix `MC` (owner confirmed, D24) and admin-editable; first value 85 (reproduces legacy `MC-2026-085`) remains a default to confirm.
- Role sets for reading/writing patients (D22).
- Archive reason policy / retention period for archived patients (D20).
- Duplicate-patient detection and merge (checklist 1) are NOT implemented yet (did not exist in TypeScript).

## Pass 3A-1b insurance (BILLING-adjacent; confirm with finance owner)
- Policy status vs `expiryDate`: TypeScript never expires a policy automatically. Decide whether an expired policy must stop counting as active (affects payer split in revenue_cycle).
- Who may use the manual paper-certificate override (currently admin|clinician, reason mandatory, audited with actor).
- Provider list is fixed (7 insurers, DB CHECK); decide whether tenants configure their own insurer list.

## API-as-a-product placeholders (owner/legal; nothing invented)
- Plan names, quotas, rate limits, SLA numbers, response-time targets and prices (sandbox free; paid tiers) - configurable, none hard-coded.
- Minimum deprecation notice period (placeholder in `ApiVersionPolicy`), partner terms and data-processing agreement text, certification test content.
- Consent model for partner access to patient data (what a patient/tenant consents to, withdrawal rules) - needs privacy/legal review before any partner receives production access.

## Pass 3A-2a clinical rules ported (CLINICAL-RISK; exact parity, NOT clinically validated)
- BR-001 triage, BR-002 decision support, BR-003 NEWS2 now exist in Java with 7,700 golden vectors proving identical behaviour to the TypeScript app. Identical behaviour is not clinical validation: the thresholds, weights and recommendation texts need sign-off by the clinical owner.
- Quirks preserved deliberately and awaiting a decision: (1) value 0 is treated as "not recorded"; (2) emergency override relies on English wording of triggers (breaks if texts are translated); (3) triage ignores age (no paediatric ranges) while decision support uses age; (4) NEWS2 lacks the specification's "any single parameter = 3" escalation; (5) CDS recommendations contain treatment advice text; (6) the hypertensive-crisis message has a lower-case "risk" mid-sentence (kept byte-for-byte).
- Any change must update the TypeScript rules, regenerate the golden vectors (`UPDATE_GOLDEN=1`) and the Java port together; the golden test fails otherwise.

## Pass 3A-2b outpatient records (CLINICAL-RISK)
- Triage and decision support run on the ported rules (see 3A-2a items). Flag `api.outpatient_clinical` must stay OFF until the clinical owner signs off AND orders_medication consumes `encounter.recorded` (otherwise prescriptions would not deduct stock).
- Decide: should an encounter be amendable (addenda/corrections)? TypeScript had no edit; Java records are immutable.
- Decide: who may record triage/encounters (currently role `clinician` only) and who may update follow-ups (clinician|admin); doctor vs nurse permissions do not exist in TypeScript navigation.
- Prescriptions are stored as written (no allergy, interaction or max-dose check exists anywhere yet; see BR-006/007/008).

## Pass 3A-3a pharmacy stock (CLINICAL-RISK / inventory control)
- Decide FEFO policy: TypeScript only sorted by expiry for display. Options: keep display-only (current), warn at dispense, or enforce earliest-expiry-first. Dispensing from an expired lot is currently flagged on the ledger and never blocked.
- Who resolves shortfalls and what counts as an acceptable resolution (currently any admin|clinician with a mandatory note).
- Reorder threshold semantics kept as TypeScript (`on hand <= minThreshold` is low stock).
- No allergy, interaction, duplicate-therapy or max-dose check exists in the platform yet (BR-006/007/008); prescriptions are stored as written.

## Pass 3A-3b dosing rules ported (CLINICAL-RISK; exact parity, NOT clinically validated)
- BR-008 now exists in Java with ~5,400 golden vectors proving identical behaviour to the TypeScript dosing helper. Identical is not validated: every regimen, weight band, quantity, duration and instruction text needs pharmacist/clinician sign-off.
- Quirks preserved deliberately and awaiting decisions: (1) the drug is matched by free-text name substring or by category, so unrelated products can receive the wrong regimen (e.g. any "analgesic" gets the paracetamol regimen, "Torsemide" matches "ors"); (2) NO allergy, drug-interaction, duplicate-therapy, renal or maximum-daily-dose checks exist anywhere in the platform; (3) fixed dispensed quantities are not derived from dose x frequency x duration; (4) paediatric dose text scales with weight without any cap; (5) weight defaults by age/sex when unrecorded; (6) "under 12 or under 40 kg" defines the paediatric regimen.
- A prescribing guard (allergy/interaction/max-dose) is a NEW clinical rule: it must be specified by the clinical owner and added as a configurable placeholder before enabling any prescribing flag.
- Any change must update `src/lib/dosing.ts`, regenerate the vectors (`UPDATE_GOLDEN=1`) and the Java port together.

## Pass 3B-1 diagnostics ported (CLINICAL-RISK; NOT clinically validated)
- Lab workflow and results are ported as in TypeScript (D34). Needs clinical sign-off: who may order/record/verify (a lab technician role and a separate verifier step are NOT invented here), whether results can be amended (currently final), critical-value notification (event only, no recipient or escalation rules), and reference ranges (technician-entered text; no automatic flagging because TypeScript had none).
- Accession/study numbering formats (ACC-YYYY-NNN, RAD-YYYY-NNN) and start numbers are configurable placeholders.

## Pass 3B-2 inpatient ported (CLINICAL-RISK; NOT clinically validated)
- Admission/discharge/bed flow ported (D35). Needs clinical/ops sign-off: who may admit/discharge (a nurse/ward-clerk role does not exist), whether a patient may hold two active admissions, transfers between wards, bed reservation, ward capacity limits, required discharge-summary content, and NEWS2 escalation on nursing-round vitals (the NEWS2 calculator exists in `inpatient_acute.domain.News2` but is not wired to notes because TypeScript did not do so).

## Pass 3C-1 revenue cycle ported (CLINICAL-RISK flag: billing; NOT validated by finance)
- Needs owner/finance sign-off: who may bill and take payments (a cashier role), tax rules (VAT rate/exemptions), discount authority, price list source (client still supplies unit prices), void/refund/credit-note rules, over/under-payment handling policy (overpayment is now rejected; a refund/credit workflow is NOT invented), insurance co-pay/claims (BR-015/016), and invoice numbering format/year rollover.

## Pass 3C-2 specialties / public health (CLINICAL-RISK; confidential; NOT clinically validated)
- Only enrolment exists, exactly as in TypeScript. Needs clinical owner specification before more is added: antenatal visit schedule and risk scoring, EDD/gestational-age calculation, ART regimen catalogue and eligibility, viral-load/CD4 monitoring and flags, status transition rules (lost to follow-up, transfer, death), duplicate-enrolment policy.
- HIV confidentiality: confirm who may read (currently admin|clinician), audit-of-access requirements, consent, and whether pregnancy and HIV data must be segregated further. Public-health advisories: who may publish (currently admin) and ministry-feed integration.

## Pass 3E-1 payroll rule ported (FINANCE/LEGAL-RISK; NOT validated)
- Exact parity with TypeScript is proven; correctness against Cameroon statute is NOT. The TypeScript itself says "simplified". A payroll/tax specialist must confirm every figure before the payroll flag is enabled: CNPS ceiling 750,000 and rates (employee PVID 4.2%; employer family 7%, PVID 4.2%, work injury 1.75%), the 30% abatement and 41,667 deduction, IRPP brackets (166,667 / 250,000 / 416,667 with 10/15/25/35%), CAC 10%, CFC 1%, RAV 750/1,950/4,550 and TDL 750/1,500 thresholds, and rounding.
- Decisions needed before payslips are persisted: who approves a slip, the status lifecycle (approved vs paid), the source of the CNPS matricule, DIPE declaration handling, and payslip numbering.

## Pass 3C-3 guarantees and cashier shifts (CLINICAL-RISK flag: billing; NOT validated by finance)
- Needs finance/owner decisions: cashier, supervisor and billing roles (currently admin-only), whether a supervisor must differ from the cashier, variance tolerance and escalation, refund and float top-up flows, how insurance payments should consume a PEC (link invoice lines to covered services and coverage %), PEC validity checks against the convention (status, validity dates, annual ceiling per beneficiary), co-pay/discount application, automatic expiry/revocation, and PEC/convention/shift numbering formats.

## Pass 3D-1 patient engagement (patient-facing text; NOT validated)
- The 34 seeded bilingual templates are unreviewed medical communications: a clinician/communications owner must verify wording and translations (`isVerifiedBilingual`) before any dispatch flag is enabled. Needs decisions: patient consent/opt-out for SMS, WhatsApp and email, quiet hours, retention of message content (it contains patient names), which roles may dispatch, and the real delivery provider.
## Pass 3F-1 governance (clinical forms, rules, terminology; NOT validated)
- Clinical forms (consent, anaesthesia/ASA, etc.) are only as correct as the field definitions entered: a clinical owner must approve every form before use and decide the retention of sealed submissions. The 6 seeded TypeScript forms, 34 terminology concepts and workflow rules (e.g. NEWS2 >= 7 escalation, SpO2 < 92%) are unreviewed data; the rules are NOT executed by anything (neither were they in TypeScript), so no clinical alert depends on them yet. Terminology mappings (ICD-10/11, SNOMED, LOINC, ATC, CENAME) need terminology-owner validation.
- Governance owner decisions: who may approve a change request, whether two admins are enough for separation of duties, and how an approved request relates to deployments (no deployment is triggered).
## Pass 3E-2 staff and payslips (PERSONAL DATA + FINANCE/LEGAL-RISK; NOT validated)
- Payslip arithmetic is the D39 rule: exact parity with TypeScript, NOT validated against current Cameroon statute (see the Pass 3E-1 entry); a payroll/tax specialist must confirm it before this flag is enabled.
- Owner decisions: who may view/maintain personnel files and run payroll (currently any admin; a dedicated HR/payroll role and a separate approver are needed), retention and access logging for personnel data (licence numbers, phones, emergency contacts, salaries), the real CNPS matricule and DIPE declaration process, how a payslip becomes a payment (no bank/mobile-money file is produced), and whether offboarded staff keep read access to their own payslips.
## Pass 4B audit trail and AI decision log (SECURITY/AI GOVERNANCE; NOT validated)
- Audit: decide retention and legal-hold rules for `audit_entry` (it is append-only; nothing can ever be purged by the application), who may read it (placeholder: admin; platform chain saas_admin), whether `details` needs automated PII/secret detection (only a length cap exists), and whether the hash chain head should be anchored outside the database (e.g. periodic export) so a database owner cannot rewrite the whole chain.
- Other modules must adopt `AuditTrail`; until then their actions are not in this trail. The action vocabulary is the TypeScript one; actions for new modules (e.g. payroll approval) need owner-approved names.
- AI: no model is integrated and none is called; real integration, the tenant AI terms wording, which roles may request or decide (placeholder admin|clinician) and whether a decision needs a second reviewer are owner decisions. Human decision values are the existing ACCEPTED|REJECTED|EDITED; the EDITED text itself is not stored.
## Pass 5E outpatient frontend switch
- API mode stops fabricating default vitals (the offline path still inserts 120/80/72/37.0 when none were recorded: clinical review should decide whether to remove that default). The offline triage preview and the server score can differ until the rules are confirmed identical.

## Pass 5F frontend switch: stock and diagnostics (CLINICAL-RISK display only)
- Critical lab results: in API mode the screen shows the server `hasCriticalResult` plus technician-set `critical` flags with the existing red row, counter and filter. No threshold is computed in the client. A clinician must confirm that critical-result NOTIFICATION (who is called, how fast) exists server-side before the flag is enabled; the screen only displays.
- Stock deduction in API mode happens only via the encounter dispensing event; shortfalls (requested vs deducted) must be reviewed and resolved by a pharmacist role (currently any user who can call the endpoint).

## Pass 5G inpatient/billing frontend switch (FINANCE-RISK; NOT validated)
- API mode refuses discharge auto-billing (client prices removed); the owner must decide the real inpatient billing rule (D96/D99).
- The insurance co-pay discount in the new-invoice modal is still a client calculation from the policy tier text; it must move server-side or be confirmed by finance before `api.revenue_cycle` is switched ON (D97).
- Nursing vitals in API mode are sent exactly as entered; the offline defaults (120/80/76/37.0/98) were fabricated values and are not used.

## Pass 5i tariff price list and accounting journal (BILLING AMOUNTS; NOT validated)
- Tariffs: the accountant must confirm that a price change posts |new - old| to the tariff's ledger account against 311000 regardless of direction (kept from TypeScript), and whether increases and decreases need different accounts; whether `subsidizedPriceXaf` and `cnpsCoPayPercentage` are independent inputs or derived (TypeScript stores both, computes neither); which price applies to an invoice line (not wired yet: lines still carry a caller-supplied unit price).
- Roles are placeholders (write = admin; journal read = admin|saas_admin); a finance role and segregation of duties (who may change prices vs who may post entries) need owner approval.
- Journal vouchers are numbered per tenant per month (JRN-YYYY-MM-NNN); confirm this matches the statutory numbering the accountant needs (OHADA/SYSCOHADA journal conventions were not applied; none existed in TypeScript).
## Pass 4C data migration and offline sync (CLINICAL-RISK + FINANCE; NOT validated)
- Outpatient import keeps the legacy STORED triage acuity; it is not re-scored. The owner must decide whether historical acuity should be recomputed once the triage rules are signed off (D56). Imported prescriptions are history only: no stock is deducted.
- Imported clinical records carry the actor `legacy-import` (the legacy state has no identity); an encounter's time is its date at 00:00 UTC. A clinical owner must accept that provenance for audit purposes.
- Legacy waiting visits that were removed when their encounter was recorded cannot be restored; vitals that reference them are rejected and need a manual decision.
- Billing import verifies totals but does not repair them: invoices with inconsistent legacy totals are rejected and payment/balance differences are only warnings. A finance owner must review every rejection and warning before relying on imported balances (D58).
- Pharmacy opening balances are taken from the legacy browser state, which may be stale or per-device; a physical stock count should confirm them before dispensing against imported lots (D57).
- Offline lab/radiology orders and nursing notes are create-only from sync: results, completion and cancellation need the REST API (online). The clinical owner must confirm that is acceptable at sites with long offline periods (D59).
## Pass 4A staff shifts (OPERATIONAL; NOT validated)
- Shift status transitions (scheduled->active|absent, active->completed|absent) are the minimum the TypeScript states imply, not a validated workflow. No rest-period, maximum-hours, minimum-staffing or leave rules exist; a clinical/operations owner must define them before shifts drive any staffing decision. Roles are placeholders (admin writes).

## Pass 4A research data licensing (FINANCE/LEGAL-RISK; NOT validated by legal or finance)
- The compensation model (price per hundred records, in-kind catalogue values, hybrid splits) is carried over from the TypeScript constants; values are NOT validated commercially or legally, and no price is defaulted any more (every agreement states its own).
- A cash payout is a recorded INSTRUCTION; no payment gateway exists, so nothing is transferred. Finance must decide the real payout process, approval limits, separation of duties (the same admin can currently sign, accrue and pay out), tax/withholding treatment and reconciliation.
- Payouts and claims are refused unless the agreement is active (signed). New rule (not in TypeScript): owner/legal to confirm. Terms sealed by the signature cannot change while active; legal must define the amendment/re-signature procedure. There is NO suspend/revoke route: withdrawing a facility's consent (which removes it from cross-facility exports through `consent_status`) needs an owner-defined workflow.
- Accrual of records is service-level only; it must be driven by the (not yet ported) export flow that attests the record count. Until then balances only grow through that service method and tests.
- Scrubbing-log `zeroPhiAttested` is caller-supplied evidence, not proof. De-identification pipelines are configuration only: executing them (and the TypeScript built-in presets, which hard-code salts in source) is still TypeScript; presets and salts must be supplied reviewed. Export jobs are NOT converted: see D49 for the defects in the TypeScript job path (hard-coded HMAC fallback secret, unauthenticated download by token, no consent check).

## Pass 5B diagnostics and inpatient migration (CLINICAL-RISK; NOT validated)
- Lab results, flags and interpretations are imported exactly as the legacy browser state holds them; the legacy app never computed flags from reference ranges and let a completed order default the verifier to a demo doctor. The laboratory lead must review every rejection (orders completed without results/verifier are NOT imported) before the legacy data is retired (D70).
- A completed legacy radiology study has no completion time: `completedAt = orderedAt` is a placeholder lower bound and the radiologist sign-off identity is `legacy-import`. A radiology owner must decide whether such studies need re-reading or a manual completion time (D71).
- Bed occupancy comes from browser state that never enforced consistency. Rejected beds/admissions (inconsistent occupancy, second active admission for one bed) need a ward-by-ward manual census reconciliation by the nursing lead before go-live (D73).
- Imported nursing-note vitals are stored without validation of clinical ranges (none exist in the legacy code); they are historical documentation only.
- (5C, D76) Payroll import: only DRAFT payslips whose figures equal the ported statutory recomputation are imported; approved/paid legacy slips are rejected because the legacy record has no approver or payment date. The finance owner must decide how closed periods are loaded (e.g. a reviewed back-fill with real approvers) and must still validate the statutory rates themselves (existing TODO).
- (5C, D76) Imported SMS log rows are `queued` (never `delivered`) with creator `legacy-import`. A future messaging gateway MUST exclude `legacy-import` rows or old reminders would be sent to patients.
- (5C, D75) Legacy open cashier shifts are rejected; the cashier must close them in the legacy app first. Letters of guarantee carry no consumption history from the legacy app: the consumed total is one `legacy-import` ledger entry.
- (5C, D76) Legacy change requests that said `approved_deployed` are imported as draft; a governance owner must re-approve any that were genuinely deployed. Imported form versions keep legacy field definitions unreviewed.
- (5C, D77) Synced HIV enrolments are readable by any device that pulls the sync stream; enable `hiv_program_record` sync only for devices whose users may read HIV data.
## Pass 5D remote consults and pediatric dosing (NOT validated)
- BR-009 `PediatricDose` is arithmetic only and has NO limits (no maximum dose, no minimum weight, no validation; negative/NaN pass through). A pharmacist/clinical owner must define limits before it is used in any prescribing path (D81).
- `PrescribingGuard` (D83) is an explicit PLACEHOLDER: interface + fail-open default that logs "no guard configured". Not wired anywhere, blocks nothing. Needed rules: max single/daily dose per kg and absolute, minimum weight/age, allergy and interaction checks, renal adjustment, and whether a violation blocks or only warns.
- Remote consults (D80): the clinician owner must decide routing (who sees the queue, priority ordering, escalation of unanswered emergency requests, SLA), allowed status transitions (today any status may follow any other) and who may cancel. No routing rule exists in the TypeScript and none was invented.
- Standalone prescriptions: nine owner decisions in `docs/PRESCRIPTIONS_DECISION.md` (D84).

## Pass 7 part 1 API keys (PARTNER ACCESS + DATA-EXPOSURE RISK; no clinical rule)
- No partner may receive a production key until the owner has decided: which roles a product scope maps to (`opes.api-keys.product-roles.*`, default none => keys are refused by role-gated services), the real plan quotas and rate limits, key lifetime and rotation overlap, and who approves a partner. See docs/API_PRODUCT_OWNER_INPUTS.md.
- The per-call patient-consent check and the immutable partner audit are NOT implemented yet (plan 7.2). Until then keys must not be enabled for a tenant with real patient data.
## Pass 7 outbound webhooks (PHI-EGRESS RISK; NOT validated)
- Webhook bodies carry identifiers and event metadata only (D115); the outbox payload is never forwarded. Before `api.webhooks` is enabled for a real tenant, a privacy/security reviewer must confirm that event type names themselves (for example `public_health.alert.published`, `specialties.hiv_program.enrolled`) do not disclose sensitive health facts to a partner, and which event types a partner may subscribe to under its consent and data-processing agreement (no per-partner allow-list exists yet).
- SSRF defence (URL policy re-checked before every send) still needs network-level egress restriction in production (D115).

## Pass 6D role catalogue (ACCESS-CONTROL RISK; no clinical rule)
- Placeholders needing owner sign-off: the escalation rule of D142 (hold the role or every permission it carries; admin only); `clinician` mapping to `senior_doctor` (nurse variant needs a claim); `research_officer`/`fhir_partner` have no matrix role. The `cashier`, `triage_nurse` and `pharmacist` roles carry few or no permissions in the TypeScript, so a module switched to real permissions would change who may act (docs/ROLE_MIGRATION_PLAN.md). Until the owner decides, modules keep the placeholder roles through the compatibility adapter.

## Pass 6H patient MPI duplicate detection and merge requests (PATIENT-SAFETY RISK: a wrong merge mixes two people's records)
- The matching rule is exactly the TypeScript test in importMpiPatientToLocal (equal national health id, or equal phone). A shared phone (family, clinic phone) is a weak identifier, so candidates are suggestions for human review only. Owner decision: matching fields and thresholds (add name + birth date? normalise phone formats and national id case/whitespace? fuzzy matching?). Nothing is invented; today all matching is exact string equality.
- Owner decision: survivorship rules for a merge (which demographics, allergies and chronic conditions win; union of allergies; which clinic number and registration date survive).
- Owner decision: what happens to the merged-away record's encounters, prescriptions, lab/imaging orders, admissions, invoices, payments, insurance policies and messages (re-pointed, linked, or left); how financial totals and audit trails stay intact; whether the old clinic number stays resolvable (alias).
- Owner decision: who may execute a merge (role), whether a second approver is required, whether a merge can be undone (unmerge) and for how long, and the retention of the merge request records.
- Owner decision: the role mapping (admin|clinician request, admin decides) is a placeholder; one request per pair means a rejected pair cannot be re-requested without a new rule.
- Merge execution is deliberately not implemented; approved requests are only a recorded decision.
## Control plane (module 85; PLATFORM-OPERATIONS + BILLING RISK; no clinical rule)
- `platform_admin` is a NEW PLACEHOLDER role. Owner must decide who holds it, how it is issued in the identity provider (it must never be a tenant-issued claim), MFA policy, and whether it replaces or sits beside `saas_admin` (the platform audit chain is still readable by `saas_admin`; control-plane writes append to it through an internal context).
- NO plan price is shipped: `platform.cp_plans.monthly_fee_xaf` is NULL until the owner sets it (PUT `/plans/{id}/price`). The TypeScript UI had hard-coded fees (950k/550k/450k/250k/0 XAF) and a silent 250000 fallback; they were deliberately not copied. Billing cycle (monthly/annual), proration, tax, invoicing and payment collection (MTN MoMo / Orange Money) are undecided and not implemented.
- Metrics: like TypeScript, the monthly-fee total (MRR) sums every non-deprovisioned tenant regardless of status (suspended, pending, trial, past_due count). Owner to decide the real definition of recurring revenue.
- Impersonation limits are placeholders: reason >= 10 chars, default 30 min, max 120 min (database ceiling 8 h), roles granted while impersonating = `admin` (`opes.control-plane.impersonation.*`). The grant is NOT yet honoured by the request filter (no tenant-side "act as" path exists); owner must decide scope (read-only vs full admin), whether tenant admins are notified or must consent, and break-glass rules before it is wired. Reason text is stored and shown in both audit chains: it must not contain patient data.
- Provisioning creates the tenant, first facility and registry profile only. Creating the facility administrator's identity (Keycloak), encryption keys, schema seeding and data residency are outside this module; no password is accepted or stored.
- Deprovisioning is a final soft status (data retention, export and legal-hold rules for a departed tenant are owner decisions); `deprovisioned` tenants are excluded from metrics and cannot be impersonated.
- (7A, D156) Offline RemoteConsult "commit to encounter" writes fabricated vitals and a fixed follow-up date into the patient record. API mode refuses it; owner/clinical review should decide whether to fix or remove the offline action.
- (7A, D159) DoctorConsultation offline auto-billing uses hard-coded prices (consultation 2500 XAF, 1000 XAF per lab/prescription line) and coverage 90/80/70% by tier. Not ported; needs an owner-approved tariff source.
## Pass 6C research de-identified export jobs (CLINICAL / PRIVACY RISK; release disabled)
- RELEASE IS DISABLED (owner decision): the job only records a payload artefact and its checksum. Before any release step exists the owner must decide recipients, transport, signing and key custody, who approves each release and whether the IRB protocol is checked against a register (today it is a required free-text field). The disabled port is `ExportJobs.ReleasePort` / `DisabledExportRelease` (D139).
- The zero-PHI attestation is a residual scan (e-mail, phone, national-id and exact-date patterns plus the source patients' own identifiers), NOT a proof of Safe Harbor compliance. A privacy officer must review the standard detectors (they are the TypeScript ones: Cameroon phone and ID formats, French/English titles, a fixed list of location words) and decide whether the scan needs more identifier classes before real data is exported (D136).
- Free-text allergies and chronic conditions are scrubbed with the standard detectors; names that are not the patient's own and not title-prefixed are not detected. A rare condition combination is not part of the k-anonymity equivalence class (the TypeScript names region, age band, sex and diagnosis only). The owner must decide whether conditions/allergies must be coded or generalised before export.
- k-anonymity: minimum k = 5 (the TypeScript names its own gate "k >= 5"); records in a class that is still below k after generalisation are removed. Whether to suppress instead, or to use a different k per category, is an owner decision.
- Consent: more than one facility needs an ACTIVE (signed) licensing agreement per facility; a single-facility export by someone allowed to see that facility needs none (as in `ResearchExportPolicy`). Whether single-facility exports to external parties also need consent, and whether a withdrawn consent (no revoke route exists, D46) must invalidate earlier artefacts, are owner decisions.
- Licensing accrual from an export is NOT wired (TypeScript accrues per ingested pharmacy dispensation). If the owner wants compensation per exported record, the attested per-facility counts are stored on the artefact (D137).
- Roles are existing permissions (RESEARCH_DEID_EXPORT); a research-specific role set and an approver for large exports are owner decisions. The cohort is bounded at 50,000 patients per job (a placeholder limit).
- Not ported: encounters, triage vitals, pharmacy dispensations, the other four categories, CSV/SQL/JSONL/FHIR formats, the privacy audit and schema validation. The React research screens still use the TypeScript engine.
- (7D, D226) Offline mobile quick triage fabricates clinical values (pain score from temperature, respiratory rate 18, weight 65 kg, 'Headache' symptom, 2-day duration). Kept unchanged offline (flag OFF = old behaviour); clinical owner should decide whether to fix the offline path.
## Pass 6A/6E sync: owner decisions (NOT decided by the agents)
- Invoice line prices: offline invoices (D123) still take the unit price typed by the user, as REST does. Whether prices must come from the tariff list (`revenue_cycle` tariff prices, D105) and whether an off-list price is rejected or flagged is an owner/finance decision.
- Conflict policy for financial and stock records: `invoice`, `payment` and `stock_receipt` currently send EVERY version mismatch, including a plain re-send, to the human review queue (D124). An owner must choose per-entity rules (who reviews, what may be auto-resolved, retention of queue items).
- Rollout: since D160 the lab, radiology, nursing-note and booking sync handlers reject changes when the module flag is OFF; confirm each tenant's flags before deploying.
## Pass 6E importers: owner / clinical review (NOT validated)
- Specialties import (D161): `enrolled_at` is the import time, not clinical order; decide whether to derive it from HIV `enrollmentDate` (pregnancy has no date). Confirm an admin may bulk-import HIV data and that the run report (ids + field-name reasons, no values) is acceptable. No parity <= gravidity / plausible-EDD check exists (not in TypeScript); a clinician must decide whether one is wanted.
- Public-health alert import (D162): imported alerts are scoped to the run facility; decide whether legacy advisories (often national ministry notices) should be tenant-wide. `published_at` = publishedDate 00:00 UTC is derived.
- Tariff / journal import (D166-D167, accountant): legacy journal entries have no lines, so only the tariff-update amount rule can be recomputed; decide whether a stricter rule (e.g. allowed accounts per transaction type) is wanted. Account codes are not checked against a chart of accounts (none exists). Seed entry gl-004 is typed tariff_adjustment but describes bed-day billing and imports as-is. Legacy subsidizedPriceXaf is imported even where it differs from standard x (100 - co-pay)%; decide whether that is a warning. Legacy vouchers were numbered by list length with month/year hard-coded (D105), so real exports likely contain duplicate JRN numbers: every copy after the first is rejected and the accountant must decide how to re-enter them. Imported entries keep legacy dates that may fall in periods closed on paper (no period close exists yet).
- Form-submission import (D163): TypeScript wrote `SHA256-FRM-` + random hex as the "seal", so EVERY real legacy submission will fail the seal re-hash and be rejected. Loading them needs an owner policy (e.g. an "unverified legacy" status, which needs a schema change). Confirm storing the legacy submitter display name in `submitted_by_actor`, and that value validation stricter than TypeScript is wanted.
- Chat-message import (D164) contradicts the 5C decision that staff chat is ephemeral and not imported; owner to decide which stands (and update the other).
- (7D, D228) Offline intake wizard fills in a default diagnosis ('Uncomplicated clinical presentation') and exam note when left blank, and a fixed 2-day duration. Unchanged offline; API mode requires real values.

## 6I platform_admin role and tenant flag administration (D200-D204)
- Owner/security decision: how `platform_admin` is issued (separate realm/client, never a tenant-issued claim), whether it replaces or sits beside `saas_admin`, and its MFA policy (it is deliberately not treated as MFA-capable staff yet, so impersonation stays unreachable).
- Owner decision: two-person approval or change ticket for flag changes (only the platform audit row exists); module prerequisites are not checked when a flag is switched on.
- Safety guard added without an owner rule: the control-plane tenant cannot switch its own `api.platform_admin` off.
## Pass 6J importers: owner / security review (NOT validated)
- Remote-consult import (D211): completed consults without completedAt are accepted (neither TypeScript nor the domain requires it); blank clinicNumber is filled from the patient record; confirm both.
- Audit-trail import (D212, SECURITY): review the additive hash-format extension for legacy rows and the package-private `appendLegacy` path (the only path recording an actor other than the authenticated one). Legacy tenant entries are stamped with the import facility. Legacy roles are stored verbatim (not checked against AppRole). Platform-wide legacy history is rejected unless it names the importing facility and the caller holds saas_admin: decide whether it needs another home.
- Research import (D214-D216, privacy/finance): every legacy SIGNED licensing agreement fails the seal re-check (TypeScript wrote placeholder seals), so the owner needs a re-signing process; rebuilt ledger `balance_after_xaf` is a migration-time snapshot, not history, and cash payouts exist only as an agreement total; pending agreements keep the legacy balances TypeScript invented on creation (whole numbers imported as-is); imported pipeline salts are stored in clear like live ones: privacy must confirm bringing browser-held salts onto the server.

## 8A part 2, membership-enforced identity bridge (D237-D249): owner decisions, nothing below is decided
- **Which option** (A with custom claims, A membership-enforced, B token exchange, C Keycloak brokering) for the trial and as target: `docs/IDENTITY_BRIDGE_DECISION.md`. Until a staging proof with a synthetic account exists, no option has ever verified a real provider token (R8).
- **Placeholders, all configurable**: grantable login roles `admin`, `clinician` (`opes.security.identity.grantable-roles`); clock skew 60 s; JWKS cache 1 h / stale limit 24 h; exchange token 5 min; an admin cannot change its own login roles; a facility-scoped admin cannot touch a user with a wider scope. Confirm or change.
- **DECIDED by the owner 2026-11-14, suspended tenants** (D242 amended): a clinic whose subscription is `suspended` is not locked out; staff keep working and are warned (`identity/me` warning `tenant_suspended`); nothing is deleted. Still to build: a screen that shows the warning.
- **DECIDED by the owner 2026-11-14, suspended user with queued offline work** (D247 amended): the work IS synchronised (all of it), the user is warned, the account is kept. CLINICAL-RISK accepted with it: a suspended person can keep delivering records through sync until reactivated or until `opes.security.identity.suspended-user-offline-sync=refuse`; such records are attributed to that person but are not flagged for review. Still undecided: shared tablets, local data protection, maximum offline period (`docs/OFFLINE_AUTH_PROTOCOL.md` O-2..O-4).
- **Last administrator**: nothing prevents a tenant from ending with no active admin (an admin cannot suspend itself, but two admins can suspend each other). Recovery is owner SQL. Decide whether the server should refuse to suspend the last admin.
- **First administrator and `platform_admin`**: created by owner SQL (runbook 6b), outside the application audit trail. With membership-sourced roles `platform_admin` works only after the owner names the platform tenant; with Keycloak tokens it works as merged by 6I (D200) and the owner SHOULD name the platform tenant so that a clinic realm cannot hand the role out (D245).
- **What the `roles` custom claim carries** in claim mode (finding F1, D249): today it would publish catalogue role keys that the Firebase converter drops.
- **One identity, one tenant** (D232): a staff member working for two customer organisations needs two identities. Confirm.
- **Staff MFA** must be enforced in the identity provider; the backend only reads the signed second-factor marker.
- **Not built**: rate limiting of failed authentications (R9), device registry, a UI for membership and login-role management (typed client only), use of `GET /identity/me` facility ids by the registration and stock screens (I2 is enabled, not closed), patient-portal identities (I5), the Firebase Admin SDK claims publisher (D232; not needed in membership mode).

## 9I workflow automation (D370-D379): configurable placeholders and risks
- **CLINICAL-RISK (billing): bed-day night rule.** Not in the TypeScript (it billed days typed at discharge, minimum 1, at hard-coded 10000/25000 XAF). Placeholder: one charge per night slept, counted on calendar dates in the clinic time zone `opes.workflow.zone` (default UTC), the discharge day not charged, a same-day stay = 1 night. Confirm the clinic's midnight census / checkout-time rule and time zone (Cameroon: Africa/Douala) before go-live.
- **Bed price per ward category** comes from a catalogue item of kind `bed` whose code or name equals the ward category (`general`, `pediatric`, `maternity`, `surgical`, `icu`). The clinic must create these and the tariffs; until then bed-days are flagged unpriced. The TS nursing fee (3000 XAF/day) is not ported.
- **CLINICAL-RISK (billing): automatic charges use the standard price.** No co-pay, subsidy or letter-of-guarantee rule is applied (TS `cnpsCoPayPercentage`/`subsidizedPriceXaf` exist but nothing in the TS applies them automatically). Decide the payer rule.
- **Unpriced lines**: a performed service with no clinic tariff is billed at 0 and flagged `unpriced`; the cashier must price or remove it. Decide who may edit an invoice line (no line-edit API exists yet).
- **Imaging billing category**: the TS invoice categories have no `imaging`; imaging charges use `procedure`.
- **Dispense authority**: dispensing is allowed to `admin|clinician` (no pharmacist role yet); a partial dispense completes the item and bills only what was dispensed, the missing quantity becomes a stock shortfall for the pharmacist to settle.
- **Queue authorisation**: all desks read the same role set (`admin|clinician|saas_admin`); per-desk roles (triage nurse, pharmacist, lab technician, cashier) wait for the RBAC work.
- **Outbox lookback** `opes.workflow.outbox-lookback-seconds` (default 600) and job frequency are operational placeholders.

## 10E TB DOTS and emergency broadcast
- **Emergency checklists** (per code) are the TypeScript wording verbatim and unreviewed clinically/operationally (e.g. "Fire Department Dispatched (118)", "Blood Bank O-Negative Units Thawed").
- **Roles** (placeholders): TB enrol clinician, TB read admin|clinician; broadcast act admin|clinician, read +saas_admin; importers admin.
- **TB adherencePct** bound 0..100 is structural only; no adherence threshold or phase-transition rule exists in the TypeScript and none was added.
- **Broadcast delivery** is `queued` only (no push channel); a real dispatcher, escalation and acknowledgement deadlines are owner decisions.
- **Broadcast patientName** is free text copied from the TS (name + clinic number); consider storing only patientId.
## 11C operational registers (D600): configurable placeholders and risks (Q-B36..Q-B43)
- **Nothing is seeded**: every record type, its form fields, its flow subset and its quantity limits are clinic configuration. Until the clinic defines them the registers hold no data. The blueprint names forms but lists no fields (waste manifest, fire drill record, CME credit record, procedure logbook, rotation evaluation, ePCR, ambulance handover, mortuary pass): the clinic defines the fields or the owner supplies them.
- **CLINICAL-RISK: quantity limits (`minValue`/`maxValue`) per record type** (module 69 utility readings, e.g. medical gas, water, generator) are configurable and EMPTY by default: no reading is ever flagged until a responsible person sets the clinic's own limits. No limit is shipped.
- **Roles are placeholders**: catalogue = admin; create/edit/move = admin|clinician; read = admin|clinician|saas_admin. Decide per module who may do what (waste officer, mortuary attendant, porter, dispatcher, security guard, facility engineer, training officer, supervisor, resident). Mortuary and staff-learning records can name people: decide who may read them.
- **Closed records**: a record at the last state of a multi-state flow cannot be edited (placeholder governance choice, owner to confirm).
- **Co-signing (73) and release verification (65, 68)** are states and an audit trail only: no rule forces a different person to co-sign, and no identity-verification content is defined.
- **Subject references** (patient, staff, vehicle, visitor) are free text, not linked to the patient or staff directories; decide whether they must be.
- **Flow strictness**: moves go forward only; going back or reopening a record is not allowed. Decide if corrections need a reopen.
- **ICU/NICU flowsheet ranges (D420)**: SOFA, APACHE II, RASS, FiO2, PEEP and fluid balance are stored as given; the TypeScript defines no formula and no valid range, so none is enforced. Clinical owner to supply ranges (configurable placeholder, none today) and whether NICU-only fields (phototherapy, kangaroo care) are refused outside NICU.
- **Patient portal (D421-D423)**: which records a patient may read and when (results release after review), minors/guardians, who may link an account. Roles are placeholders (link = admin, reads = patient).

## Configurable blueprint registers, batch 11b (D550-D553; owner questions Q-B18 to Q-B36)
- **MODULES_C_ROLES placeholder**: records read admin|clinician|saas_admin, write admin|clinician, catalogue write admin (`ModulesCService`). Real per-module roles (dietitian, CSSD technician, housekeeping supervisor, forensic examiner, embryologist, charity officer, coder, call-centre nurse) wait for the RBAC work.
- **Form fields (MODULES_C_FORM_FIELDS)**: the blueprint lists form names only; `data` is an unvalidated JSON object (max 200 keys). Each clinic must define required fields per form before any field rule is added. Clinically sensitive forms need review first: 34 enteral/parenteral order sheet and MUST assessment, 36 semen analysis and embryo grading, 37 SCAT5 and opioid risk agreement, 38 compatibility checklist, 41 SAFE kit and chain of custody, 43 vaccine stock and fridge temperature log, 60 sterilisation cycle and spore test. No score, grade, range, dose, temperature limit or interval is computed or enforced.
- **Status flows (MODULES_C_FLOWS)**: only the states Part 16 names for 61, 62 and 63; every other form is a plain register (status `recorded`). Branching flows (49, 54, 36, 38, 39, 57) are not modelled until the owner states them.
- **Catalogues** (wards, kitchens, linen types, tray types, budget lines, funds, vaccines, sample types): empty, clinic-configured, nothing seeded.
- **MODULES_C_AUDIT_ACTIONS**: the closed audit vocabulary forces reuse of `SUBMIT_VERSIONED_FORM` and `ADD_TERMINOLOGY_CONCEPT`; a dedicated vocabulary migration is an owner/audit decision.
- **Legal-sensitive modules** (41 forensic, 36 gamete disposal consent, 38 transplant): retention, consent wording and access restriction (who may read a SAFE kit form) are owner/legal decisions; today any admin|clinician of the tenant and facility can read them.
- **Billing remainders (Pass 10A, D400-D406)**: the TypeScript defines NO rule for invoice void, refund, credit note, insurer/patient co-pay split, claim submission or denial handling. These need an owner/accountant specification before any code (who may void, effect on payments and journal, refund tender and cashier shift effect, which co-pay percentage applies, claim format). Not implemented, nothing invented.
- **Gateway placeholders (D402-D405)**: roles (`admin`/`saas_admin`/`system`), "inactive until a key reference exists", one gateway per provider+environment, snippet cap 500 chars and phone masking to the last 3 digits are safety placeholders, not TS rules. A real MTN MoMo / Orange Money adapter needs provider contracts, sandbox credentials and a secrets store (see BLOCKERS); the shipped ping adapter never contacts a provider.
- **Notification retry policy (10C, D443)**: `opes.notifications.retry.max-attempts` 5, `base-seconds` 60, `max-seconds` 3600 are placeholders (not in the TS, which never sent anything); the owner decides retry count/backoff per channel. No provider adapter ships (D441); opt-out, quiet hours, delivery receipts are not built.
- **Terminology import limits (10C, D444)**: `opes.terminology.import.max-rows` 100000 is a placeholder; the owner must supply licensed ICD-10/LOINC/ATC files and the MINSANTE category/French display policy for each import (never guessed).

## Register modules batch 11d (D650)
- **REGISTER_ROLES placeholder**: records read admin|clinician|saas_admin, write admin|clinician, catalogue write admin (`RegistersService`). Real per-module roles (records officer, social worker, school nurse, ...) wait for the RBAC work.
- **Form fields**: the blueprint lists form names only; `data` is an unvalidated JSON object (max 200 keys). Each clinic/owner must define required fields per form (Q-B answers) before any field rule is added.
- **Status flows**: only the states the blueprint's flow line names (79 chart tracer: requested, tracked_out, tracked_in). No retention periods, completeness thresholds or destruction rules are implemented (REGISTER_RETENTION_RULES: owner/legal input needed, module 79).
- **Catalogues** (master lists, wards, locations): empty; clinic-configured.
- **REGISTER_AUDIT_ACTIONS**: the tenant audit action list is closed (TypeScript AuditAction + DB CHECK), so register writes reuse `SUBMIT_VERSIONED_FORM` (records) and `ADD_TERMINOLOGY_CONCEPT` (catalogue); the entry details name the module, form and record id. Owner/audit decision: add dedicated actions in one coordinated vocabulary migration.
- **REGISTER_PART2 (D651)**: no read-receipt, review-date, safeguarding, sick-call triage or medical-clearance rules exist; each is a plain register until the owner supplies them (Q-B45, Q-B48, Q-B53, Q-B54).
- **ICU/NICU flowsheet ranges (D420)**: SOFA, APACHE II, RASS, FiO2, PEEP and fluid balance are stored as given; the TypeScript defines no formula and no valid range, so none is enforced. Clinical owner to supply ranges (configurable placeholder, none today) and whether NICU-only fields (phototherapy, kangaroo care) are refused outside NICU.
- **Patient portal (D421-D423)**: which records a patient may read and when (results release after review), minors/guardians, who may link an account. Roles are placeholders (link = admin, reads = patient).
- **REGISTER_PART3 (D652)**: no HAI case definitions, isolation rules, ROI fee schedule, redaction rules, causality scale or regulator format are implemented; all are owner/clinical inputs (Q-B44, Q-B46, Q-B51, Q-B55). Cross-module capture 'from any module' (99) is by free `subjectRef` only.

- **Billing remainders (Pass 10A, D400-D406)**: the TypeScript defines NO rule for invoice void, refund, credit note, insurer/patient co-pay split, claim submission or denial handling. These need an owner/accountant specification before any code (who may void, effect on payments and journal, refund tender and cashier shift effect, which co-pay percentage applies, claim format). Not implemented, nothing invented.
- **Gateway placeholders (D402-D405)**: roles (`admin`/`saas_admin`/`system`), "inactive until a key reference exists", one gateway per provider+environment, snippet cap 500 chars and phone masking to the last 3 digits are safety placeholders, not TS rules. A real MTN MoMo / Orange Money adapter needs provider contracts, sandbox credentials and a secrets store (see BLOCKERS); the shipped ping adapter never contacts a provider.
- **REGISTER_PART4 (D653)**: analytics_bi (82) holds definitions only; dashboard metrics, CQM definitions and predictive-model inputs/thresholds (ANALYTICS_FORMULAS placeholder) need owner/clinical definition (Q-B49).
- **Notification retry policy (10C, D443)**: `opes.notifications.retry.max-attempts` 5, `base-seconds` 60, `max-seconds` 3600 are placeholders (not in the TS, which never sent anything); the owner decides retry count/backoff per channel. No provider adapter ships (D441); opt-out, quiet hours, delivery receipts are not built.
- **Terminology import limits (10C, D444)**: `opes.terminology.import.max-rows` 100000 is a placeholder; the owner must supply licensed ICD-10/LOINC/ATC files and the MINSANTE category/French display policy for each import (never guessed).

## Register modules batch 11d (D650)
- **REGISTER_ROLES placeholder**: records read admin|clinician|saas_admin, write admin|clinician, catalogue write admin (`RegistersService`). Real per-module roles (records officer, social worker, school nurse, ...) wait for the RBAC work.
- **Form fields**: the blueprint lists form names only; `data` is an unvalidated JSON object (max 200 keys). Each clinic/owner must define required fields per form (Q-B answers) before any field rule is added.
- **Status flows**: only the states the blueprint's flow line names (79 chart tracer: requested, tracked_out, tracked_in). No retention periods, completeness thresholds or destruction rules are implemented (REGISTER_RETENTION_RULES: owner/legal input needed, module 79).
- **Catalogues** (master lists, wards, locations): empty; clinic-configured.
- **REGISTER_AUDIT_ACTIONS**: the tenant audit action list is closed (TypeScript AuditAction + DB CHECK), so register writes reuse `SUBMIT_VERSIONED_FORM` (records) and `ADD_TERMINOLOGY_CONCEPT` (catalogue); the entry details name the module, form and record id. Owner/audit decision: add dedicated actions in one coordinated vocabulary migration.
## 11a group A: modules 4, 6, 13, 15 (D500-D511): placeholders and owner questions
- **No form fields defined (modules 4, 13, 15)**: the blueprint lists form names only. Every form body is a free `answers` object checked for shape. The clinical content of each form (e.g. synoptic cancer report items, ECG interpretation fields, sedation record fields) must be supplied by the clinical owner, ideally as governance versioned forms.
- **Placeholder roles (D37)**: pathology and procedure records are written and signed by `clinician`; there is no pathologist, histotechnologist, cardiac physiologist or endoscopy nurse role. Who may sign a pathology / procedure report?
- **Signed means frozen**: a signed report cannot be edited; there is no addendum / amended-report flow (blueprint states none). Decide the amendment process.
- **Pathology archive stage** follows report_signed; no retention period or block/slide storage rule is defined.
- **Procedure device integration** ("data imported") is a manual stage move; no device interface or import format exists.
- **Endoscope reprocessing log** is recorded per facility without a patient; no reprocessing steps or validity rules are defined.
- **No chain audit** (D503): the TypeScript audit vocabulary has no action that fits these records.
- **Consent (module 4)**: the signature artefact (drawn signature image, thumbprint, OTP) is not captured: only the signatories' role and name plus the staff actor who recorded it. Which consents need a witness or a guardian (minors, incapacity) is NOT enforced: owner rule needed. Which orders/procedures REQUIRE a consent before they may proceed ("order or procedure needs consent") is not wired: owner list needed. Consent text versions (FR/EN templates) are not stored here, only the version label. API-key exposure of consents: decide.
- **Clinician inbox (module 6)**: (a) which events create inbox tasks (lab/imaging results, verbal orders, resident/student entries, handoffs) and for whom; (b) escalation: after how long, for which priority, to whom (placeholder: none; nothing sets `escalated`); (c) whether only the assigned clinician may sign; (d) whether co-signature of supervised roles (blueprint 7.x "student and intern actions held for co-signature") should block the original action until signed. All empty / not enforced until the owner decides.


## Pass 11a group C, specialty clinic modules 25-28 (D524-D535): nothing below is clinically validated
- **No form fields exist.** The blueprint names each form (2.14, 2.19, 2.22, 2.23) without fields; records store a free JSON `answers` object checked for shape only. The clinic/owner must supply the field list per form (then a typed schema can replace the free object without losing data).
- **No status workflow.** The Part 16 module flows (e.g. ENT "assessment -> audiogram or endoscopy -> diagnosis -> treatment or hearing-aid fitting -> follow-up") are not modelled as record states; confirm whether any form needs states (draft/signed, etc.).
- **Roles are placeholders** (record = clinician, read/report = admin|clinician); audiologist, optometrist, dentist, oncologist, oncology pharmacist and nurse roles wait for the RBAC work.
- **Revisions are allowed** (If-Match) with no sign-off/lock rule; decide whether a signed clinical form must become read-only.
- **Activity report** counts records per form and distinct patients only; no procedure/session definition was invented.
- 27 ENT: no audiogram thresholds, hearing-loss grading or tympanogram classification is implemented or seeded.
- 26 ophthalmology: no IOP alert threshold, visual-acuity notation/conversion, refraction transposition or cataract biometry (IOL power) formula is implemented or seeded; the eyeglass/contact-lens prescription is a recorded value set only (no validity period rule).
- 25 dental: no tooth-numbering system (FDI/Universal/Palmer) is imposed, no periodontal pocket-depth threshold or staging, no treatment-plan quote/price (would come from the clinic tariff catalogue), no lab work-order states or recall interval.
- **28 oncology (CLINICAL-RISK)**: NO chemotherapy regimen, drug, dose, cycle, BSA formula (Mosteller/DuBois etc.), dose rounding/banding, maximum-dose cap, CTCAE grading table, TNM edition/table or radiotherapy fractionation is implemented or seeded. The regimen catalogue (`specialties.oncology_regimen`) is EMPTY by default and holds clinic-written names/descriptions only; doses are recorded values. Owner/oncology-pharmacy questions: who may write the catalogue (placeholder `admin`); whether regimens need structured drug/dose lines with pharmacist double-check; cycle scheduling and pre-cycle check states; whether the spill checklist must be linked to an incident report.
## 11a group D: specialty clinic forms, modules 29-33 (D536-D541)
Nothing clinical is computed; every item below is an owner question, no placeholder value is shipped.
- **Form fields**: the blueprint lists form names only. Each form is stored as notes + a free `answers` object. Owner to supply the field lists (per form) before any typed field, validation or report beyond counts is added.
- **Scores not computed**: Epworth Sleepiness Scale, Insomnia Severity Index, NIHSS (module 31), FIM and ROM/strength grades (33), PHQ-9, GAD-7, MMSE (32). Totals, bands and alerts need the licensed instrument and owner-approved scoring.
- **Thresholds not applied**: INR target ranges and dosing (30), dialysis water quality limits, dry weight, machine settings, transplant compatibility criteria (29), suicide-risk levels and escalation (32).
- **Workflow states**: the blueprint 13 flows for modules 29 and 32 (session booked -> ... -> next session; intake -> ... -> discharge) state no record states; no status machine was built.
- **Confidentiality (32)**: segregated psychotherapy notes are clinician-only; decide whether author/treating-team only, and who may read involuntary admission records.
- **Scope**: swallowing/dysphagia evaluation left to module 34 (nutrition); confirm. Cardiology procedures/functional tests are module 15.
- **Roles**: placeholders (write clinician; read admin|clinician); specialist roles (physiotherapist, dialysis nurse, psychologist) wait for RBAC.
## 11a group B: blood bank (17), emergency department (20), theatre (22), neonatal/NICU (24) (D512-D523)
- **Form fields are not defined.** The blueprint names each form but lists no fields; every form is stored as a generic record with free JSON `answers` (shape-checked only). Owner/clinical lead must supply the field list per form; typed columns will then be added additively.
- **CLINICAL-RISK (blood bank): no compatibility logic.** ABO/Rh typing, cross-match compatibility, donor eligibility/deferral rules, unit expiry and cold-chain limits are NOT computed or validated. The cross-match slip stores the result recorded by qualified staff. Any future rule needs a clinic-configurable catalogue (none created, nothing seeded) and clinical sign-off.
- **Blood unit lifecycle** (registered -> screened -> collected -> tested -> stored -> requested -> cross-matched -> issued -> transfused -> reaction) is not a status yet (records only); confirm the states before it is built.
- **Neonatal scores** (APGAR, growth percentiles, developmental milestones) are recorded as entered, never calculated; percentile references (WHO/CDC) are not shipped.
- **Roles are placeholders (D37)**: clinical forms are written by `clinician`; the blood unit register by `admin|clinician`; no blood-bank technician, nurse or anaesthetist role exists yet.
- **Theatre case flow** is forward-only, one step at a time (booked -> pre_op -> safety_checklist -> operation -> pacu -> transferred ward|home). Cancellation, postponement, return to theatre and skipping steps (e.g. emergency surgery without a booking) are NOT supported; confirm the states.
- **Theatre charges**: consumables and fees are not posted (no tariff/catalogue item defined). Placeholder: none; the owner must define theatre catalogue items before automatic charging is wired to the 9I charge-posting port.
- **ED visit flow** is forward-only (arrival -> triage -> bay -> treatment -> disposition). Patients going straight to resuscitation, left-without-being-seen, re-triage and returning from a bay are NOT supported; confirm the states and allowed skips. Disposition codes are exactly 13.2 (discharge, admit, theatre, transfer, death).
- **ED acuity** is recorded in module 5 (no second triage scale). Sepsis screening, code blue and MCI tags store answers only: no sepsis criteria, no MCI category rule.
- **ED charges** ("treatment before payment, charges in the background") are not posted: no ED tariff/catalogue item exists.
- **11C PR 2 (D602)**: the visitor-exit check trusts the mortuary state `release_verified`/`handed_over` set by staff; no identity, relationship or authorisation check of the person collecting a body is built. Owner to define what "release verified" requires before any of 65/68 is switched on. No ambulance response-time target, dispatch rule or vehicle-selection rule exists; GPS positions are not stored.
- **13a desk roles (D760-D766), configurable placeholders for the owner**: which actions each desk role has (cashier cannot open/close shifts or create invoices; lab technician also updates specimen status but cannot order/cancel; nurses cannot record vitals through outpatient routes; only triage/lab/imaging may complete items by hand, the cashier queue closes on payment); the grantable set (`opes.security.identity.grantable-roles`, default admin, clinician + five desk roles); bed check-in limited to admin|clinician; the pricing price is typed in by the cashier (no tariff lookup) and audited as CREATE_INVOICE. Finance review needed for who may price lines.

- **D590 manual stock decrement**: the TypeScript adjuster has no reason code (expired / damaged / lost / count correction); none was invented. Owner to decide whether write-offs need one.

- **D592 FHIR bundle export (CLINICAL-RISK, kept verbatim from the TypeScript)**: (1) the INS fallback `CM-INS-2024-<clinic-number digits>` is a fabricated national identifier when the patient has none; (2) every encounter carries the fixed practitioner identifier `CM-ONMC-4821` (`FhirBundle.TS_PLACEHOLDER_PRACTITIONER_ID`), whoever the clinician was; (3) the visit period is always 08:30-09:15Z on the encounter date; (4) address defaults 'Health District' / 'Littoral' / postal code 'CM-237'; (5) birth date derived from the age (age x 365.25 days before now); (6) ICD-10 by keyword (palud/malaria B54, hyper I10, diab E11, otherwise R69). Owner to decide which to keep before any real exchange with MINSANTE/DHIS2.
- **D593 generated documents**: the TypeScript hard-deleted documents; they are now voided and retained. Owner/legal to set the retention period and who may void (placeholder roles admin|clinician).
- **Hard tenant delete (parity item d, owner/legal decision)**: the TypeScript `deleteTenantHospital` removed a tenant from the registry. Nothing was built: deactivating the tenant through its subscription status is the offboarding path. Whether, when and how a tenant's data may ever be erased (retention law, data export to the facility first, audit of the erasure) is an owner/legal decision.
- **D800 statutory payroll parameters (payroll expert, CLINICAL-RISK)**: `platform.statutory_parameter_set` seed `cm_payroll` effective 2000-01-01 carries the values ported UNCHANGED from the TypeScript "simplified" engine: pension ceiling 750,000; employee PVID 4.2 %; employer family allowance 7 %, PVID 4.2 %, work injury 1.75 %; IRPP 70 % abatement, 41,667 monthly allowance, threshold 62,000, brackets 0-166,667 at 10 %, to 250,000 at 15 % (base 16,667), to 416,667 at 25 % (base 29,167), above at 35 % (base 70,834); CAC 10 % of IRPP; credit foncier 1 %; RAV 750 / 1,950 (gross >= 100,000) / 4,550 (>= 300,000); TDL 750 / 1,500 (>= 300,000). Status `unconfirmed`. A payroll expert must confirm or replace them (add a new effective-dated set through the control plane; do not edit the seed) and the platform admin then records status `confirmed`.
- **D803 ledger account placeholder**: a tariff created by the price import without a ledger account gets code `UNMAPPED`. The accountant must map real accounts (the tariff list edit does it); the chart of accounts is the clinic's, none is invented.
- **D804 tax**: the clinic's default tax rate is stored but not applied to invoices; the owner decides rounding, exempt lines and who may waive tax.
- **D927 contact opt-out**: roles for recording and revoking an opt-out (admin|clinician) are a placeholder; the owner/legal reviewer decides who may record one on a patient's behalf, whether a patient-facing self-service opt-out is required, and any retention rules. Opt-out reasons are free text, no vocabulary invented.
- **Waiting on others (not built, no placeholder code yet)**: void/refund/credit note/deposits (module 51) wait on the owner's financial rules; claim submission and denials (52) wait on insurer contracts; MTN MoMo and Orange Money adapters (53) wait on provider contracts and secrets management; video and remote patient monitoring (47) wait on provider choice; malaria/NCD registers (42) and surveillance reports/case definitions (45) wait on clinical sign-off of their fields.

## W1 clinical gates, NEWS2 and dosing (D1000-D1013): placeholders that stay UNSET until a named person signs
- Every gate (`triage_scoring`, `decision_support_alerts`, `news2_scoring`, `dosing_suggestions`, `paediatric_auto_dose`) is OFF for every tenant. Turning one ON needs the clinical lead's signed review of the rule text, thresholds and recommendations, recorded as the sign-off reference and policy version.
- Decision-support recommendations (for example IV fluids, antibiotics, oxygen, bed rest) are the old app's wording, not validated advice; they stay behind `decision_support_alerts`.
- NEWS2 escalation: levels (low, red single parameter, medium, high), who is called and how fast are NOT defined; the clinical and nursing leads fill `news2_escalation_level`. SpO2 SCALE_2 thresholds are NOT supplied (422 until they are). Adult age limit 18 is the published adult definition; a clinic with another rule must say so.
- Dosing: the drug identifier to regimen map is empty. Each regimen's weight bands, doses, quantities and wording are the old app's numbers and need pharmacy sign-off; there is no maximum dose, allergy, interaction or renal check (`PrescribingGuard` reports NOT_CONFIGURED).
- Triage: a recorded 0 now meets the existing thresholds (D1006); the clinical lead must confirm that a 0 reading should be treated as a real (very abnormal) value and not as an entry error.
## G1 placeholders to be built (modules 2, 3, 7, 8, 9, 10, 19, 21, 23), none seeded
Each is a clinic-editable catalogue or setting that ships empty and shows UNSET: overbooking limit and visit types (2); wait-time targets (3); referral and counter-referral letter wording (7); order-set contents (8); controlled-substance policy, PDMP and 2FA rules (9); drug-drug, drug-allergy, drug-condition rules and critical-value thresholds (10); Braden, Morse and pain scoring tables (19); SOFA, APACHE II, sedation and delirium scores (21); partograph alert lines and ANC schedule (23).
## G4 platform, privacy and interoperability (modules 85-95; policy, owner/legal sign-off)
- **Cross-facility observatory (TS getOmniscientMasterRecords, module 85)**: reads patients of every tenant; not ported; owner/legal decide whether any cross-tenant read exists (default none).
- **Subscription payment records (85)**: amount is payer-entered; no prices bundled; owner confirms providers and status vocabulary.
- **Data subject access, erasure, retention (87)**: periods and approvers are legal; build empty and default-deny.
- **Break-glass access (87)**: who may invoke and review is policy.
- **HL7 v2, DICOM, FHIR ingest partners (86)**: allow-list, sharing agreements, consent basis are legal; default-deny.
- **White-label, marketplace, quota numbers (89)**: UNSET until the owner supplies them.
- **Terminology licences (90)**: no code system content bundled; licensing is the owner's.
- **Rule evaluator semantics (91)**: no rule executes until the owner supplies definitions.
- **Notification consent and quiet hours (92)**: send only with recorded consent; message text is clinic content.

## W1 prescription lifecycle (D1014-D1024): placeholders and open items
- **Controlled drugs: PLACEHOLDER ONLY.** No controlled-drug rule, register, double signature or witness exists. A clinic that stocks controlled drugs must not use this workflow for them until the clinical lead and pharmacist-in-charge specify it.
- **Licence number**: stored as typed by the prescriber, NOT checked against the professional register; the signature reference is a free-text pointer to the clinic's own signature record. Who counts as a licensed prescriber is the `clinician` login role today; the clinic must confirm that every `clinician` is entitled to prescribe.
- **Returns do not reverse billing**: a return restores stock and is audited, but the invoice line stays; the cashier must adjust the invoice by the clinic's own rule (a credit-note flow is not built).
- **Substitution and unit conversion**: the order names a stock item (lot) id; there is no substitution, no generic-for-brand rule and no dose-to-quantity calculation (quantities are entered by the prescriber).
- **FEFO and expiry**: dispensing still takes the lot named on the order and flags, but does not block, an expired lot (W2 scope).
- **Legacy mapping**: the old `dispensations` table is not mapped; imported orders carry no verifier and no licence and can never be dispensed again.
- `PrescribingGuard` still reports NOT_CONFIGURED: no maximum dose, weight, allergy, interaction or renal check exists on the order path.
## W4 trial-scope gates (D1100-D1101): open items, nothing decided here
- The route table gates the named APIs only. The generic `/api/v1/domain-a..n` blueprint controllers (other than `domain-h` telehealth) and the per-module `form-records` endpoints are not mapped to a gate; the owner must say which of them are "clinical forms" or other trial-off scope.
- `e_signature` currently guards only the research licensing-agreement signature. Clinician note/result signing is NOT blocked (it is clinical signing, not the e-signature product); owner to confirm that reading.
- The sign-off reference and policy version for each gate are supplied by the named signer at turn-on; none exists yet. The partner API key policy values (lifetime, rotation, rate) stay configuration; no key is activated.
## W4 money rules (D1110-D1117): open items for finance / owner
- A separate supervisor role does not exist: "supervisor" is the `admin` role. The owner must name the supervisor roles, and whether finance reconciliation needs its own role.
- Tariff matching for off-list detection is by tariff code, else by name; the owner must confirm how packages, bundles, insurance co-pay prices (`subsidizedPriceXaf`) and negotiated payer prices count as "on the list".
- Whether an approved refund must also reduce the open cashier shift's expected cash (`refundsDisbursedXaf`) and which payment methods may be refunded by which route (cash vs mobile money reversal).
- Refund approval does not limit by age of the payment, number per day or amount: any such limit is clinic configuration to be defined by finance (none invented).
- Which mobile-money provider names are accepted, and what counts as proof (screenshot, SMS id, receipt number): free text today.
- The reconciliation step does not import a merchant statement; it records that a person checked it. Statement import is future work.
## W4 sensitive-read audit (D1105-D1109): open items
- Which other record kinds count as sensitive (for example mental-health-type, substance use, sexual and reproductive health, forensic) and their category names: owner/clinical lead; none seeded. A kind row needs a matching recording call in that module's read path before it is audited.
- Who may read HIV data ("explicitly authorised care-team roles") is still the existing role gate (D38); the named care-team role list is an owner decision.
- Retention period for the sensitive-read log and who may export it: owner/legal.
- The offline client (browser app) may still hold an HIV entity in its local queue; removing it there is a frontend task (the server now refuses the push and never pulls it).
## W4/W5 platform billing standing (D1120-D1124): open items for the owner
- Grace days and the action after grace are NOT set for any tenant (UNCONFIGURED). Each signed contract must state them; the operator then configures them in the control plane.
- Billing frequency stays on the subscription (`billing_cycle`, required since D1075-D1079); only the grace and consequence are per-contract here.
- READ_ONLY currently lets care, patient registration, user administration and sync push through and blocks other writes (revenue cycle, workforce, research, analytics, governance, messaging, data master and similar). The owner and clinical lead must confirm that list (for example whether collecting patient payments or ordering stock may continue) and the wording of the banner shown to staff.
- Whether and how a suspended subscription (`status = suspended`) maps to read-only instead of the identity layer's blocked statuses: the identity default blocks only deprovisioned tenants; confirm that suspended must never lock out existing records.
- Overdue detection is manual (the operator records the date); linking it to the platform invoice due date is future work.

## W3 laboratory and radiology (Q-C11, Q-C12; D1050-D1061): placeholders, nothing is seeded
- **Reference intervals, units, methods, age/sex applicability and critical limits (D1054)**: per test and parameter, entered by the clinic through `POST /diagnostics/lab-test-references` after the laboratory lead approves them. UNSET until then. Needed from: laboratory lead and clinical lead.
- **Lab verifiers (D1052)**: the named people allowed to release results and sign corrections (`lab_verifier` signers). Empty. Whether the clinic can staff separate entry and release at each site (`requireSeparateVerifier`, default true) is the laboratory lead's decision.
- **Critical-result escalation policy (D1055)**: who is called, within what time, and by what means is the clinic's policy; the system only records who was called, how, when and the read-back. No time limit or recipient list is built in.
- **Site codes (D1056, D1060)**: one short code per facility (2 to 8 letters or digits), chosen by the clinic. UNSET until an admin sets it; lab and imaging orders are refused with `NOT_CONFIGURED` until then while the gates are ON.
- **Radiology signers (D1058)**: the radiologists and permitted responsible doctors (`radiologist`, `responsible_doctor` signers, with licence number). Empty. A dated re-read of an imported (legacy-import) study by an authorised clinician is a clinical decision of the radiology lead or doctor in charge.
- **Gates (D1050)**: `lab_release_workflow` and `radiology_signed_reports` stay OFF until the laboratory lead, clinical lead and radiology lead/doctor in charge have signed; turning one ON records the sign-off reference and policy version.
- **Legacy data (D1056, D1059)**: pre-W3 `ACC-YYYY-NNN` and `RAD-YYYY-NNN` identifiers stay as legacy; imported completed studies have an UNKNOWN completion time. Nobody should back-fill either from the order time.

## W3 inpatient (Q-C13; D1062-D1068): placeholders, nothing is seeded
- **Ward and bed census (D1063)**: the verified ward/room/bed register of each site (unique bed codes, ward type, bed count, capacity, gender policy) comes from the clinic. The system only snapshots and signs what the clinic entered; capacity 0 means NOT RECORDED. Needed from: nursing lead and clinical lead (they must sign; their names go in the sign-off reference).
- **Who may assign and transfer beds (D1062)**: built as clinician and `triage_nurse`; there is no ward-clerk login role. Whether a ward clerk role is needed is for the nursing lead.
- **Reservation rules (D1066)**: no maximum duration is built in (none invented). The nursing lead decides whether to cap it; today the clinic chooses the expiry for each reservation.
- **Discharge content (D1067)**: the eight sections are mandatory; the wording of "condition at discharge" and any coded values are the clinical lead's. Nothing is pre-filled.
- **Ward rounds and NEWS2** stay manual until the clinical and nursing leads validate them (W1 gate `news2_scoring` is separate).
- **Gate (D1050)**: `inpatient_bed_controls` stays OFF until the nursing lead and clinical lead have signed and the census is signed.

## W3 consultation records (Q-C14; D1069-D1074): placeholders, nothing is seeded
- **Who is an "authorised treating clinician" (D1070)**: approximated by a clinician login with access to the note's facility. A care-team or encounter-assignment list is not built; the clinical lead decides whether addenda must be limited to the recording doctor or an assigned team.
- **Doctor versus nurse (D1071, D1072)**: the doctor rule uses the record's `clinicianRole` and the `nurse` / `doctor` login roles; the clinical and nursing leads confirm which staff are qualified nurses for triage and nursing follow-ups. There is no ward-clerk role.
- **Sensitive categories (D1073)**: every encounter is logged today. The list of highly sensitive categories (HIV, pregnancy, mental-health type) and who may read them is W4 configuration data and a privacy officer decision.
- **Retention of the access log**: how long it is kept is the privacy officer's decision; nothing deletes it.
- **Gate (D1050)**: `consultation_record_controls` stays OFF until the clinical lead has signed.
## G3 module 76 incident, risk and quality (D1420-D1424): placeholders
- Severity scale, which levels need an RCA, who may report/triage (roles are placeholders: any desk reports, admin manages), RCA method, CAPA deadlines and reminders, accreditation checklists (JCI, ISO), peer review, M&M review: all clinic content, none bundled. Accreditation checklists, peer review and M&M forms are NOT built.

## Module 89 placeholders (platform/clinic-entered; NOT set by engineering)
- Per-plan quota numbers (seats, API calls, storage): UNSET, to be entered by platform admin.
- Billing amounts, currency, tax and invoicing cadence per plan: UNSET, to be entered by platform finance.
- Partner registry, plugin catalogue and white-label settings: no seed data; entered per tenant/platform.
- Module 87 retention periods: clinic-entered per record class; no defaults invented. Legal minimums need clinical/legal review.

## G1 modules 8, 9, 10 (D1330-D1344): placeholders and open items
- Order-set contents, CDS rules (interaction pairs, allergy and condition rules, critical-value bounds, preventive reminders) are clinic-authored; the platform ships none. The `severity` label is a display choice, not a clinical grading.
- Verbal-order co-signature window and refill expiry are UNSET until the clinic sets them.
- Controlled-substance policy, PDMP checks, 2FA for controlled prescribing, eRx to retail/mail-order pharmacies: not built.
- Medication reconciliation has no drug-matching or allergy cross-check.
- **D1362 modules 19/21/23**: roles (read admin|clinician, write clinician) are placeholders. Clinical lead must define the fields of each form and any scoring (Braden, Morse, GCS, pain, VTE, SOFA, APACHE II, RASS, CAM-ICU, partograph alert lines, ANC schedule, PMTCT rules) as versioned configuration before any is computed. A typed eMAR administration record (given/held/refused) is not built yet.
- Module 6 inbox task-creation rules (api.clinician_inbox): roles are placeholders (admin configures; admin|clinician trigger). No rule ships; which event types create tasks is clinic configuration. Gate chores (authz matrix regen, flag-off sweep) run by the coordinator.
- Module 29 CKD classification calculator (api.nephrology): placeholder roles admin|clinician; KDIGO boundaries need verification against the published tables (docs/CERTIFICATION_REGISTER.md KDIGO-CKD-STAGING).
- **D5300-D5302 modules 24 and 28**: roles are placeholders; the clinic must import the WHO LMS tables, EPI schedule, TNM grouping tables and CTCAE catalogue with their sources, and a verifier must sign every `pending` row of `docs/CERTIFICATION_REGISTER.md` (PAED-001..007, ONC-001..006) before clinical use.

## Module 32 Behavioural health and psychiatry (D5320): verification required
- Every rule in `BehaviouralHealthInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. Confidential module: platform staff never read.

## Module 33 Rehabilitation and physiotherapy (D5330): verification required
- Every rule in `RehabilitationInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 34 Clinical nutrition and dietetics (D5340): verification required
- Every rule in `ClinicalNutritionInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 35 Dermatology and wound care (D5350): verification required
- Every rule in `DermatologyWoundCareInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician/triage_nurse) are placeholders. 

## Module 36 Fertility, IVF and reproductive health (D5360): verification required
- Every rule in `FertilityIvfInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 37 Sports medicine, pain and integrative care (D5370): verification required
- Every rule in `SportsPainIntegrativeInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 38 Transplant management (D5380): verification required
- Every rule in `TransplantManagementInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 39 Home health and palliative care (D5390): verification required
- Every rule in `HomeHealthPalliativeInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician/triage_nurse) are placeholders. 

## Module 40 Occupational health (D5400): verification required
- Every rule in `OccupationalHealthInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 41 Forensic and medico-legal medicine (D5410): verification required
- Every rule in `ForensicMedicoLegalInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician) are placeholders. 

## Module 44 Community health worker mobile (D5440): verification required
- Every rule in `ChwMobileInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician/triage_nurse) are placeholders. 

## Module 49 Contact centre and tele-triage (D5490): verification required
- Every rule in `ContactCentreInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write clinician/triage_nurse) are placeholders. 

## Module 54 Clinical coding and CDI (D5540): verification required
- Every rule in `ClinicalCodingCdiInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write admin/clinician) are placeholders. Format and chapter checks only: no code-to-diagnosis mapping is performed (the licensed ICD-10 tabular list is not bundled).

## Module 56 Budgeting, treasury and fixed assets (D5560): verification required
- Every rule in `BudgetingTreasuryAssetsInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write admin) are placeholders. Rates, lives and amounts are inputs; the module ships none.

## Module 57 Charity, donor and grant management (D5570): verification required
- Every rule in `CharityDonorGrantsInstruments` was written from the published standard without the printed text: verify thresholds and citations (docs/CERTIFICATION_REGISTER.md). Roles (write admin) are placeholders. Tolerances and fund names are inputs; the module ships none.
## Specialty pack, modules 13, 15, 25, 26, 27, 30, 31 (D5500): verification required
- Every rule in `SpecialtyRules` and `CapChecklist` was written from memory of the published standard: verify thresholds, bands and citations (docs/CERTIFICATION_REGISTER.md). Specifically confirm: ATS/ERS 2019 repeatability (0.150 L / 0.100 L) and the 2022 severity z-score cut-points; ICD-11 vision impairment categories and the qualitative logMAR equivalents; WHO 2021 hearing grades; ESC 2020 CHA2DS2-VASc recommendation thresholds; HEART score risk-factor and troponin points; NIHSS item bounds and bands.
- Clinic decisions needed before a flag is switched on: ECG reference ranges and QT correction formula, spirometry fixed-ratio cut-off, periodontal alert depth and bleeding percentage, IOP limits, air-bone gap criterion; the CAP protocols the clinic is licensed to import. Roles are placeholders.
- Not modelled (documented in rule details): NIHSS untestable items, GCS untestable components, percent-predicted spirometry (reference equation values are inputs), periodontal staging/grading at patient level.
- **D5400/D5401 operations pack (modules 60-69, 72, 73, 75)**: every rule in docs/CERTIFICATION_REGISTER.md (operations pack rows) is `pending`; a named authority (CSSD lead, infection-prevention lead, waste officer, mortuary supervisor, facilities and education leads) must verify each rule against the licensed text and set the clinic parameters (hold temperatures, culture thresholds, escort numbers, colour scheme, visiting hours, validity months, duty-hour limits) before the module flag is switched on. Roles (read admin|clinician|saas_admin, write/review admin|clinician, parameters admin) are placeholders.

## Category export job engine (flag api.export_jobs, default OFF; V60240-V60241) - OWNER DECISION NEEDED
- This engine adds a DOWNLOAD of de-identified payloads (requester only, authenticated, short-lived HMAC reference signed with EXPORT_HMAC_MASTER_SECRET; refused while that secret is unset or the shipped placeholder). This departs from the Pass 6C decision above (D139: release disabled). The patient-cohort `deid-exports` jobs and `ExportJobs.ReleasePort` are unchanged. Turning `api.export_jobs` on for a tenant is the owner's release decision for that tenant.
- k-anonymity and small-cell thresholds are clinic configuration with NO default (`PUT /api/v1/research-ctms/export-jobs/privacy-config`); exports refuse with 409 PRIVACY_CONFIG_UNSET until set. Values must be chosen by the clinic's privacy officer / IRB.
- Only `clinical_medicine_research` + `patients_cohort` has a Java source (subject pseudonym, 5-year age band, gender, region). AI-training, clinical-encounter, health-economics datasets are refused (409 SOURCE_NOT_MODELLED); drug-betterment and epidemiology are refused (409 PRODUCER_NOT_WIRED) until the pharmacy-export producers are registered in `ExportJobEngineConfig.categoryDatasets`.
- Identified (raw PHI) export with step-up MFA from server.ts is NOT ported.
