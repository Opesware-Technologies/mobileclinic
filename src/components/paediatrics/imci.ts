/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Structured IMCI assessment for the sick child aged 2 months up to 5 years, following the classification tables of the WHO IMCI
 * Chart Booklet (2014): general danger signs, cough or difficult breathing, diarrhoea, fever (malaria-test based), acute malnutrition
 * and anaemia. Each classification carries the booklet's colour: pink = urgent referral, yellow = specific treatment, green = home care.
 * CLINICAL-RISK: decision support only; the clinician confirms every classification. Not covered here (shown as a note, never guessed):
 * the sick young infant (under 2 months, a different chart), measles, ear problems and HIV. The answers are saved exactly as entered.
 */

export type ImciColour = 'pink' | 'yellow' | 'green';
export type TriState = 'yes' | 'no' | '';
export type MalariaTest = 'positive' | 'negative' | 'not_done' | '';
export type SkinPinch = 'very_slowly' | 'slowly' | 'immediately' | '';
export type Pallor = 'severe' | 'some' | 'none' | '';

export interface ImciAnswers {
  ageMonths: number | null;
  // general danger signs
  unableToDrink: boolean; vomitsEverything: boolean; convulsionsHistory: boolean; lethargicOrUnconscious: boolean; convulsingNow: boolean;
  // cough / difficult breathing
  cough: TriState; coughDays: string; respiratoryRate: string; chestIndrawing: boolean; stridorCalm: boolean; spo2: string;
  // diarrhoea
  diarrhoea: TriState; diarrhoeaDays: string; bloodInStool: boolean; restlessIrritable: boolean; sunkenEyes: boolean;
  drinking: 'not_able_or_poorly' | 'eagerly_thirsty' | 'normally' | ''; skinPinch: SkinPinch;
  // fever
  fever: TriState; feverDays: string; stiffNeck: boolean; malariaTest: MalariaTest;
  // acute malnutrition
  oedemaBothFeet: boolean; whzBelowMinus3: boolean; whzMinus3ToMinus2: boolean; muacMm: string; appetiteTestFailed: boolean;
  // anaemia
  pallor: Pallor;
}

export const emptyImci = (ageMonths: number | null): ImciAnswers => ({
  ageMonths,
  unableToDrink: false, vomitsEverything: false, convulsionsHistory: false, lethargicOrUnconscious: false, convulsingNow: false,
  cough: '', coughDays: '', respiratoryRate: '', chestIndrawing: false, stridorCalm: false, spo2: '',
  diarrhoea: '', diarrhoeaDays: '', bloodInStool: false, restlessIrritable: false, sunkenEyes: false, drinking: '', skinPinch: '',
  fever: '', feverDays: '', stiffNeck: false, malariaTest: '',
  oedemaBothFeet: false, whzBelowMinus3: false, whzMinus3ToMinus2: false, muacMm: '', appetiteTestFailed: false,
  pallor: '',
});

export type ImciSection = 'danger' | 'cough' | 'diarrhoea' | 'fever' | 'nutrition' | 'anaemia';
export interface ImciClassification { section: ImciSection; code: string; colour: ImciColour; en: string; fr: string }

const n = (s: string): number | null => (s.trim() === '' || !Number.isFinite(Number(s)) ? null : Number(s));

/** Fast breathing (WHO IMCI): 50/min or more from 2 up to 12 months; 40/min or more from 12 months up to 5 years. */
export function fastBreathingThreshold(ageMonths: number): number { return ageMonths < 12 ? 50 : 40; }

export function hasDangerSign(a: ImciAnswers): boolean {
  return a.unableToDrink || a.vomitsEverything || a.convulsionsHistory || a.lethargicOrUnconscious || a.convulsingNow;
}

