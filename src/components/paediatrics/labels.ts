/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * EN/FR labels for the paediatric codes the server uses (growth indicators, reference kinds, sex, due status, vaccination sites).
 * Unknown codes are shown as sent (never blank).
 */
import { tr } from '../../i18n/wiringScreens';

const INDICATOR: Record<string, [string, string]> = {
  weight_for_age: ['Weight-for-age', 'Poids pour l’âge'],
  length_for_age: ['Length-for-age', 'Taille couchée pour l’âge'],
  height_for_age: ['Height-for-age', 'Taille debout pour l’âge'],
  bmi_for_age: ['BMI-for-age', 'IMC pour l’âge'],
  head_circumference_for_age: ['Head circumference-for-age', 'Périmètre crânien pour l’âge'],
  weight_for_height: ['Weight-for-height', 'Poids pour la taille'],
};
const KIND: Record<string, [string, string]> = { growth_lms: ['Growth reference (LMS)', 'Référence de croissance (LMS)'], epi_schedule: ['EPI schedule', 'Calendrier PEV'] };
const SEX: Record<string, [string, string]> = { female: ['Female', 'Féminin'], male: ['Male', 'Masculin'] };
const DUE: Record<string, [string, string]> = { GIVEN: ['Given', 'Administré'], UPCOMING: ['Upcoming', 'À venir'], DUE: ['Due', 'À faire'], OVERDUE: ['Overdue', 'En retard'] };

const pick = (m: Record<string, [string, string]>, code: string | undefined | null, language?: string) => {
  if (!code) return '';
  const e = m[code];
  return e ? tr(language)(e[0], e[1]) : code;
};
export const indicatorLabel = (code: string | undefined | null, language?: string) => pick(INDICATOR, code, language);
export const referenceKindLabel = (code: string | undefined | null, language?: string) => pick(KIND, code, language);
export const sexLabel = (code: string | undefined | null, language?: string) => pick(SEX, code, language);
export const dueStatusLabel = (code: string | undefined | null, language?: string) => pick(DUE, code, language);

/** WHO z-score bands used to colour a value (display only; the interpretation is the clinician's). */
export function zBand(z: number): 'danger' | 'warn' | 'ok' {
  if (z < -3 || z > 3) return 'danger';
  if (z < -2 || z > 2) return 'warn';
  return 'ok';
}

export function zText(z: number, language?: string): string {
  const s = (Math.round(z * 100) / 100).toFixed(2);
  const v = z > 0 ? `+${s}` : s;
  return language === 'fr' ? v.replace('.', ',') : v;
}
