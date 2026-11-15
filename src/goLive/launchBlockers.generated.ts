/* AUTO-GENERATED from docs/LAUNCH_BLOCKERS.md by scripts/generate-launch-blockers.ts. Do not edit by hand. */
import type { LaunchBlocker } from './launchBlockersParser';

export const LAUNCH_BLOCKERS_SOURCE_HASH = 'cff7696f';
export const LAUNCH_BLOCKERS: LaunchBlocker[] = [
  {
    "key": "I1",
    "section": "A. Identity bridge",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner + security lead",
    "why": "The SPA sends a Firebase ID token; the Java resource server only validates Keycloak tokens. No flag can be ON for a real tenant until staff can obtain a Keycloak token in the SPA",
    "decision": "Choose: Keycloak login in the SPA, or token exchange. Then a dev/staging proof"
  },
  {
    "key": "I2",
    "section": "A. Identity bridge",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner",
    "why": "The SPA has no mapping from its facility to server facility ids; registration sends facilityId: null, and a user restricted to facilities is refused. Stock add needs a typed Facility ID",
    "decision": "Approve facility ids per clinic (runbook section 6) and a facility selector (or fixed single facility per clinic account)"
  },
  {
    "key": "I3",
    "section": "A. Identity bridge",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Clinical + finance + operations leads",
    "why": "Every module uses placeholder role sets (admin/clinician). cashier, pharmacist, triage_nurse, lab, HR roles have no/zero permissions; nothing is switched to the catalogue",
    "decision": "Accept the interim mapping for the trial in writing (admin + clinician only; who is given which), or define the permissions for cashier/billing, pharmacist, nurse, lab scientist, HR officer"
  },
  {
    "key": "I4",
    "section": "A. Identity bridge",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Security lead",
    "why": "Rule for who may grant roles (admin only, escalation check) is a placeholder; custom roles not built; research_officer / fhir_partner have no matrix role",
    "decision": "Confirm or relax D142"
  },
  {
    "key": "I6",
    "section": "A. Identity bridge",
    "priority": "W (LC if the control plane is to be used instead of owner SQL)",
    "level": "W",
    "flags": [],
    "owner": "Platform owner + security lead",
    "why": "The control plane (V1070) requires the placeholder role platform_admin. PARTLY DONE (D200): it is now in KeycloakJwtConverter.KNOWN_ROLES (maps to that role only, no MFA flag), but it is not in the realm export so no real token carries it yet; whether it replaces or sits beside saas_admin, its MFA policy and that it must never be a tenant-issued claim are undecided",
    "decision": "Decide issuance of platform_admin (separate realm/client, never a tenant claim) and its MFA policy; the converter part is done. For the trial keep owner-SQL provisioning"
  },
  {
    "key": "I5",
    "section": "A. Identity bridge",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner",
    "why": "Patient portal accounts/OTP and consent policy undecided; portal screens not switched",
    "decision": "Defer: portal stays on the legacy path during the trial"
  },
  {
    "key": "C1",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.outpatient_clinical",
    "level": "LC-if",
    "flags": [
      "outpatient_clinical"
    ],
    "owner": "Clinical lead",
    "why": "Triage score (BR-001), decision support (BR-002), NEWS2 (BR-003: lacks the \"any single parameter = 3\" escalation) run on unvalidated thresholds; quirks preserved (value 0 = not recorded, English-text emergency override, triage ignores age)",
    "decision": "Written sign-off, or a list of changes (changes must update TS rules, golden vectors and Java together). Decide whether historical acuity is re-scored (D56)"
  },
  {
    "key": "C2",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.outpatient_clinical / orders_medication",
    "level": "LC-if",
    "flags": [
      "outpatient_clinical"
    ],
    "owner": "Pharmacist + clinical lead",
    "why": "Dosing regimens (BR-008), pediatric dose arithmetic (BR-009, no limits) unvalidated; NO allergy, interaction, duplicate-therapy, renal or max-dose check exists; PrescribingGuard is a non-wired fail-open placeholder; free-text drug matching can pick the wrong regimen",
    "decision": "Sign off regimens and quantities; decide the interim safe-use rule for the trial (e.g. clinician responsibility, guard not wired) and specify the guard rules (new clinical rule: owner supplies the limits)"
  },
  {
    "key": "C3",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.orders_medication",
    "level": "LC-if",
    "flags": [
      "orders_medication"
    ],
    "owner": "Pharmacist",
    "why": "FEFO is display-only; expired-lot dispensing is flagged but never blocked; shortfall resolver is any admin/clinician; imported stock from stale browser state",
    "decision": "Choose FEFO policy (display/warn/enforce), name the shortfall resolver role, perform and sign a physical stock count before dispensing against imported lots (D57)"
  },
  {
    "key": "C4",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.diagnostics",
    "level": "LC-if",
    "flags": [
      "diagnostics"
    ],
    "owner": "Laboratory lead",
    "why": "Who orders/records/verifies is not modelled (no lab technician role, no separate verifier); results final (no amendment); reference ranges are free text; imports reject orders completed without results/verifier",
    "decision": "Define verifier step and amendment rule; review every import rejection (D70); radiology completed-study placeholder time (D71)"
  },
  {
    "key": "C5",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.diagnostics",
    "level": "LC-if",
    "flags": [
      "diagnostics"
    ],
    "owner": "Clinical lead",
    "why": "Critical results emit an event only: no recipient or escalation exists, the screen only displays",
    "decision": "Decide who is called and how fast; build or accept a manual procedure for the trial"
  },
  {
    "key": "C6",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if api.inpatient_acute",
    "level": "LC-if",
    "flags": [
      "inpatient_acute"
    ],
    "owner": "Nursing lead",
    "why": "No nurse/ward-clerk role; double occupancy of a bed was allowed in TS (now a design question); no transfers, reservations, capacity rules, discharge summary content; NEWS2 not wired to rounds; bed data imported from browser state",
    "decision": "Ward-by-ward census before go-live (D73); decide admit/discharge roles and double-admission rule"
  },
  {
    "key": "C7",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Clinical lead + each clinic lead",
    "why": "Imported records carry actor legacy-import and placeholder times (encounter at 00:00 UTC); removed waiting visits cannot be restored; clinical records must keep provenance",
    "decision": "Accept the import provenance for audit in writing; decide how rejected vitals/visits are handled"
  },
  {
    "key": "C8",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "LC-if offline sync (opes.sync.enabled)",
    "level": "LC-if",
    "flags": [],
    "owner": "Clinical + finance owner",
    "why": "Sync conflict policy is reject-on-mismatch; entities never auto-merged (allergies, results, medication, billing amounts suggested); lab/radiology/nursing sync is create-only (results need online); a clinic with long offline periods",
    "decision": "Confirm per-entity conflict rule and review-queue owner; accept create-only for lab/nursing at offline sites"
  },
  {
    "key": "C9",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Clinical lead",
    "why": "Specialties (pregnancy/HIV): only enrolment exists; no schedules, risk scoring, regimen catalogue; HIV confidentiality rules (see P3)",
    "decision": "Keep api.specialties OFF; specify later"
  },
  {
    "key": "C10",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Clinical/operations leads",
    "why": "Staff shifts rules, remote-consult routing/SLA, standalone prescriptions (9 decisions), encounter amendment/addenda, which role records triage/encounters",
    "decision": "Defer; shifts and prescriptions stay on the legacy path/refused"
  },
  {
    "key": "C11",
    "section": "B. Clinical sign-off (identical behaviour to the TypeScript is proven; clinical validity is NOT)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Clinical owner",
    "why": "Governance forms/terminology/workflow rules are unreviewed seed data; rules are not executed",
    "decision": "Approve each form before use; defer rules"
  },
  {
    "key": "F1",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.revenue_cycle",
    "level": "LC-if",
    "flags": [
      "revenue_cycle"
    ],
    "owner": "Finance owner",
    "why": "Payment rules: overpayment (now rejected: refund/credit workflow not invented), negative payments, void/refund/credit note, payment for unknown invoice, discount authority",
    "decision": "State the rule for each, or confirm the server behaviour"
  },
  {
    "key": "F2",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.revenue_cycle",
    "level": "LC-if",
    "flags": [
      "revenue_cycle"
    ],
    "owner": "Finance owner / accountant",
    "why": "Price source (client still supplies unit prices), tariff change journal posting direction (kept from TS), subsidised vs CNPS co-pay independence, which price applies to an invoice line, journal numbering vs OHADA/SYSCOHADA; client-side co-pay discount still computed in the SPA",
    "decision": "Approve tariffs per clinic and the posting rule; move/confirm co-pay calculation (D97)"
  },
  {
    "key": "F3",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.revenue_cycle",
    "level": "LC-if",
    "flags": [
      "revenue_cycle"
    ],
    "owner": "Finance owner",
    "why": "Cashier/billing role undefined (admin-only), cashier shift supervisor/variance rules, PEC (letter of guarantee) validity, ceilings, co-pay, insurance payment consuming a PEC",
    "decision": "Define cashier permissions and variance tolerance; confirm PEC rules or keep PEC manual"
  },
  {
    "key": "F4",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.revenue_cycle",
    "level": "LC-if",
    "flags": [
      "revenue_cycle"
    ],
    "owner": "Finance owner",
    "why": "VAT/exemptions, invoice numbering format and year rollover (start numbers are placeholders), policy expiry affecting payer split",
    "decision": "Confirm numbering per clinic and tax handling"
  },
  {
    "key": "F5",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.workforce payroll (else W)",
    "level": "LC-if",
    "flags": [
      "workforce"
    ],
    "owner": "Payroll/tax specialist + HR",
    "why": "Cameroon payroll rates are hard-coded and labelled \"simplified\" in TS; exact parity is not statutory correctness (CNPS ceiling and rates, abatement, IRPP brackets); approval lifecycle, CNPS matricule source, DIPE",
    "decision": "Written validation of every figure; until then keep payroll OFF (or the whole api.workforce flag)"
  },
  {
    "key": "F6",
    "section": "C. Finance / payroll sign-off",
    "priority": "LC-if api.revenue_cycle",
    "level": "LC-if",
    "flags": [
      "revenue_cycle"
    ],
    "owner": "Finance owner",
    "why": "Imported invoices with inconsistent totals are rejected; payment/balance differences are only warnings; closed payroll periods/approved slips are not imported",
    "decision": "Review every rejection and warning before relying on imported balances (D58, D76)"
  },
  {
    "key": "F7",
    "section": "C. Finance / payroll sign-off",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Finance + legal",
    "why": "Research data licensing compensation values, cash payout instruction only (no gateway), separation of duties, withholding",
    "decision": "Defer: api.research_ctms OFF"
  },
  {
    "key": "F8",
    "section": "C. Finance / payroll sign-off",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Finance + product",
    "why": "Payment gateways (MTN MoMo, Orange Money), insurer claims, treasury not built (the TS ping is random and fabricated)",
    "decision": "Defer; payments stay manual"
  },
  {
    "key": "P1",
    "section": "D. Privacy / consent",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Privacy officer + legal",
    "why": "No consent/e-signature module (checklist 4); legal basis and patient notice for processing real data under Cameroon law are undefined",
    "decision": "Name the interim consent process (paper form held by the clinic) and the legal text"
  },
  {
    "key": "P2",
    "section": "D. Privacy / consent",
    "priority": "LC-if api.patient_engagement (else W)",
    "level": "LC-if",
    "flags": [
      "patient_engagement"
    ],
    "owner": "Clinician/communications owner + privacy officer",
    "why": "34 seeded bilingual templates are unreviewed medical communications; no SMS/WhatsApp/email consent or opt-out, quiet hours, retention of content (contains names); no delivery provider; imported SMS rows are queued with legacy-import and must be excluded from any gateway",
    "decision": "Keep OFF for the trial, or verify wording and define consent"
  },
  {
    "key": "P3",
    "section": "D. Privacy / consent",
    "priority": "LC-if api.specialties (else W)",
    "level": "LC-if",
    "flags": [
      "specialties"
    ],
    "owner": "Privacy officer + clinical lead",
    "why": "HIV data confidentiality: who may read (currently admin/clinician), audit of access, segregation; synced HIV enrolments are readable by any device pulling the stream (D77)",
    "decision": "Decide readers and device policy before enabling"
  },
  {
    "key": "P4",
    "section": "D. Privacy / consent",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Privacy officer + compliance",
    "why": "Retention/legal hold for the append-only audit trail (nothing can ever be purged), personnel data (licence numbers, phones, salaries), message content, archived patients; access logging for personnel files",
    "decision": "State retention periods and who may read the audit trail (placeholder: admin)"
  },
  {
    "key": "P5",
    "section": "D. Privacy / consent",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Privacy officer + legal",
    "why": "Partner/API access to patient data: consent model, per-call consent check and immutable partner audit not implemented; which webhook event types may disclose health facts; webhook retention",
    "decision": "Keep api.keys, api.webhooks OFF; no partner receives production access"
  },
  {
    "key": "P6",
    "section": "D. Privacy / consent",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Privacy + research lead",
    "why": "De-identification policy, cross-tenant research read model, TS presets hard-code salts, zeroPhiAttested is not proof",
    "decision": "Keep research/analytics OFF"
  },
  {
    "key": "P7",
    "section": "D. Privacy / consent",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Privacy officer",
    "why": "Duplicate patient detection/merge never existed; no matching rules (never invented)",
    "decision": "Defer; manual duplicate check at registration"
  },
  {
    "key": "S1",
    "section": "E. Security hardening",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Security lead",
    "why": "Default security mode is permit-all; keycloak mode must be set in every non-demo environment",
    "decision": "Done by config/application-prod.yml + scripts/preflight-check.sh (D172, D173): owner confirms the pipeline runs preflight before every deploy"
  },
  {
    "key": "S2",
    "section": "E. Security hardening",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Security lead",
    "why": "H2 console, ddl-auto: update, health show-details: always, exposed metrics",
    "decision": "Same mechanism as S1; confirm the prod overlay is accepted"
  },
  {
    "key": "S3",
    "section": "E. Security hardening",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Security lead",
    "why": "Secrets: HMAC master secret has a hard-coded fallback; webhook key and HMAC are not in the terraform secret list; no value may be committed",
    "decision": "Add the missing secret names to the secret manager; confirm custody"
  },
  {
    "key": "S4",
    "section": "E. Security hardening",
    "priority": "LC (verify)",
    "level": "LC",
    "flags": [],
    "owner": "Security lead + frontend owner",
    "why": "include-message: never and no catch-all 500 advice: the legacy SPA may read framework error messages",
    "decision": "Verify on staging that no SPA screen depends on them; approve a generic 500 problem advice (a code change, not in this PR)"
  },
  {
    "key": "S5",
    "section": "E. Security hardening",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Security lead + platform",
    "why": "opes_tenant_lister function returns all tenant ids to any code running as opes_app (accepted D65)",
    "decision": "Accept in writing"
  },
  {
    "key": "S6",
    "section": "E. Security hardening",
    "priority": "LC (verify)",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner",
    "why": "The legacy com.opeshealth.mobileclinic controllers (research, platform_saas, JPA outbox using opes_transactional_outbox from the root V1 baseline which the per-module locations do not apply) remain in the jar",
    "decision": "Verify on staging that nothing the clinics use calls them; decide whether to disable or remove them"
  },
  {
    "key": "S7",
    "section": "E. Security hardening",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Security lead",
    "why": "Audit hash-chain head not anchored outside the database; owner of the database could rewrite the chain; other modules have not adopted AuditTrail",
    "decision": "Decide periodic off-database anchor"
  },
  {
    "key": "S8",
    "section": "E. Security hardening",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Security + infra",
    "why": "Webhook SSRF still needs network egress restriction; per-instance in-memory rate limits (Redis not built); API key lifetime/rotation placeholders",
    "decision": "Keep keys/webhooks OFF"
  },
  {
    "key": "S9",
    "section": "E. Security hardening",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Security lead",
    "why": "Hard-coded demo-only auth items in legacy TS (BR-018 any 4+ char password, BR-023 fallback secret, portal exposes any patient by name/phone, clinician menu shows SaaS admin screens)",
    "decision": "Retire the legacy login before real data (covered by I1)"
  },
  {
    "key": "O1",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner",
    "why": "Terraform has no region/project defaults and is unvalidated; Cloud SQL private connectivity and the VPC are left to the owner; terraform/tofu not run",
    "decision": "Choose project and region (latency script exists), run terraform validate/plan"
  },
  {
    "key": "O2",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner + DBA",
    "why": "Migration role privileges on a managed Postgres (CREATEROLE/ADMIN OPTION, runbook 3.3) unproven; no restore drill",
    "decision": "Rehearse the whole runbook plus a backup restore on staging"
  },
  {
    "key": "O3",
    "section": "F. Operations",
    "priority": "LC-if api.orders_medication",
    "level": "LC-if",
    "flags": [
      "orders_medication"
    ],
    "owner": "Platform owner",
    "why": "Stock deduction depends on DispenseJob, which needs opes.jobs.enabled=true; the outbox relay needs a Pub/Sub publisher bean that is not wired; emulator/GCS adapters have no integration tests",
    "decision": "Decide: enable jobs for dispense only and accept an idle relay, or wire and test the publisher first"
  },
  {
    "key": "O4",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Operations lead",
    "why": "No support or incident process; contacts are placeholders",
    "decision": "Name the on-call, escalation and clinic contacts (onboarding checklist section 9)"
  },
  {
    "key": "O5",
    "section": "F. Operations",
    "priority": "LC-if offline devices",
    "level": "LC-if",
    "flags": [],
    "owner": "Product + clinical owner",
    "why": "docs/SYNC_PROTOCOL.md is AWAITING APPROVAL (conflict rules, tombstone retention, max batch 100, client clock handling); opes.sync.enabled defaults false",
    "decision": "Approve or amend the protocol; otherwise clinics work online-only on the typed path"
  },
  {
    "key": "O6",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Engineering lead",
    "why": "npm ci fails on main (lockfile out of sync, @types/ws missing, vite/esbuild peer conflict); serverApi.test.ts has 4 failures when Firestore is unreachable (mock inside another stack)",
    "decision": "Regenerate package-lock.json in its own PR; confirm the SPA build in CI"
  },
  {
    "key": "O7",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Engineering lead",
    "why": "Dockerfile written but not built in the authoring environment; Maven Central rate limits (use -U -Dmaven.artifact.threads=1)",
    "decision": "Run the first image build in CI"
  },
  {
    "key": "O8",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Platform owner",
    "why": "Flags are owner SQL until I6 issuance exists (flag endpoint built, D201: PUT/DELETE .../tenants/{id}/api-flags/{module}, audited); tenants/facilities are owner SQL until I6 lets the control plane (V1070, D130-D134) be used",
    "decision": "Accept manual provisioning and flag changes for 4 clinics; assign who runs them, two-person review, and where the ticket is kept"
  },
  {
    "key": "O9",
    "section": "F. Operations",
    "priority": "LC",
    "level": "LC",
    "flags": [],
    "owner": "Clinic leads + finance",
    "why": "Numbering start values (clinic number first value 85, invoice/payment/accession/study starts 81/101/81/81) and the MC prefix are placeholders",
    "decision": "Confirm per clinic"
  },
  {
    "key": "O10",
    "section": "F. Operations",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner + legal",
    "why": "API product: plan names, quotas, prices, SLA, DPA text, deprecation notice, partner lifecycle, sandbox lifecycle, SDK publishing, docs languages (French/English), usage retention",
    "decision": "Defer; no partner access during the trial"
  },
  {
    "key": "O11",
    "section": "F. Operations",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner",
    "why": "Not built and not needed for the trial: HAPI FHIR, Redis, OpenSearch, OpenTelemetry (spec stack); insurer eligibility integrations (default port returns ERROR: manual paper-certificate override); AI model adapter (OPES_AI_MODEL blank, fail closed)",
    "decision": "Defer"
  },
  {
    "key": "O12",
    "section": "F. Operations",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner",
    "why": "Behaviour of the frontend default fabricated values in the offline path (120/80/72/37.0 vitals)",
    "decision": "Decide whether to remove the offline defaults; API mode does not use them"
  },
  {
    "key": "O13",
    "section": "F. Operations",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Platform owner",
    "why": "Metrics (D270-D272) are collected in-process but not exported from prod; readiness checks failed migrations only, because the app role cannot read flyway_schema_history: choose a metrics export (private scrape port or OTLP/Cloud Monitoring) and whether to grant SELECT on the Flyway history so opes.health.migrations.required=true can be set",
    "decision": "Pick the export path; decide the grant"
  },
  {
    "key": "O14",
    "section": "F. Operations",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Platform owner + legal",
    "why": "Backup policy: retention of PITR logs and dumps (incl. any Cameroon/CEMAC legal minimum or maximum), encryption key holder and the second copy's country, acceptable data loss (RPO) and restore time (RTO), drill cadence and evidence: which values?",
    "decision": "Set the values; run scripts/backup-restore-rehearsal.sh against a non-production copy"
  },
  {
    "key": "O15",
    "section": "F. Operations",
    "priority": "W (LC before any tenant leaves)",
    "level": "W",
    "flags": [],
    "owner": "Owner + legal",
    "why": "Tenant offboarding: which retention law applies, delete or anonymise after export, archive format, key holder and delivery channel, legal hold, signed-letter fallback, backups still holding the tenant, step-up MFA enforced first?",
    "decision": "Decide the listed items; then implement the export per the spec"
  },
  {
    "key": "M1",
    "section": "G. Legacy data import (Pass 6E/6J importers)",
    "priority": "LC-if form submissions are imported",
    "level": "LC-if",
    "flags": [],
    "owner": "Clinical lead + privacy officer",
    "why": "The legacy app \"sealed\" form submissions with random hex, so EVERY real legacy submission fails the server seal check and is rejected: should they stay out, or be loaded as \"unverified legacy\" (needs a schema change)?",
    "decision": "Keep out, or approve an unverified-legacy status"
  },
  {
    "key": "M2",
    "section": "G. Legacy data import (Pass 6E/6J importers)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner + privacy officer",
    "why": "Should legacy staff chat messages be imported (6E D164 does) or treated as ephemeral and dropped (5C note)?",
    "decision": "Pick one; the other decision and code are reverted"
  },
  {
    "key": "M3",
    "section": "G. Legacy data import (Pass 6E/6J importers)",
    "priority": "LC-if the accounting journal is imported",
    "level": "LC-if",
    "flags": [],
    "owner": "Accountant",
    "why": "Legacy journal voucher numbers were assigned by list position and are likely duplicated; every duplicate after the first is rejected: who re-enters those entries, and under which numbers?",
    "decision": "Accept rejection and re-entry procedure, or approve a renumbering rule"
  },
  {
    "key": "M4",
    "section": "G. Legacy data import (Pass 6E/6J importers)",
    "priority": "LC-if offline sync (opes.sync.enabled)",
    "level": "LC-if",
    "flags": [],
    "owner": "Platform owner",
    "why": "Since D160/D210 every offline sync change is rejected when the tenant's module flag is OFF: are the flags of each pilot tenant switched ON for the modules its devices sync?",
    "decision": "Per-tenant flag checklist before enabling sync"
  },
  {
    "key": "M5",
    "section": "G. Legacy data import (Pass 6E/6J importers)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Security lead + product owner",
    "why": "Resolutions of the offline-sync review queue are recorded in the append-only platform.sync_review_resolution table, but not in the governance hash chain, whose vocabulary is pinned to the TypeScript AuditAction list (no review action exists): may a Java-only action (e.g. RESOLVE_SYNC_REVIEW) be added to the chain vocabulary?",
    "decision": "Approve the new action, or accept the resolution table as the audit record"
  },
  {
    "key": "R1",
    "section": "H. SaaS pricing (Pass 9G, D360-D369)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner + finance",
    "why": "No plan has a price, limits or included modules: the migration ships the five plan names with NULL price/limits and no modules (nothing is invented). Provisioning needs an explicit in-band fee until a plan price is set",
    "decision": "Per plan: monthly fee (whole XAF inside the band), max beds, max active staff users, max facilities, included api.<module> list; the \"Mobile Outreach Free\" plan cannot be priced at 0 until the band minimum is lowered; quarterly/annual discount percentages (default 0)"
  },
  {
    "key": "R2",
    "section": "H. SaaS pricing (Pass 9G, D360-D369)",
    "priority": "LC-if trials",
    "level": "LC-if",
    "flags": [],
    "owner": "Product owner",
    "why": "A trial (default 3 months, tenant status trial) that passes its end date is only REPORTED as EXPIRED in tenant health; nothing is suspended or converted automatically",
    "decision": "Decide: grace period, automatic suspension (and by whom), conversion to active/past_due, who is notified"
  },
  {
    "key": "R3",
    "section": "H. SaaS pricing (Pass 9G, D360-D369)",
    "priority": "W",
    "level": "W",
    "flags": [],
    "owner": "Product owner + finance",
    "why": "Not decided: tax/VAT on invoices (none is modelled), whether a trial period is invoiced, whether a plan CHANGE applies the new plan's modules (today only provisioning does), what happens to a tenant already above a newly set limit (existing beds/users are kept; only NEW creation is refused), the band is not re-applied to existing fees",
    "decision": "Confirm each, or accept the documented behaviour"
  }
];
