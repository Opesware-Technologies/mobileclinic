/**
 * NEWS2 on mobile (C-10). The score is NEVER computed on the device: the server scores every triage vitals save with the clinic's approved NEWS2 policy and
 * returns it stored with the vitals. This module only builds the request inputs, validates that the nurse made every explicit choice, and formats the
 * server's answer (band, escalation action text from the clinic's configuration) for display.
 */
export type Consciousness = 'A' | 'C' | 'V' | 'P' | 'U';
export type SpO2Scale = 'SCALE_1' | 'SCALE_2';
export type Pregnancy = 'PREGNANT' | 'NOT_PREGNANT';
export type O2Device = 'nasal_cannula' | 'simple_mask' | 'venturi_mask' | 'non_rebreather' | 'high_flow' | 'other';
export const CONSCIOUSNESS: Consciousness[] = ['A', 'C', 'V', 'P', 'U'];
export const O2_DEVICES: O2Device[] = ['nasal_cannula', 'simple_mask', 'venturi_mask', 'non_rebreather', 'high_flow', 'other'];

export interface Observations {
  consciousness: Consciousness; onSupplementalO2: boolean; o2Device: O2Device | null; o2FlowLPerMin: number | null; spo2Scale: SpO2Scale; pregnancyStatus: Pregnancy | null;
}
export interface ObservationsDraft {
  consciousness: Consciousness | null; onSupplementalO2: boolean | null; o2Device: O2Device | null; o2Flow: string; spo2Scale: SpO2Scale | null; pregnancyStatus: Pregnancy | null;
}
export const emptyDraft = (): ObservationsDraft => ({ consciousness: null, onSupplementalO2: null, o2Device: null, o2Flow: '', spo2Scale: null, pregnancyStatus: null });

export type News2Status = 'computed' | 'not_enabled' | 'not_applicable' | 'not_configured' | 'not_requested';
export interface News2 {
  status: News2Status; reason: string | null; score: number | null; riskLevel: 'low' | 'medium' | 'high' | null; triggerCode: 'LOW' | 'RED_SINGLE_PARAMETER' | 'MEDIUM' | 'HIGH' | null;
  redParameters: string[]; escalationResponder: string | null; escalationResponseTime: string | null; responsibleClinicianNotified: boolean;
  policyVersion: number | null; policyLabel: string | null; notice: string;
}

/** Flow is optional (0-100 L/min); returns an error key or null. */
export function flowProblem(v: string): 'flowInvalid' | null {
  if (v === '') return null;
  const n = Number(v.replace(',', '.'));
  return Number.isFinite(n) && n >= 0 && n <= 100 ? null : 'flowInvalid';
}

/** Every NEWS2 choice is explicit: consciousness, oxygen yes/no, SpO2 scale and pregnancy status (never inferred). */
export function draftComplete(d: ObservationsDraft): boolean {
  return d.consciousness != null && d.onSupplementalO2 != null && d.spo2Scale != null && d.pregnancyStatus != null && flowProblem(d.o2Flow) == null;
}

export function toObservations(d: ObservationsDraft): Observations | null {
  if (!draftComplete(d)) return null;
  const on = d.onSupplementalO2 === true;
  return {
    consciousness: d.consciousness!, onSupplementalO2: on, o2Device: on ? d.o2Device : null,
    o2FlowLPerMin: on && d.o2Flow !== '' ? Number(d.o2Flow.replace(',', '.')) : null, spo2Scale: d.spo2Scale!, pregnancyStatus: d.pregnancyStatus,
  };
}

export type Tone = 'success' | 'warning' | 'danger' | 'neutral';
/** Display band: high = danger; medium or single-parameter red = warning; low = success; not computed = neutral. */
export function bandTone(n: Pick<News2, 'status' | 'triggerCode'> | null | undefined): Tone {
  if (!n || n.status !== 'computed') return 'neutral';
  if (n.triggerCode === 'HIGH') return 'danger';
  if (n.triggerCode === 'MEDIUM' || n.triggerCode === 'RED_SINGLE_PARAMETER') return 'warning';
  return 'success';
}

/** Computed NEWS2 points, oldest first, for the trend chart. */
export function trendPoints(items: { recordedAt?: string; news2?: News2 | null }[]): { at: string; score: number; tone: Tone }[] {
  return items.filter((i) => i.news2?.status === 'computed' && typeof i.news2.score === 'number' && i.recordedAt)
    .map((i) => ({ at: String(i.recordedAt), score: i.news2!.score!, tone: bandTone(i.news2) }))
    .sort((a, b) => a.at.localeCompare(b.at));
}

