/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * NEWS2 (Royal College of Physicians, 2017), SpO2 scale 1 only, for the ward observation round.
 * CLINICAL-RISK: this is the device-side score so a nurse working without the server still sees deterioration. When the server is on,
 * the screen also asks POST /inpatient-acute/news2/evaluations and shows the server's score and the clinic's configured escalation.
 * Adults only (18 and over). SpO2 scale 2 (hypercapnic target range) is not scored here.
 */

export type Avpu = 'A' | 'C' | 'V' | 'P' | 'U';
export const AVPU_VALUES: Avpu[] = ['A', 'C', 'V', 'P', 'U'];

export interface News2Inputs {
  respiratoryRate: number;
  spO2Percent: number;
  onSupplementalO2: boolean;
  systolicBp: number;
  heartRate: number;
  temperatureC: number;
  avpu: Avpu;
}

export type News2Param = keyof News2Inputs;
export type News2Band = 'low' | 'low_single_red' | 'medium' | 'high';
/** none = routine monitoring; urgent = urgent ward-based review (score 5-6 or any single parameter 3); emergency = emergency response (7+). */
export type News2Escalation = 'none' | 'urgent' | 'emergency';

export interface News2Score {
  total: number;
  params: Record<News2Param, number>;
  /** Parameters that scored 3 on their own. */
  redParameters: News2Param[];
  band: News2Band;
  escalation: News2Escalation;
}

export function scoreRespiratoryRate(rr: number): number {
  if (rr <= 8) return 3;
  if (rr <= 11) return 1;
  if (rr <= 20) return 0;
  if (rr <= 24) return 2;
  return 3;
}

/** SpO2 scale 1. */
export function scoreSpO2Scale1(spo2: number): number {
  if (spo2 <= 91) return 3;
  if (spo2 <= 93) return 2;
  if (spo2 <= 95) return 1;
  return 0;
}

export function scoreSystolicBp(sbp: number): number {
  if (sbp <= 90) return 3;
  if (sbp <= 100) return 2;
  if (sbp <= 110) return 1;
  if (sbp <= 219) return 0;
  return 3;
}

export function scoreHeartRate(hr: number): number {
  if (hr <= 40) return 3;
  if (hr <= 50) return 1;
  if (hr <= 90) return 0;
  if (hr <= 110) return 1;
  if (hr <= 130) return 2;
  return 3;
}

export function scoreTemperature(t: number): number {
  if (t <= 35.0) return 3;
  if (t <= 36.0) return 1;
  if (t <= 38.0) return 0;
  if (t <= 39.0) return 1;
  return 2;
}

export function scoreAvpu(a: Avpu): number {
  return a === 'A' ? 0 : 3;
}

export function escalationFor(total: number, anyRed: boolean): News2Escalation {
  if (total >= 7) return 'emergency';
  if (total >= 5 || anyRed) return 'urgent';
  return 'none';
}

export function computeNews2(i: News2Inputs): News2Score {
  const params: Record<News2Param, number> = {
    respiratoryRate: scoreRespiratoryRate(i.respiratoryRate),
    spO2Percent: scoreSpO2Scale1(i.spO2Percent),
    onSupplementalO2: i.onSupplementalO2 ? 2 : 0,
    systolicBp: scoreSystolicBp(i.systolicBp),
    heartRate: scoreHeartRate(i.heartRate),
    temperatureC: scoreTemperature(i.temperatureC),
    avpu: scoreAvpu(i.avpu),
  };
  const total = Object.values(params).reduce((a, b) => a + b, 0);
  const redParameters = (Object.keys(params) as News2Param[]).filter((k) => params[k] === 3);
  const band: News2Band = total >= 7 ? 'high' : total >= 5 ? 'medium' : redParameters.length > 0 ? 'low_single_red' : 'low';
  return { total, params, redParameters, band, escalation: escalationFor(total, redParameters.length > 0) };
}

const num = (v: unknown): number | null => {
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (typeof v === 'string' && v.trim() !== '' && Number.isFinite(Number(v))) return Number(v);
  return null;
};

/** Builds the inputs from form strings or a stored vitals object; null when any NEWS2 parameter is missing or not a number. */
export function news2InputsFrom(v: Record<string, unknown> | null | undefined): News2Inputs | null {
  if (!v) return null;
  const rr = num(v.respiratoryRate), spo2 = num(v.spO2Percent), sbp = num(v.systolicBp), hr = num(v.heartRate), t = num(v.temperatureC);
  const avpu = typeof v.avpu === 'string' && (AVPU_VALUES as string[]).includes(v.avpu) ? (v.avpu as Avpu) : null;
  const o2 = typeof v.onSupplementalO2 === 'boolean' ? v.onSupplementalO2 : v.onSupplementalO2 === 'yes' ? true : v.onSupplementalO2 === 'no' ? false : null;
  if (rr === null || spo2 === null || sbp === null || hr === null || t === null || avpu === null || o2 === null) return null;
  return { respiratoryRate: rr, spO2Percent: spo2, onSupplementalO2: o2, systolicBp: sbp, heartRate: hr, temperatureC: t, avpu };
}

/** NEWS2 for a stored round: the stored score when present, else computed from its vitals; null when incomplete. */
export function news2OfVitals(v: Record<string, unknown> | null | undefined): number | null {
  if (!v) return null;
  const stored = num(v.news2Score);
  if (stored !== null) return stored;
  const i = news2InputsFrom(v);
  return i ? computeNews2(i).total : null;
}

const LABELS: Record<'en' | 'fr', Record<string, string>> = {
  en: {
    A: 'Alert', C: 'New confusion', V: 'Responds to voice', P: 'Responds to pain', U: 'Unresponsive',
    low: 'Low', low_single_red: 'Low, one parameter at 3', medium: 'Medium', high: 'High',
    none: 'Continue routine observations.',
    urgent: 'Urgent review: inform the nurse in charge and the doctor now; observe at least hourly.',
    emergency: 'Emergency: call the doctor or rapid response team immediately; continuous monitoring.',
    respiratoryRate: 'Respiratory rate', spO2Percent: 'SpO2', onSupplementalO2: 'Oxygen', systolicBp: 'Systolic BP', heartRate: 'Heart rate', temperatureC: 'Temperature', avpu: 'Consciousness',
  },
  fr: {
    A: 'Alerte', C: 'Confusion nouvelle', V: 'Réagit à la voix', P: 'Réagit à la douleur', U: 'Aucune réponse',
    low: 'Faible', low_single_red: 'Faible, un paramètre à 3', medium: 'Moyen', high: 'Élevé',
    none: 'Poursuivre la surveillance habituelle.',
    urgent: 'Avis urgent : prévenez maintenant l’infirmier responsable et le médecin ; surveillance au moins horaire.',
    emergency: 'Urgence : appelez immédiatement le médecin ou l’équipe de réanimation ; surveillance continue.',
    respiratoryRate: 'Fréquence respiratoire', spO2Percent: 'SpO2', onSupplementalO2: 'Oxygène', systolicBp: 'TA systolique', heartRate: 'Fréquence cardiaque', temperatureC: 'Température', avpu: 'Conscience',
  },
};

export function news2Label(language: string, key: string): string {
  const l = language === 'fr' ? LABELS.fr : LABELS.en;
  return l[key] ?? key;
}
