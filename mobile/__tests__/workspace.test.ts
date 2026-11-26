/** Services-based workspaces: filters with and without a server workspace, pharmacy/lab views, pharmacy_assistant, demo facility types. */
import fs from 'fs';
import path from 'path';
import { ApiProblem } from '../src/api/problem';
import { canOpen, canSee, experienceFor, mapServerRoles, ROLE_LABELS, staffTabsFor, workQueuesFor, type AppRole } from '../src/auth/roles';
import { DEMO_FACILITY_TYPES, DEMO_ROLES, demoAwareFetch, demoFacilityType, endDemo, startDemo } from '../src/demo/demo';
import { homeRole, PLAN } from '../src/home/plan';
import { homeEn, homeFr } from '../src/home/strings';
import { resolveWorkspace, TYPE_DEFAULTS } from '../src/workspace/catalogue';
import { fetchWorkspace } from '../src/workspace/hooks';
import { orderHome, quickActionInWorkspace, screenInWorkspace, workspaceFacility } from '../src/workspace/logic';

jest.mock('../src/AppProvider', () => ({ useApp: jest.fn() }));
jest.mock('../src/shell/hooks', () => ({ useFacilityNames: jest.fn() }));

const ws = (type: Parameters<typeof resolveWorkspace>[1], roles: AppRole[]) => resolveWorkspace('F1', type, roles);
afterEach(() => endDemo());