const en = {
  news2: 'NEWS2', news2Inputs: 'NEWS2 observations', consciousness: 'Consciousness (ACVPU)',
  c_A: 'Alert', c_C: 'New confusion', c_V: 'Voice', c_P: 'Pain', c_U: 'Unresponsive',
  supplementalO2: 'Supplemental oxygen', yes: 'Yes', no: 'No (room air)', o2Device: 'Oxygen device', o2Flow: 'Flow', flowInvalid: 'Enter 0–100 L/min.',
  d_nasal_cannula: 'Nasal cannula', d_simple_mask: 'Simple mask', d_venturi_mask: 'Venturi mask', d_non_rebreather: 'Non-rebreather', d_high_flow: 'High flow', d_other: 'Other',
  spo2Scale: 'SpO2 scale', scale1: 'Scale 1', scale2: 'Scale 2 (prescribed target range)', pregnancy: 'Pregnancy status (as recorded)', pregnant: 'Pregnant', notPregnant: 'Not pregnant',
  inputsHint: 'All choices are explicit; nothing is assumed. The server computes NEWS2 when you save.',
  score: 'NEWS2 score', band_LOW: 'Low', band_MEDIUM: 'Medium', band_HIGH: 'High', band_RED_SINGLE_PARAMETER: 'Low – single parameter red (score 3)',
  escalation: 'Escalation (clinic policy)', escalationUnset: 'The clinic has not configured the response for this level. Follow local escalation policy.',
  notified: 'The responsible clinician has been notified.', notComputed: 'NEWS2 not calculated', redParams: 'Red parameters',
  trend: 'NEWS2 trend', noTrend: 'No NEWS2 score recorded yet.', queuedNoScore: 'Saved offline. NEWS2 will be calculated by the server when it is sent.',
  identity: 'Confirm patient identity', identityConfirm: 'I checked the name and the clinic number with the patient or the wristband.', dob: 'DOB',
};
type Key = keyof typeof en;
const fr: Record<Key, string> = {
  news2: 'NEWS2', news2Inputs: 'Observations NEWS2', consciousness: 'Conscience (ACVPU)',
  c_A: 'Alerte', c_C: 'Confusion nouvelle', c_V: 'Voix', c_P: 'Douleur', c_U: 'Aucune réponse',
  supplementalO2: 'Oxygène d’appoint', yes: 'Oui', no: 'Non (air ambiant)', o2Device: 'Dispositif d’oxygène', o2Flow: 'Débit', flowInvalid: 'Saisissez 0–100 L/min.',
  d_nasal_cannula: 'Lunettes nasales', d_simple_mask: 'Masque simple', d_venturi_mask: 'Masque Venturi', d_non_rebreather: 'Masque à haute concentration', d_high_flow: 'Haut débit', d_other: 'Autre',
  spo2Scale: 'Échelle SpO2', scale1: 'Échelle 1', scale2: 'Échelle 2 (cible prescrite)', pregnancy: 'Grossesse (telle que consignée)', pregnant: 'Enceinte', notPregnant: 'Non enceinte',
  inputsHint: 'Tous les choix sont explicites ; rien n’est supposé. Le serveur calcule le NEWS2 à l’enregistrement.',
  score: 'Score NEWS2', band_LOW: 'Faible', band_MEDIUM: 'Moyen', band_HIGH: 'Élevé', band_RED_SINGLE_PARAMETER: 'Faible – paramètre isolé rouge (score 3)',
  escalation: 'Escalade (politique de la clinique)', escalationUnset: 'La clinique n’a pas configuré la réponse pour ce niveau. Suivez la procédure locale d’escalade.',
  notified: 'Le clinicien responsable a été prévenu.', notComputed: 'NEWS2 non calculé', redParams: 'Paramètres rouges',
  trend: 'Évolution du NEWS2', noTrend: 'Aucun score NEWS2 enregistré.', queuedNoScore: 'Enregistré hors ligne. Le serveur calculera le NEWS2 à l’envoi.',
  identity: 'Confirmer l’identité du patient', identityConfirm: 'J’ai vérifié le nom et le numéro de dossier avec le patient ou le bracelet.', dob: 'Né(e) le',
};
export type News2Key = Key;
export function n2t(lang: string, k: Key): string { return (lang === 'fr' ? fr : en)[k]; }
export const NEWS2_STRINGS = { en, fr };
