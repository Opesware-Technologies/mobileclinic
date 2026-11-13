#!/usr/bin/env python3
"""Generates docs/inventory/COVERAGE_MATRIX.md, PASS_3_PLAN.md, and assembles SCREENS.md / ENTITIES.md.
Run after gen_inventory.py and gen_rules.py."""
import re, os, glob, collections
R = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
D = os.path.join(R, 'docs/inventory')
BP = os.path.join(R, 'OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md')

LETTER = dict(zip('ABCDEFGHIJKLMNO', ['patient_access','outpatient_clinical','orders_medication','diagnostics','inpatient_acute','specialties','public_health','patient_engagement','revenue_cycle','hospital_operations','workforce','governance','research_ctms','analytics_ai','platform']))
MODS = list(LETTER.values())
GROUP = {'patient_access':'3A','outpatient_clinical':'3A','orders_medication':'3A','diagnostics':'3B','inpatient_acute':'3B','specialties':'3C','public_health':'3C',
         **{m:'3D' for m in ['patient_engagement','revenue_cycle','hospital_operations','workforce','governance','research_ctms','analytics_ai']}, 'platform':'3D(+Pass 4/5)'}

# state key -> (target module, checklist modules, converting PR or None, note)
ENT = {
 'patients':('patient_access','1',13,'JSON document only; no MPI dedupe/merge, photo, guarantor, biometrics'),
 'policies':('patient_access','1,52',13,'insurance policy as JSON'),
 'verificationLogs':('patient_access','52',13,'verification log; simulated result'),
 'preconsults':('outpatient_clinical','5,20',14,'queue entry; acuity rules (BR-001) NOT ported'),
 'vitals':('outpatient_clinical','5',None,'TriageVitalsRecord not converted by any PR'),
 'encounters':('outpatient_clinical','5',14,'JSON; BR-006 side effects not ported'),
 'followups':('outpatient_clinical','7,48',14,'status machine not ported'),
 'inventory':('orders_medication','16,58',22,'PR22 put it in hospital_operations as JSON; recommend pharmacy stock in orders_medication (event-sourced movements, batch/expiry/FEFO), general supply in hospital_operations'),
 'labOrders':('diagnostics','12',16,'JSON; lifecycle BR-012 not ported'),
 'radiologyStudies':('diagnostics','14',16,'JSON'),
 'wards':('inpatient_acute','18',None,'wards not in PR18 (admissions, beds, nursing notes only)'),
 'beds':('inpatient_acute','18',18,'JSON; no bed history/states machine'),
 'admissions':('inpatient_acute','18',18,'JSON; no transfers/care team/clearance'),
 'nursingNotes':('inpatient_acute','19',18,'JSON'),
 'pregnancyRecords':('specialties','23',19,'JSON; no partograph/ANC schedule'),
 'hivRecords':('specialties','42,23',19,'JSON; vertical programme belongs to public_health (checklist 42) - decide in Pass 3C'),
 'alerts':('public_health','45',20,'JSON'),
 'messages':('patient_engagement','74,46',21,'staff chat is checklist 74 (workforce); PR21 treated as patient messaging'),
 'smsLogs':('patient_engagement','48,92',21,'JSON; no delivery tracking'),
 'remoteConsults':('patient_engagement','47',None,'not converted'),
 'resources':('hospital_operations','2,59',22,'JSON'),
 'bookings':('hospital_operations','2',22,'JSON; no conflict check (BR gap)'),
 'shifts':('workforce','70',23,'JSON'),
 'invoices':('revenue_cycle','51,53',17,'JSON; mandatory idempotency added; BR-010 quirks not fixed'),
 'payments':('revenue_cycle','53',17,'JSON'),
 'gatewayConfigs':('revenue_cycle','53',None,'not converted; mobile money ports needed'),
 'gatewayLogs':('revenue_cycle','53',None,'not converted'),
 'tariffPrices':('revenue_cycle','50',None,'not converted'),
 'accountingJournal':('revenue_cycle','55',None,'not converted'),
 'payerConventions':('revenue_cycle','52',None,'not converted'),
 'lettersOfGuarantee':('revenue_cycle','52',None,'not converted'),
 'cashierShifts':('revenue_cycle','53',None,'not converted'),
 'staffEmployees':('workforce','70,71',None,'not converted'),
 'payrollSlips':('workforce','71',None,'not converted; BR-017'),
 'auditLogs':('governance','87',24,'append-only JSON'),
 'changeRequests':('governance','76',None,'not converted'),
 'pharmacyRecords':('research_ctms','81,86',None,'Firestore pharmacyDispensations'),
 'licensingAgreements':('research_ctms','81,85',None,'Firestore licensingAgreements; PR11 policy only'),
 'deidentificationPipelines':('research_ctms','81',11,'Firestore; PR11 = policy/pseudonymiser, not storage'),
 'scrubbingLogs':('analytics_ai','84,87',25,'PR25 = scrub requests/decisions (new shape), not the legacy log'),
 'studyProtocolSalts':('research_ctms','81',11,'Firestore; salt handling partial'),
 'fhirDeadLetters':('platform','86',None,'Firestore; interoperability'),
 'zeroPhiClientIsolation':('platform','87',None,'client flag'),
 'users':('platform','87',None,'Keycloak (PR3) replaces; user migration is Pass 4'),
 'rbacRoles':('platform','87,70',None,'RBAC matrix; Part 11 in Pass 5'),
 'tenantHospitals':('platform','85',None,'control plane'),
 'globalAuditLogs':('platform','85,87',None,'control-plane audit'),
 'platformSubscriptions':('platform','85',None,'subscription; Part 14 in Pass 5'),
 'facilityAccount':('platform','85,93',None,'facility settings/branding; Part 10'),
 'generatedDocuments':('platform','93',None,'document service'),
 'changelog':('platform','88',9,'sync queue; PR9 protocol + endpoint (flag off), no consumer'),
 'syncAuditLogs':('platform','88',9,'sync audit'),
 'terminologyConcepts':('platform','90',None,'not converted'),
 'versionedForms':('platform','91',None,'not converted'),
 'formSubmissions':('platform','91',None,'not converted'),
 'workflowRules':('platform','91',None,'toggle only; no engine'),
 'notificationTemplates':('platform','92',None,'not converted'),
 'clinicianInboxTasks':('outpatient_clinical','6',None,'wave2; not converted'),
 'emergencyBays':('inpatient_acute','20',None,'wave2; not converted'),
 'icuNicuFlowsheets':('inpatient_acute','21,24',None,'wave2; NEWS2 BR-003'),
 'surgicalTheatreCases':('inpatient_acute','22',None,'wave2; not converted'),
 'bloodBankUnits':('diagnostics','17',None,'wave2; not converted'),
}
SCALARS = ['lastSyncTimestamp','isSimulatedOffline','currentUser','rememberMeEmail']
# components -> module (primary)
COMP = {
 'patient_access':['PatientDirectory','ClinicalIntakeWizard','CameraBarcodeScannerModal','LoginView'],
 'outpatient_clinical':['TriageStation','DoctorConsultation','PatientOverview','FollowUpTracker','EncounterSlipModal','PatientHistoryPdfModal','VitalsTrendChart','PatientVitalsTrend','MobileAppSimulator'],
 'orders_medication':['PrescriptionHelper','PharmacyInventory','SmartInventoryDashboard','RestockManifestModal'],
 'diagnostics':['LabManagementDashboard','LabImagingWorkflow'],
 'inpatient_acute':['InpatientWardManager','HospitalAcuteCareAndJavaHub'],
 'specialties':['SpecializedClinics'],
 'public_health':['PublicHealthAlerts','OutreachReports','MinistryExportHub','FieldCoverageMap','EmergencyBroadcastBanner','TriggerEmergencyModal'],
 'patient_engagement':['PatientPortal','RemoteConsult','ClinicianCommunication'],
 'revenue_cycle':['HospitalRevenueHub','InsuranceVerifier','PaymentGatewayManager'],
 'hospital_operations':['ResourcePlanner','FacilityOverview'],
 'workforce':[], 'governance':['AuditLogModule','SystemAdminHub'],
 'research_ctms':['PharmacyDataEngineView','ScrubbingLogPanel','ExportCategoryAnalyticsChart','PrivacyExposureMap'],
 'analytics_ai':[],
 'platform':['SaasPlatformAdmin','SaasProgressAuditor','PlatformMultipliersHub','SystemRecoveryModule','SyncQueueDashboard','SyncHealthMonitor','IntegrationGateway','DocumentTemplates','TopBar','Sidebar'],
}
SHARED = {'FacilityManagementHub':'workforce (payroll, HR, shifts) + revenue_cycle (tariffs, ledger) + platform (facility settings, RBAC tabs): split by tab in Pass 3'}
RULES = {'patient_access':['BR-004'],'outpatient_clinical':['BR-001','BR-002','BR-005','BR-006','BR-014'],'orders_medication':['BR-007','BR-008','BR-009'],
 'diagnostics':['BR-012','BR-013'],'inpatient_acute':['BR-003','BR-011'],'revenue_cycle':['BR-010','BR-015','BR-016'],'workforce':['BR-017'],
 'research_ctms':['BR-020','BR-021','BR-024'],'platform':['BR-018','BR-019','BR-022','BR-023'],'governance':['BR-022']}
