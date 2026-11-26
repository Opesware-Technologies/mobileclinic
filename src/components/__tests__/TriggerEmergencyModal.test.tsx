/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Emergency broadcast modal: translated, locations from the facility's wards (or typed), initiator = signed-in user + real role label.
 */
import React from 'react';
import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
vi.mock('../../context/AuthContext.tsx', () => ({
  useAuth: () => ({ currentUser: { fullName: 'Synthetic Nurse', role: 'triage_nurse' }, role: 'triage_nurse', roles: ['triage_nurse'] }),
}));
import { TriggerEmergencyModal, initiatorRoleLabel } from '../TriggerEmergencyModal.tsx';
import { emergencyBroadcastService } from '../../services/emergencyBroadcastService.ts';
import { offlineDb } from '../../db/offlineSqlEngine.ts';

beforeEach(() => { window.localStorage.clear(); offlineDb.resetToDefault(); });
afterEach(() => { vi.restoreAllMocks(); });

describe('TriggerEmergencyModal', () => {
  it('offers the facility wards (no invented places), sends the signed-in nurse and her role label', () => {
    const send = vi.spyOn(emergencyBroadcastService, 'triggerBroadcast').mockImplementation(() => undefined as never);
    const onClose = vi.fn();
    render(<TriggerEmergencyModal language="en" onClose={onClose} />);
    expect(screen.queryByText(/Mobile Van Surgical Pod/)).not.toBeInTheDocument();
    const ward = offlineDb.getWards()[0];
    expect(ward).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: ward.name }));
    expect(screen.getByLabelText(/Location \(ward, room or bed\)/)).toHaveValue(ward.name);
    expect(screen.getByTestId('emergency-initiator')).toHaveTextContent('Synthetic Nurse · Nurse');
    fireEvent.click(screen.getByRole('button', { name: /Broadcast Code Blue now/ }));
    expect(send).toHaveBeenCalledWith(expect.objectContaining({ location: ward.name, initiatorName: 'Synthetic Nurse', initiatorRole: 'Nurse', codeType: 'code_blue' }));
    expect(onClose).toHaveBeenCalled();
  });

  it('location is required and can be typed freely', () => {
    const send = vi.spyOn(emergencyBroadcastService, 'triggerBroadcast').mockImplementation(() => undefined as never);
    render(<TriggerEmergencyModal language="en" onClose={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: /Broadcast Code Blue now/ }));
    expect(send).not.toHaveBeenCalled();
    expect(screen.getByText('Enter the location.')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Location \(ward, room or bed\)/), { target: { value: 'Salle 3, lit 2' } });
    fireEvent.click(screen.getByRole('button', { name: /Broadcast Code Blue now/ }));
    expect(send).toHaveBeenCalledWith(expect.objectContaining({ location: 'Salle 3, lit 2' }));
  });

  it('French screen is translated, including the role label', () => {
    render(<TriggerEmergencyModal language="fr" onClose={vi.fn()} />);
    expect(screen.getByText("Alerte d'urgence")).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Diffuser Code bleu maintenant/ })).toBeInTheDocument();
    expect(screen.getByTestId('emergency-initiator')).toHaveTextContent('Infirmier(ère)');
    expect(initiatorRoleLabel('clinician', 'en')).toBe('Doctor');
  });
});
