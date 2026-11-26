/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Triage Station Unit Tests
 * React Testing Library & Vitest
 * Location: src/components/TriageStation.test.tsx
 */

import React from 'react';
import { describe, it, expect, beforeEach, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { TriageStation } from './TriageStation.tsx';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { translations } from '../i18n/translations.ts';

describe('TriageStation Component', () => {
  const mockOnSelectPatientForConsult = vi.fn();
  const mockOnDataMutated = vi.fn();
  const t = translations.en;

  beforeEach(() => {
    vi.clearAllMocks();
    offlineDb.resetToDefault();
  });

  it('correctly renders patient intake search and queue header fields', () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Main header and subtitle
    expect(screen.getByRole('heading', { level: 1, name: t.triageTitle })).toBeInTheDocument();
    expect(screen.getByText(t.triageSubtitle)).toBeInTheDocument();

    // Patient search input and scanner button
    expect(screen.getByPlaceholderText(t.searchPatientsPlaceholder)).toBeInTheDocument();
    expect(screen.getByText('Scan patient QR')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Select patient' })).toBeInTheDocument();

    // Action button to trigger walk-in patient intake
    expect(screen.getAllByText(t.newPatientIntake).length).toBeGreaterThan(0);
  });

  it('selects a patient and renders all clinical intake and vital signs input fields', async () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    const patients = offlineDb.getPatients();
    const targetPatient = patients[0];

    // Select the first patient in the list
    const selectButtons = screen.getAllByRole('button', { name: /Select →/i });
    expect(selectButtons.length).toBeGreaterThan(0);
    fireEvent.click(selectButtons[0]);

    // Step 2 Pre-consultation intake section should be revealed
    await waitFor(() => {
      expect(screen.getByText(new RegExp(t.preconsultHeader, 'i'))).toBeInTheDocument();
    });

    // Patient demographic banner verification
    expect(screen.getAllByText(targetPatient.fullName).length).toBeGreaterThan(0);
    expect(screen.getAllByText(new RegExp(targetPatient.clinicNumber, 'i')).length).toBeGreaterThan(0);

    // Verify all intake form fields are rendered
    expect(screen.getByPlaceholderText(t.qReasonPlaceholder)).toBeInTheDocument();
    expect(screen.getByPlaceholderText('120')).toBeInTheDocument(); // Systolic BP
    expect(screen.getByPlaceholderText('80')).toBeInTheDocument();  // Diastolic BP
    expect(screen.getByPlaceholderText('72')).toBeInTheDocument();  // Heart Rate
    expect(screen.getByPlaceholderText('36.8')).toBeInTheDocument(); // Temperature
    expect(screen.getByPlaceholderText('98')).toBeInTheDocument();  // SpO2 %
    expect(screen.getByPlaceholderText('18')).toBeInTheDocument();  // Respiratory Rate
    expect(screen.getByPlaceholderText('100')).toBeInTheDocument(); // Blood Glucose
    expect(screen.getByPlaceholderText('65')).toBeInTheDocument();  // Weight (kg)

    // Verify symptom selection options are present
    expect(screen.getByText(t.symptomFever)).toBeInTheDocument();
    expect(screen.getByText(t.symptomCough)).toBeInTheDocument();
    expect(screen.getByText(t.symptomHeadache)).toBeInTheDocument();

    // Verify Triage Submission action button is present
    expect(screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') })).toBeInTheDocument();
  });

  it('handles clinical form submission and successfully commits preconsult to offline queue', async () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    const patients = offlineDb.getPatients();
    const targetPatient = patients[0];

    // Select target patient
    const selectButtons = screen.getAllByRole('button', { name: /Select →/i });
    fireEvent.click(selectButtons[0]);

    // Fill in chief complaint and symptoms
    const reasonInput = screen.getByPlaceholderText(t.qReasonPlaceholder);
    fireEvent.change(reasonInput, { target: { value: 'High intermittent fever, chills, and severe headache' } });
    // Symptom duration is required (no invented default).
    fireEvent.change(screen.getByLabelText(t.qDuration), { target: { value: '2' } });

    // Toggle symptom buttons
    const feverBtn = screen.getByText(t.symptomFever);
    fireEvent.click(feverBtn);

    // Fill in objective vital signs
    fireEvent.change(screen.getByPlaceholderText('120'), { target: { value: '130' } });
    fireEvent.change(screen.getByPlaceholderText('80'), { target: { value: '85' } });
    fireEvent.change(screen.getByPlaceholderText('72'), { target: { value: '92' } });
    fireEvent.change(screen.getByPlaceholderText('36.8'), { target: { value: '38.7' } });
    fireEvent.change(screen.getByPlaceholderText('98'), { target: { value: '96' } });
    fireEvent.change(screen.getByPlaceholderText('18'), { target: { value: '20' } });
    fireEvent.change(screen.getByPlaceholderText('100'), { target: { value: '110' } });
    fireEvent.change(screen.getByPlaceholderText('65'), { target: { value: '70' } });

    // Submit triage intake form
    const submitBtn = screen.getByRole('button', { name: new RegExp(t.submitTriage, 'i') });
    fireEvent.click(submitBtn);

    // Verify database mutation callback was triggered and confirmation message is displayed
    await waitFor(() => {
      expect(mockOnDataMutated).toHaveBeenCalled();
    });
    expect(screen.getByText(t.triageCompleted)).toBeInTheDocument();

    // Verify database queue has record with submitted vitals
    const queue = offlineDb.getPreconsultQueue();
    const queuedRecord = queue.find((item) => item.patientId === targetPatient.id);
    expect(queuedRecord).toBeDefined();
    expect(queuedRecord?.vitals?.temperatureC).toBe(38.7);
    expect(queuedRecord?.vitals?.systolicBp).toBe(130);
  });

  it('triggers real-time CDS alerts and updates MEWS acuity when critical vitals are entered', async () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Select patient
    const selectButtons = screen.getAllByRole('button', { name: /Select →/i });
    fireEvent.click(selectButtons[0]);

    // Enter critical vital signs: SBP 195 (Hypertensive Crisis), HR 135 (Severe Tachycardia), SpO2 86% (Critical Hypoxia)
    fireEvent.change(screen.getByPlaceholderText('120'), { target: { value: '195' } });
    fireEvent.change(screen.getByPlaceholderText('72'), { target: { value: '135' } });
    fireEvent.change(screen.getByPlaceholderText('98'), { target: { value: '86' } });

    // CDS alerts should appear on screen
    await waitFor(() => {
      expect(screen.getByText(/Hypertensive Crisis/i)).toBeInTheDocument();
      expect(screen.getByText(/Critical Hypoxia Detected/i)).toBeInTheDocument();
    });

    // MEWS automated triage score banner should display immediate/red acuity
    expect(screen.getByText(/Immediate \/ Red Priority/i)).toBeInTheDocument();
  });

  it('opens walk-in patient modal, handles new registration form, and activates triage', async () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    // Click Register New Patient
    const registerButtons = screen.getAllByText(t.newPatientIntake);
    fireEvent.click(registerButtons[0]);

    // Form inputs inside registration modal (no invented example names or foreign phone placeholders; age is required)
    fireEvent.change(screen.getByLabelText(/Full name/), { target: { value: 'Alice Bih' } });
    fireEvent.change(screen.getByLabelText(/Age \(years\)/), { target: { value: '34' } });
    fireEvent.change(screen.getByLabelText(/Village \/ community/), { target: { value: 'Molyko, Buea' } });
    fireEvent.change(screen.getByLabelText(/Phone number/), { target: { value: '+237 675 889 900' } });

    // Submit modal
    const submitModalBtn = screen.getByRole('button', { name: /Register & Continue/i });
    fireEvent.click(submitModalBtn);

    // Verify patient was created, mutation called, and newly created patient is activated for intake
    await waitFor(() => {
      expect(mockOnDataMutated).toHaveBeenCalled();
      expect(screen.getAllByText('Alice Bih').length).toBeGreaterThan(0);
      expect(screen.getByText(new RegExp(t.preconsultHeader, 'i'))).toBeInTheDocument();
    });

    const createdInDb = offlineDb.getPatients().find((p) => p.fullName === 'Alice Bih');
    expect(createdInDb).toBeDefined();
    expect(createdInDb?.village).toBe('Molyko, Buea');
    expect(createdInDb?.age).toBe(34);
    expect(createdInDb?.nationalHealthId).toBeUndefined();
  });

  it('routes queued patient to doctor consultation upon clicking Consult action', () => {
    render(
      <TriageStation
        language="en"
        onSelectPatientForConsult={mockOnSelectPatientForConsult}
        onDataMutated={mockOnDataMutated}
      />
    );

    const queue = offlineDb.getPreconsultQueue();
    expect(queue.length).toBeGreaterThan(0);

    // Find and click Consult button in waiting queue
    const consultButtons = screen.getAllByRole('button', { name: /Consult/i });
    expect(consultButtons.length).toBeGreaterThan(0);

    fireEvent.click(consultButtons[0]);
    expect(mockOnSelectPatientForConsult).toHaveBeenCalledWith(queue[0].patientId);
  });
});
