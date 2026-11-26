/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Typed client for the outpatient_clinical module (/api/v1/outpatient-clinical). Types come from the generated OpenAPI client.
 * Used through outpatientDataSource only while api.outpatient_clinical is ON for the tenant (default OFF).
 */
import type { components } from './generated/opes-v1';
import { type Client, type ListOptions, enc, moduleCalls } from './apiCommon';

type S = components['schemas'];
export type QueuePage = S['QueuePage'];
export type QueueEntry = S['QueueEntry'];
export type TriageRequest = S['TriageRequest'];
export type TriageOutcome = S['TriageOutcome'];
export type TriageObservations = NonNullable<S['TriageObservations']>;
export type TriageNews2 = NonNullable<S['TriageNews2']>;
export type AlertRequest = S['AlertRequest'];
export type AlertList = S['AlertList'];
export type EncounterPage = S['EncounterPage'];
export type EncounterRequest = S['EncounterRequest'];
export type EncounterRecorded = S['EncounterRecorded'];
export type Encounter = S['Encounter'];
export type FollowUpPage = S['FollowUpPage'];
export type FollowUp = S['FollowUp'];
export type FollowUpStatusRequest = S['FollowUpStatusRequest'];
export type FollowUpBulkRequest = S['FollowUpBulkRequest'];
export type FollowUpBulkResult = S['FollowUpBulkResult'];

export function createOutpatientApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/outpatient-clinical');
  return {
    /** Patients waiting for the clinician (pre-consult queue). */
    listWaitingPreconsults: (o: ListOptions & { q?: string } = {}) => m.get<QueuePage>('/preconsults', o),
    /** Records triage; the server applies the documented triage rules. Pass the same key on retry. */
    recordTriage: (input: TriageRequest, key?: string) => m.create<TriageOutcome>('/preconsults', input, key),
    /**
     * Nurse triage (triage_nurse or clinician): same body, checks and effects as POST /preconsults. Refused with
     * FEATURE_NOT_ENABLED (403) while the tenant gate consultation_record_controls is OFF. Pass the same key on retry.
     */
    recordNursingTriage: (input: TriageRequest, key?: string) => m.create<TriageOutcome>('/nursing/preconsults', input, key),
    evaluateClinicalAlerts: (input: AlertRequest) => m.post<AlertList>('/decision-support/alerts', input),
    listPatientEncounters: (o: ListOptions & { patientId?: string } = {}) => m.get<EncounterPage>('/encounters', o),
    recordEncounter: (input: EncounterRequest, key?: string) => m.create<EncounterRecorded>('/encounters', input, key),
    getEncounter: (id: string) => m.get<Encounter>(`/encounters/${enc(id)}`),
    listFollowUps: (o: ListOptions & { status?: string } = {}) => m.get<FollowUpPage>('/follow-ups', o),
    getFollowUp: (id: string) => m.get<FollowUp>(`/follow-ups/${enc(id)}`),
    updateFollowUpStatus: (id: string, input: FollowUpStatusRequest) => m.post<FollowUp>(`/follow-ups/${enc(id)}/status`, input),
    bulkAssignFollowUps: (input: FollowUpBulkRequest) => m.post<FollowUpBulkResult>('/follow-ups/bulk', input),
  };
}

// ---------- ICD-10 quick list (bundled) ----------
/**
 * Common ICD-10 (WHO 2019) codes of outpatient practice in Cameroon, with English and French names, for the consultation's diagnosis picker.
 * Bundled because the server has no ICD-10 catalogue by default (the governance terminology catalogue holds only what the clinic imports; the
 * consultation also searches it when api.governance is ON). The encounter has no code field, so a picked code is stored as "CODE — name".
 */
