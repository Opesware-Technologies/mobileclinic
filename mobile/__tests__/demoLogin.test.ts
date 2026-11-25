/** Login screen: in-app form is the default; website sign-in is a secondary link; runtime demo never touches the real server. */
import fs from 'fs';
import path from 'path';
import { experienceFor } from '../src/auth/roles';
import { DEMO_ROLES, demoAwareFetch, demoAwareTokens, demoTokens, endDemo, isDemo, isDemoRefreshToken, startDemo } from '../src/demo/demo';

const login = fs.readFileSync(path.join(__dirname, '..', 'app', 'login.tsx'), 'utf8');
const REAL = 'https://medicabria.com';

afterEach(() => endDemo());

describe('login screen', () => {
  it('renders the in-app form by default (no browser-only early return)', () => {
    expect(login).not.toMatch(/kind="primary"[^>]*BrowserSignIn|BrowserSignIn kind="primary"/);
    expect(login).toMatch(/<IdentifierField/);
    expect(login).toMatch(/<PasswordField/);
    expect(login).toMatch(/<OtpBoxes/);
  });
  it('keeps website sign-in only as a secondary link with helper text', () => {
    expect(login).toMatch(/SHOW_WEBSITE_SIGNIN_LINK \? \(/);
    expect(login).toMatch(/<BrowserSignIn kind="tertiary" title=\{t\('browserFallback'\)\}/);
    expect(login).toMatch(/t\('browserHelp'\)/);
    expect(login.indexOf('<PasswordField')).toBeLessThan(login.indexOf('<BrowserSignIn'));
  });
  it('shows the clinic code field for staff IDs', () => expect(login).toMatch(/staffId \? <ClinicCodeField/));
  it('has a "Try a demo" section with a role select and a start button', () => {
    expect(login).toMatch(/<SelectField label=\{t\('demoRole'\)\}/);
    expect(login).toMatch(/t\('demoStart'\)/);
  });
});

describe('demo picker', () => {
  it('lists practitioner roles and the patient, all supported by the app, with EN and FR labels', () => {
    const roles = DEMO_ROLES.map((r) => r.role);
    expect(roles).toEqual(expect.arrayContaining(['clinician', 'triage_nurse', 'pharmacist', 'lab_technician', 'radiographer', 'cashier', 'admin', 'patient']));
    for (const r of DEMO_ROLES) {
      expect(experienceFor([r.role])).not.toBe('unsupported');
      expect(r.en && r.fr).toBeTruthy();
    }
    expect(experienceFor(['patient'])).toBe('patient');
  });
});

describe('runtime demo session', () => {
  it('never calls the real base URL while active; demoFetch answers with synthetic data', async () => {
    const real = jest.fn(async () => new Response('{}'));
    const f = demoAwareFetch(real as unknown as typeof fetch);
    startDemo('clinician');
    expect(isDemo()).toBe(true);
    for (const p of ['/api/v1/identity/me', '/api/v1/workforce/staff-profiles/me', '/api/v1/workforce/my-shifts', '/api/v1/practitioner-dashboard']) {
      const r = await f(`${REAL}${p}`);
      expect(r.status).toBe(200);
    }
    await f(`${REAL}/api/v1/auth/native/start`, { method: 'POST', body: '{}' });
    expect(real).not.toHaveBeenCalled();
    endDemo();
    await f(`${REAL}/api/v1/identity/me`);
    expect(real).toHaveBeenCalledTimes(1);
  });
  it('uses distinct demo tokens that are never refreshed or revoked at the real server', async () => {
    startDemo('patient');
    const t = demoTokens();
    expect(isDemoRefreshToken(t.refreshToken)).toBe(true);
    expect(JSON.parse(Buffer.from(t.accessToken.split('.')[1]!, 'base64url').toString())).toMatchObject({ demo: true, realm_access: { roles: ['patient'] } });
    const real = { refresh: jest.fn(), revoke: jest.fn() };
    const ep = demoAwareTokens(real);
    await ep.refresh(t.refreshToken!);
    await ep.revoke(t.refreshToken!);
    endDemo();
    await expect(ep.refresh(t.refreshToken!)).rejects.toThrow(); // left-over demo token after sign-out / app kill: session ends
    expect(real.refresh).not.toHaveBeenCalled();
    expect(real.revoke).not.toHaveBeenCalled();
  });
});
