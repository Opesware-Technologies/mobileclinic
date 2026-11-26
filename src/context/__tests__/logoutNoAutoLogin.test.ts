import { describe, it, expect, beforeEach } from 'vitest';
import { offlineDb } from '../../db/offlineSqlEngine.ts';

describe('logout leaves nothing that signs the user back in', () => {
  beforeEach(() => localStorage.clear());
  it('clears the stored session and the remember-me record', () => {
    localStorage.setItem('mobileemr_auth_session', JSON.stringify({ id: 'u1', email: 'a@b.c' }));
    localStorage.setItem('mobileemr_remember_email', 'a@b.c');
    offlineDb.logout();
    expect(localStorage.getItem('mobileemr_auth_session')).toBeNull();
    expect(localStorage.getItem('mobileemr_remember_email')).toBeNull();
    expect(offlineDb.getRememberMeUser()).toBeNull();
  });
});
