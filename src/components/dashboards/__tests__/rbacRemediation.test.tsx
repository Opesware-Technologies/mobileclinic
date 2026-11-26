/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Comprehensive RBAC & Multi-Role Dashboard Regression Suite:
 * - RoleGuard / withRoleGuard unauthorized redirect + audit emission
 * - QuickViewDrawer universal invoice PHI exclusion & role-gated CTAs
 * - 7-widget Pharmacy & Laboratory admin trailing full-row span balance
 * - Research & Integration Partner server loaders + offline fallback
 * - AdminDashboard outpatient clinic-profile adaptation
 * - RadialGaugeCard bilingual EN/FR captions & Access Audit Log menu reachability
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, waitFor, within, fireEvent } from '@testing-library/react';
import type { AppRole, FacilityType } from '../../../types/index';

const authState = vi.hoisted(() => ({
  role: 'admin' as AppRole,
  roles: ['admin'] as AppRole[],
  facilityType: 'hospital' as FacilityType,
}));

vi.mock('../../../context/AuthContext', () => ({
  useAuth: () => ({
    currentUser: {
      id: `test-${authState.role}`,
      email: `${authState.role}@example.test`,
      fullName: `Test ${authState.role}`,
      role: authState.role,
      roles: authState.roles,
      facilityName: 'Test Facility',
      facilityType: authState.facilityType,
      region: 'Centre',
      healthDistrict: 'Yaounde',
    },
    isAuthenticated: true,
    role: authState.role,
    roles: authState.roles,
    logout: () => {},
    switchRole: () => {},
  }),
}));

import { configureApiRuntime } from '../../../api/apiRuntime';
import { offlineDb } from '../../../db/offlineSqlEngine';
import { RoleGuard, withRoleGuard } from '../../../navigation/withRoleGuard';
import { menuFor } from '../../../navigation/menus';
import { QuickViewDrawer } from '../../ui/QuickViewDrawer';
import { RadialGaugeCard } from '../analytics';
import { AdminDashboard } from '../business';
import { NurseDashboard } from '../clinical';
import { PharmacyAdminDashboard, LaboratoryAdminDashboard } from '../facility';
import { ResearchDashboard, PartnerDashboard } from '../specialized';

const BASE = 'https://api.rbac.test';

function setAuth(role: AppRole, facilityType: FacilityType = 'hospital') {
  authState.role = role;
  authState.roles = [role];
  authState.facilityType = facilityType;
}

beforeEach(() => {
  setAuth('admin', 'hospital');
  configureApiRuntime(null);
});

afterEach(() => {
  configureApiRuntime(null);
  vi.restoreAllMocks();
});

describe('RoleGuard & withRoleGuard enforcement', () => {
  it('blocks unauthorized role, invokes redirect callback with toast, and emits failure audit entry', async () => {
    const onRedirect = vi.fn();
    const beforeCount = offlineDb.getSystemAuditLogs().length;

    render(
      <RoleGuard
        roles={['lab_technician']}
        currentTab="dash-pharmacy"
        requiredTab="dash-pharmacy"
        onRedirect={onRedirect}
        language="en"
      >
        <div data-testid="secret-pharmacy">Pharmacy Admin Secret</div>
      </RoleGuard>,
    );

    expect(screen.queryByTestId('secret-pharmacy')).toBeNull();
    await waitFor(() => expect(onRedirect).toHaveBeenCalledTimes(1));
    expect(onRedirect.mock.calls[0][0]).toBe('dash-lab');
    expect(onRedirect.mock.calls[0][1]).toMatch(/Unauthorized access attempt/i);

    const logs = offlineDb.getSystemAuditLogs();
    expect(logs.length).toBeGreaterThan(beforeCount);
    expect(logs[0].action).toBe('UPDATE_RBAC');
    expect(logs[0].status).toBe('failure');
  });

  it('withRoleGuard renders wrapped component for permitted role without redirect', () => {
    const onRedirect = vi.fn();
    const Guarded = withRoleGuard(
      () => <div data-testid="clinician-view">Clinician Workspace</div>,
      'dash-clinician',
    );

    render(
      <Guarded
        roles={['clinician']}
        currentTab="dash-clinician"
        onRedirect={onRedirect}
        language="en"
      />,
    );
    expect(screen.getByTestId('clinician-view')).toBeInTheDocument();
    expect(onRedirect).not.toHaveBeenCalled();
  });
});