WFS = {'patient_access':['WF-01 steps 1','WF-16'],'outpatient_clinical':['WF-01','WF-10 (request side)'],'orders_medication':['WF-01 steps 3-4'],'diagnostics':['WF-02','WF-03'],
 'inpatient_acute':['WF-04'],'specialties':['(none beyond enrol)'],'public_health':['WF-11'],'patient_engagement':['WF-10','WF-17'],
 'revenue_cycle':['WF-05','WF-06','WF-07'],'hospital_operations':['WF-09'],'workforce':['WF-08','WF-09 (shifts)'],'governance':['WF-14 (change requests)'],
 'research_ctms':['WF-12'],'analytics_ai':['WF-12 (NER scrub)'],'platform':['WF-13','WF-14','WF-15','WF-16']}

# ---- parse blueprint Part 1
rows=[]; cur=None
for l in open(BP,encoding='utf-8').read().split('\n')[37:216]:
    m=re.match(r'^### ([A-O])\. (.*)',l)
    if m: cur=m.group(1); continue
    m=re.match(r'^\| (\d+) \| (.*?) \| (.*?) \| (.*?) \| (.*?) \|?$',l)
    if m and cur: rows.append((int(m.group(1)),re.sub(r'[★↺]\s*','',m.group(2)).strip(),LETTER[cur],m.group(4).strip(),m.group(5).strip()))
