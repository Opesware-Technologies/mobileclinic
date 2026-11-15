/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * User memberships screen (D712), synthetic data: (a) render (no-runtime notice, list, role-gap warning always visible, French, labelled controls);
 * (b) behaviour (create, suspend with version, reactivate, facilities, login roles with reason);
 * (c) refusal (409 stale version / duplicate identity, 403 shown readably, nothing silently retried).
 */
import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { UserMembershipsAdmin } from '../UserMembershipsAdmin.tsx';
import { configureApiRuntime } from '../../api/apiRuntime';
import { installMockApi, problem, type Handler } from './apiMock';

const UM = '/api/v1/platform/user-memberships';
const m = (subjectId: string, status = 'active', version = 3, facilityIds: string[] = ['main']) => ({ subjectId, displayName: `Synthetic ${subjectId}`, status, facilityIds, version });
function routes(over: Record<string, Handler> = {}): Record<string, Handler> {
  return {
    [`GET ${UM}`]: () => ({ status: 200, body: { items: [m('uid-a'), m('uid-b', 'suspended', 5)] } }),
    [`POST ${UM}`]: () => ({ status: 201, body: m('uid-new', 'active', 1) }),
    [`POST ${UM}/uid-a/suspension`]: () => ({ status: 200, body: m('uid-a', 'suspended', 4) }),
    [`POST ${UM}/uid-b/reactivation`]: () => ({ status: 200, body: m('uid-b', 'active', 6) }),
    [`PUT ${UM}/uid-a/facilities`]: () => ({ status: 200, body: m('uid-a', 'active', 4, ['main', 'north']) }),
    [`GET ${UM}/uid-a/login-roles`]: () => ({ status: 200, body: { subjectId: 'uid-a', roles: ['clinician'], version: 3 } }),
    [`PUT ${UM}/uid-a/login-roles`]: () => ({ status: 200, body: { subjectId: 'uid-a', roles: ['clinician', 'admin'], version: 4 } }),
    ...over,
  };
}
afterEach(() => configureApiRuntime(null));
const fill = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } });

