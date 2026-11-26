/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Verifies:
 * 1. Clinical KPI StatGrid + StatTile mounted at top of Clinician, Nurse, and Admin dashboards.
 * 2. PatientHealthSummary mounted inside QuickViewDrawer displaying vitals, latest labs, and active medications.
 * 3. (RevenueAnalyticsDashboard was not shipped in the bundle; its cases are omitted.)
 * 4. Individual multi-page public routes (/about, /contact, /terms, /privacy, /features, /pricing).
 */
import React from 'react';
import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen, fireEvent, within, act, waitFor } from '@testing-library/react';
import { Stethoscope, BedDouble } from 'lucide-react';
import { offlineDb } from '../../../db/offlineSqlEngine';
import {
  ClinicianDashboard,
  NurseDashboard,
  AdminDashboard,
  AccountantDashboard,
} from '../index';
import { QuickViewDrawer } from '../../ui/QuickViewDrawer';
import { StatGrid } from '../../ui/StatGrid';
import { TopBar } from '../../TopBar';
import { PublicSiteRouter } from '../../public/PublicSiteRouter';
import { AuthProvider } from '../../../context/AuthContext';

beforeEach(() => {
  window.localStorage.clear();
  window.history.replaceState(null, '', '/');
  offlineDb.resetToDefault();
  offlineDb.setSimulatedOffline(false);
});

describe('Clinical KPI StatGrids on Clinician, Nurse, and Admin dashboards', () => {
  it('supports declarative clinic KPI mapping in standalone StatGrid component', () => {
    const clicked: string[] = [];
    render(
      <StatGrid
        ariaLabel="Clinical KPI summary"
        items={[
          {
            id: 'enc',
            label: 'Total encounters today',
            value: 18,
            hint: '34 total recorded',
            icon: Stethoscope,
            tone: 'info',
            onClick: () => clicked.push('consult'),
          },
          {
            id: 'beds',
            label: 'Bed occupancy',
            value: '78%',
            icon: BedDouble,
            tone: 'warn',
          },
        ]}
      />,
    );

    expect(screen.getByTestId('enc')).toHaveTextContent('18');
    expect(screen.getByTestId('beds')).toHaveTextContent('78%');
    fireEvent.click(screen.getByTestId('enc'));
    expect(clicked).toEqual(['consult']);
  });

  it('renders clinical KPI StatTiles on ClinicianDashboard and triggers 1-click navigation', () => {
    const navigated: string[] = [];
    render(<ClinicianDashboard language="en" onNavigate={(t) => navigated.push(t)} />);

    expect(screen.getByTestId('kpi-clinician-encounters')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-clinician-triage')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-clinician-beds')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-clinician-critical-labs')).toBeInTheDocument();
    const watermark = screen.getByTestId('dashboard-emblem-watermark');
    expect(watermark).toHaveAttribute('aria-hidden', 'true');
    expect(watermark.querySelector('img')?.getAttribute('src')).toContain('White_Medicabria_IHIS_Emblem');

    fireEvent.click(screen.getByTestId('kpi-clinician-beds'));
    expect(navigated).toEqual(['ipd']);
  });

  it('renders clinical KPI StatTiles on NurseDashboard', () => {
    render(<NurseDashboard language="en" />);
    expect(screen.getByTestId('kpi-nurse-triage')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-nurse-acuity')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-nurse-encounters')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-nurse-beds')).toBeInTheDocument();
  });

  it('renders executive & clinical KPI StatTiles and SystemActivityLog on AdminDashboard', () => {
    render(<AdminDashboard language="en" />);
    expect(screen.getByTestId('kpi-admin-encounters')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-admin-triage')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-admin-beds')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-admin-admissions')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-admin-revenue')).toBeInTheDocument();
    expect(screen.getByTestId('system-activity-log')).toBeInTheDocument();
  });

});