rows.sort()
ts_state={'Built & verified':'yes','Exists – OK':'yes'}
by_mod_num=collections.defaultdict(list)
for k,(mod,nums,pr,_) in ENT.items():
    for n in nums.split(','): by_mod_num[int(n)].append((k,pr))
# components that implement a module in TS even if blueprint says "Not audited"
EXTRA_TS={1:'PatientDirectory, ClinicalIntakeWizard',2:'ResourcePlanner (bookings)',3:'(none; preconsult queue only)',5:'DoctorConsultation, PatientOverview',7:'RemoteConsult (partial)',
 10:'evaluateCdsRules (vitals only)',45:'PublicHealthAlerts',46:'PatientPortal',47:'RemoteConsult',48:'SMS log only',74:'ClinicianCommunication',42:'SpecializedClinics (HIV enrol)',23:'SpecializedClinics (pregnancy enrol)',
 81:'research export/de-id stack',84:'server NER scrub',86:'IntegrationGateway',87:'auth/rules/audit log',88:'sync queue (simulated)',89:'(none)',93:'DocumentTemplates',94:'translations.ts (en/fr/es/pidgin/fulfulde)',85:'SaasPlatformAdmin'}
o=['# COVERAGE MATRIX\n','Legend. **TS** = exists in the current TypeScript app: `partial` = some implementation exists (the blueprint status column is self-reported and was NOT accepted as `yes`: e.g. module 16 FEFO is display-only, 53 cashier totals are never fed by payments, 18 has no discharge clearance); `no` = nothing found. Collections table: `yes` = the collection exists in TS. **Java (PRs 10-25)**: `partial` = a generic JSON `DocumentStore` skeleton exists (no typed columns, no business rules, no workflow); `no` = nothing. **No module qualifies as `yes`**; PRs 13-25 will be superseded in Pass 3. Checklist = `OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md` (the brief calls it docs/OPES_MASTER_CHECKLIST.md; see DECISION D-P2-01).\n',
 '## 1. Persisted collections (every state key in the engines)\n','| Collection | Target module | Checklist # | TS | Converted PR | Java | Gap notes |','|---|---|---|---|---|---|---|']
