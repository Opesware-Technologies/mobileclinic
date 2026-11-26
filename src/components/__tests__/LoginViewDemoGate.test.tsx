import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import { LoginView } from '../LoginView';
import { LoginPage } from '../public/LoginPage';
import { AuthProvider } from '../../context/AuthContext';
import { setDemoSeedOverride } from '../../db/demoMode';
import { setApiAuthMode } from '../../api/idTokenProvider';

function renderBoth(variant: 'hospital' | 'platform') {
  render(
    <AuthProvider>
      <LoginView language="en" onLanguageChange={() => {}} onLoginSuccess={() => {}} variant={variant} />
    </AuthProvider>,
  );
}

function renderPublic(variant: 'hospital' | 'platform') {
  render(
    <AuthProvider>
      <LoginPage language="en" onLoginSuccess={() => {}} onNavigate={() => {}} variant={variant} />
    </AuthProvider>,
  );
}

afterEach(() => {
  cleanup();
  setDemoSeedOverride(null);
  setApiAuthMode(null);
});

describe('one-click demo sign-in gate', () => {
  for (const variant of ['hospital', 'platform'] as const) {
    it(`${variant}: production (Keycloak, demo seed off) shows no demo entry or local password form`, () => {
      setDemoSeedOverride(false);
      setApiAuthMode('keycloak');
      renderBoth(variant);
      expect(screen.queryByTestId('demo-drawer-toggle')).toBeNull();
      expect(screen.queryAllByTestId(/^demo-(role|facility)-/)).toHaveLength(0);
      expect(screen.queryByTestId('classical-signin-btn')).toBeNull();
      cleanup();
      renderPublic(variant);
      expect(screen.queryByTestId('demo-drawer-toggle')).toBeNull();
      expect(screen.queryAllByTestId(/^demo-(role|facility)-/)).toHaveLength(0);
    });

    it(`${variant}: demo seed on but Keycloak configured still shows no demo entry`, () => {
      setDemoSeedOverride(true);
      setApiAuthMode('keycloak');
      renderBoth(variant);
      expect(screen.queryAllByTestId(/^demo-(role|facility)-/)).toHaveLength(0);
    });
  }

  it('sandbox (demo seed on, no Keycloak) keeps the e2e test ids', () => {
    setDemoSeedOverride(true);
    setApiAuthMode(null);
    renderBoth('hospital');
    expect(screen.getByTestId('demo-role-admin')).toBeInTheDocument();
    expect(screen.getByTestId('demo-role-clinician')).toBeInTheDocument();
    cleanup();
    renderBoth('platform');
    expect(screen.getByTestId('demo-role-saas_admin')).toBeInTheDocument();
  });
});
