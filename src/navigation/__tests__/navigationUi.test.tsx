import { describe, it, expect, beforeEach } from 'vitest';
import React from 'react';
import { render, screen, act, fireEvent } from '@testing-library/react';
import { Sidebar } from '../../components/Sidebar';
import { NotAuthorisedPanel, NotFoundPanel } from '../panels';
import { useHashTab, tabFromHash, hashForTab, documentTitle, tabLabel } from '../routing';
import { ALL_ROLES } from '../roles';
import { menuFor } from '../menus';
import { canSeeTab } from '../permissions';
import { TABS } from '../tabs';

describe('Sidebar per role', () => {
  for (const role of ALL_ROLES.filter((r) => r !== 'patient')) {
    it(`${role}: shows exactly its need-first menu`, () => {
      const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role={role} />);
      const ids = Array.from(container.querySelectorAll('aside button[data-tab]')).map((b) => b.getAttribute('data-tab'));
      const expected = menuFor(role, [role]).flatMap((s) => s.items).map((t) => t.id).filter((id) => id !== 'standards');
      expect(ids).toEqual(expected);
      for (const id of ids) expect(canSeeTab(role, id!)).toBe(true);
    });
  }

  it('hides platform screens from clinicians', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="clinician" />);
    expect(container.textContent).not.toMatch(/SaaS platform admin|Data engine|Admin and facility hub|Payroll|Launch auditor|Interoperability gateway|Sync manager|Form builder/);
  });

  it('shows a module that is OFF as disabled with "Module not enabled"', () => {
    const select: string[] = [];
    const { container } = render(<Sidebar currentTab="" onSelectTab={(t) => select.push(t)} language="en" role="pharmacist" />);
    const desk = container.querySelector('aside button[data-tab="desk-pharmacy"]') as HTMLButtonElement;
    expect(desk.disabled).toBe(true);
    expect(desk.textContent).toContain('Module not enabled');
    fireEvent.click(desk);
    expect(select).toEqual([]);
    fireEvent.click(container.querySelector('aside button[data-tab="pharmacy"]')!);
    expect(select).toEqual(['pharmacy']);
  });

  it('renders French labels', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="fr" role="cashier" />);
    expect(container.textContent).toContain('Caisse');
    expect(container.textContent).toContain('Module non activé');
  });

  it('renders nothing for a patient-only account', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="patient" />);
    expect(container.innerHTML).toBe('');
  });
});

describe('panels', () => {
  it('not authorised and not found', () => {
    let home = 0;
    render(<><NotAuthorisedPanel onHome={() => home++} /><NotFoundPanel language="fr" /></>);
    expect(screen.getByTestId('not-authorised').textContent).toContain('Not authorised');
    expect(screen.getByTestId('not-found').textContent).toContain('Page introuvable');
    fireEvent.click(screen.getByText('Go to my dashboard'));
    expect(home).toBe(1);
  });
});

describe('hash routing', () => {
  beforeEach(() => window.history.replaceState(null, '', '/'));

  it('parses and builds hashes; titles every screen', () => {
    expect(tabFromHash('#/consult')).toBe('consult');
    expect(tabFromHash('#consult')).toBe('consult');
    expect(tabFromHash('')).toBe('');
    expect(hashForTab('clin-maternity')).toBe('#/clin-maternity');
    expect(documentTitle(tabLabel('consult', 'en'))).toBe('Consultation · Medicabria');
    expect(tabLabel('followup', 'fr')).toBe('Suivi des patients');
    for (const t of TABS) expect(tabLabel(t.id, 'en')).toBe(t.en);
  });

  const Probe: React.FC = () => {
    const { tab, navigate } = useHashTab();
    return <div><span data-testid="tab">{tab}</span><button onClick={() => navigate('lab')}>go</button></div>;
  };

  it('reads a deep link, pushes on navigate and follows back/forward', () => {
    window.history.replaceState(null, '', '/#/consult');
    render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('consult');
    fireEvent.click(screen.getByText('go'));
    expect(window.location.hash).toBe('#/lab');
    expect(screen.getByTestId('tab').textContent).toBe('lab');
    act(() => {
      window.history.replaceState(null, '', '/#/consult');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
    expect(screen.getByTestId('tab').textContent).toBe('consult');
    act(() => {
      window.location.hash = '#/billing';
      window.dispatchEvent(new HashChangeEvent('hashchange'));
    });
    expect(screen.getByTestId('tab').textContent).toBe('billing');
  });
});