for k,(mod,nums,pr,note) in ENT.items():
    o.append(f"| `{k}` | {mod} | {nums} | yes | {('#%d'%pr) if pr else '-'} | {'partial' if pr else 'no'} | {note} |")
o.append(f"| {', '.join('`%s`'%s for s in SCALARS)} | (client session scalars) | 87 | yes | - | n/a | not entities; replaced by auth/session |")
conv=sum(1 for v in ENT.values() if v[2]); tot=len(ENT)
o.append(f"\n**Totals:** {tot} persisted collections (+{len(SCALARS)} scalars). Skeleton exists for {conv}; **{tot-conv} have no Java counterpart at all**; 0 are production-complete.\n")
o.append('### Totals per target module\n\n| Module | Collections | Skeleton | None |\n|---|---|---|---|')
cm=collections.Counter(v[0] for v in ENT.values()); cc=collections.Counter(v[0] for v in ENT.values() if v[2])
for m in MODS: o.append(f"| {m} | {cm[m]} | {cc[m]} | {cm[m]-cc[m]} |")
o.append('\n## 2. Checklist Part 1 modules (1-100)\n\n| # | Module | Domain module | Checklist status | TS | Java (PRs 10-25) | Related collections | Gap notes |\n|---|---|---|---|---|---|---|---|')
dom_tot=collections.defaultdict(lambda:[0,0,0,0])
for n,name,mod,st,note in rows:
    ts=ts_state.get(st.split(' ')[0]+(' '+st.split(' ')[1] if st.startswith(('Built','Exists')) else '') ,None)
    ts = 'partial' if (st.startswith(('Built','Exists')) or n in EXTRA_TS) else 'no'  # blueprint claims are self-reported; verified gaps are in BUSINESS_RULES.md
    ents=by_mod_num.get(n,[])
    java='partial' if any(pr for _,pr in ents) else 'no'
    gap = ('Skeleton only' if java=='partial' else 'No Java') + ('; ' + EXTRA_TS[n] if n in EXTRA_TS else '')
    o.append(f"| {n} | {name} | {mod} | {st} | {ts}{(' ('+EXTRA_TS[n]+')') if n in EXTRA_TS else ''} | {java} | {', '.join(k for k,_ in ents) or '-'} | {gap} |")
    d=dom_tot[mod]; d[0]+=1; d[1]+= st.startswith(('Built','Exists')); d[2]+= ts=='partial'; d[3]+= java=='partial'
o.append(f"\n**Modules listed: {len(rows)}** (blueprint says 100; {100-len(rows)} number(s) not found by the parser - verify: {sorted(set(range(1,101))-{r[0] for r in rows})}).\n")
o.append('### Totals per domain module\n\n| Domain module | Checklist modules | TS (blueprint-claimed built/exists) | TS (any implementation) | Java skeleton | Java complete |\n|---|---|---|---|---|---|')
for m in MODS:
    d=dom_tot[m]; o.append(f"| {m} | {d[0]} | {d[1]} | {d[2]} | {d[3]} | 0 |")
