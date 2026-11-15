#!/usr/bin/env python3
"""Writes src/api/clinicalModules.generated.ts from openapi/opes-v1.json: the 17 PATIENT-BOUND clinical form modules (blueprint modules
4, 6, 13, 15, 17, 20, 22, 24-33). Everything that the contract states is derived from it (paths, form kinds, status / stage lists, the update,
transition / advance / sign / withdraw operations, outcome codes, report endpoints, signatory roles, optional patient, linked patient, regimen
link). Only two kinds of fact are NOT in the contract and are written here with their source: the role sets (placeholders D37, copied from the
module's Java spec classes named below) and the blood-unit "reference required" flag (BloodBankRecords.UNITS). A vitest re-derives the registry
from the spec, so drift fails the build."""
import json, re, sys

d = json.load(open('openapi/opes-v1.json'))
S, P = d['components']['schemas'], d['paths']
SP = '/api/v1/specialties'
RW = ['admin', 'clinician']
CL = ['clinician']

# (blueprint number, flag key, [(collection id, path, shape, read, write, step)], role source)
SPEC_FORMS = lambda m, base: [('records', f'{SP}/{base}/records', 'specialty', RW, CL, [])]
MODULES = [
    (4, 'consent', [('records', '/api/v1/patient-access/consent-records', 'staged', RW, RW, RW)]),
    (6, 'clinician_inbox', [('tasks', '/api/v1/outpatient-clinical/clinician-inbox-tasks', 'inbox', RW, RW, CL)]),
    (13, 'anatomic_pathology', [('records', '/api/v1/diagnostics/pathology-records', 'staged', RW, CL, CL)]),
    (15, 'procedure_diagnostics', [('records', '/api/v1/diagnostics/procedure-records', 'staged', RW, CL, CL)]),
    (17, 'blood_bank', [('units', '/api/v1/diagnostics/blood-bank/units', 'clinical', RW, RW, []),
                        ('forms', '/api/v1/diagnostics/blood-bank/form-records', 'clinical', RW, CL, [])]),
    (20, 'emergency', [('visits', '/api/v1/outpatient-clinical/emergency/visits', 'clinical', RW, CL, CL),
                       ('forms', '/api/v1/outpatient-clinical/emergency/form-records', 'clinical', RW, CL, [])]),
    (22, 'theatre', [('cases', '/api/v1/inpatient-acute/theatre/cases', 'clinical', RW, CL, CL),
                     ('forms', '/api/v1/inpatient-acute/theatre/form-records', 'clinical', RW, CL, [])]),
    (24, 'neonatal', [('forms', '/api/v1/inpatient-acute/neonatal/form-records', 'clinical', RW, CL, [])]),
    (25, 'dental', SPEC_FORMS('dental', 'dental')),
    (26, 'ophthalmology', SPEC_FORMS('ophthalmology', 'ophthalmology')),
    (27, 'ent', SPEC_FORMS('ent', 'ent')),
    (28, 'oncology', SPEC_FORMS('oncology', 'oncology')),
    (29, 'nephrology', SPEC_FORMS('nephrology', 'nephrology')),
    (30, 'cardiology', SPEC_FORMS('cardiology', 'cardiology')),
    (31, 'neurology', SPEC_FORMS('neurology', 'neurology')),
    (32, 'behavioural_health', SPEC_FORMS('behavioural_health', 'behavioural-health')),
    (33, 'rehabilitation', SPEC_FORMS('rehabilitation', 'rehabilitation')),
]
# Source of the role sets: ConsentRegister/PathologyRegister/ProcedureRegister (Spec read/write/sign roles), ClinicianInboxTasksController,
# BloodBankRecords/EmergencyRecords/TheatreRecords/NeonatalRecords (ClinicalRecordSpec read/write roles), SpecialtyModule + *Forms (clinicforms)
# WRITE_ROLES / READ_ROLES, RegimenCatalogueService (regimen write = admin).
REGIMEN_WRITE = ['admin']
BLOOD_PATIENT_OPTIONAL_ALL = 'blood_bank'   # BloodBankRecords: patientRequired = false for both collections


def ref(s):
    return S[s['$ref'].split('/')[-1]] if '$ref' in s else s


def body_schema(op):
    return ref(op['requestBody']['content']['application/json']['schema'])


def qparam(op, name):
    for p in op.get('parameters', []):
        if p.get('name') == name:
            return p['schema']
    return None


def enum_of(sch):
    return list(sch['enum']) if sch and 'enum' in sch else []