export interface Icd10Entry { code: string; en: string; fr: string }
export const ICD10_OUTPATIENT: readonly Icd10Entry[] = [
  { code: 'B50.9', en: 'Plasmodium falciparum malaria, unspecified', fr: 'Paludisme à Plasmodium falciparum, sans précision' },
  { code: 'B50.0', en: 'Plasmodium falciparum malaria with cerebral complications', fr: 'Paludisme à P. falciparum avec complications cérébrales' },
  { code: 'B50.8', en: 'Other severe and complicated falciparum malaria', fr: 'Autres formes graves et compliquées du paludisme à P. falciparum' },
  { code: 'B51.9', en: 'Plasmodium vivax malaria without complication', fr: 'Paludisme à Plasmodium vivax, sans complication' },
  { code: 'B53.8', en: 'Other parasitologically confirmed malaria', fr: 'Autres formes de paludisme confirmées par examen parasitologique' },
  { code: 'B54', en: 'Unspecified malaria', fr: 'Paludisme, sans précision' },
  { code: 'A01.0', en: 'Typhoid fever', fr: 'Fièvre typhoïde' },
  { code: 'A01.4', en: 'Paratyphoid fever, unspecified', fr: 'Paratyphoïde, sans précision' },
  { code: 'A09', en: 'Diarrhoea and gastroenteritis of presumed infectious origin', fr: "Diarrhée et gastro-entérite d'origine présumée infectieuse" },
  { code: 'A06.0', en: 'Acute amoebic dysentery', fr: 'Dysenterie amibienne aiguë' },
  { code: 'A03.9', en: 'Shigellosis, unspecified', fr: 'Shigellose, sans précision' },
  { code: 'A00.9', en: 'Cholera, unspecified', fr: 'Choléra, sans précision' },
  { code: 'A15.0', en: 'Tuberculosis of lung, bacteriologically confirmed', fr: 'Tuberculose pulmonaire, confirmée bactériologiquement' },
  { code: 'A16.2', en: 'Tuberculosis of lung, without bacteriological confirmation', fr: 'Tuberculose pulmonaire, sans confirmation bactériologique' },
  { code: 'B20', en: 'HIV disease resulting in infectious and parasitic diseases', fr: 'Maladie par VIH à l’origine de maladies infectieuses et parasitaires' },
  { code: 'Z21', en: 'Asymptomatic HIV infection status', fr: "Infection asymptomatique par le VIH" },
  { code: 'B16.9', en: 'Acute hepatitis B without delta-agent and without hepatic coma', fr: 'Hépatite aiguë B, sans agent delta et sans coma hépatique' },
  { code: 'B18.1', en: 'Chronic viral hepatitis B without delta-agent', fr: 'Hépatite virale chronique B sans agent delta' },
  { code: 'A90', en: 'Dengue fever', fr: 'Dengue' },
  { code: 'B05.9', en: 'Measles without complication', fr: 'Rougeole sans complication' },
  { code: 'B01.9', en: 'Varicella without complication', fr: 'Varicelle sans complication' },
  { code: 'B65.9', en: 'Schistosomiasis, unspecified', fr: 'Schistosomiase, sans précision' },
  { code: 'B82.9', en: 'Intestinal parasitism, unspecified', fr: 'Parasitose intestinale, sans précision' },
  { code: 'B86', en: 'Scabies', fr: 'Gale' },
  { code: 'B35.0', en: 'Tinea barbae and tinea capitis', fr: 'Teigne de la barbe et du cuir chevelu' },
  { code: 'B37.3', en: 'Candidiasis of vulva and vagina', fr: 'Candidose de la vulve et du vagin' },
  { code: 'J00', en: 'Acute nasopharyngitis (common cold)', fr: 'Rhinopharyngite aiguë (rhume banal)' },
  { code: 'J02.9', en: 'Acute pharyngitis, unspecified', fr: 'Pharyngite aiguë, sans précision' },
  { code: 'J03.9', en: 'Acute tonsillitis, unspecified', fr: 'Amygdalite aiguë, sans précision' },
  { code: 'J01.9', en: 'Acute sinusitis, unspecified', fr: 'Sinusite aiguë, sans précision' },
  { code: 'J06.9', en: 'Acute upper respiratory infection, unspecified', fr: 'Infection aiguë des voies respiratoires supérieures, sans précision' },
  { code: 'J20.9', en: 'Acute bronchitis, unspecified', fr: 'Bronchite aiguë, sans précision' },
  { code: 'J18.9', en: 'Pneumonia, unspecified organism', fr: 'Pneumopathie, sans précision' },
  { code: 'J45.9', en: 'Asthma, unspecified', fr: 'Asthme, sans précision' },
  { code: 'J44.9', en: 'Chronic obstructive pulmonary disease, unspecified', fr: 'Bronchopneumopathie chronique obstructive, sans précision' },
  { code: 'H10.9', en: 'Conjunctivitis, unspecified', fr: 'Conjonctivite, sans précision' },
  { code: 'H66.9', en: 'Otitis media, unspecified', fr: 'Otite moyenne, sans précision' },
  { code: 'I10', en: 'Essential (primary) hypertension', fr: 'Hypertension essentielle (primitive)' },
  { code: 'I50.9', en: 'Heart failure, unspecified', fr: 'Insuffisance cardiaque, sans précision' },
  { code: 'I64', en: 'Stroke, not specified as haemorrhage or infarction', fr: 'Accident vasculaire cérébral, non précisé comme étant hémorragique ou par infarctus' },
  { code: 'E11.9', en: 'Type 2 diabetes mellitus without complications', fr: 'Diabète sucré de type 2, sans complication' },
  { code: 'E10.9', en: 'Type 1 diabetes mellitus without complications', fr: 'Diabète sucré de type 1, sans complication' },
  { code: 'E86', en: 'Volume depletion (dehydration)', fr: 'Hypovolémie (déshydratation)' },
  { code: 'E44.0', en: 'Moderate protein-energy malnutrition', fr: 'Malnutrition protéino-énergétique modérée' },
  { code: 'E43', en: 'Unspecified severe protein-energy malnutrition', fr: 'Malnutrition protéino-énergétique grave, sans précision' },
  { code: 'D64.9', en: 'Anaemia, unspecified', fr: 'Anémie, sans précision' },
  { code: 'D50.9', en: 'Iron deficiency anaemia, unspecified', fr: 'Anémie par carence en fer, sans précision' },
  { code: 'D57.1', en: 'Sickle-cell disease without crisis', fr: 'Drépanocytose sans crise' },
  { code: 'D57.0', en: 'Sickle-cell anaemia with crisis', fr: 'Anémie à hématies falciformes avec crises' },
  { code: 'K29.7', en: 'Gastritis, unspecified', fr: 'Gastrite, sans précision' },
  { code: 'K30', en: 'Functional dyspepsia', fr: 'Dyspepsie fonctionnelle' },
  { code: 'K59.0', en: 'Constipation', fr: 'Constipation' },
  { code: 'K35.8', en: 'Acute appendicitis, other and unspecified', fr: 'Appendicite aiguë, autre et sans précision' },
  { code: 'K40.9', en: 'Inguinal hernia, without obstruction or gangrene', fr: 'Hernie inguinale, sans occlusion ni gangrène' },
  { code: 'N39.0', en: 'Urinary tract infection, site not specified', fr: 'Infection des voies urinaires, siège non précisé' },
  { code: 'N76.0', en: 'Acute vaginitis', fr: 'Vaginite aiguë' },
  { code: 'N73.9', en: 'Female pelvic inflammatory disease, unspecified', fr: 'Affection inflammatoire pelvienne de la femme, sans précision' },
  { code: 'A64', en: 'Unspecified sexually transmitted disease', fr: 'Infection sexuellement transmissible, sans précision' },
  { code: 'O21.0', en: 'Mild hyperemesis gravidarum', fr: 'Hyperémèse gravidique bénigne' },
  { code: 'Z34.9', en: 'Supervision of normal pregnancy, unspecified', fr: "Surveillance d'une grossesse normale, sans précision" },
  { code: 'L01.0', en: 'Impetigo', fr: 'Impétigo' },
  { code: 'L03.9', en: 'Cellulitis, unspecified', fr: 'Cellulite, sans précision' },
  { code: 'L02.9', en: 'Cutaneous abscess, furuncle and carbuncle, unspecified', fr: 'Abcès cutané, furoncle et anthrax, sans précision' },
  { code: 'L30.9', en: 'Dermatitis, unspecified', fr: 'Dermite, sans précision' },
  { code: 'M54.5', en: 'Low back pain', fr: 'Lombalgie basse' },
  { code: 'M79.1', en: 'Myalgia', fr: 'Myalgie' },
  { code: 'M19.9', en: 'Arthrosis, unspecified', fr: 'Arthrose, sans précision' },
  { code: 'M10.9', en: 'Gout, unspecified', fr: 'Goutte, sans précision' },
  { code: 'G40.9', en: 'Epilepsy, unspecified', fr: 'Épilepsie, sans précision' },
  { code: 'G43.9', en: 'Migraine, unspecified', fr: 'Migraine, sans précision' },
  { code: 'R51', en: 'Headache', fr: 'Céphalée' },
  { code: 'R50.9', en: 'Fever, unspecified', fr: 'Fièvre, sans précision' },
  { code: 'F32.9', en: 'Depressive episode, unspecified', fr: 'Épisode dépressif, sans précision' },
  { code: 'T14.1', en: 'Open wound of unspecified body region', fr: 'Plaie ouverte d’une région du corps non précisée' },
  { code: 'T63.0', en: 'Toxic effect of snake venom', fr: 'Effet toxique d’un venin de serpent' },
  { code: 'W54', en: 'Bitten or struck by dog', fr: 'Morsure ou coup de chien' },
];

/** Formats a picked code for the encounter's free-text diagnosis ("CODE — name"). */
export function formatIcd10(e: Icd10Entry, language: 'en' | 'fr' | string): string {
  return `${e.code} — ${language === 'fr' ? e.fr : e.en}`;
}

/** Case- and accent-insensitive search on the code and both names; a code prefix ranks first. */
export function searchIcd10(query: string, limit = 12, list: readonly Icd10Entry[] = ICD10_OUTPATIENT): Icd10Entry[] {
  const norm = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase();
  const q = norm(query.trim());
  if (!q) return [];
  const words = q.split(/\s+/).filter(Boolean);
  const scored: Array<{ e: Icd10Entry; s: number }> = [];
  for (const e of list) {
    const code = norm(e.code); const text = `${code} ${norm(e.en)} ${norm(e.fr)}`;
    if (code.startsWith(q) || code.replace('.', '').startsWith(q.replace('.', ''))) scored.push({ e, s: 0 });
    else if (words.every((w) => text.includes(w))) scored.push({ e, s: 1 });
  }
  return scored.sort((a, b) => a.s - b.s || a.e.code.localeCompare(b.e.code)).slice(0, limit).map((x) => x.e);
}
