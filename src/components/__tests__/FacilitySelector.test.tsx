/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility selector (D713) behind a flag, synthetic data: (a) render (flag OFF renders nothing and sends no request; ON lists the server facility ids,
 * tenant status and warnings; French); (b) behaviour (choice kept, a stale stored id is dropped, a single facility is chosen automatically);
 * (c) failure (a refused /identity/me is shown, no facility is guessed).
 */
import React from 'react';
import { describe, it, expect, afterEach, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { FacilitySelector } from '../FacilitySelector.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { getActiveFacility, setActiveFacility } from '../../api/activeFacility';
import { installMockApi, problem } from './apiMock';

const ME = '/api/v1/platform/identity/me';
const me = (facilityIds: string[], extra: object = {}) => ({ status: 200, body: { tenantId: 'synth', actorId: 'uid-a', roles: ['admin'], facilityIds, mfaVerified: true, permissions: [], ...extra } });
beforeEach(() => setActiveFacility(null));
afterEach(() => configureApiRuntime(null));

describe('FacilitySelector', () => {
  it('(a) flag OFF renders nothing and calls nothing; ON shows facilities, tenant status and warnings (French too)', async () => {
    const reqs = installMockApi({}, { [`GET ${ME}`]: () => me(['fac-1', 'fac-2'], { tenantStatus: 'trial', warnings: ['trial ends in 5 days'] }) });
    const { container, unmount } = render(<FacilitySelector enabled={false} />);
    expect(container).toBeEmptyDOMElement();
    expect(reqs.filter((r) => r.path === ME)).toHaveLength(0);
    unmount();

    render(<FacilitySelector enabled />);
    expect(await screen.findByRole('combobox', { name: 'Active facility' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'fac-2' })).toBeInTheDocument();
    expect(screen.getByText('trial')).toBeInTheDocument();
    expect(screen.getByRole('alert', { name: 'Warnings' })).toHaveTextContent('trial ends in 5 days');
    render(<FacilitySelector enabled language="fr" />);
    expect((await screen.findAllByRole('combobox', { name: 'Établissement actif' })).length).toBe(1);
  });

  it('(b) behaviour: the choice is kept, a stale stored id is dropped, a single facility is auto-chosen, "*" is the whole tenant', async () => {
    installMockApi({}, { [`GET ${ME}`]: () => me(['fac-1', '*']) });
    setActiveFacility('gone');
    render(<FacilitySelector enabled />);
    const sel = (await screen.findByRole('combobox', { name: 'Active facility' })) as HTMLSelectElement;
    await waitFor(() => expect(getActiveFacility()).toBeNull());
    expect(screen.getByRole('option', { name: 'Whole tenant' })).toBeInTheDocument();
    fireEvent.change(sel, { target: { value: 'fac-1' } });
    expect(getActiveFacility()).toBe('fac-1');
  });

  it('(b2) one facility is chosen automatically', async () => {
    installMockApi({}, { [`GET ${ME}`]: () => me(['only-fac']) });
    render(<FacilitySelector enabled />);
    await screen.findByRole('combobox', { name: 'Active facility' });
    await waitFor(() => expect(getActiveFacility()).toBe('only-fac'));
  });

  it('(c) a refused identity read is shown and no facility is guessed', async () => {
    installMockApi({}, { [`GET ${ME}`]: () => problem(401, 'token expired') });
    render(<FacilitySelector enabled />);
    expect(await screen.findByRole('alert')).toHaveTextContent(/Facility list not available.*token expired.*HTTP 401/);
    expect(screen.queryByRole('combobox')).toBeNull();
    expect(getActiveFacility()).toBeNull();
  });
});