/** Problems that stop the classification (missing answers needed by a section the clinician opened). EN/FR. */
export function imciProblems(a: ImciAnswers, language?: string): string[] {
  const fr = language === 'fr';
  const out: string[] = [];
  if (a.ageMonths === null) out.push(fr ? 'Date de naissance nécessaire pour l’âge en mois.' : 'Date of birth needed for the age in months.');
  else if (a.ageMonths < 2 || a.ageMonths >= 60) out.push(fr ? 'PCIME enfant malade : de 2 mois à 5 ans seulement (nourrisson de moins de 2 mois : autre tableau, non couvert ici).' : 'IMCI sick child: 2 months up to 5 years only (young infant under 2 months: a different chart, not covered here).');
  if (a.cough === 'yes' && n(a.respiratoryRate) === null) out.push(fr ? 'Toux : comptez la fréquence respiratoire (par minute).' : 'Cough: count the respiratory rate (per minute).');
  if (a.diarrhoea === 'yes') {
    if (n(a.diarrhoeaDays) === null) out.push(fr ? 'Diarrhée : durée en jours requise.' : 'Diarrhoea: duration in days is required.');
    if (!a.drinking || !a.skinPinch) out.push(fr ? 'Diarrhée : évaluez la soif et le pli cutané.' : 'Diarrhoea: assess drinking and the skin pinch.');
  }
  if (a.fever === 'yes' && !a.malariaTest) out.push(fr ? 'Fièvre : indiquez le résultat du test du paludisme (ou « non fait »).' : 'Fever: give the malaria test result (or "not done").');
  if (!a.pallor) out.push(fr ? 'Anémie : évaluez la pâleur palmaire.' : 'Anaemia: assess palmar pallor.');
  if (a.cough === '' || a.diarrhoea === '' || a.fever === '') out.push(fr ? 'Répondez oui/non pour la toux, la diarrhée et la fièvre.' : 'Answer yes/no for cough, diarrhoea and fever.');
  return out;
}

