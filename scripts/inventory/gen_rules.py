#!/usr/bin/env python3
"""Builds docs/inventory/BUSINESS_RULES.md: each rule = hand-written description + VERBATIM source lines (so ports are exact).
Line ranges are pinned to the commit this inventory was made on; re-check if src/ changes."""
import os
R = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
E = 'src/db/offlineSqlEngine.ts'; W1 = 'src/db/wave1Engine.ts'; W1S = 'src/db/wave1SeedData.ts'; W2 = 'src/db/wave2Engine.ts'
# (id, title, clinical?, domain/module, [(file,start,end)], description, known_issues)
RULES = [
('BR-001','Automated triage score (vitals + pain -> emergency/urgent/routine)','CLINICAL','outpatient_clinical (Checklist: triage)',[(E,1746,1925)],
 "Sums points: SBP (>=200:+4, >=170:+3, >=145:+1, <80:+4, <90:+2), HR (>=135:+3, >=115:+2, >=100:+1, <45:+3, <55:+1), SpO2 (<90:+4, <=93:+2, <=95:+1), Temp (>=39.5:+3, >=38.5:+2, >=37.8:+1, <35:+3), glucose (<50:+4, >=350:+3, >=220:+2), RR (>=32:+3, >=24:+1, <9:+4), pain (>=8:+2, >=5:+1). Score>=4 OR any trigger text containing Critical/Crisis/Shock/Hyperpyrexia => emergency; score>=2 or any trigger => urgent; else routine. With NO vitals: pain>=8 => urgent(score 4), else routine(score 1). Falsy values (0) skip the check. The `age` parameter is accepted but unused.",
 "Emergency override is done by substring-matching English trigger labels (fragile; breaks if wording/i18n changes). Age ignored (paediatric ranges absent). Zero values treated as missing. No test of every band exists apart from characterization tests planned in PR 8."),
('BR-002','Clinical decision-support (CDS) alerts: sepsis, dehydration/shock, hypoxia, hyperglycaemia, hypertensive crisis','CLINICAL','outpatient_clinical',[(E,1641,1735)],
 "Sepsis: triggers = temp >38.3 or <36; HR >90; RR >20; SBP <=100; alert if >=3 triggers OR (SBP<=100 AND RR>=22). Dehydration/shock: paediatric (<15y) HR >140 (<5y) or >120 (>=5y), SBP < 70+2*age; adult HR >110, SBP <90; alert if >=2 triggers. Hypoxia: SpO2 <90 critical, <94 warning. Glucose >300 critical. SBP >=180 critical. Each alert has severity, message, recommendation text.",
 "Alert ids use Date.now() (collide within same ms). Recommendations embed treatment advice text (needs clinical sign-off)."),
('BR-003','NEWS2 score and risk level (acute care)','CLINICAL','inpatient_acute',[(W2,43,83)],
 "Standard NEWS2 sub-scores for RR, SpO2 (scale 1), supplemental O2 (+2), SBP, HR, temperature, AVPU (any non-A +3). Risk: >=7 high, >=5 medium, else low. sepsisScreeningRequired when score>=5.",
 "Does not implement the 'any single parameter scoring 3 => at least low-medium/urgent review' rule of NEWS2. Needs clinical review before relying on it."),
('BR-004','Patient registration: clinic number and id generation','','patient_access',[(E,1392,1414)],
 "Clinic number = 'MC-2026-0' + (patients.length + 85); id = 'p-'+timestamp; registeredAt = now; newest first; writes sync-queue entry + audit entry.",
 "BUG: number derived from array length => duplicates after deletePatients (line 1416) or across devices; year hard-coded 2026; no duplicate-patient detection here."),
('BR-005','Pre-consultation (triage visit) creation','CLINICAL','outpatient_clinical',[(E,1545,1580)],
 "Creates a queue entry; acuity = calculateAcuity(painScore, vitals) (BR-001). Newest first.",
 "Vitals are not persisted with the preconsult in this call; `vitals` state array exists separately."),
('BR-006','Encounter save side effects (dispense, follow-up, queue removal)','CLINICAL','outpatient_clinical / orders_medication',[(E,2212,2275)],
 "On saving an encounter: for each prescription with medicationId, decrement inventory by quantityDispensed; if followUpRequired && followUpDate, create a pending follow-up (assigned to the clinician); remove ALL preconsult entries for that patient; insert encounter dated today (UTC date).",
 "No allergy check, no interaction check, no stock sufficiency check (see BR-007); not atomic (partial writes possible); removes every queue entry for the patient."),
('BR-007','Inventory decrement and restock','CLINICAL','orders_medication (pharmacy)',[(E,2281,2332)],
 "Decrement: stock = max(0, stock - qty); logs sync + audit 'DISPENSE_INVENTORY'. Restock: match by name (case-insensitive) AND batchNumber; if found add quantity and OVERWRITE expiryDate; else new item.",
 "BUG/RISK: silently clamps to 0 so over-dispensing is invisible; no block on expired batches; FEFO exists only as a display sort (PharmacyInventory.tsx:46-74), NOT enforced at dispense; restock overwrites expiry of an existing batch. Low-stock = stock <= minThreshold (PharmacyInventory.tsx:78)."),
('BR-008','Prescription suggestion / dosing helper (weight-based regimens)','CLINICAL','orders_medication',[('src/components/PrescriptionHelper.tsx',80,300)],
 "Default weight when unrecorded: <=1y 8kg; <=5y age*2+8; <12y min(38, age*3+3); else 70 (male) / 65. Paediatric = age<12 OR weight<40. Per-drug regimens (artemether-lumefantrine weight bands, paracetamol, amoxicillin 35 mg/kg/day, ORS, metformin & amlodipine contraindicated <18, salbutamol...) with fixed quantities, frequencies and durations, matched by substring of item name/category.",
 "ALL DOSING LIVES IN THE UI (no server-side guard). Matched by free-text name => wrong drug can match. Needs pharmacist/clinician sign-off; port exactly, then add max-dose guards as configurable placeholders (CLINICAL_REVIEW_TODO)."),
('BR-009','Paediatric dose calculator','CLINICAL','orders_medication',[(E,3598,3602)],
 "mg = weightKg * mgPerKg; ml = mg / concentration if concentration given.",
 "No validation (weight<=0, NaN, max single/daily dose cap). Rounding not applied."),
('BR-010','Invoice and payment ledger','CLINICAL-BILLING','revenue_cycle',[(E,3282,3314)],
 "Invoice id = 'INV-2026-' + (count+81, zero-padded 3). Payment id = 'PAY-2026-' + (count+101). Recording a payment subtracts amount from invoice balanceDue; balance<=0 => status 'paid' and balance clamped to 0, else 'partial'.",
 "BUG: ids from array length (collide, year hard-coded); overpayment accepted silently; payment for unknown invoice is still recorded; negative/zero amounts not rejected; no idempotency; invoice mutated in place; no payer split here (payer split exists only as PEC consumption BR-014)."),
('BR-011','Inpatient admission, discharge and bed state machine','CLINICAL','inpatient_acute',[(E,3420,3494)],
 "Admit: creates admission status 'admitted'; target bed -> 'occupied' with currentAdmissionId. Discharge: admission -> 'discharged' (+date, summary); bed -> 'cleaning'. markBedClean: bed -> 'available'. Bed states observed: available, occupied, cleaning.",
 "No check that bed is available or patient already admitted; discharge has no financial clearance check; no bed history, transfers, attending physician or care team stored; bed state transitions are not validated."),
('BR-012','Lab order lifecycle','CLINICAL','diagnostics',[(E,3777,3895)],
 "Order: accession 'ACC-<year>-<count+81 padded>', specimen status default pending_collection, urgency default routine, status pending. Specimen update: collected => collectedAt + in_progress; received => receivedAt + in_progress; processing => in_progress; notes appended to clinicalIndication. Result: stores results/interpretation/performedBy; verifiedBy defaults to current user or the hard-coded 'Dr. Kwame Mensah, MD'; status completed. Critical flag = any result.flag==='critical' (flag is supplied by the UI, not computed). Cancel: see code.",
 "BUG: accession from array length; verifier silently defaults to a named demo doctor; no verifier != performer check; reference ranges/flags not computed server-side; result edits after completion not versioned."),
('BR-013','Radiology study lifecycle','CLINICAL','diagnostics',[(E,3540,3566)],
 "Order id 'RAD-<year>-<count+41>', status 'ordered'; update with findings+interpretation => 'completed'.",
 "Only two states; no scheduling/performed/reported/verified; id from array length."),
('BR-014','Remote consult (tele-health) request lifecycle','','outpatient_clinical',[(E,3636,3665)],
 "Create => status 'queued'. Update status among queued|active|completed|canceled with notes/duration.",
 "Transitions not validated (can go completed -> queued)."),
('BR-015','Payer conventions and Prise en Charge (letter of guarantee) consumption','CLINICAL-BILLING','revenue_cycle',[(E,5922,5958),(W1,88,118)],
 "PEC number 'PEC-CM-2026-<8840+count+1>' (engine) vs 8841+count+1 (wave1Engine, duplicate implementation). Consumption: consumed = min(ceiling, consumed+amount); status 'exhausted' when consumed>=ceiling.",
 "Two divergent implementations (engine vs wave1Engine) with different sequence offsets; coveragePct is stored but never applied to an invoice (no payer/patient split calculation exists); expiry not enforced on consumption; no check that service is in coveredServices."),
('BR-016','Cashier shift open/close reconciliation','CLINICAL-BILLING','revenue_cycle',[(W1,127,178),(E,5967,6030)],
 "Open: code 'CSH-<yyyymmdd>-<seq>', expectedClosingCash = openingFloat. Close: expected = expectedClosingCash ?? (float + cashCollected - refunds); variance = counted - expected; status closed_balanced if 0 else closed_variance; supervisor sign-off recorded.",
 "cashCollected is never incremented by recordPayment (BR-010) so expected cash does not reflect real payments; mobile-money and PEC totals never updated; allows multiple open shifts per cashier; default cashierId 'emp-06'."),
('BR-017','Cameroon payroll calculation (CNPS, IRPP, CAC, CFC, RAV, TDL)','CLINICAL-BILLING (money; statutory)','workforce',[(W1S,22,93),(W1,180,222)],
 "Gross = base + on-call + clinical-risk + transport/housing. CNPS base capped at 750,000: employee PVID 4.2%; employer family 7%, PVID 4.2%, work injury 1.75% (uncapped). IRPP on (gross*0.7 - PVID - 41,667) with brackets 10%/15%/25%/35% (thresholds 166,667/250,000/416,667), only if gross>62,000. CAC 10% of IRPP; CFC 1% gross; RAV 4,550/1,950/750 by gross band; TDL 1,500 (>=300k) else 750. Net = max(0, gross - deductions). Slip number 'PAIE-CM-<period>-<seq>', status 'approved', dipeDeclared always true.",
 "Rates are hard-coded and described as 'simplified' in code; must be configurable and reviewed by a payroll/legal expert; dipeDeclared set true without any DIPE submission."),
('BR-018','Login / authentication (demo)','SECURITY','platform',[(E,1966,2056)],
 "login matches INITIAL_USERS by email or MINSANTE id; expected password = emailPrefix+'123' but check is `pass !== expected && pass.length < 4` => ANY password of 4+ characters succeeds. hasClinicalPhiExportPrivilege: saas_admin/admin always true; clinicians map to RBAC matrix role senior_doctor (doctor) or triage_nurse (nurse) and need CLINICAL_PHI_EXPORT allowed (default false).",
 "SECURITY BUG (demo only, must not reach production): password check is effectively disabled; client-side only; session stored in localStorage; fallback actor 'Dr. Kwame Mensah, MD'."),
('BR-019','Sync queue ("PostgreSQL sync") behaviour','DATA-SAFETY','platform',[(E,2448,2535)],
 "syncItem: if offline => failed, retryCount+1; else waits 180 ms and marks item 'synced' with a FABRICATED txn id 'PG-TXN-...'; batch sync logs an audit record with endpoint 'postgresql://db.central-health.org:5432/mobileclinic_main'. purgeSyncedItems deletes synced items.",
 "CRITICAL: no network call exists; data is never sent anywhere yet is marked synced and can be purged. All offline data is browser-only. Replaced by SYNC_PROTOCOL.md."),
('BR-020','Data-licensing compensation claims (in-kind and cash)','BILLING','research_ctms',[(E,4924,5020)],
 "In-kind: needs accruedCompensationBalanceXaf >= unitValueXaf*quantity; creates a delivery order with random tracking number. Cash: amount>0 and <= balance; deducts balance, increases totalCashDisbursed, writes global audit.",
 "Balance arithmetic on floats/number; tracking and txn references random; no actual payment rail."),
('BR-021','FHIR dead-letter replay','','research_ctms / interoperability',[(E,4698,4725)],
 "Replay: parse payload (override allowed) -> if errors or zero records fail; else ingest bundle, mark entry REPLAYED with timestamp. Dismiss => DISMISSED.",
 "Dedupe by content (skippedDuplicatesCount) lives in ingestFhirR4Bundle (E:4605)."),
('BR-022','Versioned form submission','','governance',[(E,6199,6232)],
 "Locks submission to the form's current version; stores values, submitter, hash.",
 "BUG: unknown patientId silently falls back to the FIRST patient; verificationHash is random hex, not a hash of content; submitter defaults to the demo doctor."),
('BR-023','Server permission map and header auth guard','SECURITY','platform',[('src/middleware/auth.ts',26,34)],
 "ROLE_DEFAULT_PERMISSIONS: saas_admin {RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, ROTATE_STUDY_SALT, FHIR_INGEST}; admin {RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, FHIR_INGEST}; clinician {RESEARCH_DEID_EXPORT}; patient {}; fhir_partner {FHIR_INGEST}. Header auth (x-opes-actor-*) allowed unless production/STRICT.",
 "A hard-coded fallback step-up MFA secret 'OPES-SERVER-KMS-SECRET-2026' exists in this file (secret in source). Header-in-production hole fixed in Task 0 / PR 26. clinician has RESEARCH_DEID_EXPORT by default which conflicts with the decision 'research role required for cross-facility exports'."),
('BR-024','Safe Harbor age band + salted tokens (de-identification)','PRIVACY','research_ctms',[('src/db/pharmacyDataEngine.ts',929,953)],
 "Age -> band per Safe Harbor (ages >89 aggregated); HMAC-style salted token per study protocol.",
 "The 3,975-line clinicalDeidentifierService.ts (k-anonymity default k=5 at lines ~3225/3703, equivalence classes, NER scrubbing, FHIR/SQL/CSV exporters) is inventoried by function in WORKFLOWS.md WF-12 but its per-line rules must be re-read module-by-module in Pass 3 (research_ctms)."),
]
def snippet(f,a,b,balance=True):
    lines=open(os.path.join(R,f),encoding='utf-8').read().split('\n')
    while lines[a-1].strip()=='' : a+=1          # trim leading blanks
    if balance:
        # start must be a declaration line (back up if we began mid-function), then extend to balanced braces
        while not any(k in lines[a-1] for k in ('public ','export function','async ')) and a>1 and lines[a-1].startswith(' '*4) and False: a-=1
        depth=0; end=a-1
        for i in range(a-1,min(len(lines),a+400)):
            depth+=lines[i].count('{')-lines[i].count('}'); end=i+1
            if i>=b-1 and depth<=0: break
            if i>=a-1 and depth<=0 and i>a-1 and i>=b-1: break
        b=max(b,end) if depth<=0 else b
    return '\n'.join(lines[a-1:b]), a, b