describe('QuickViewDrawer RBAC & universal invoice PHI isolation', () => {
  it('hides clinical PatientHealthSummary inside invoice quick-views for every role (including clinician and cashier)', () => {
    const inv = offlineDb.getInvoices()[0];
    expect(inv).toBeDefined();

    for (const role of ['cashier', 'accountant', 'clinician', 'admin'] as AppRole[]) {
      setAuth(role);
      const { unmount } = render(
        <QuickViewDrawer
          item={{ kind: 'invoice', id: inv.id, title: inv.patientName, targetTab: 'billing' }}
          onClose={() => {}}
          onNavigate={() => {}}
          language="en"
        />,
      );
      expect(screen.getByText(/Total Amount/i)).toBeInTheDocument();
      expect(screen.queryByText(/Patient Health Summary/i)).toBeNull();
      expect(screen.queryByText(/Recent Clinical Encounters/i)).toBeNull();
      unmount();
    }
  });

  it('gates Open Consultation and Triage actions strictly by role permissions on patient quick-views', () => {
    const pat = offlineDb.getPatients()[0];
    expect(pat).toBeDefined();

    // Triage nurse: can Triage, CANNOT Open Consultation
    setAuth('triage_nurse');
    const nurseView = render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'triage' }}
        onClose={() => {}}
        onNavigate={() => {}}
        onOpenConsult={() => {}}
        language="en"
      />,
    );
    expect(screen.queryByRole('button', { name: /Open Consultation/i })).toBeNull();
    expect(screen.getByRole('button', { name: /^Triage$/i })).toBeInTheDocument();
    nurseView.unmount();

    // Radiographer: CANNOT Open Consultation or Triage
    setAuth('radiographer');
    const radView = render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'radiology' }}
        onClose={() => {}}
        onNavigate={() => {}}
        onOpenConsult={() => {}}
        language="en"
      />,
    );
    expect(screen.queryByRole('button', { name: /Open Consultation/i })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Triage$/i })).toBeNull();
    radView.unmount();

    // Clinician: CAN Open Consultation
    setAuth('clinician');
    render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'directory' }}
        onClose={() => {}}
        onNavigate={() => {}}
        onOpenConsult={() => {}}
        language="en"
      />,
    );
    expect(screen.getByRole('button', { name: /Open Consultation/i })).toBeInTheDocument();
  });

  it('shows Print button only for roles with can_print permission and generates patient encounter summary on click', () => {
    offlineDb.resetToDefault();
    const pat = offlineDb.getPatients()[0];
    expect(pat).toBeDefined();

    // Roles without can_print (cashier, accountant, hr_payroll, patient) must NOT see the Print button
    for (const deniedRole of ['cashier', 'accountant', 'hr_payroll', 'patient'] as AppRole[]) {
      setAuth(deniedRole);
      const { unmount } = render(
        <QuickViewDrawer
          item={{ kind: 'patient', id: pat.id, title: pat.fullName }}
          onClose={() => {}}
          onNavigate={() => {}}
          language="en"
        />,
      );
      expect(screen.queryByTestId('quick-view-print-btn')).toBeNull();
      unmount();
    }

    // Role with can_print (clinician) sees Print button, opens pre-print preview BEFORE window.print(), and shows toast on print confirm
    const printSpy = vi.spyOn(window, 'print').mockImplementation(() => {});
    setAuth('clinician');
    const clinView = render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName }}
        onClose={() => {}}
        onNavigate={() => {}}
        language="en"
      />,
    );
    const printBtn = screen.getByTestId('quick-view-print-btn');
    expect(printBtn).toBeInTheDocument();
    fireEvent.click(printBtn);
    expect(screen.getByTestId('quick-view-print-preview')).toBeInTheDocument();
    expect(screen.getByTestId('quick-view-encounter-summary-modal')).toBeInTheDocument();
    expect(screen.getByText(/Encounter History PDF Summary/i)).toBeInTheDocument();
    expect(screen.getByText(/Pre-Print Preview/i)).toBeInTheDocument();
    // Native print dialog has NOT opened yet while user verifies document contents
    expect(printSpy).not.toHaveBeenCalled();

    // Confirm printing from the pre-print preview triggers native print and shows toast notification
    fireEvent.click(screen.getByTestId('quick-view-confirm-print-btn'));
    expect(printSpy).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('quick-view-print-toast')).toHaveTextContent(/Encounter summary sent to printer/i);
    clinView.unmount();
    printSpy.mockRestore();

    // Respects live RBAC matrix toggle: revoking can_print for senior_doctor hides Print for clinician
    offlineDb.toggleRbacPermission('senior_doctor', 'can_print');
    const revokedView = render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName }}
        onClose={() => {}}
        onNavigate={() => {}}
        language="en"
      />,
    );
    expect(screen.queryByTestId('quick-view-print-btn')).toBeNull();
    revokedView.unmount();
    offlineDb.resetToDefault();
  });
});

