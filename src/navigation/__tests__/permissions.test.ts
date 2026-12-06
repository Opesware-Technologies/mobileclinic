import { describe, it, expect } from 'vitest';
import { readFileSync } from 'fs';
import path from 'path';
import { canSeeTab, tabStatus, isKnownTab } from '../permissions';
import { TABS, TAB_ALIASES } from '../tabs';
import { ALL_ROLES, mapServerRoles, primaryRole, rolesForAccount } from '../roles';
import { ROLE_MENUS, LANDING_TAB, menuFor, bottomBarTabs } from '../menus';
import type { AppRole } from '../../types/index.ts';

const expected: Record<string, string[]> = JSON.parse(
  readFileSync(path.resolve(__dirname, '../../test/resources/authz/expected-roles.json'), 'utf8'),
);
function serverReadRoles(prefix: string): Set<string> {
  const out = new Set<string>();
  for (const [op, roles] of Object.entries(expected)) {
    const [method, p] = op.split(' ');
    if (method === 'GET' && p.startsWith(`/api/v1/${prefix}`)) roles.forEach((r) => out.add(r));
  }
  return out;
}

/** The full expected matrix: every role x every screen (a hospital account; the pharmacy / imaging / laboratory dashboards belong to those facility types only). */
const FACILITY_ONLY = new Set(['dash-pharmacy', 'dash-imaging', 'dash-laboratory']);
const MATRIX: Record<string, AppRole[]> = Object.fromEntries(TABS.map((t) => [t.id, FACILITY_ONLY.has(t.id) ? [] : t.roles]));

const PLATFORM_ADMIN_SCREENS = ['platform-admin', 'pharmacy-data-engine', 'admin-hub', 'payroll', 'billing', 'gateway', 'sync'];

describe('canSeeTab', () => {
  for (const role of ALL_ROLES) {
    it(`matches the matrix for every screen (${role})`, () => {
      for (const tab of TABS) {
        expect(canSeeTab(role, tab.id), `${role} / ${tab.id}`).toBe(MATRIX[tab.id].includes(role));
      }
    });
  }

  it('every role listed for a screen is allowed by the server for the screen endpoints', () => {
    for (const tab of TABS) {
      if (!tab.endpoints.length) continue;
      const allowed = new Set<string>();
      for (const e of tab.endpoints) {
        const s = serverReadRoles(e);
        expect(s.size, `no server operations under ${e} (${tab.id})`).toBeGreaterThan(0);
        s.forEach((r) => allowed.add(r));
      }
      for (const r of tab.roles) {
        expect(allowed.has(r), `${r} may not read ${tab.endpoints.join(', ')} (${tab.id})`).toBe(true);
      }
    }
  });

  it('keeps clinicians off platform and admin screens', () => {
    for (const t of PLATFORM_ADMIN_SCREENS) expect(canSeeTab('clinician', t), t).toBe(false);
    expect(canSeeTab('clinician', 'consult')).toBe(true);
  });

  it('opens the SaaS platform admin only to platform_admin and saas_admin', () => {
    expect(ALL_ROLES.filter((r) => canSeeTab(r, 'platform-admin')).sort()).toEqual(['platform_admin', 'saas_admin']);
  });

  it('fixes the admin vs saas_admin mismatches', () => {
    for (const t of ['user-memberships', 'sync-review', 'api-access', 'data-import']) {
      expect(ALL_ROLES.filter((r) => canSeeTab(r, t)), t).toEqual(['admin']);
    }
    expect(canSeeTab('clinician', 'rule-policies')).toBe(true);
    expect(canSeeTab('clinician', 'deid-exports')).toBe(true);
    expect(canSeeTab('research_officer', 'deid-exports')).toBe(true);
  });

  it('accepts several roles and aliases; unknown screens are never visible', () => {
    expect(canSeeTab(['cashier', 'clinician'], 'consult')).toBe(true);
    expect(canSeeTab(['cashier'], 'consult')).toBe(false);
    expect(canSeeTab([], 'consult')).toBe(false);
    expect(canSeeTab(null, 'consult')).toBe(false);
    expect(canSeeTab('admin', 'approvals-inbox')).toBe(true);
    expect(canSeeTab('admin', 'nope')).toBe(false);
    expect(tabStatus('admin', 'nope')).toBe('not-found');
    expect(tabStatus('cashier', 'consult')).toBe('forbidden');
    expect(tabStatus('clinician', 'consult')).toBe('ok');
    expect(canSeeTab('clinician', 'clin-maternity')).toBe(true);
    expect(canSeeTab('cashier', 'reg-cssd')).toBe(false);
    expect(isKnownTab('reg-')).toBe(false);
    for (const [alias, target] of Object.entries(TAB_ALIASES)) expect(isKnownTab(alias) && isKnownTab(target), alias).toBe(true);
  });
});