describe('SystemActivityLog compliance & real-time security audit panel', () => {
  it('filters clinical & critical audit events, searches, and updates in real time on offlineDb mutations', () => {
    // resetToDefault() keeps main's empty audit log (the Java import-parity fixture depends on it), so seed the sample entries here.
    const engine = offlineDb as unknown as { state: { auditLogs: unknown[] }; getInitialAuditLogs: () => unknown[] };
    engine.state.auditLogs = engine.getInitialAuditLogs();
    render(<AdminDashboard language="en" />);
    const panel = screen.getByTestId('system-activity-log');

    expect(within(panel).getByText(/System Activity & Compliance Audit Log/i)).toBeInTheDocument();
    expect(within(panel).getByTestId('activity-row-audit-8')).toBeInTheDocument();
    expect(within(panel).getByTestId('activity-row-audit-5')).toBeInTheDocument();

    // Filter to Critical / Blocked entries
    fireEvent.click(within(panel).getByTestId('activity-filter-critical'));
    expect(within(panel).getByTestId('activity-row-audit-5')).toBeInTheDocument();
    expect(within(panel).queryByTestId('activity-row-audit-1')).not.toBeInTheDocument();

    // Back to All Actions and verify real-time push when a new clinical modification is logged
    fireEvent.click(within(panel).getByTestId('activity-filter-all'));
    act(() => {
      offlineDb.login('doctor@mobileemr.cm', 'DemoClinic2026!');
      offlineDb.logActivity('UPDATE_PATIENT', 'Updated penicillin allergy flag on clinical chart', 'p-101', 'success');
    });
    expect(within(panel).getByText(/Updated penicillin allergy flag on clinical chart/i)).toBeInTheDocument();

    // Search narrows rows cleanly
    fireEvent.change(within(panel).getByTestId('activity-log-search'), { target: { value: 'penicillin' } });
    expect(within(panel).getByText(/Updated penicillin allergy flag on clinical chart/i)).toBeInTheDocument();
    expect(within(panel).queryByTestId('activity-row-audit-1')).not.toBeInTheDocument();
  });
});

describe('TopBar SyncStatusIndicator (Online, Syncing..., Offline)', () => {
  it('displays Online, transitions to Offline with local-safety guidance, and syncs queued records via offlineDb', async () => {
    const mutated: number[] = [];
    render(
      <AuthProvider>
        <TopBar
          currentTab="dash-admin"
          onSelectTab={() => {}}
          language="en"
          onLanguageChange={() => {}}
          role="admin"
          onRoleChange={() => {}}
          onDataMutated={() => mutated.push(1)}
        />
      </AuthProvider>,
    );

    const indicator = screen.getByTestId('sync-status-indicator');
    expect(indicator).toHaveAttribute('data-sync-state', 'online');
    expect(screen.getByTestId('sync-status-label')).toHaveTextContent('Online');

    // Open popover and verify disconnected-work safety message
    fireEvent.click(indicator);
    const popover = screen.getByTestId('sync-status-popover');
    expect(within(popover).getByTestId('sync-local-safety-banner')).toHaveTextContent(
      /Local SQLite durability guaranteed/i,
    );

    // Toggle offline mode via drill control -> indicator updates immediately to Offline
    fireEvent.click(within(popover).getByTestId('toggle-offline-drill'));
    expect(indicator).toHaveAttribute('data-sync-state', 'offline');
    expect(screen.getByTestId('sync-status-label')).toHaveTextContent('Offline');
    expect(within(popover).getByTestId('sync-now-button')).toBeDisabled();

    // Reconnect -> Online again, and trigger Sync Now
    fireEvent.click(within(popover).getByTestId('toggle-offline-drill'));
    expect(indicator).toHaveAttribute('data-sync-state', 'online');

    // Queue a fresh local record so Sync Now actually runs a sync batch
    act(() => {
      offlineDb.logChange(
        'patients',
        'p-sync-test',
        'UPDATE',
        'Updated patient demographics offline',
        { id: 'p-sync-test' },
        "UPDATE patients SET full_name='Test' WHERE id='p-sync-test';",
      );
    });

    const syncBtn = within(popover).getByTestId('sync-now-button');
    fireEvent.click(syncBtn);
    await waitFor(() => {
      expect(within(popover).getByText(/Synced \d+ record/i)).toBeInTheDocument();
    }, { timeout: 20000 });
    expect(mutated.length).toBeGreaterThanOrEqual(1);
  }, 30000);
});

