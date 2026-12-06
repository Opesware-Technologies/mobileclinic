import React from 'react';
import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, expect, it } from 'vitest';
import { MedicationRounds } from '../MedicationRounds';
import { mapServerRoles, primaryRole } from '../../navigation/roles';
import { EMAR_GIVE_ROLES, EMAR_ORDER_ROLES, WITNESS_PIN_ROLES } from '../ward/wardRoles';
import expected from '../../test/resources/authz/expected-roles.json';
import { installApi, uninstallApi } from './wiringTestKit';

afterEach(() => { cleanup(); uninstallApi(); });

function renderRounds(claims: string[]) {
  const roles = mapServerRoles(claims);
  const due = { id: 'test-dose', patientId: 'test-patient', orderId: 'test-order',
    scheduledAt: new Date().toISOString(), status: 'scheduled' };
  installApi(['emar'], ({path}) => {
    const route = path.split('?')[0];
    if (route.endsWith('/emar/config')) return {status: 200, body: {configured: true, windowMinutes: 60, timeCriticalWindowMinutes: 30}};
    if (route.endsWith('/emar/administrations')) return {status: 200, body: [due]};
    if (route.endsWith('/emar/orders')) return {status: 200, body: [{id: due.orderId, patientId: due.patientId, drugCode: 'TEST', drugName: 'Synthetic test item', doseValue: 1, doseUnit: 'unit', route: 'synthetic'}]};
    if (route.endsWith('/safety-check')) return {status: 200, body: {taskId: due.id, patientId: due.patientId, highAlert: false, allergyLevel: 'none', allergyMatches: [], allergiesRecorded: true}};
    return {status: 200, body: {items: []}};
  });
  return render(<MedicationRounds roles={roles.length ? roles : [primaryRole(roles)]} language="en" />);
}

it('keeps the bedside and witness actions aligned with server permissions', () => {
  expect([...EMAR_GIVE_ROLES].sort()).toEqual(expected['POST /api/v1/orders-medication/emar/administrations/{id}/administer']);
  expect([...WITNESS_PIN_ROLES].sort()).toEqual(expected['PUT /api/v1/orders-medication/emar/witness-pin']);
  expect([...EMAR_ORDER_ROLES].sort()).toEqual(expected['POST /api/v1/orders-medication/emar/orders']);
});

it('lets a ward nurse open the real bedside action without showing the clinician ordering form', async () => {
  renderRounds(['ward_nurse']);
  fireEvent.click(within(await screen.findByTestId('dose-test-dose')).getByText('Give or record'));
  expect(await screen.findByTestId('dose-dialog')).toBeInTheDocument();
  expect(screen.queryByTestId('emar-order-form')).toBeNull();
});

it.each([['admin'], ['unknown-provider-role']])('hides clinical give, witness and ordering controls from %s', async (role) => {
  renderRounds([role]);
  expect(await screen.findByTestId('dose-test-dose')).toBeInTheDocument();
  expect(screen.queryByText('Give or record')).toBeNull();
  expect(screen.queryByText('Set my witness PIN')).toBeNull();
  expect(screen.queryByTestId('emar-order-form')).toBeNull();
});
