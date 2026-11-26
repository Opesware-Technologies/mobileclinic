import { ApiProblem } from '../problem';
import { applyApiFlags, featureOn, isFeatureOff, moduleOfPath, moduleOn, noteFeatureOff, resetCapabilities, snapshotCapabilities } from '../capabilities';
import { canOpen, roleAllows, staffTabsFor } from '../../auth/roles';

const flagOff = new ApiProblem(404, { type: 'https://opeshealth.example/problems/not-found', title: 'NOT_FOUND', status: 404, detail: 'module API not enabled for this tenant' });
const recordMissing = new ApiProblem(404, { type: 'https://opeshealth.example/problems/not-found', title: 'NOT_FOUND', status: 404, detail: 'patient not found' });

beforeEach(() => resetCapabilities());

describe('isFeatureOff', () => {
  it('module gate 404 (with a problem type) is "switched off"', () => expect(isFeatureOff(flagOff)).toBe(true));
  it('bare framework 404 and 501 are "not offered"', () => {
    expect(isFeatureOff(new ApiProblem(404, { status: 404, title: 'Not Found' }))).toBe(true);
    expect(isFeatureOff(new ApiProblem(404, { type: 'about:blank', status: 404 }))).toBe(true);
    expect(isFeatureOff(new ApiProblem(501, { status: 501 }))).toBe(true);
  });
  it('a missing record, 403 and 500 are not', () => {
    expect(isFeatureOff(recordMissing)).toBe(false);
    expect(isFeatureOff(new ApiProblem(403, { status: 403 }))).toBe(false);
    expect(isFeatureOff(new ApiProblem(500, { status: 500 }))).toBe(false);
    expect(isFeatureOff(new Error('x'))).toBe(false);
  });
});

describe('moduleOfPath', () => {
  it.each([
    ['/api/v1/workforce/my-shifts/today', 'workforce'],
    ['/api/v1/workforce/my-achievements', 'mobile_practitioner'],
    ['/api/v1/patient-engagement/clinical-messaging/conversations?x=1', 'secure_comms'],
    ['/api/v1/patient-engagement/portal/patients/p1/messages', 'patient_engagement'],
    ['/api/v1/orders-medication/emar/administrations', 'emar'],
    ['/api/v1/orders-medication/prescription-orders', 'orders_medication'],
    ['/api/v1/outpatient-clinical/clinician-inbox-tasks/summary', 'clinician_inbox'],
    ['/api/v1/outpatient-clinical/practitioner-dashboard', 'mobile_practitioner'],
    ['/api/v1/outpatient-clinical/patients/p1/progress-notes', 'mobile_practitioner'],
    ['/api/v1/outpatient-clinical/patients/p1/vitals-history', 'outpatient_clinical'],
    ['/api/v1/patient-access/patients/p1/banner', 'mobile_practitioner'],
    ['/api/v1/patient-access/patients/p1', 'patient_access'],
    ['/api/v1/platform/my-notifications', 'mobile_practitioner'],
    ['/api/v1/platform/identity/me', null],
  ])('%s -> %s', (p, m) => expect(moduleOfPath(p)).toBe(m));
});

describe('capability store', () => {
  it('unknown = shown', () => { expect(featureOn('shifts')).toBe(true); expect(moduleOn('secure_comms')).toBe(true); });
  it('applies GET /platform/api-flags', () => {
    expect(applyApiFlags({ flags: { workforce: false, secure_comms: false, patient_access: true } })).toBe(true);
    expect(featureOn('shifts')).toBe(false);
    expect(featureOn('messaging')).toBe(false);
    expect(featureOn('patients')).toBe(true);
    expect(featureOn('lab')).toBe(true); // absent from the list: not known to be off
  });
  it('ignores a malformed body', () => { expect(applyApiFlags({ nope: 1 })).toBe(false); expect(applyApiFlags(null)).toBe(false); expect(snapshotCapabilities().source).toBe('none'); });
  it('learns from a module-gate 404 only', () => {
    noteFeatureOff('/api/v1/patient-access/patients/p9', recordMissing);
    expect(featureOn('patients')).toBe(true);
    noteFeatureOff('/api/v1/workforce/my-shifts/today', new ApiProblem(404, { status: 404 }));
    expect(featureOn('shifts')).toBe(true);
    noteFeatureOff('/api/v1/workforce/my-shifts/today', flagOff);
    expect(featureOn('shifts')).toBe(false);
    expect(snapshotCapabilities().source).toBe('learned');
  });
  it('a server "on" is not overridden by a guess', () => {
    applyApiFlags({ flags: { workforce: true } });
    noteFeatureOff('/api/v1/workforce/my-shifts', flagOff);
    expect(featureOn('shifts')).toBe(true);
  });
  it('reset forgets everything (sign-out / other account)', () => {
    applyApiFlags({ flags: { workforce: false } });
    resetCapabilities();
    expect(featureOn('shifts')).toBe(true);
  });
});

describe('canOpen honours the clinic switches; roles unchanged', () => {
  it('hides screens of a switched-off module but keeps the role answer', () => {
    expect(canOpen(['clinician'], 'inbox')).toBe(true);
    applyApiFlags({ flags: { clinician_inbox: false, mobile_practitioner: false } });
    expect(canOpen(['clinician'], 'inbox')).toBe(false);
    expect(roleAllows(['clinician'], 'inbox')).toBe(true);
    expect(canOpen(['clinician'], 'handover')).toBe(false);
    expect(canOpen(['clinician'], 'dashboard')).toBe(true);
    expect(staffTabsFor(['clinician'])).not.toContain('inbox');
  });
  it('never widens a role', () => {
    applyApiFlags({ flags: { clinician_inbox: true } });
    expect(canOpen(['cashier'], 'inbox')).toBe(false);
  });
});