def derive_collection(module, cid, path, shape, read, write, step):
    lst, one = P[path]['get'], P.get(path + '/{id}', {})
    post = P[path]['post']
    req = body_schema(post)
    kind_param = 'kind' if shape == 'clinical' else ('formType' if shape != 'inbox' else None)
    kinds = enum_of(req['properties'].get(kind_param)) if kind_param else []
    status_param = 'status' if qparam(lst, 'status') else ('stage' if qparam(lst, 'stage') else None)
    statuses = enum_of(qparam(lst, status_param)) if status_param else []
    step_op = None
    for suffix, name in (('/transition', 'transition'), ('/advance', 'advance'), ('/sign', 'sign')):
        if path + '/{id}' + suffix in P:
            step_op = (name, P[path + '/{id}' + suffix]['post'])
    outcomes = []
    if step_op and step_op[0] == 'transition':
        m = re.search(r'requires outcome \(([a-z_, ]+)\)', step_op[1].get('description', ''))
        outcomes = [x.strip() for x in m.group(1).split(',')] if m else []
    text = ' '.join([post.get('description', ''), lst.get('description', '')] + [str(v.get('description', '')) for v in req['properties'].values()])
    sentences = re.split(r'(?<=[.;])\s+|\n', text)
    optional = list(kinds) if module == BLOOD_PATIENT_OPTIONAL_ALL else [
        k for k in kinds if any(k in s and ('facility-level' in s or 'without a patient' in s) for s in sentences)]
    sig = []
    if step_op and step_op[0] == 'advance':
        adv = body_schema(step_op[1])
        if 'signatories' in adv['properties']:
            sig = [r for r in enum_of(ref(ref(adv['properties']['signatories'])['items'])['properties']['role']) if r != 'none']
    out = {
        'id': cid, 'path': path, 'shape': shape, 'kindParam': kind_param, 'kinds': kinds, 'statusParam': status_param, 'statuses': statuses,
        'update': 'put' in one, 'step': step_op[0] if step_op else None, 'outcomes': outcomes, 'withdraw': (path + '/{id}/withdraw') in P,
        'patientOptional': optional, 'signatoryRoles': sig, 'linkedPatient': 'linkedPatientId' in req['properties'],
        'formVersion': 'formVersion' in req['properties'], 'regimenLink': 'regimenId' in req['properties'],
        'referenceRequired': module == 'blood_bank' and cid == 'units',
        'read': read, 'write': write, 'stepRoles': step,
    }
    if shape == 'inbox':
        out['taskTypes'] = enum_of(req['properties']['taskType'])
        out['priorities'] = enum_of(req['properties']['priority'])
    return out


def derive_report(path, shape):
    base = path.rsplit('/', 1)[0] if shape == 'specialty' else path
    for suffix, kind in (('/reports/activity', 'activity'), ('/reports/record-counts', 'record-counts'), ('/summary', 'summary')):
        p = base + suffix
        if p in P:
            op = P[p]['get']
            fmt = (qparam(op, 'from') or {}).get('format')
            return {'path': p, 'kind': kind, 'dates': fmt}
    return None


mods = []
for num, key, cols in MODULES:
    collections = [derive_collection(key, *c) for c in cols]
    first = cols[0]
    report = derive_report(first[1], first[2])
    regimens = None
    if key == 'oncology':
        regimens = f'{SP}/oncology/regimens'
        assert regimens in P
    mods.append({'module': key, 'number': num, 'collections': collections, 'report': report, 'regimens': regimens})

lines = ['/* GENERATED by scripts/generate-clinical-modules.py from openapi/opes-v1.json. Do not edit by hand. */',
         "export type ClinicalShape = 'clinical' | 'specialty' | 'staged' | 'inbox';",
         'export interface GeneratedClinicalCollection {',
         '  id: string; path: string; shape: ClinicalShape; kindParam: string | null; kinds: string[]; statusParam: string | null; statuses: string[];',
         "  update: boolean; step: 'transition' | 'advance' | 'sign' | null; outcomes: string[]; withdraw: boolean; patientOptional: string[]; signatoryRoles: string[];",
         '  linkedPatient: boolean; formVersion: boolean; regimenLink: boolean; referenceRequired: boolean; read: string[]; write: string[]; stepRoles: string[];',
         '  taskTypes?: string[]; priorities?: string[];',
         '}',
         "export interface GeneratedClinicalReport { path: string; kind: 'activity' | 'record-counts' | 'summary'; dates: string | null }",
         'export interface GeneratedClinicalModule { module: string; number: number; collections: GeneratedClinicalCollection[]; report: GeneratedClinicalReport | null; regimens: string | null }',
         f"export const CLINICAL_REGIMEN_WRITE_ROLES: string[] = {json.dumps(REGIMEN_WRITE)};",
         'export const GENERATED_CLINICAL_MODULES: GeneratedClinicalModule[] = ' + json.dumps(mods, indent=2) + ';']
txt = '\n'.join(lines).replace('"', "'") + '\n'
open(sys.argv[1] if len(sys.argv) > 1 else 'src/api/clinicalModules.generated.ts', 'w').write(txt)
print(len(mods), 'modules', sum(len(m['collections']) for m in mods), 'collections')
