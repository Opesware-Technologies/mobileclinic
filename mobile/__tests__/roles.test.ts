import { canOpen, experienceFor, mapServerRoles, rolesFromClaims, staffTabsFor, workQueuesFor } from '../src/auth/roles';

describe('role routing', () => {
  it('maps realm roles and drops unknown ones', () => {
    expect(mapServerRoles(['Clinician', 'offline_access', 'patient'])).toEqual(['clinician', 'patient']);
    expect(rolesFromClaims({ realm_access: { roles: ['pharmacist', 1] } })).toEqual(['pharmacist']);
    expect(rolesFromClaims({})).toEqual([]);
  });
  it('chooses the experience: staff wins over patient; back-office only is unsupported', () => {
    expect(experienceFor(['patient'])).toBe('patient');
    expect(experienceFor(['clinician', 'patient'])).toBe('practitioner');
    expect(experienceFor(['accountant'])).toBe('unsupported');
    expect(experienceFor([])).toBe('unsupported');
  });
  it('mirrors server role sets per screen', () => {
    expect(canOpen(['triage_nurse'], 'patients')).toBe(false); // GET /patient-access/patients: admin, clinician, saas_admin
    expect(canOpen(['triage_nurse'], 'triage')).toBe(true);
    expect(canOpen(['triage_nurse'], 'emar')).toBe(true);
    expect(canOpen(['pharmacist'], 'emar')).toBe(false);
    expect(canOpen(['lab_technician'], 'labWorklist')).toBe(true);
    expect(canOpen(['cashier'], 'inbox')).toBe(false);
  });
  it('builds at most five tabs per role', () => {
    // notifications live behind the header bell; Inbox is the clinical task list (clinician / admin)
    expect(staffTabsFor(['triage_nurse'])).toEqual(['home', 'patients', 'tasks', 'more']);
    expect(staffTabsFor(['pharmacist'])).not.toContain('inbox');
    expect(staffTabsFor(['clinician'])).toEqual(['home', 'patients', 'tasks', 'inbox', 'more']);
    for (const r of ['admin', 'pharmacist', 'cashier', 'radiographer'] as const) expect(staffTabsFor([r]).length).toBeLessThanOrEqual(5);
  });
  it('gives each role its work queues', () => {
    expect(workQueuesFor(['pharmacist'])).toEqual(['pharmacy']);
    expect(workQueuesFor(['radiographer'])).toEqual(['imaging']);
    expect(workQueuesFor(['admin'])).toHaveLength(7);
  });
});
