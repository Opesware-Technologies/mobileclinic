import { describe, expect, it } from 'vitest';
import { checkIdentifiedExportMfa, isMfaRefusal, mfaSignInAgainMessage, pickFacilityMessage } from '../api/identifiedExportMfa';
import { ApiProblem } from '../api/opesClient';

describe('identified export relies on the identity provider MFA', () => {
  it('allows only when the server says the sign-in used a second factor; fails closed otherwise', async () => {
    expect(await checkIdentifiedExportMfa({ me: async () => ({ mfaVerified: true }) })).toBe('allowed');
    expect(await checkIdentifiedExportMfa({ me: async () => ({ mfaVerified: false }) })).toBe('mfa_required');
    expect(await checkIdentifiedExportMfa({ me: async () => ({}) })).toBe('mfa_required');
    expect(await checkIdentifiedExportMfa({ me: async () => { throw new Error('down'); } })).toBe('mfa_required');
  });
  it('without a Java runtime the offline behaviour is kept (nothing is called)', async () => {
    expect(await checkIdentifiedExportMfa(null)).toBe('offline');
  });
  it('recognises a server refusal for missing MFA', () => {
    expect(isMfaRefusal(new ApiProblem(403, { status: 403, detail: 'MFA step-up required' }))).toBe(true);
    expect(isMfaRefusal(new ApiProblem(403, { status: 403, detail: 'role not permitted' }))).toBe(false);
    expect(isMfaRefusal(new ApiProblem(409, { status: 409, detail: 'mfa' }))).toBe(false);
    expect(isMfaRefusal(new Error('mfa'))).toBe(false);
  });
  it('says "sign in again with two-factor" in English and French', () => {
    expect(mfaSignInAgainMessage('en')).toMatch(/two-factor/);
    expect(mfaSignInAgainMessage('fr')).toMatch(/deux facteurs/);
    expect(pickFacilityMessage('fr').title).toBe('Choisissez un établissement');
    expect(pickFacilityMessage('en').title).toBe('Pick one facility');
  });
});