o.append(f"| **Total** | {sum(d[0] for d in dom_tot.values())} | {sum(d[1] for d in dom_tot.values())} | {sum(d[2] for d in dom_tot.values())} | {sum(d[3] for d in dom_tot.values())} | 0 |")
o.append('\n## 3. What the Pass 1 skeleton (PRs 13-25) dropped\n')
o += ['- **Entities not converted at all (%d):** %s' % (tot-conv, ', '.join('`%s`'%k for k,v in ENT.items() if not v[2])),
 '- **Typing:** every converted entity is a JSON `data` payload in the generic DocumentStore (PR 12) - no columns, constraints, enums or relations (violates Definition of Done).',
 '- **Business rules dropped:** all 24 rules in BUSINESS_RULES.md (triage scoring, CDS, NEWS2, inventory decrement, payment balance, bed state machine, lab lifecycle, PEC, cashier, payroll...).',
 '- **Workflows dropped:** every status transition (WF-01..WF-17); skeletons are CRUD + optimistic locking only.',
 '- **Side effects dropped:** encounter->inventory decrement, encounter->follow-up, queue removal, admit->bed occupied, discharge->bed cleaning, payment->invoice balance.',
 '- **Sync handlers:** none per entity (only the generic endpoint, flag off, no client consumer).',
 '- **Data migration:** only a generic script (PR 12); no reconciliation counts for localStorage/Firestore.',
 '- **Screens:** no frontend switch-over; 57 components still read localStorage only.',
 '- **Firestore-only server features** (18 Express endpoints; 11 collections): research/de-id exports, step-up MFA, FHIR ingest/DLQ, pipelines, scrubbing logs, salts: only policy/pseudonymiser/scrubber parity (PR 11) and NER request shape (PR 25) exist; export jobs, pipelines, licensing agreements, dead letters, pharmacy dispensations have no Java counterpart.',
 '- **Wave 1/2 modules** (payer conventions, PEC, cashier shifts, payroll slips, terminology, forms, workflow rules, notification templates, change requests, clinician inbox, ED bays, ICU/NICU, theatre, blood bank): none converted.\n']
open(D+'/COVERAGE_MATRIX.md','w').write('\n'.join(o))

# ---------------- PASS 3 PLAN
gen_ent=open(D+'/_generated_entities.md').read()
typeof={m.group(1):m.group(2) for m in re.finditer(r'^\| \d+ \| `([\w]+)(?: \(Wave\dState\))?` \| `([^`]+)`',gen_ent,re.M)}
p=['# PASS 3 PLAN - what must exist before each module is "done"\n',
 'Order: **3A** patient_access, outpatient_clinical, orders_medication -> **3B** diagnostics, inpatient_acute -> **3C** specialties, public_health -> **3D** patient_engagement, revenue_cycle, hospital_operations, workforce, governance, research_ctms, analytics_ai. `platform` items are delivered across Passes 3-5 (identity, sync, flags, terminology, forms, notifications, documents) and are listed last.\n',
 'Every module PR must satisfy the Definition of Done in the master brief. Common to ALL modules (not repeated below): typed tables with constraints + `tenant_id`/`facility_id` + RLS USING+WITH CHECK; permissions per role enforced server-side; sync handlers (docs/SYNC_PROTOCOL.md); data migration with counts+checksums; unit + RLS read/write + workflow + parity tests; OpenAPI + regenerated TS client; frontend switchable behind a per-tenant flag (default OFF); every known bug listed gets a FAILING test first, then the fix, listed in the PR.\n',
 '**CLINICAL-RISK flag required** on PRs touching: medication, orders, results, allergies, triage, vital signs, billing amounts.\n']
