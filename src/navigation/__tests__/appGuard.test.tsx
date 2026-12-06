import { describe, it, expect, vi, beforeEach } from 'vitest';
import React from 'react';
import { render, screen, act } from '@testing-library/react';
import type { AppRole } from '../../types/index.ts';

const auth = vi.hoisted(() => ({ role: 'clinician' as string, roles: ['clinician'] as string[] }));
vi.mock('../../context/AuthContext.tsx', () => ({
  useAuth: () => ({
    currentUser: { id: 'u', email: 'u@example.test', fullName: 'Test User', role: auth.role, roles: auth.roles, facilityName: 'F', facilityLevel: 'CSI', region: '', healthDistrict: '' },
    isAuthenticated: true,
    role: auth.role as AppRole,
    roles: auth.roles as AppRole[],
    logout: () => {},
    switchRole: () => {},
  }),
}));

import App from '../../App';

function as(role: AppRole, path: string) {
  auth.role = role;
  auth.roles = [role];
  window.history.replaceState(null, '', path || '/');
  return render(<App />);
}

describe('App screen guard', () => {
  beforeEach(() => { document.title = ''; });

  it('lands each role on its dashboard when no screen is in the URL', () => {
    as('triage_nurse', '');
    expect(window.location.pathname).toBe('/dash-nurse');
    expect(window.location.hash).toBe('');
    expect(document.title).toBe('My dashboard · Medicabria');
  });

  it('lands a ward nurse on medication rounds', () => {
    as('ward_nurse', '');
    expect(window.location.pathname).toBe('/emar');
    expect(document.title).toBe('Medication rounds · Medicabria');
    expect(screen.queryByTestId('not-authorised')).toBeNull();
  });

  it('shows the pending-access screen for an unprovisioned clinical deep link', () => {
    as('unassigned', '/emar');
    expect(screen.getByRole('heading', { name: 'No assigned role' })).toBeTruthy();
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeTruthy();
    expect(document.title).toBe('No assigned role · Medicabria');
    expect(screen.queryByRole('button', { name: 'Give or record' })).toBeNull();
  });

  it('shows Not authorised for a deep link the role may not open', () => {
    as('clinician', '/platform-admin');
    expect(screen.getByTestId('not-authorised')).toBeTruthy();
    expect(document.title).toBe('Not authorised · Medicabria');
  });

  it('shows Page not found for an unknown screen', () => {
    as('admin', '/does-not-exist');
    expect(screen.getByTestId('not-found')).toBeTruthy();
  });

  it('blocks navigation requested from inside a screen (history change) as well', () => {
    as('cashier', '/dash-cashier');
    expect(screen.queryByTestId('not-authorised')).toBeNull();
    act(() => {
      window.history.pushState(null, '', '/consult');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
    expect(screen.getByTestId('not-authorised')).toBeTruthy();
  });

  it('keeps an allowed deep link on refresh', () => {
    as('admin', '/user-memberships');
    expect(window.location.pathname).toBe('/user-memberships');
    expect(screen.queryByTestId('not-authorised')).toBeNull();
    expect(document.title).toBe('User memberships · Medicabria');
  });

  it('migrates a legacy #/<screen> link to the path form', () => {
    as('admin', '/#/user-memberships');
    expect(window.location.pathname).toBe('/user-memberships');
    expect(window.location.hash).toBe('');
    expect(document.title).toBe('User memberships · Medicabria');
  });
});