o=['# BUSINESS_RULES\n',
   'Every rule below embeds the **verbatim source lines** (pinned to this commit) so that Pass 3 ports them exactly (HARD LIMIT 5: never invent clinical rules). `CLINICAL` = touches triage, vitals, medication, orders, results, allergies, admissions, or billing amounts -> PRs must carry the CLINICAL-RISK flag.\n',
   '## Index\n','| ID | Rule | Class | Module | Source |','|---|---|---|---|---|']
for r in RULES: o.append(f"| {r[0]} | {r[1]} | {r[2] or '-'} | {r[3]} | "+'; '.join(f"`{f}:{a}-{b}`" for f,a,b in r[4])+' |')
o.append('\n## Cross-cutting findings (rules that DO NOT exist today)\n')
o += ['- **No allergy check** anywhere at prescribing/dispensing (Patient.knownAllergies is displayed only). Searched components for allergy/interaction/contraindication logic: only age-based contraindications for metformin/amlodipine in PrescriptionHelper.',
      '- **No drug-interaction, duplicate-therapy, max-dose or renal/hepatic dose rules.**',
      '- **FEFO not enforced** at dispense (display sort only); expired stock is not blocked.',
      '- **No payer/patient split calculation**; `coveragePct` is stored but unused. No tariff-driven invoice line pricing found in the engine (tariffs are CRUD only: getTariffPricing E:3974, updateTariffPrice E:3981).',
      '- **No server-side permission checks** except the 4 permission codes in BR-023; the browser enforces nothing beyond hiding sidebar items (see ROLES.md).',
      '- IDs are generated from `Date.now()` or from `array.length + offset` throughout: duplicates/collisions on multi-device use. Pass 3 must use DB sequences / UUIDs and keep display numbers per facility.',
      '- Year `2026` is hard-coded in many identifiers.\n']
for r in RULES:
    o.append(f"## {r[0]} - {r[1]}\n- **Class:** {r[2] or 'operational'}  \n- **Module:** {r[3]}  \n- **Plain-language rule:** {r[5]}  \n- **Known issues / gaps:** {r[6]}\n")
    for f,a,b in r[4]:
        code,a2,b2=snippet(f,a,b,balance=not f.endswith(('PrescriptionHelper.tsx','auth.ts','wave1SeedData.ts','pharmacyDataEngine.ts')))
        o.append(f"`{f}:{a2}-{b2}`\n```ts\n{code}\n```\n")
open(os.path.join(R,'docs/inventory/BUSINESS_RULES.md'),'w').write('\n'.join(o))
print(len(RULES),'rules')