order=['patient_access','outpatient_clinical','orders_medication','diagnostics','inpatient_acute','specialties','public_health','patient_engagement','revenue_cycle','hospital_operations','workforce','governance','research_ctms','analytics_ai','platform']
BUGS={'patient_access':['Clinic number from array length (BR-004) -> per-facility sequence','Patient portal exposes any patient by substring (WF-17) -> belongs to patient_engagement but needs the MPI patient<->account link built here','Duplicate detection / merge absent (checklist 1)'],
 'outpatient_clinical':['Substring-based emergency override in triage (BR-001)','Zero vitals treated as missing (BR-001/002)','Queue removal deletes all entries of a patient (BR-006)','Encounter side effects not atomic (BR-006)'],
 'orders_medication':['Silent clamp to 0 on over-dispense (BR-007)','No FEFO/expiry enforcement (BR-007)','No allergy/interaction/max-dose checks anywhere (add as configurable placeholders -> CLINICAL_REVIEW_TODO)','Dosing lives in UI and matches by free-text name (BR-008)','Restock overwrites expiry (BR-007)','No dose validation in calculator (BR-009)'],
 'diagnostics':['Accession from array length (BR-012)','Verifier defaults to named demo doctor; verifier may equal performer (BR-012)','Result flags UI-supplied; reference ranges not stored (BR-012)'],
 'inpatient_acute':['Double-booking of beds allowed (BR-011)','Discharge without financial clearance (BR-011)','NEWS2 missing single-parameter-3 rule (BR-003) -> clinical review, do not change silently'],
 'revenue_cycle':['Ids from array length, year hard-coded (BR-010)','Overpayment / negative payments accepted; payment on unknown invoice (BR-010, also PR8 characterization)','coveragePct never applied; no payer split (BR-015)','Two divergent PEC implementations (BR-015)','Cashier totals never fed by payments (BR-016)'],
 'workforce':['Hard-coded statutory rates (BR-017) -> configurable rate tables, review by payroll expert','dipeDeclared set without declaration (BR-017)'],
 'governance':['verificationHash random, unknown patient falls back to first patient (BR-022)'],
 'research_ctms':['clinician has RESEARCH_DEID_EXPORT by default (BR-023) vs decision: research role + active consent only','Omniscient cross-tenant master record view in browser (WF-13) must not be ported','Secret fallback in auth.ts (BR-023)'],
 'platform':['Any 4+ char password logs in (BR-018) - demo profile only','Sync marks synced without sending (BR-019)','Tab routing has no role enforcement (ROLES.md)'],
 'public_health':['(none found beyond data model)'],'specialties':['(none found)'],'patient_engagement':['Portal lookup (WF-17)','SMS/notifications are log-only, no delivery'],'hospital_operations':['No booking conflict check (WF-09)'],'analytics_ai':['(none; module new in Java)']}
for m in order:
    ents=[k for k,v in ENT.items() if v[0]==m]
    nums=sorted({int(n) for k in ents for n in ENT[k][1].split(',')}|{r[0] for r in rows if r[2]==m})
    p.append(f"## {GROUP[m]} - `{m}`\n")
    p.append(f"**Checklist modules in scope:** " + '; '.join(f"{r[0]} {r[1]}" for r in rows if r[2]==m) + '\n')
    p.append('**Entities to convert (typed tables):**\n')
    if ents:
        p.append('| Collection | TS type | Checklist # | Existing skeleton | Note |\n|---|---|---|---|---|')
        for k in ents: p.append(f"| `{k}` | `{typeof.get(k,'?')}` | {ENT[k][1]} | {('PR #%d'%ENT[k][2]) if ENT[k][2] else '-'} | {ENT[k][3]} |")
    else: p.append('- (no existing collection; new tables per checklist features below)')
    p.append('\n**Business rules to port exactly (see BUSINESS_RULES.md):** ' + (', '.join(RULES.get(m,[])) or 'none existing') + '\n')
    scr=COMP.get(m,[])
    p.append('**Screens to switch behind the flag (components, see SCREENS.md):** ' + (', '.join(scr) or 'none existing') + (' ; shared: FacilityManagementHub tabs' if m in ('workforce','revenue_cycle','platform') else '') + '\n')
    p.append('**Workflows (WORKFLOWS.md):** ' + '; '.join(WFS.get(m,[])) + '\n')
    p.append('**Known defects to fix (failing test first):**\n' + '\n'.join('- '+b for b in BUGS.get(m,[])) + '\n')
    gaps=[f"{r[0]} {r[1]}" for r in rows if r[2]==m and not r[3].startswith(('Built','Exists')) ]
    p.append('**Not in TS today (Pass 5 candidates after the conversion is done, do NOT block "done" for the conversion):** ' + ('; '.join(gaps) or 'none') + '\n')
p.append('## FacilityManagementHub split (shared screen)\n\n'+SHARED['FacilityManagementHub']+'\n')
p.append('## Express server (server.ts) and Firestore -> Java\n\nThe 18 endpoints and 11 Firestore collections map to: research_ctms (exports, pipelines, licensing, salts, jobs), analytics_ai (scrub-notes-ner, scrubbing logs), platform (health, step-up MFA, FHIR ingest + dead letters, users/admins). Each endpoint keeps its characterization test (PR 8) until the Java equivalent passes the same test.\n')
open(D+'/PASS_3_PLAN.md','w').write('\n'.join(p))