describe('UserMembershipsAdmin', () => {
  it('(a) renders: warning about roles without login role is always visible; list; labelled controls; French', async () => {
    const { unmount } = render(<UserMembershipsAdmin />);
    expect(screen.getByTestId('role-gap-warning')).toHaveTextContent(/triage nurse, pharmacist and cashier roles have no login role yet/);
    expect(screen.getByText(/no offline version/)).toBeInTheDocument();
    unmount();

    installMockApi({}, routes());
    const { container, unmount: u2 } = render(<UserMembershipsAdmin />);
    expect(await screen.findByText('Synthetic uid-a')).toBeInTheDocument();
    expect(screen.getByTestId('role-gap-warning')).toBeInTheDocument();
    expect(screen.getByRole('table')).toBeInTheDocument();
    for (const c of Array.from(container.querySelectorAll('input, select'))) expect(c.getAttribute('aria-label')).toBeTruthy();
    u2();

    render(<UserMembershipsAdmin language="fr" />);
    expect(screen.getByTestId('role-gap-warning')).toHaveTextContent(/infirmier de triage, pharmacien et caissier/);
    expect(await screen.findByRole('button', { name: 'Créer l’appartenance' })).toBeInTheDocument();
    expect(await screen.findByText('suspendu')).toBeInTheDocument();
  });

  it('(b) behaviour: create, suspend and reactivate with the membership version, facilities, login roles', async () => {
    const reqs = installMockApi({}, routes());
    render(<UserMembershipsAdmin />);
    await screen.findByText('Synthetic uid-a');

    fill('Identity provider subject', 'uid-new'); fill('Reason', 'synthetic hire');
    fireEvent.click(screen.getByRole('button', { name: 'Create membership' }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'POST' && r.path === UM)?.body).toEqual({ subjectId: 'uid-new', displayName: null, facilityIds: [], reason: 'synthetic hire' }));

    fireEvent.click(screen.getByRole('button', { name: 'Manage uid-a' }));
    fill('Reason for this change', 'left the clinic');
    fireEvent.click(screen.getByRole('button', { name: 'Suspend' }));
    await waitFor(() => expect(reqs.find((r) => r.path === `${UM}/uid-a/suspension`)?.body).toEqual({ version: 3, reason: 'left the clinic' }));

    fireEvent.click(screen.getByRole('button', { name: 'Manage uid-b' }));
    fireEvent.click(screen.getByRole('button', { name: 'Reactivate' }));
    await waitFor(() => expect(reqs.find((r) => r.path === `${UM}/uid-b/reactivation`)?.body).toEqual({ version: 5, reason: null }));

    fireEvent.click(screen.getByRole('button', { name: 'Manage uid-a' }));
    fill('Facilities of this user (comma separated)', 'main, north');
    fireEvent.click(screen.getByRole('button', { name: 'Save facilities' }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'PUT' && r.path === `${UM}/uid-a/facilities`)?.body).toMatchObject({ facilityIds: ['main', 'north'], version: 3 }));

    fireEvent.click(await screen.findByRole('button', { name: 'Load login roles' }));
    fireEvent.change(await screen.findByLabelText('Login roles (comma separated, complete set)'), { target: { value: 'clinician, admin' } });
    fill('Reason for this change', 'promote');
    fireEvent.click(screen.getByRole('button', { name: 'Save login roles' }));
    await waitFor(() => expect(reqs.find((r) => r.method === 'PUT' && r.path === `${UM}/uid-a/login-roles`)?.body).toEqual({ roles: ['clinician', 'admin'], version: 3, reason: 'promote' }));
  });

  it('(c) refusals: 409 duplicate identity, 409 stale version, 403 and a missing reason are shown; no silent retry', async () => {
    const reqs = installMockApi({}, routes({
      [`POST ${UM}`]: () => problem(409, 'identity already provisioned'),
      [`POST ${UM}/uid-a/suspension`]: () => problem(409, 'stale version'),
      [`PUT ${UM}/uid-a/login-roles`]: () => problem(403, 'role pharmacist is not grantable'),
    }));
    render(<UserMembershipsAdmin />);
    await screen.findByText('Synthetic uid-a');
    fill('Identity provider subject', 'uid-dup');
    fireEvent.click(screen.getByRole('button', { name: 'Create membership' }));
    await waitFor(() => expect(screen.getByRole('alert', { name: '' })).toBeTruthy());
    await waitFor(() => expect(screen.getAllByRole('alert').map((a) => a.textContent).join(' ')).toMatch(/Membership not created.*Conflict.*identity already provisioned.*HTTP 409/));

    fireEvent.click(screen.getByRole('button', { name: 'Manage uid-a' }));
    fireEvent.click(screen.getByRole('button', { name: 'Suspend' }));
    await waitFor(() => expect(screen.getAllByRole('alert').map((a) => a.textContent).join(' ')).toMatch(/Change not saved.*stale version.*HTTP 409/));
    expect(reqs.filter((r) => r.path === `${UM}/uid-a/suspension`)).toHaveLength(1);

    fireEvent.click(await screen.findByRole('button', { name: 'Load login roles' }));
    fireEvent.change(await screen.findByLabelText('Login roles (comma separated, complete set)'), { target: { value: 'pharmacist' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save login roles' }));
    await waitFor(() => expect(screen.getAllByRole('alert').map((a) => a.textContent).join(' ')).toMatch(/A reason is required/));
    expect(reqs.some((r) => r.method === 'PUT' && r.path.endsWith('/login-roles'))).toBe(false);
    fill('Reason for this change', 'try');
    fireEvent.click(screen.getByRole('button', { name: 'Save login roles' }));
    await waitFor(() => expect(screen.getAllByRole('alert').map((a) => a.textContent).join(' ')).toMatch(/role does not allow this action.*pharmacist is not grantable.*HTTP 403/));
  });
});