describe('7-widget facility dashboards trailing row balance', () => {
  it('PharmacyAdminDashboard and LaboratoryAdminDashboard span their 7th trailing card full-row width', () => {
    setAuth('admin', 'pharmacy');
    const pharm = render(<PharmacyAdminDashboard language="en" />);
    const pharmSections = pharm.container.querySelectorAll('section[data-testid^="w-"]');
    expect(pharmSections.length).toBe(7);
    expect(pharmSections[6].className).toContain('xl:col-span-3');
    expect(screen.getByTestId('kpi-fac-pharm-rx')).toBeInTheDocument();
    pharm.unmount();

    setAuth('admin', 'laboratory');
    const lab = render(<LaboratoryAdminDashboard language="en" />);
    const labSections = lab.container.querySelectorAll('section[data-testid^="w-"]');
    expect(labSections.length).toBe(8);
    expect(labSections[7].className).toContain('xl:col-span-2');
    expect(screen.getByTestId('kpi-fac-lab-crit')).toBeInTheDocument();
    lab.unmount();
  });
});

describe('ResearchDashboard & PartnerDashboard dual-mode server loaders', () => {
  it('uses server APIs when research_ctms, interop_partners, and integration_gateway flags are ON', async () => {
    const fetchImpl = (async (url: string) => {
      const path = url.replace(BASE, '').split('?')[0];
      const reply = (body: unknown) =>
        ({
          ok: true,
          status: 200,
          json: async () => body,
          headers: new Headers({ 'content-type': 'application/json' }),
        }) as unknown as Response;
      if (path === '/api/v1/platform/api-flags') {
        return reply({ flags: { research_ctms: true, interop_partners: true, integration_gateway: true } });
      }
      if (path === '/api/v1/research-ctms/licensing-agreements') {
        return reply({
          items: [{ id: 'ag1', facilityId: 'f1', facilityName: 'Yaounde Referral Hospital', status: 'active' }],
          nextCursor: null,
        });
      }
      if (path === '/api/v1/research-ctms/pharmacy-exports') {
        return reply({
          items: [
            {
              id: 'pe1',
              status: 'completed',
              exportCategory: 'epidemiological_surveillance',
              irbProtocol: 'IRB-2026-CM',
              recordCount: 420,
              zeroPhiAttested: true,
            },
          ],
          nextCursor: null,
        });
      }
      if (path === '/api/v1/research-ctms/interop-partners') {
        return reply({
          items: [
            {
              id: 'ip1',
              name: 'MINSANTE DHIS2 Hub',
              protocol: 'HL7-FHIR-R4',
              baseUrl: 'https://dhis2.cm',
              active: true,
              version: 1,
            },
          ],
          nextCursor: null,
        });
      }
      if (path === '/api/v1/patient-access/gateway/nodes') {
        return reply([
          {
            id: 'gn1',
            name: 'Central MPI Gateway',
            kind: 'fhir',
            endpointUrl: 'https://mpi.cm',
            enabled: true,
            version: 1,
            updatedAt: '2026-11-25T10:00:00Z',
          },
        ]);
      }
      return reply({ items: [], nextCursor: null });
    }) as unknown as typeof fetch;

    configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });

    setAuth('research_officer');
    const res = render(<ResearchDashboard language="en" />);
    await waitFor(() =>
      expect(within(screen.getByTestId('research-cohorts')).getByText(/Yaounde Referral Hospital/i)).toBeInTheDocument(),
    );
    expect(within(screen.getByTestId('research-encounters')).getByText(/IRB-2026-CM/i)).toBeInTheDocument();
    res.unmount();

    setAuth('fhir_partner');
    const part = render(<PartnerDashboard language="en" />);
    await waitFor(() =>
      expect(within(screen.getByTestId('partner-patients')).getByText(/MINSANTE DHIS2 Hub/i)).toBeInTheDocument(),
    );
    expect(within(screen.getByTestId('partner-oauth')).getByText(/Central MPI Gateway/i)).toBeInTheDocument();
    part.unmount();
  });
});

