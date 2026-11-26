/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Ward screen picklists and templates in English and French (chosen by the screen language; other languages fall back to English).
 */

const DIAGNOSES = {
  en: [
    'Severe malaria, anaemic or cerebral form (B50.8)',
    'Hypertensive urgency / hypertensive heart disease (I11.9)',
    'Diabetic decompensation with ketosis (E11.1)',
    'Severe pre-eclampsia, obstetric monitoring (O14.1)',
    'Community-acquired pneumonia with hypoxaemia (J18.9)',
    'Acute gastroenteritis with severe dehydration (A09)',
  ],
  fr: [
    'Paludisme grave, forme anémique ou neurologique (B50.8)',
    'Crise hypertensive urgente / cardiopathie hypertensive (I11.9)',
    'Décompensation diabétique avec cétose (E11.1)',
    'Pré-éclampsie sévère, surveillance obstétricale (O14.1)',
    'Pneumopathie aiguë communautaire hypoxémiante (J18.9)',
    'Gastro-entérite aiguë avec déshydratation sévère (A09)',
  ],
};

/** A template the clinician may insert and must edit: it is never saved unless they choose it. */
const DISCHARGE_TEMPLATE = {
  en: 'Clinical course: …\nCondition at discharge: …\nMedicines to continue: …\nFollow-up: review on day 7.',
  fr: 'Évolution clinique : …\nÉtat à la sortie : …\nTraitement de relais : …\nSuivi : contrôle à J7.',
};

export const commonIpdDiagnoses = (language: string): string[] => (language === 'fr' ? DIAGNOSES.fr : DIAGNOSES.en);
export const dischargeTemplate = (language: string): string => (language === 'fr' ? DISCHARGE_TEMPLATE.fr : DISCHARGE_TEMPLATE.en);
export const bedDayItem = (language: string): string => (language === 'fr' ? 'la journée de lit en service' : 'the ward bed-day');