describe('PatientHealthSummary in QuickViewDrawer', () => {
  it('renders vitals, latest lab results, and active medications for a selected patient', () => {
    const patient = offlineDb.getPatients()[0];
    expect(patient).toBeDefined();

    render(
      <QuickViewDrawer
        item={{
          kind: 'patient',
          id: patient.id,
          title: patient.fullName,
          subtitle: patient.clinicNumber,
          targetTab: 'consult',
        }}
        language="en"
        onClose={() => {}}
        onNavigate={() => {}}
      />,
    );

    const drawer = screen.getByTestId('quick-view-drawer');
    const summary = within(drawer).getByTestId('patient-health-summary');
    expect(within(summary).getByText('Vitals Snapshot')).toBeInTheDocument();
    expect(within(summary).getByText('Latest Lab Results')).toBeInTheDocument();
    expect(within(summary).getByText('Active Medications')).toBeInTheDocument();
  });
});

describe('Multi-page Public Website Router', () => {
  it('navigates cleanly to individual Landing, Pricing, On-Premise, Custom Build, About, Contact, Terms, Privacy, and Login pages', () => {
    render(
      <AuthProvider>
        <PublicSiteRouter
          language="en"
          onLanguageChange={() => {}}
          onLoginSuccess={() => {}}
        />
      </AuthProvider>,
    );

    // Landing page renders Managed Cloud SaaS tone, pricing summary, and testimonials
    expect(screen.getByTestId('page-landing')).toBeInTheDocument();
    expect(screen.getByText(/we manage backups, storage, uptime, and security/i)).toBeInTheDocument();

    // Header navigation includes Home first in priority order; About lives cleanly in the footer
    const headerNav = screen.getByRole('navigation', { name: /Primary navigation/i });
    const headerLinks = Array.from(headerNav.querySelectorAll('a')).map((a) => a.textContent?.trim());
    expect(headerLinks).toEqual(['Home', 'Features', 'Cloud Pricing', 'On-Premise', 'Custom Build', 'News']);
    expect(within(headerNav).queryByTestId('public-nav-about')).not.toBeInTheDocument();
    const footer = screen.getByRole('contentinfo');
    expect(within(footer).getByTestId('public-nav-about')).toBeInTheDocument();

    // Navigate to Features page
    fireEvent.click(screen.getByTestId('public-nav-features'));
    expect(screen.getByTestId('page-features')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/features');

    // Navigate to Cloud Pricing page
    fireEvent.click(screen.getByTestId('public-nav-pricing'));
    expect(screen.getByTestId('page-pricing')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/pricing');
    expect(screen.getByTestId('pricing-card-hospital')).toBeInTheDocument();

    // Navigate to On-Premise Perpetual Licence page (HPE ProLiant Gen11 + Mobile Apps)
    fireEvent.click(screen.getByTestId('public-nav-on_premise'));
    expect(screen.getByTestId('page-on-premise')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/on-premise');
    expect(screen.getAllByText(/HPE ProLiant DL380 Gen11/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Doctors & Nurses Mobile Apps/i).length).toBeGreaterThan(0);

    // Navigate to Custom Owned Enterprise page (Starting at 30M FCFA)
    fireEvent.click(screen.getByTestId('public-nav-custom_enterprise'));
    expect(screen.getByTestId('page-custom-enterprise')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/custom-enterprise');
    expect(screen.getAllByText(/30 000 000 FCFA/i).length).toBeGreaterThan(0);

    // Navigate to About, Contact, Terms, Privacy
    fireEvent.click(screen.getByTestId('public-nav-about'));
    expect(screen.getByTestId('page-about')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/about');

    fireEvent.click(screen.getByTestId('public-nav-contact'));
    expect(screen.getByTestId('page-contact')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/contact');

    fireEvent.click(screen.getByTestId('public-nav-terms'));
    expect(screen.getByTestId('page-terms')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/terms');

    fireEvent.click(screen.getByRole('button', { name: /Read Privacy Policy/i }));
    expect(screen.getByTestId('page-privacy')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/privacy');

    // Navigate to dedicated LoginPage with SSO options & collapsible Role-Demo Drawer
    fireEvent.click(screen.getByTestId('public-nav-signin'));
    expect(screen.getByTestId('page-login')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/login');
    expect(screen.getByTestId('login-official-seal')).toBeInTheDocument();
    expect(screen.getByTestId('login-brand-logo')).toBeInTheDocument();
    expect(screen.getByTestId('login-emblem-watermark')).toBeInTheDocument();
    expect(screen.getByTestId('keycloak-signin-btn')).toBeInTheDocument();
    expect(screen.getByTestId('biometric-signin-btn')).toBeInTheDocument();

    // Toggle collapsible Role-Demo Drawer open
    const toggle = screen.getByTestId('demo-drawer-toggle');
    // Sandbox build: the drawer starts open so the one-click demo profiles are visible.
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByTestId('demo-drawer-content')).toBeInTheDocument();
    expect(screen.getByTestId('demo-role-clinician')).toBeInTheDocument();

    // Navigate to Help Center via footer link and verify essential site-wide footer links
    expect(within(footer).getByTestId('public-nav-terms')).toHaveTextContent(/Terms of Service/i);
    expect(within(footer).getByTestId('public-nav-privacy')).toHaveTextContent(/Privacy Policy/i);
    expect(within(footer).getByTestId('public-nav-help')).toHaveTextContent(/Help Center/i);
    expect(within(footer).getByTestId('public-nav-contact')).toHaveTextContent(/Contact Us/i);
    fireEvent.click(within(footer).getByTestId('public-nav-help'));
    expect(screen.getByTestId('page-help')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/help');

    // Navigate to Facility Registration (/signup) and verify official seal, logo & emblem
    fireEvent.click(screen.getByTestId('public-nav-trial'));
    expect(screen.getByTestId('signup-view')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/signup');
    expect(screen.getByTestId('signup-official-seal')).toBeInTheDocument();
    expect(screen.getByTestId('signup-brand-logo')).toBeInTheDocument();
    expect(screen.getByTestId('signup-emblem-watermark')).toBeInTheDocument();
  });
});

describe('TopBar Semantic Header Navigation & System Dropdown', () => {
  it('prioritizes high-traffic modules and groups administrative functions under System for admin', () => {
    const selected: string[] = [];
    render(
      <AuthProvider>
        <TopBar
          currentTab="dash-admin"
          onSelectTab={(tab) => selected.push(tab)}
          language="en"
          onLanguageChange={() => {}}
          role="admin"
          onRoleChange={() => {}}
          onDataMutated={() => {}}
        />
      </AuthProvider>,
    );

    const brandLogo = screen.getByTestId('topbar-brand-logo');
    expect(brandLogo.getAttribute('src')).toContain('Medicabria_Transparent_Healthcare_Logo');

    const nav = screen.getByTestId('topbar-primary-nav');
    expect(nav.tagName).toBe('NAV');
    expect(within(nav).getByTestId('topbar-nav-dash-admin')).toHaveAttribute('aria-current', 'page');
    expect(within(nav).getByTestId('topbar-nav-facility')).toBeInTheDocument();

    const sysTrigger = within(nav).getByTestId('topbar-system-trigger');
    expect(sysTrigger).toHaveAttribute('aria-haspopup', 'menu');
    expect(sysTrigger).toHaveAttribute('aria-expanded', 'false');
    fireEvent.click(sysTrigger);
    expect(sysTrigger).toHaveAttribute('aria-expanded', 'true');

    const menu = screen.getByTestId('topbar-system-menu');
    expect(within(menu).getByText('Access & Governance')).toBeInTheDocument();
    fireEvent.click(within(menu).getByTestId('topbar-system-item-rbac'));
    expect(selected).toEqual(['rbac']);
  });

  it('omits the administrative System dropdown for roles without administrative privileges', () => {
    render(
      <AuthProvider>
        <TopBar
          currentTab="dash-cashier"
          onSelectTab={() => {}}
          language="en"
          onLanguageChange={() => {}}
          role="cashier"
          onRoleChange={() => {}}
          onDataMutated={() => {}}
        />
      </AuthProvider>,
    );

    const nav = screen.getByTestId('topbar-primary-nav');
    expect(within(nav).getByTestId('topbar-nav-dash-cashier')).toBeInTheDocument();
    expect(within(nav).getByTestId('topbar-nav-billing')).toBeInTheDocument();
    expect(within(nav).queryByTestId('topbar-system-trigger')).not.toBeInTheDocument();
  });
});