describe('roles', () => {
  it('maps server realm roles and picks a primary role', () => {
    expect(mapServerRoles(['offline_access', 'pharmacist', 'clinician'])).toEqual(['clinician', 'pharmacist']);
    expect(mapServerRoles(['accountant'])).toEqual(['accountant']);
    expect(mapServerRoles(['ACCOUNTANT', 'hr_payroll'])).toEqual(['accountant', 'hr_payroll']);
  });

  it('offers the bedside eMAR to a ward nurse, and no clinical menu to an unprovisioned identity', () => {
    const ward = mapServerRoles(['offline_access', 'WARD_NURSE']);
    expect(ward).toEqual(['ward_nurse']);
    expect(LANDING_TAB[primaryRole(ward)]).toBe('emar');
    expect(menuFor(primaryRole(ward), ward).flatMap(s => s.items.map(i => i.id))).toEqual(['emar']);
    expect(canSeeTab(ward, 'emar')).toBe(true);
    expect(canSeeTab(ward, 'consult')).toBe(false);
    const empty = mapServerRoles(['unsupported-external-role', 'unassigned']);
    expect(empty).toEqual([]);
    expect(primaryRole(empty)).toBe('unassigned');
    expect(rolesForAccount(null)).toEqual({ role: 'unassigned', roles: [] });
    expect(rolesForAccount({role: 'unassigned', roles: []})).toEqual({role: 'unassigned', roles: []});
    expect(rolesForAccount({role: 'clinician', roles: ['ward_nurse']})).toEqual({role: 'ward_nurse', roles: ['ward_nurse']});
    expect(rolesForAccount({role: 'ward_nurse', roles: ['clinician','ward_nurse']}).role).toBe('ward_nurse');
    expect(menuFor(primaryRole(empty), empty)).toEqual([]);
    expect(TABS.some(tab => canSeeTab(primaryRole(empty), tab.id))).toBe(false);
  });

  it('shows the ledger and finance screens to accountant and staff records to hr_payroll', () => {
    for (const t of ['pricing-ledger', 'billing', 'insurance', 'money-controls']) expect(canSeeTab('accountant', t), t).toBe(true);
    for (const t of ['desk-cashier', 'catalogue', 'prices-setup', 'hr-management']) expect(canSeeTab('accountant', t), t).toBe(false);
    expect(canSeeTab('hr_payroll', 'hr-management')).toBe(true);
    expect(canSeeTab('hr_payroll', 'pricing-ledger')).toBe(false);
    expect(primaryRole(mapServerRoles(['triage_nurse']))).toBe('triage_nurse');
    expect(primaryRole([])).toBe('unassigned');
    expect(primaryRole(['clinician', 'admin'])).toBe('admin');
  });
});

describe('menus', () => {
  for (const role of ALL_ROLES) {
    it(`${role}: landing, menu and bottom bar only hold screens the role may open`, () => {
      expect(canSeeTab(role, LANDING_TAB[role])).toBe(true);
      const items = menuFor(role, [role]).flatMap((s) => s.items);
      expect(items[0].id).toBe(LANDING_TAB[role]);
      for (const i of items) expect(canSeeTab(role, i.id), i.id).toBe(true);
      expect(new Set(items.map((i) => i.id)).size).toBe(items.length);
      // every menu entry in the definition is reachable for the role (no silently dropped items)
      expect(ROLE_MENUS[role].flatMap((s) => s.tabs).length).toBe(items.length);
      const bar = bottomBarTabs(role, [role]);
      expect(bar.length).toBeLessThanOrEqual(5);
      expect(bar.map((b) => b.id)).toEqual(items.slice(0, bar.length).map((i) => i.id));
    });
  }

  it('labels are unique within a role menu, distinct icons within a section, and have no ticket numbers', () => {
    for (const role of ALL_ROLES) {
      for (const s of menuFor(role, [role])) {
        expect(new Set(s.items.map((i) => i.icon)).size, `${role}/${s.section}`).toBe(s.items.length);
      }
      const labels = menuFor(role, [role]).flatMap((s) => s.items.map((i) => i.en));
      expect(new Set(labels).size, role).toBe(labels.length);
    }
    for (const t of TABS) {
      expect(t.en).not.toMatch(/#\d/);
      expect(t.fr).not.toMatch(/#\d/);
      expect(t.fr.length).toBeGreaterThan(0);
    }
  });

  it('nurse, facility and admin menus are need-first', () => {
    expect(bottomBarTabs('triage_nurse', ['triage_nurse']).map((t) => t.id)).toEqual(['dash-nurse', 'desk-triage', 'triage', 'ipd', 'emar']);
    expect(menuFor('admin', ['admin'])[0].items.slice(0, 2).map((t) => t.id)).toEqual(['dash-admin', 'facility']);
    expect(bottomBarTabs('triage_nurse', ['triage_nurse'], () => false).map((t) => t.id)).not.toContain('desk-triage');
  });

  it('adds screens from secondary roles under Other screens', () => {
    const m = menuFor('clinician', ['clinician', 'cashier']);
    expect(m[m.length - 1].section).toBe('other');
    expect(m[m.length - 1].items.map((i) => i.id)).toContain('desk-cashier');
  });
});
