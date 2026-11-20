/** Staff profile: form validation/payload, photo pre-checks, endpoints (synthetic data only). */
import { photoTypeOf, staffApi, staffPaths } from '../src/staff/api';
import { checkPhoto, photoSource } from '../src/staff/photo';
import { draftOf, toUpdate, validate } from '../src/staff/profileForm';
import { sen, sfr } from '../src/staff/strings';
import type { StaffProfileView } from '../src/staff/types';

const base: StaffProfileView = {
  employeeId: 'e1', staffId: 'PHARM-000123', fullName: 'Test Pharmacist', title: 'Head Pharmacist', department: 'Pharmacy', staffRoleCode: 'pharmacist', facilityId: 'f1',
  specialty: 'Clinical pharmacy', hasPhoto: false, full: true, dateOfBirth: '1990-01-01', licenseNumber: 'LIC-TEST-1', licenseIssuingBody: 'Test Board', licenseExpiresOn: '2030-01-01',
  about: 'Synthetic bio', yearsOfExperience: 7, languages: ['English', 'French'], education: [{ degree: 'PharmD', institution: 'Test University', year: 2015 }],
  workHistory: [{ employer: 'Test Clinic', role: 'Pharmacist', from: '2016-01', to: null }], version: 3,
};

describe('profile form', () => {
  it('round-trips a profile to the update payload', () => {
    const d = draftOf(base);
    expect(validate(d, 2026)).toEqual({});
    expect(toUpdate(d)).toEqual({ about: 'Synthetic bio', education: base.education, workHistory: base.workHistory, languages: ['English', 'French'], yearsOfExperience: 7 });
  });
  it('flags a long bio, bad months, missing fields and odd years', () => {
    const d = draftOf(base);
    d.about = 'x'.repeat(1001);
    d.work.push({ employer: '', role: 'r', from: '2020-13', to: '2019-01' });
    d.education.push({ degree: 'BSc', institution: '', year: '15' });
    const e = validate(d, 2026);
    expect(e.about).toBe('sp_aboutTooLong');
    expect(e['work.1.employer']).toBe('sp_required');
    expect(e['work.1.from']).toBe('sp_badMonth');
    expect(e['edu.1.institution']).toBe('sp_required');
    expect(e['edu.1.year']).toBe('sp_badYear');
  });
  it('dedupes languages and nulls empty values', () => {
    const d = draftOf({ ...base, about: null, yearsOfExperience: null });
    d.languages = 'Fulfulde, English, , English';
    const u = toUpdate(d);
    expect(u.languages).toEqual(['Fulfulde', 'English']);
    expect(u.about).toBeNull();
    expect(u.yearsOfExperience).toBeNull();
  });
});

describe('photo pre-checks', () => {
  it('accepts jpeg/png up to 2 MB only', () => {
    expect(checkPhoto({ uri: 'file:///a.jpg', mimeType: 'image/jpeg', fileSize: 1000 })).toEqual({ ok: true, type: 'image/jpeg' });
    expect(checkPhoto({ uri: 'file:///a.png', mimeType: null })).toEqual({ ok: true, type: 'image/png' });
    expect(checkPhoto({ uri: 'file:///a.heic', mimeType: 'image/heic' })).toEqual({ ok: false, reason: 'type' });
    expect(checkPhoto({ uri: 'file:///a.jpg', mimeType: 'image/jpeg', fileSize: 2 * 1024 * 1024 + 1 })).toEqual({ ok: false, reason: 'size' });
    expect(photoTypeOf('image/gif', 'x.gif')).toBeNull();
  });
  it('sends the token as a header, never in the URL', () => {
    const src = photoSource(staffPaths.myPhoto, 'tok', 3);
    expect(src.uri).not.toContain('tok');
    expect(src.headers).toEqual({ Authorization: 'Bearer tok' });
  });
});

describe('staff profile API', () => {
  it('updates with If-Match and an Idempotency-Key', async () => {
    const calls: unknown[][] = [];
    const client = { request: async (...a: unknown[]) => { calls.push(a); return base; }, get: async (...a: unknown[]) => { calls.push(a); return base; } };
    const sa = staffApi(client as never);
    await sa.updateMe(3, toUpdate(draftOf(base)), 'k-1');
    expect(calls[0]![0]).toBe('PUT');
    expect(calls[0]![1]).toBe('/api/v1/workforce/staff-profiles/me');
    expect(calls[0]![2]).toMatchObject({ ifMatch: '"3"', idempotencyKey: 'k-1' });
  });
  it('has every string in EN and FR', () => {
    for (const k of Object.keys(sen)) expect((sfr as Record<string, string>)[k]).toBeTruthy();
  });
});