describe('AdminDashboard outpatient clinic-profile & bilingual/menu RBAC invariants', () => {
  it('swaps inpatient bed KPIs/widgets out when facilityType is clinic', () => {
    setAuth('admin', 'clinic');
    render(<AdminDashboard language="en" />);
    expect(screen.queryByTestId('kpi-admin-beds')).toBeNull();
    expect(screen.queryByTestId('w-beds')).toBeNull();
    expect(screen.getByTestId('kpi-admin-patients')).toBeInTheDocument();
    expect(screen.getByTestId('kpi-admin-open-inv')).toBeInTheDocument();
  });

  it('localizes RadialGaugeCard status caption in French', () => {
    render(<RadialGaugeCard title="Conformité" valuePct={92} tone="ok" language="fr" />);
    expect(screen.getByText('Dans la cible')).toBeInTheDocument();
  });

  it('exposes access-audit-log in sidebar menus only for admin, saas_admin, and platform_admin', () => {
    for (const allowed of ['admin', 'saas_admin', 'platform_admin'] as AppRole[]) {
      const ids = menuFor(allowed, [allowed]).flatMap((s) => s.items.map((i) => i.id));
      expect(ids, `${allowed} should see access-audit-log`).toContain('access-audit-log');
    }
    for (const denied of ['clinician', 'triage_nurse', 'cashier', 'lab_technician', 'patient'] as AppRole[]) {
      const ids = menuFor(denied, [denied]).flatMap((s) => s.items.map((i) => i.id));
      expect(ids, `${denied} must not see access-audit-log`).not.toContain('access-audit-log');
    }
  });

  it('NurseDashboard removes forbidden ph-alerts widget and renders pending-triage-tasks plus all 6 nursing-safety widgets offline', () => {
    setAuth('triage_nurse');
    const onNavigate = vi.fn();
    const view = render(<NurseDashboard language="en" onNavigate={onNavigate} />);
    expect(screen.queryByTestId('w-ph-alerts')).toBeNull();

    const pendingTasks = screen.getByTestId('w-pending-triage-tasks');
    const emarOverdue = screen.getByTestId('w-emar-overdue');
    const emarDue = screen.getByTestId('w-emar-due');

    expect(pendingTasks).toHaveAttribute('data-widget-state', 'ready');
    expect(within(pendingTasks).getByText('Offline data')).toBeInTheDocument();
    expect(within(pendingTasks).getByRole('button', { name: /Open/i })).toBeInTheDocument();

    expect(emarOverdue).toHaveAttribute('data-widget-state', 'ready');
    expect(within(emarOverdue).getByText('Offline data')).toBeInTheDocument();

    expect(emarDue).toHaveAttribute('data-widget-state', 'ready');
    expect(within(emarDue).getByText('Offline data')).toBeInTheDocument();

    const allWidgets = view.container.querySelectorAll('section[data-testid^="w-"]');
    expect(allWidgets.length).toBe(6);
    allWidgets.forEach((w) => expect(w).toHaveAttribute('data-widget-state', 'ready'));
  });

  it('QuickViewDrawer fails closed for Open Consultation and Triage buttons when roles are empty', () => {
    const pat = offlineDb.getPatients()[0];
    render(
      <QuickViewDrawer
        item={{ kind: 'patient', id: pat.id, title: pat.fullName, targetTab: 'consult' }}
        roles={[]}
        onClose={() => {}}
        onNavigate={() => {}}
        onOpenConsult={() => {}}
        language="en"
      />,
    );
    expect(screen.queryByRole('button', { name: /Open Consultation/i })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Triage$/i })).toBeNull();
    expect(screen.queryByTestId('patient-health-summary')).toBeNull();
  });
});