describe('fallback (no workspace: endpoint missing or 404)', () => {
  it('keeps the current role-only behaviour', () => {
    for (const r of ['clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'admin'] as AppRole[]) {
      expect(staffTabsFor([r], null)).toEqual(staffTabsFor([r]));
      expect(workQueuesFor([r], null)).toEqual(workQueuesFor([r]));
      expect(canSee([r], 'emar', null)).toBe(canOpen([r], 'emar'));
    }
    expect(screenInWorkspace(undefined, 'emar')).toBe(true);
    expect(orderHome(PLAN.clinician, null)).toBe(PLAN.clinician);
  });
  it('treats 404 and 403 as "no workspace" and rethrows other errors', async () => {
    const problem = (status: number) => new ApiProblem(status, { title: 'x', status } as never);
    await expect(fetchWorkspace(() => Promise.reject(problem(404)), 'F1')).resolves.toBeNull();
    await expect(fetchWorkspace(() => Promise.reject(problem(403)), 'F1')).resolves.toBeNull();
    await expect(fetchWorkspace(() => Promise.reject(problem(500)), 'F1')).rejects.toBeInstanceOf(ApiProblem);
  });
});

describe('workspace by facility type', () => {
  it('hospital (every service) shows what roles alone show: no regression', () => {
    for (const r of ['clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'admin'] as AppRole[]) {
      expect(staffTabsFor([r], ws('hospital', [r]))).toEqual(staffTabsFor([r]));
      expect(workQueuesFor([r], ws('hospital', [r]))).toEqual(workQueuesFor([r]));
    }
    expect(orderHome(PLAN.clinician, ws('hospital', ['clinician'])).map((s) => s.id)).toEqual(PLAN.clinician.map((s) => s.id));
  });
  it('pharmacy-only staff never see wards, eMAR or beds', () => {
    for (const r of ['pharmacist', 'triage_nurse', 'clinician', 'admin'] as AppRole[]) {
      const w = ws('pharmacy', [r]);
      expect(canSee([r], 'emar', w)).toBe(false);
      expect(canSee([r], 'wristbandIssue', w)).toBe(false);
      expect(workQueuesFor([r], w)).not.toContain('admission');
      expect(orderHome(PLAN.triage_nurse, w)).toEqual([]);
    }
    const ph = ws('pharmacy', ['pharmacist']);
    expect(canSee(['pharmacist'], 'pharmacyQueue', ph)).toBe(true);
    expect(workQueuesFor(['pharmacist'], ph)).toEqual(['pharmacy']);
    expect(orderHome(PLAN.pharmacist, ph).map((s) => s.id)).toEqual(['s_dispense', 's_verifyStat']);
    expect(staffTabsFor(['clinician'], ws('pharmacy', ['clinician']))).not.toContain('inbox');
  });
  it('lab-only staff see lab screens', () => {
    const w = ws('laboratory', ['lab_technician']);
    expect(canSee(['lab_technician'], 'labWorklist', w)).toBe(true);
    expect(canSee(['lab_technician'], 'pharmacyQueue', w)).toBe(false);
    expect(workQueuesFor(['lab_technician'], w)).toEqual(['lab']);
    expect(orderHome(PLAN.lab_technician, w).length).toBe(PLAN.lab_technician.length);
    expect(quickActionInWorkspace(w, 'qa_scan')).toBe(true);
    expect(quickActionInWorkspace(w, 'qa_handovers')).toBe(false);
    const dx = ws('diagnostic_centre', ['admin']);
    expect(workQueuesFor(['admin'], dx)).toEqual(['lab', 'imaging', 'cashier']);
  });
  it('clinic: no wards; the clinician sees today’s clinic first', () => {
    const w = ws('clinic', ['clinician']);
    expect(canSee(['clinician'], 'emar', w)).toBe(false);
    expect(canSee(['clinician'], 'inbox', w)).toBe(true);
    expect(orderHome(PLAN.clinician, w).map((s) => s.id)).toEqual(['s_criticalResults', 's_todayClinic', 's_toSign', 's_myPatients', 's_urgentChats', 's_deteriorating']);
  });
  it('type defaults follow the owner-approved matrix', () => {
    expect(TYPE_DEFAULTS.pharmacy).toEqual(['pharmacy_dispensing']);
    expect(TYPE_DEFAULTS.diagnostic_centre).toEqual(['laboratory', 'imaging']);
    expect(TYPE_DEFAULTS.hospital).toHaveLength(13);
  });
  it('picks the facility the workspace is fetched for', () => {
    expect(workspaceFacility('F2', ['F1', 'F2'])).toBe('F2');
    expect(workspaceFacility(null, ['*'], [{ facilityId: 'F9' }])).toBe('F9');
    expect(workspaceFacility(null, ['F1'])).toBe('F1');
    expect(workspaceFacility(null, ['*'])).toBeNull();
  });
});

describe('pharmacy_assistant (D6)', () => {
  it('is a mapped practitioner role with EN/FR labels', () => {
    expect(mapServerRoles(['pharmacy_assistant'])).toEqual(['pharmacy_assistant']);
    expect(experienceFor(['pharmacy_assistant'])).toBe('practitioner');
    expect(ROLE_LABELS.pharmacy_assistant.fr).toBeTruthy();
    expect(homeRole(['pharmacy_assistant'])).toBe('pharmacy_assistant');
  });
  it('gets a pharmacy-only view: counter queue, no clinical screens, no verification', () => {
    const r: AppRole[] = ['pharmacy_assistant'];
    expect(canOpen(r, 'pharmacyQueue')).toBe(true);
    for (const x of ['patients', 'encounter', 'emar', 'triage', 'labWorklist', 'resultAck', 'inbox', 'roleDashboard'] as const) expect(canOpen(r, x)).toBe(false);
    expect(workQueuesFor(r)).toEqual(['pharmacy']);
    expect(PLAN.pharmacy_assistant.map((s) => s.id)).not.toContain('s_verifyStat');
    expect(orderHome(PLAN.pharmacy_assistant, ws('pharmacy', r)).map((s) => s.id)).toEqual(['s_dispense', 's_counterSales']);
    // the verify action on the prescription screen is shown to pharmacists only
    const detail = fs.readFileSync(path.join(__dirname, '..', 'app', '(staff)', 'pharmacy', '[id].tsx'), 'utf8');
    expect(detail).toMatch(/canVerify\(r\.order\) && isPharmacist \?/);
  });
  it('has EN and FR home strings', () => { expect(homeEn.s_counterSales).toBeTruthy(); expect(homeFr.s_counterSales).toBeTruthy(); });
});

describe('demo facility types', () => {
  it('offers Hospital, Clinic, Pharmacy and Diagnostic centre beside the roles, with pharmacy_assistant', () => {
    expect(DEMO_FACILITY_TYPES.map((f) => f.type)).toEqual(['hospital', 'clinic', 'pharmacy', 'diagnostic_centre']);
    expect(DEMO_FACILITY_TYPES.every((f) => f.en && f.fr)).toBe(true);
    expect(DEMO_ROLES.map((r) => r.role)).toContain('pharmacy_assistant');
    const login = fs.readFileSync(path.join(__dirname, '..', 'app', 'login.tsx'), 'utf8');
    expect(login).toMatch(/<SelectField label=\{t\('demoFacilityType'\)\}/);
    expect(login).toMatch(/startDemoSession\(demoRole, demoType\)/);
  });
  it('serves the workspace of the chosen type on-device', async () => {
    startDemo('pharmacist', 'pharmacy');
    expect(demoFacilityType()).toBe('pharmacy');
    const res = await demoAwareFetch(jest.fn() as never)('https://example.invalid/api/v1/platform/workspace?facilityId=FAC-DEMO-1', {});
    const body = await res.json();
    expect(body.facilityType).toBe('pharmacy');
    expect(body.mobile.screens).not.toContain('emar');
    expect(body.mobile.queues).toEqual(['pharmacy']);
    endDemo();
    expect(demoFacilityType()).toBe('hospital');
  });
});

describe('Codex #355 review', () => {
  it('"All facilities" with several facilities in scope: role-only (null), never the first facility', () => {
    expect(workspaceFacility(null, ['F-PHARMACY', 'F-HOSPITAL'])).toBeNull();
    expect(workspaceFacility('*', ['F-PHARMACY', 'F-HOSPITAL'])).toBeNull();
    expect(workspaceFacility(null, ['*'], [{ facilityId: 'F1' }, { facilityId: 'F2' }])).toBeNull();
    expect(workspaceFacility(null, ['*', 'F1'])).toBeNull();
    expect(workspaceFacility(null, ['F1'])).toBe('F1');
  });
  it('screens the workspace catalogue does not know (achievements, nfcTap) stay visible by role in any workspace', () => {
    const ws = resolveWorkspace('F1', 'pharmacy', ['pharmacist']);
    expect(screenInWorkspace(ws, 'achievements')).toBe(true);
    expect(screenInWorkspace(ws, 'nfcTap')).toBe(true);
    expect(screenInWorkspace(ws, 'emar')).toBe(false); // known and not offered at a pharmacy
    const hosp = resolveWorkspace('F1', 'hospital', ['clinician']);
    expect(canSee(['clinician'], 'achievements', hosp)).toBe(true);
    expect(canSee(['clinician'], 'nfcTap', hosp)).toBe(true);
  });
});