# --------------- assemble SCREENS / ENTITIES
scr=open(D+'/_generated_screens.md').read()
# add purpose + read/write split
def rw(calls):
    r=[c for c in calls if re.match(r'(get|is|search|calculate|evaluate|export|generate|run|ping)',c)]
    w=[c for c in calls if c not in r]; return r,w
hdr=['# SCREENS\n','One row per navigation tab and per component. **Purpose** = menu label / component role; **Read/Write** is a heuristic split of engine calls by method-name prefix (`get*`, `is*`, `search*`, `calculate*`, `evaluate*`, `export*`, `generate*` = read; everything else = write). Domain types = types from `src/types` referenced by the component (word match; may over-include).\n',
     'Module column = target domain module for Pass 3 (COMP table in scripts/inventory/gen_matrix.py).\n']
modof={c:m for m,cs in COMP.items() for c in cs}
src=scr.split('## 2. Components')[0].replace('# SCREENS (generated section)\n','')
comps=[]
sect2=['## 2. Components (purpose, module, roles, reads, writes)\n','| Component | Lines | Target module | Roles that can reach it (via sidebar) | Role checks inside | Engine reads | Engine writes | Domain types |','|---|---|---|---|---|---|---|---|']
tabs_by_comp=collections.defaultdict(set)
for m in re.finditer(r'^\| `([\w-]+)` \| (\w+) \| .*? \| (.*?) \| (\d+|—) \|$',src,re.M):
    if m.group(2)!='(none)': tabs_by_comp[m.group(2)].update(x.strip() for x in m.group(3).split(',') if x.strip() and x.strip()!='—')
for m in re.finditer(r'^\| (\w+) \| `src/components/\w+\.tsx` \| (\d+) \| (.*?) \| (.*?) \| (.*?) \|$',scr,re.M):
    name,ln,rc,calls,types=m.groups(); cl=re.findall(r'`(\w+)`',calls); r,w=rw(cl)
    sect2.append(f"| {name} | {ln} | {modof.get(name,'(shared/sub-component)' if name not in SHARED else 'split')} | {', '.join(sorted(tabs_by_comp.get(name,[]))) or 'sub-component / modal'} | {rc} | {', '.join('`%s`'%x for x in r) or '—'} | {', '.join('`%s`'%x for x in w) or '—'} | {types} |")
open(D+'/SCREENS.md','w').write('\n'.join(hdr)+'\n'+src.strip()+'\n\n'+'\n'.join(sect2)+'\n')
ent=gen_ent.replace('# ENTITIES (generated section)','# ENTITIES')
ent+= '\n\n## 4. Firestore collections (server side, firestore.rules)\n\n`test/connection`, `users`, `admins`, `patients`, `pharmacyDispensations`, `studyProtocolSalts`, `deidentificationPipelines`, `scrubbingLogs`, `licensingAgreements`, `fhirDeadLetters`, `exportJobs` (11 matches; field validators in firestore.rules `isValid*` functions). Overlap with local entities: patients (Patient subset + facilityId), pharmacyDispensations (IngestedPharmacyRecord), studyProtocolSalts, deidentificationPipelines, scrubbingLogs, licensingAgreements, fhirDeadLetters. **Schema drift** between rule validators, `firebase-blueprint.json` and the TypeScript types must be reconciled per collection in Pass 3 research_ctms/platform (not itemised here; see firebase-blueprint.json vs types).\n\n## 5. Seed/demo data that must be neutralised\n\nINITIAL_* constants (src/db/*.ts) and INITIAL_USERS contain real-looking facility names (e.g. district hospital and CMA names), MINSANTE ids and person names. Per decision these become DEMO data in tenant `ten_opes_demo_sandbox` with neutral names; no real names may be seeded into Java migrations.\n'
open(D+'/ENTITIES.md','w').write(ent)
print('ok',len(rows),'checklist rows;',tot,'collections')
