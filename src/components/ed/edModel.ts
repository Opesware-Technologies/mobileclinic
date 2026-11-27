/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * EN/FR labels of the ED board: the five triage colours with their standard target times (time to be seen), the server's visit steps, the
 * disposition outcomes and the arrival modes. Developed by Opes Health Systems
 */
import type { TriageColour } from '../../api/emergencyApi';

/** Five-level triage scale (South African Triage Scale / Manchester colours); 0 = not triaged yet. */
export type Acuity = 0 | 1 | 2 | 3 | 4 | 5;

export const ACUITY_META: Record<Acuity, { en: string; fr: string; swatch: string; targetMin: number | null }> = {
  1: { en: 'Red: immediate', fr: 'Rouge : immédiat', swatch: 'bg-red-600', targetMin: 0 },
  2: { en: 'Orange: very urgent', fr: 'Orange : très urgent', swatch: 'bg-orange-500', targetMin: 10 },
  3: { en: 'Yellow: urgent', fr: 'Jaune : urgent', swatch: 'bg-yellow-400', targetMin: 60 },
  4: { en: 'Green: standard', fr: 'Vert : standard', swatch: 'bg-emerald-600', targetMin: 240 },
  5: { en: 'Blue: non-urgent', fr: 'Bleu : non urgent', swatch: 'bg-blue-600', targetMin: 240 },
  0: { en: 'Not triaged', fr: 'Non trié', swatch: 'bg-slate-400', targetMin: null },
};

export const COLOUR_ACUITY: Record<TriageColour, Acuity> = { red: 1, orange: 2, yellow: 3, green: 4, blue: 5 };
export const ACUITY_COLOUR: Partial<Record<Acuity, TriageColour>> = { 1: 'red', 2: 'orange', 3: 'yellow', 4: 'green', 5: 'blue' };

/** Target time to be seen, in words. */
export const targetText = (a: Acuity, fr: boolean): string => {
  const m = ACUITY_META[a].targetMin;
  if (m === null) return '';
  if (m === 0) return fr ? 'immédiatement' : 'immediately';
  if (m < 60) return fr ? `sous ${m} min` : `within ${m} min`;
  return fr ? `sous ${m / 60} h` : `within ${m / 60} h`;
};

export const ED_STEP_LABEL: Record<string, { en: string; fr: string }> = {
  arrival: { en: 'Arrived', fr: 'Arrivé' },
  triage: { en: 'Triage', fr: 'Triage' },
  bay: { en: 'In a bay', fr: 'En box' },
  treatment: { en: 'In treatment', fr: 'En soins' },
  disposition: { en: 'Disposition', fr: 'Orientation' },
};

export const DISPOSITION_LABEL: Record<string, { en: string; fr: string }> = {
  discharge: { en: 'Discharged home', fr: 'Retour à domicile' },
  admit: { en: 'Admitted', fr: 'Hospitalisé' },
  theatre: { en: 'To theatre', fr: 'Au bloc opératoire' },
  transfer: { en: 'Transferred / referred', fr: 'Transféré / orienté' },
  death: { en: 'Died', fr: 'Décédé' },
};

export const ARRIVAL_LABEL: Record<string, { en: string; fr: string }> = {
  walk_in: { en: 'Walk-in', fr: 'Venu par ses propres moyens' },
  ambulance: { en: 'Ambulance', fr: 'Ambulance' },
  referral: { en: 'Referred by a clinic', fr: 'Adressé par un centre' },
  transfer_in: { en: 'Transfer from another hospital', fr: 'Transfert d’un autre hôpital' },
  police: { en: 'Police', fr: 'Police' },
  other: { en: 'Other', fr: 'Autre' },
};

/** A code's label, or the code made readable when the list does not know it. */
export const labelOf = (map: Record<string, { en: string; fr: string }>, code: string, fr: boolean) =>
  map[code] ? (fr ? map[code].fr : map[code].en) : code.replace(/_/g, ' ');
