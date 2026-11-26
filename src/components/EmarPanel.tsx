/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * eMAR panel (flag api.emar; renders nothing and sends nothing when OFF). Kept as an embeddable entry point, but it now renders the ONE web eMAR,
 * MedicationRounds, so the ward page and the Medication rounds tab cannot drift apart: per-dose bedside dialog, safety check, allergy override,
 * high-alert witness token (never the deprecated secondCheckerId), translated not-given reasons and patient names. Ordering only for admin/clinician.
 */
import React from 'react';
import type { AppRole } from '../types/index';
import { MedicationRounds } from './MedicationRounds.tsx';
import type { PanelProps } from './wiring/kit.tsx';

export const EmarPanel: React.FC<PanelProps & { patientId?: string; roles?: AppRole[] }> = ({ language, patientId, roles = [] }) => (
  <MedicationRounds embedded testId="emar-panel" language={language === 'fr' ? 'fr' : 'en'} roles={roles} patientId={patientId} />
);
