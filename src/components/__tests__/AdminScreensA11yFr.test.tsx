/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * D263: French labels and basic accessibility on the new admin screens (wording only, no logic change).
 * Every form control has an accessible name; the screens declare their language; French renders when language="fr";
 * English stays the default; every French string has an entry (no empty fallback).
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { DataImportAdmin } from '../DataImportAdmin.tsx';
import { DeidExportAdmin } from '../DeidExportAdmin.tsx';
import { ApiAccessAdmin } from '../ApiAccessAdmin.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { adminT, ADMIN_FR_KEYS } from '../../i18n/adminScreens';

const BASE = 'https://api.test';
function install(flags: string[]) {
  const fetchImpl = (async (url: string) => {
    const path = url.replace(BASE, '');
    const reply = (body: unknown) => ({ ok: true, status: 200, json: async () => body }) as Response;
    if (path.startsWith('/api/v1/platform/api-flags')) return reply({ flags: Object.fromEntries(flags.map((f) => [f, true])) });
    if (path.includes('/event-types')) return reply({ eventTypes: ['patient.registered'] });
    return reply({ items: [], nextCursor: null });
  }) as unknown as typeof fetch;
  configureApiRuntime({ baseUrl: BASE, getToken: async () => 'tok', fetchImpl, flagTtlMs: 0 });
}
function expectNamedControls(container: HTMLElement) {
  const controls = Array.from(container.querySelectorAll('input:not([type=hidden]), select, textarea')) as HTMLElement[];
  expect(controls.length).toBeGreaterThan(0);
  for (const c of controls) {
    const named = c.getAttribute('aria-label') || c.getAttribute('aria-labelledby') || c.closest('label');
    expect(named, c.outerHTML.slice(0, 80)).toBeTruthy();
  }
}

afterEach(() => configureApiRuntime(null));

describe('admin screens: French + accessibility', () => {
  it('every French entry is non-empty and English is the default', () => {
    const fr = adminT('fr'); const en = adminT(undefined);
    for (const k of ADMIN_FR_KEYS) { expect(fr(k).trim()).not.toBe(''); expect(en(k)).toBe(k); }
  });

  it('DataImportAdmin in French: labelled controls, lang=fr', async () => {
    install(['patient_access']);
    const { container } = render(<DataImportAdmin language="fr" />);
    expect(await screen.findByText('Essai à blanc')).toBeInTheDocument();
    expect(screen.getByText('Importer réellement')).toBeInTheDocument();
    expect(container.querySelector('[lang="fr"]')).not.toBeNull();
    expectNamedControls(container);
  });

  it('DeidExportAdmin in French: labelled controls', async () => {
    install(['research_ctms']);
    const { container } = render(<DeidExportAdmin language="fr" />);
    expect(await screen.findByText('Lancer l’export dé-identifié')).toBeInTheDocument();
    expect(screen.getByLabelText('Protocole du comité d’éthique')).toBeInTheDocument();
    expectNamedControls(container);
  });

  it('ApiAccessAdmin in French: labelled controls', async () => {
    install(['keys', 'webhooks']);
    const { container } = render(<ApiAccessAdmin language="fr" />);
    expect(await screen.findByText('Créer le client')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByLabelText('patient.registered')).toBeInTheDocument());
    expect(screen.getByText('Créer le webhook')).toBeInTheDocument();
    expectNamedControls(container);
  });
});
