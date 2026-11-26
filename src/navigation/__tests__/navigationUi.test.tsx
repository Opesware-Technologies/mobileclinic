import { describe, it, expect, beforeEach } from 'vitest';
import React from 'react';
import { render, screen, act, fireEvent, waitFor } from '@testing-library/react';
import { configureApiRuntime } from '../../api/apiRuntime';
import { Sidebar } from '../../components/Sidebar';
import { NotAuthorisedPanel, NotFoundPanel } from '../panels';
import { useHashTab, usePathTab, tabFromHash, tabFromPath, hashForTab, pathForTab, isReservedPath, readTabFromLocation, documentTitle, tabLabel } from '../routing';
import { ALL_ROLES } from '../roles';
import { menuFor } from '../menus';
import { canSeeTab } from '../permissions';
import { TABS } from '../tabs';

describe('Sidebar per role', () => {
  for (const role of ALL_ROLES.filter((r) => r !== 'patient')) {
    it(`${role}: shows exactly its need-first menu`, () => {
      const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role={role} />);
      const ids = Array.from(container.querySelectorAll('aside button[data-tab]')).map((b) => b.getAttribute('data-tab'));
      // server-only (flagged) screens are not listed without a server runtime (none in this test)
      const expected = menuFor(role, [role]).flatMap((s) => s.items).filter((t) => !t.flag).map((t) => t.id).filter((id) => id !== 'standards');
      expect(ids).toEqual(expected);
      for (const id of ids) expect(canSeeTab(role, id!)).toBe(true);
    });
  }

  it('hides platform screens from clinicians', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="clinician" />);
    expect(container.textContent).not.toMatch(/Platform overview|SaaS platform admin|Data engine|Admin and facility hub|Payroll|Launch auditor|Interoperability gateway|Sync manager|Form builder/);
  });

  const flagsRuntime = (fetchImpl: typeof fetch) => configureApiRuntime({ baseUrl: 'https://api.test', getToken: async () => 'tok', fetchImpl });
  const json = (body: unknown) => async () => new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } });
  const deskBtn = (c: HTMLElement) => c.querySelector('aside button[data-tab="desk-pharmacy"]') as HTMLButtonElement | null;

  it('with no server (sandbox / demo session) server-only screens are not listed, and nothing is shown as "Module not enabled"', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="pharmacist" />);
    expect(deskBtn(container)).toBeNull();
    expect(container.querySelector('aside button[data-tab="pharmacy"]')).not.toBeNull();
    expect(container.textContent).not.toContain('Module not enabled');
  });

  it('with the server: listed and clickable when ON, left out when the server says OFF', async () => {
    flagsRuntime(json({ flags: { hospital_operations: true } }) as unknown as typeof fetch);
    try {
      const select: string[] = [];
      const { container } = render(<Sidebar currentTab="" onSelectTab={(t) => select.push(t)} language="en" role="pharmacist" />);
      await waitFor(() => expect(deskBtn(container)).not.toBeNull());
      fireEvent.click(deskBtn(container)!);
      expect(select).toEqual(['desk-pharmacy']);
    } finally { configureApiRuntime(null); }
    flagsRuntime(json({ flags: { hospital_operations: false } }) as unknown as typeof fetch);
    try {
      const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="pharmacist" />);
      await waitFor(() => expect(deskBtn(container)).toBeNull());
      expect(container.textContent).not.toContain('Module not enabled');
    } finally { configureApiRuntime(null); }
  });

  it('a failed flag request (network, expired session) keeps server screens listed', async () => {
    flagsRuntime((async () => { throw new Error('offline'); }) as unknown as typeof fetch);
    try {
      const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="en" role="pharmacist" />);
      await act(async () => { await new Promise((r) => setTimeout(r, 20)); });
      expect(deskBtn(container)).not.toBeNull();
      expect(deskBtn(container)!.disabled).toBe(false);
    } finally { configureApiRuntime(null); }
  });

  it('renders French labels', () => {
    const { container } = render(<Sidebar currentTab="" onSelectTab={() => {}} language="fr" role="cashier" />);
    expect(container.textContent).toContain('Mon tableau de bord');
    expect(container.textContent).not.toContain('Module non activé');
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

describe('path routing', () => {
  beforeEach(() => window.history.replaceState(null, '', '/'));

  it('parses and builds paths; titles every screen', () => {
    expect(tabFromPath('/consult')).toBe('consult');
    expect(tabFromPath('/consult/')).toBe('consult');
    expect(tabFromPath('/')).toBe('');
    expect(tabFromPath('')).toBe('');
    expect(tabFromPath('/index.html')).toBe('');
    expect(tabFromPath('/consult?code=abc&state=xyz')).toBe('consult');
    expect(pathForTab('clin-maternity')).toBe('/clin-maternity');
    expect(hashForTab('clin-maternity')).toBe('/clin-maternity');
    expect(tabFromHash('#/consult')).toBe('consult');
    expect(useHashTab).toBe(usePathTab);
    expect(documentTitle(tabLabel('consult', 'en'))).toBe('Consultation · Medicabria');
    expect(tabLabel('followup', 'fr')).toBe('Suivi des patients');
    for (const t of TABS) expect(tabLabel(t.id, 'en')).toBe(t.en);
  });

  it('never treats reserved paths as screens', () => {
    for (const p of ['/verify/x', '/verify/CM-MED-2026-ABCDE12345', '/api/v1/x', '/auth/realms/opes', '/actuator/health', '/assets/index.js', '/api']) {
      expect(isReservedPath(p)).toBe(true);
      expect(tabFromPath(p)).toBe('');
    }
    expect(isReservedPath('/consult')).toBe(false);
    window.history.replaceState(null, '', '/verify/x#/consult');
    expect(readTabFromLocation()).toBe('');
    expect(window.location.pathname).toBe('/verify/x');
  });

  const Probe: React.FC = () => {
    const { tab, navigate, replace } = usePathTab();
    return <div><span data-testid="tab">{tab}</span><button onClick={() => navigate('lab')}>go</button><button onClick={() => replace('billing')}>swap</button></div>;
  };

  it('reads a deep link, pushes on navigate, replaces without pushing and follows back/forward', () => {
    window.history.replaceState(null, '', '/consult');
    render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('consult');
    const before = window.history.length;
    fireEvent.click(screen.getByText('go'));
    expect(window.location.pathname).toBe('/lab');
    expect(window.location.hash).toBe('');
    expect(window.history.length).toBe(before + 1);
    expect(screen.getByTestId('tab').textContent).toBe('lab');
    fireEvent.click(screen.getByText('swap'));
    expect(window.location.pathname).toBe('/billing');
    expect(window.history.length).toBe(before + 1);
    act(() => {
      window.history.replaceState(null, '', '/consult');
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
    expect(screen.getByTestId('tab').textContent).toBe('consult');
  });

  it('migrates a legacy #/<screen> URL to the path form once, without adding a history entry', () => {
    window.history.replaceState(null, '', '/#/consult');
    const before = window.history.length;
    render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('consult');
    expect(window.location.pathname).toBe('/consult');
    expect(window.location.hash).toBe('');
    expect(window.history.length).toBe(before);
  });

  it('ignores the query string (Keycloak ?code=...&state=...) and survives its removal', () => {
    window.history.replaceState(null, '', '/?code=abc&state=xyz');
    const first = render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('');
    window.history.replaceState(null, '', window.location.pathname);
    expect(window.location.pathname + window.location.search).toBe('/');
    first.unmount();
    window.history.replaceState(null, '', '/lab?code=abc&state=xyz');
    const second = render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('lab');
    second.unmount();
    window.history.replaceState(null, '', '/?code=abc&state=xyz#/consult');
    render(<Probe />);
    expect(screen.getByTestId('tab').textContent).toBe('consult');
    expect(window.location.pathname + window.location.search).toBe('/consult?code=abc&state=xyz');
  });
});
