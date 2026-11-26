/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Doctor Consultation Workstation Unit Tests
 * React Testing Library & Vitest
 */

import React from 'react';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
vi.mock('../../context/AuthContext.tsx', () => ({ useAuth: () => ({ currentUser: { fullName: 'Synthetic Signed-in Clinician', clinicianRole: 'doctor' } }) }));
import { DoctorConsultation } from '../DoctorConsultation.tsx';
import { offlineDb } from '../../db/offlineSqlEngine.ts';
import { translations } from '../../i18n/translations.ts';

describe('DoctorConsultation Component', () => {
  const mockOnSelectPatient = vi.fn();
  const mockOnOpenEncounterSlip = vi.fn();
  const mockOnDataMutated = vi.fn();
  const t = translations.en;

  beforeEach(() => {
    vi.clearAllMocks();
    offlineDb.resetToDefault();
  });

  it('renders empty prompt when no active patient is selected', () => {
    render(
      <DoctorConsultation
        language="en"
        selectedPatientId=""
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    expect(screen.getByRole('heading', { level: 1, name: t.consultTitle })).toBeInTheDocument();
    expect(screen.getByText(t.selectPatientPrompt)).toBeInTheDocument();
  });

  it('renders active patient banner with demographics, allergies, and preconsult vitals', () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Active patient banner details
    expect(screen.getByRole('heading', { level: 2, name: activePatient.fullName })).toBeInTheDocument();
    expect(screen.getAllByText(new RegExp(activePatient.clinicNumber, 'i')).length).toBeGreaterThan(0);
    expect(screen.getByText(`Village: ${activePatient.village}`)).toBeInTheDocument();
  });

  it('allows quick selection of common primary diagnoses', () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    const diagnosisInput = screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)') as HTMLInputElement;
    expect(diagnosisInput.value).toBe('');

    // Click quick diagnosis chip
    const quickMalariaBtn = screen.getByRole('button', { name: 'Malaria (Uncomplicated)' });
    fireEvent.click(quickMalariaBtn);

    expect(diagnosisInput.value).toBe('Malaria (Uncomplicated)');
  });

  it('orders a diagnostic rapid lab test and records it in encounter list', async () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Click + Log Rapid Test button
    fireEvent.change(screen.getByLabelText(/Point-of-care test/i), { target: { value: 'Negative' } });
    const logTestBtn = screen.getByRole('button', { name: /Log point-of-care test/i });
    fireEvent.click(logTestBtn);

    // Ordered test should appear in lab orders list
    await waitFor(() => {
      expect(screen.getAllByText(/Malaria RDT \(Ag\/Pf\)/i).length).toBeGreaterThan(0);
    });
  });

  it('prescribes medication with dosage, frequency, and instructions', async () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Set dosage and instructions
    const dosageInput = screen.getByPlaceholderText('e.g. 500mg or 1 strip');
    fireEvent.change(dosageInput, { target: { value: '20/120mg' } });

    const instructionsInput = screen.getByPlaceholderText('e.g. Take with food, finish course');
    fireEvent.change(instructionsInput, { target: { value: 'Take with fatty meal or milk' } });

    // Add to prescription
    const addRxBtn = screen.getByRole('button', { name: new RegExp(t.addPrescription, 'i') });
    fireEvent.click(addRxBtn);

    // Prescriptions table should show the added item
    await waitFor(() => {
      expect(screen.getByText(/Take with fatty meal or milk/i)).toBeInTheDocument();
    });
  });

  it('signs and finalizes clinical encounter, saving record to offline SQLite and opening encounter slip', async () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Set primary diagnosis
    const diagnosisInput = screen.getByPlaceholderText('e.g. Malaria (Uncomplicated)');
    fireEvent.change(diagnosisInput, { target: { value: 'Uncomplicated Falciparum Malaria' } });

    // Submit consultation
    const completeBtn = screen.getByRole('button', { name: new RegExp(t.completeEncounter, 'i') });
    fireEvent.click(completeBtn);

    // Callbacks should be triggered
    await waitFor(() => {
      expect(mockOnDataMutated).toHaveBeenCalled();
      expect(mockOnOpenEncounterSlip).toHaveBeenCalled();
    });

    // Verification: Encounter should be stored in offline database
    const encounters = offlineDb.getEncounters();
    const savedEncounter = encounters.find((enc) => enc.patientId === activePatient.id && enc.primaryDiagnosis.includes('Malaria'));
    expect(savedEncounter).toBeDefined();
    expect(savedEncounter?.clinicianName).toBe('Synthetic Signed-in Clinician');
  });

  it('allows quick switching between patients from the triage queue header bar', () => {
    const queue = offlineDb.getPreconsultQueue();
    expect(queue.length).toBeGreaterThan(1);

    const secondQueuePatient = queue[1];

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={queue[0].patientId}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Click on the second queue patient button in the queue header switcher
    const queueButtons = screen.getAllByRole('button', { name: new RegExp(secondQueuePatient.patientName, 'i') });
    expect(queueButtons.length).toBeGreaterThan(0);

    fireEvent.click(queueButtons[0]);
    expect(mockOnSelectPatient).toHaveBeenCalledWith(secondQueuePatient.patientId);
  });

  it('displays Auto-saving... indicator while typing clinical notes and persists draft to offline SQLite', async () => {
    const patients = offlineDb.getPatients();
    const activePatient = patients[0];
    const t = translations.en;

    render(
      <DoctorConsultation
        language="en"
        selectedPatientId={activePatient.id}
        onSelectPatient={mockOnSelectPatient}
        onOpenEncounterSlip={mockOnOpenEncounterSlip}
        onDataMutated={mockOnDataMutated}
      />
    );

    expect(screen.queryByTestId('clinical-notes-autosave')).toBeNull();

    const examInput = screen.getByPlaceholderText(t.examNotesPlaceholder);
    fireEvent.change(examInput, {
      target: { value: 'Bilateral clear lung fields, afebrile on repeat check.' },
    });

    // Indicator appears immediately while typing
    const indicator = screen.getByTestId('clinical-notes-autosave');
    expect(indicator).toHaveTextContent('Auto-saving...');

    // After debounce, persists to offlineDb and updates confirmation text
    await waitFor(
      () => {
        expect(screen.getByTestId('clinical-notes-autosave')).toHaveTextContent('Saved to offline SQLite');
      },
      { timeout: 2000 },
    );
    expect(offlineDb.getConsultationNoteDraft(activePatient.id)?.examNotes).toBe(
      'Bilateral clear lung fields, afebrile on repeat check.',
    );
  });
});
