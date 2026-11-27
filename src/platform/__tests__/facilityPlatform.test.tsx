import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { FACILITY_TYPES, facilityIncludesTab, facilityLandingTab, facilityTypeOfTenant, screensFor, FACILITY_ROLES } from '../facilityTypes';
import { DEFAULT_FACILITY_PLANS, TRIAL_DAYS, convertExpiredTrial, newTrialSubscription, startingPriceXaf, trialDaysLeft, trialEndDate, trialLabel, savePlanPrice, facilityPlans } from '../pricing';
import { EMPTY_SIGNUP, listSignupRequests, submitSignup, validateSignupStep, type SignupForm } from '../signup';
import { canSeeTab, tabStatus, setActiveFacilityType } from '../../navigation/permissions';
import { landingTab, menuFor } from '../../navigation/menus';
import { TAB_BY_ID } from '../../navigation/tabs';
import { ALL_ROLES } from '../../navigation/roles';
import { offlineDb } from '../../db/offlineSqlEngine';
import { SignupView } from '../../components/SignupView';
import type { TenantHospital } from '../../types/index';

afterEach(() => setActiveFacilityType('hospital'));

describe('facility types', () => {
  it('every screen a scoped type lists exists', () => {
    for (const ft of FACILITY_TYPES) for (const id of screensFor(ft) ?? []) expect(TAB_BY_ID[id], `${ft}:${id}`).toBeTruthy();
  });

  it('a pharmacy account cannot open consult / ipd / triage but can open pharmacy', () => {
    for (const tab of ['consult', 'ipd', 'triage']) {
      expect(canSeeTab('admin', tab, 'pharmacy')).toBe(false);
      expect(tabStatus('admin', tab, 'pharmacy')).toBe('forbidden');
    }
    expect(canSeeTab('admin', 'pharmacy', 'pharmacy')).toBe(true);
    expect(canSeeTab('pharmacist', 'pharmacy', 'pharmacy')).toBe(true);
    expect(canSeeTab('pharmacist', 'desk-pharmacy', 'pharmacy')).toBe(true);
    expect(canSeeTab('admin', 'clin-maternity', 'pharmacy')).toBe(false);
  });

  it('the active facility type (signed-in account) is the default', () => {
    setActiveFacilityType('pharmacy');
    expect(canSeeTab('clinician', 'consult')).toBe(false);
    expect(menuFor('admin', ['admin']).flatMap((s) => s.items).map((t) => t.id)).not.toContain('ipd');
    setActiveFacilityType('hospital');
    expect(canSeeTab('clinician', 'consult')).toBe(true);
  });

  it('landing tabs per facility type', () => {
    expect(landingTab('admin', 'pharmacy')).toBe('dash-pharmacy');
    expect(landingTab('admin', 'imaging_centre')).toBe('dash-imaging');
    expect(landingTab('admin', 'laboratory')).toBe('dash-laboratory');
    expect(landingTab('admin', 'hospital')).toBe('dash-admin');
    expect(landingTab('pharmacist', 'pharmacy')).toBe('dash-pharmacist');
    expect(landingTab('clinician', 'imaging_centre')).toBe('radiology');
    expect(facilityLandingTab('health_centre', 'admin')).toBeNull();
  });

  it('every role of a scoped type lands on a screen it can open, and its menu only has allowed screens', () => {
    for (const ft of FACILITY_TYPES) {
      for (const role of FACILITY_ROLES[ft] ?? []) {
        expect(canSeeTab(role, landingTab(role, ft), ft), `${ft}/${role}`).toBe(true);
        for (const t of menuFor(role, [role], ft).flatMap((s) => s.items)) expect(facilityIncludesTab(ft, t.id), `${ft}/${role}/${t.id}`).toBe(true);
      }
    }
  });

  it('hospital-scope types are unchanged (except facility-only dashboards)', () => {
    for (const ft of ['hospital', 'health_centre', 'clinic'] as const) {
      for (const role of ALL_ROLES) {
        expect(menuFor(role, [role], ft)).toEqual(menuFor(role, [role], 'hospital'));
        expect(canSeeTab(role, 'dash-pharmacy', ft)).toBe(false);
      }
      expect(canSeeTab('clinician', 'consult', ft)).toBe(true);
    }
  });

  it('platform roles are not limited by a facility type', () => {
    expect(canSeeTab('saas_admin', 'platform-pricing', 'pharmacy')).toBe(true);
  });

  it('derives the type of older tenants from category / name', () => {
    expect(facilityTypeOfTenant({ category: 'Integrated Health Centre (CSI)', name: 'CSI X' })).toBe('health_centre');
    expect(facilityTypeOfTenant({ category: 'Sub-Divisional (CMA)', name: 'CMA Y' })).toBe('health_centre');
    expect(facilityTypeOfTenant({ category: 'Regional Hospital', name: 'HR' })).toBe('hospital');
    expect(facilityTypeOfTenant({ category: 'Pharmacy', name: 'P' })).toBe('pharmacy');
  });
});