/** The booklet classifications for the answers (call only when imciProblems is empty). */
export function classifyImci(a: ImciAnswers): ImciClassification[] {
  const out: ImciClassification[] = [];
  const danger = hasDangerSign(a);
  const age = a.ageMonths ?? 0;
  if (danger) out.push({ section: 'danger', code: 'GENERAL_DANGER_SIGN', colour: 'pink', en: 'General danger sign present: urgent referral', fr: 'Signe général de danger : référence urgente' });

  // Cough or difficult breathing
  if (a.cough === 'yes') {
    const rr = n(a.respiratoryRate) ?? 0;
    const spo2 = n(a.spo2);
    const fast = rr >= fastBreathingThreshold(age);
    if (danger || a.stridorCalm || (spo2 !== null && spo2 < 90)) out.push({ section: 'cough', code: 'SEVERE_PNEUMONIA_OR_VERY_SEVERE_DISEASE', colour: 'pink', en: 'Severe pneumonia or very severe disease', fr: 'Pneumonie grave ou maladie très grave' });
    else if (a.chestIndrawing || fast) out.push({ section: 'cough', code: 'PNEUMONIA', colour: 'yellow', en: 'Pneumonia', fr: 'Pneumonie' });
    else out.push({ section: 'cough', code: 'COUGH_OR_COLD', colour: 'green', en: 'Cough or cold: no pneumonia', fr: 'Toux ou rhume : pas de pneumonie' });
  }

  // Diarrhoea
  if (a.diarrhoea === 'yes') {
    const severeSigns = [a.lethargicOrUnconscious, a.sunkenEyes, a.drinking === 'not_able_or_poorly', a.skinPinch === 'very_slowly'].filter(Boolean).length;
    const someSigns = [a.restlessIrritable, a.sunkenEyes, a.drinking === 'eagerly_thirsty', a.skinPinch === 'slowly'].filter(Boolean).length;
    let dehydration: 'severe' | 'some' | 'none' = 'none';
    if (severeSigns >= 2) { dehydration = 'severe'; out.push({ section: 'diarrhoea', code: 'SEVERE_DEHYDRATION', colour: 'pink', en: 'Severe dehydration', fr: 'Déshydratation sévère' }); }
    else if (someSigns >= 2) { dehydration = 'some'; out.push({ section: 'diarrhoea', code: 'SOME_DEHYDRATION', colour: 'yellow', en: 'Some dehydration', fr: 'Signes évidents de déshydratation' }); }
    else out.push({ section: 'diarrhoea', code: 'NO_DEHYDRATION', colour: 'green', en: 'No dehydration', fr: 'Pas de déshydratation' });
    if ((n(a.diarrhoeaDays) ?? 0) >= 14) {
      if (dehydration !== 'none') out.push({ section: 'diarrhoea', code: 'SEVERE_PERSISTENT_DIARRHOEA', colour: 'pink', en: 'Severe persistent diarrhoea', fr: 'Diarrhée persistante sévère' });
      else out.push({ section: 'diarrhoea', code: 'PERSISTENT_DIARRHOEA', colour: 'yellow', en: 'Persistent diarrhoea', fr: 'Diarrhée persistante' });
    }
    if (a.bloodInStool) out.push({ section: 'diarrhoea', code: 'DYSENTERY', colour: 'yellow', en: 'Dysentery', fr: 'Dysenterie' });
  }

  // Fever (malaria risk area; the classification follows the malaria test)
  if (a.fever === 'yes') {
    if (danger || a.stiffNeck) out.push({ section: 'fever', code: 'VERY_SEVERE_FEBRILE_DISEASE', colour: 'pink', en: 'Very severe febrile disease', fr: 'Maladie fébrile très grave' });
    else if (a.malariaTest === 'positive') out.push({ section: 'fever', code: 'MALARIA', colour: 'yellow', en: 'Malaria', fr: 'Paludisme' });
    else if (a.malariaTest === 'negative') out.push({ section: 'fever', code: 'FEVER_NO_MALARIA', colour: 'green', en: 'Fever: no malaria (look for other causes)', fr: 'Fièvre : pas de paludisme (rechercher une autre cause)' });
    else out.push({ section: 'fever', code: 'FEVER_MALARIA_TEST_NEEDED', colour: 'yellow', en: 'Fever: malaria test needed before classifying', fr: 'Fièvre : test du paludisme nécessaire avant de classer' });
  }

  // Acute malnutrition
  const muac = n(a.muacMm);
  const sam = a.oedemaBothFeet || a.whzBelowMinus3 || (muac !== null && muac < 115);
  const mam = !sam && (a.whzMinus3ToMinus2 || (muac !== null && muac >= 115 && muac < 125));
  // Medical complication: any general danger sign or other severe (pink) classification, severe anaemia included, or a failed appetite test.
  const complication = danger || out.some((c) => c.colour === 'pink') || a.pallor === 'severe' || (age >= 6 && a.appetiteTestFailed);
  if (sam && complication) out.push({ section: 'nutrition', code: 'COMPLICATED_SAM', colour: 'pink', en: 'Complicated severe acute malnutrition', fr: 'Malnutrition aiguë sévère compliquée' });
  else if (sam) out.push({ section: 'nutrition', code: 'UNCOMPLICATED_SAM', colour: 'yellow', en: 'Uncomplicated severe acute malnutrition', fr: 'Malnutrition aiguë sévère non compliquée' });
  else if (mam) out.push({ section: 'nutrition', code: 'MAM', colour: 'yellow', en: 'Moderate acute malnutrition', fr: 'Malnutrition aiguë modérée' });
  else out.push({ section: 'nutrition', code: 'NO_ACUTE_MALNUTRITION', colour: 'green', en: 'No acute malnutrition', fr: 'Pas de malnutrition aiguë' });

  // Anaemia
  if (a.pallor === 'severe') out.push({ section: 'anaemia', code: 'SEVERE_ANAEMIA', colour: 'pink', en: 'Severe anaemia', fr: 'Anémie grave' });
  else if (a.pallor === 'some') out.push({ section: 'anaemia', code: 'ANAEMIA', colour: 'yellow', en: 'Anaemia', fr: 'Anémie' });
  else out.push({ section: 'anaemia', code: 'NO_ANAEMIA', colour: 'green', en: 'No anaemia', fr: 'Pas d’anémie' });

  return out;
}

/** The most urgent colour among the classifications. */
export function overallColour(cs: ImciClassification[]): ImciColour {
  if (cs.some((c) => c.colour === 'pink')) return 'pink';
  if (cs.some((c) => c.colour === 'yellow')) return 'yellow';
  return 'green';
}