describe('pricing', () => {
  beforeEach(() => localStorage.clear());

  it('starts at 5 000 FCFA per month for a health centre', () => {
    expect(DEFAULT_FACILITY_PLANS.find((p) => p.facilityType === 'health_centre')!.monthlyFeeXaf).toBe(5000);
    expect(startingPriceXaf()).toBe(5000);
    for (const p of DEFAULT_FACILITY_PLANS) expect(p.monthlyFeeXaf).toBeGreaterThanOrEqual(5000);
  });

  it('a server price or an offline edit overrides the default', () => {
    expect(savePlanPrice('plan-pharmacy', 9000)).toBeNull();
    expect(facilityPlans().find((p) => p.id === 'plan-pharmacy')!.monthlyFeeXaf).toBe(9000);
    expect(facilityPlans((n) => (n === 'Pharmacy plan' ? 12000 : null)).find((p) => p.id === 'plan-pharmacy')!.monthlyFeeXaf).toBe(12000);
    expect(savePlanPrice('plan-pharmacy', 1.5)).not.toBeNull();
  });

  it('a new subscription is a 90-day trial', () => {
    const now = new Date('2026-01-01T00:00:00Z');
    expect(TRIAL_DAYS).toBe(90);
    expect(trialEndDate(now)).toBe('2026-04-01T00:00:00.000Z');
    const sub = newTrialSubscription('health_centre', now);
    expect(sub).toMatchObject({ subscriptionStatus: 'trial', monthlyFeeXaf: 5000, subscriptionPlan: 'Health centre plan', trialEndsAt: '2026-04-01T00:00:00.000Z' });
    expect(trialDaysLeft(sub, new Date('2026-03-02T00:00:00Z'))).toBe(30);
    expect(trialLabel(sub, 'en', new Date('2026-03-02T00:00:00Z'))).toBe('Trial — 30 days left');
  });

  it('converts trial to active at the plan price after the end date', () => {
    const t = { ...newTrialSubscription('pharmacy', new Date('2026-01-01T00:00:00Z')), monthlyFeeXaf: 0 } as unknown as TenantHospital;
    expect(convertExpiredTrial(t, new Date('2026-03-31T00:00:00Z'))).toBe(t);
    const after = convertExpiredTrial(t, new Date('2026-04-02T00:00:00Z'));
    expect(after.subscriptionStatus).toBe('active');
    expect(after.monthlyFeeXaf).toBe(7500);
  });
});

const FORM: SignupForm = {
  ...EMPTY_SIGNUP, facilityType: 'pharmacy', facilityName: 'Pharmacie Test', region: 'Centre', town: 'Yaoundé', phone: '+237 600 000 000',
  email: 'contact@pharma.test', licenceNumber: 'LIC-1', adminName: 'Awa Example', adminEmail: 'awa@pharma.test', adminPhone: '+237 600 000 001',
};

describe('sign-up', () => {
  beforeEach(() => localStorage.clear());

  it('validates each step', () => {
    expect(Object.keys(validateSignupStep(1, EMPTY_SIGNUP))).toEqual(expect.arrayContaining(['facilityName', 'region', 'town', 'phone', 'email', 'licenceNumber']));
    expect(validateSignupStep(1, FORM)).toEqual({});
    expect(validateSignupStep(2, FORM)).toEqual({});
  });

  it('offline creates a trial tenant and a demo admin for that facility', () => {
    const r = submitSignup(FORM, 'offline', new Date('2026-01-01T00:00:00Z'));
    expect(r.kind).toBe('created');
    if (r.kind !== 'created') return;
    expect(r.tenant).toMatchObject({ subscriptionStatus: 'trial', facilityType: 'pharmacy', trialEndsAt: '2026-04-01T00:00:00.000Z', monthlyFeeXaf: 7500 });
    expect(offlineDb.getTenantHospital(r.tenant.id)?.name).toBe('Pharmacie Test');
    expect(r.admin).toMatchObject({ role: 'admin', facilityType: 'pharmacy', facilityName: 'Pharmacie Test' });
    expect(landingTab(r.admin.role, r.admin.facilityType)).toBe('dash-pharmacy');
  });

  it('server mode without an endpoint does not POST: it records a request', () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    const before = offlineDb.getTenantHospitals().length;
    const r = submitSignup(FORM, 'server');
    expect(r.kind).toBe('requested');
    expect(fetchSpy).not.toHaveBeenCalled();
    expect(offlineDb.getTenantHospitals().length).toBe(before);
    expect(listSignupRequests()).toHaveLength(1);
    fetchSpy.mockRestore();
  });

  it('the wizard walks to the plan and shows "3 months free" (server mode: thank-you message)', () => {
    render(<SignupView language="en" mode="server" />);
    fireEvent.click(screen.getByTestId('signup-type-pharmacy'));
    fireEvent.click(screen.getByTestId('signup-next'));
    fireEvent.click(screen.getByTestId('signup-next'));
    expect(screen.getByText('Enter the facility name.')).toBeTruthy();
    const typeIn = (k: string, v: string) => fireEvent.change(screen.getByTestId(`signup-${k}`), { target: { value: v } });
    typeIn('facilityName', FORM.facilityName); typeIn('region', FORM.region); typeIn('town', FORM.town); typeIn('phone', FORM.phone); typeIn('email', FORM.email); typeIn('licenceNumber', FORM.licenceNumber);
    fireEvent.click(screen.getByTestId('signup-next'));
    typeIn('adminName', FORM.adminName); typeIn('adminEmail', FORM.adminEmail); typeIn('adminPhone', FORM.adminPhone);
    fireEvent.click(screen.getByTestId('signup-next'));
    expect(screen.getByTestId('signup-plan').textContent).toContain('3 months free');
    expect(screen.getByTestId('signup-plan').textContent).toContain('7 500 FCFA');
    fireEvent.click(screen.getByTestId('signup-next'));
    expect(screen.getByTestId('signup-done-requested')).toBeTruthy();
  });
});
