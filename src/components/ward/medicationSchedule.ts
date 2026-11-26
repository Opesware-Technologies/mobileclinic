/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Dose schedule of an inpatient medication order: frequency + first dose + duration => the scheduledTimes the eMAR server accepts (1 to 200).
 * Fixed intervals from the first dose the prescriber chose (BD = every 12 h from that time, and so on); nothing is defaulted: no start, no duration => no schedule.
 * STAT = one dose at the start. PRN = one first available dose at the start (the server needs at least one time); further PRN doses follow the
 * prescriber's minimum interval written on the order.
 */
export type Frequency = 'OD' | 'BD' | 'TDS' | 'QID' | 'Q4H' | 'Q6H' | 'Q8H' | 'Q12H' | 'STAT' | 'PRN';
export const FREQUENCIES: readonly Frequency[] = ['OD', 'BD', 'TDS', 'QID', 'Q4H', 'Q6H', 'Q8H', 'Q12H', 'STAT', 'PRN'];
export const MAX_SCHEDULED_TIMES = 200;
export const MAX_DURATION_DAYS = 90;

/** Hours between doses for the regular frequencies. */
export const INTERVAL_HOURS: Partial<Record<Frequency, number>> = { OD: 24, BD: 12, TDS: 8, QID: 6, Q4H: 4, Q6H: 6, Q8H: 8, Q12H: 12 };

export function frequencyLabel(lang: 'en' | 'fr', f: Frequency): string {
  const en: Record<Frequency, string> = {
    OD: 'OD: once a day', BD: 'BD: twice a day (every 12 h)', TDS: 'TDS: three times a day (every 8 h)', QID: 'QID: four times a day (every 6 h)',
    Q4H: 'Every 4 hours', Q6H: 'Every 6 hours', Q8H: 'Every 8 hours', Q12H: 'Every 12 hours', STAT: 'STAT: one dose now', PRN: 'PRN: when needed',
  };
  const fr: Record<Frequency, string> = {
    OD: 'OD : une fois par jour', BD: 'BD : deux fois par jour (toutes les 12 h)', TDS: 'TDS : trois fois par jour (toutes les 8 h)', QID: 'QID : quatre fois par jour (toutes les 6 h)',
    Q4H: 'Toutes les 4 heures', Q6H: 'Toutes les 6 heures', Q8H: 'Toutes les 8 heures', Q12H: 'Toutes les 12 heures', STAT: 'STAT : une dose immédiate', PRN: 'PRN : si besoin',
  };
  return (lang === 'fr' ? fr : en)[f];
}

export type ScheduleProblem = 'frequency' | 'start' | 'duration' | 'too_many';
export interface ScheduleResult { times: string[]; problem: ScheduleProblem | null }

/** `durationDays` is required for the regular frequencies (1-90 days); ignored for STAT and PRN. */
export function buildSchedule(i: { frequency: Frequency | ''; start: Date | null; durationDays?: number | null }): ScheduleResult {
  if (!i.frequency) return { times: [], problem: 'frequency' };
  if (!i.start || Number.isNaN(i.start.getTime())) return { times: [], problem: 'start' };
  if (i.frequency === 'STAT' || i.frequency === 'PRN') return { times: [i.start.toISOString()], problem: null };
  const d = i.durationDays;
  if (d === null || d === undefined || !Number.isFinite(d) || d <= 0 || d > MAX_DURATION_DAYS) return { times: [], problem: 'duration' };
  const hours = INTERVAL_HOURS[i.frequency]!;
  const count = Math.round((d * 24) / hours);
  if (count < 1) return { times: [], problem: 'duration' };
  if (count > MAX_SCHEDULED_TIMES) return { times: [], problem: 'too_many' };
  const t0 = i.start.getTime();
  return { times: Array.from({ length: count }, (_, k) => new Date(t0 + k * hours * 3_600_000).toISOString()), problem: null };
}

export function scheduleProblemText(lang: 'en' | 'fr', p: ScheduleProblem): string {
  const t = (en: string, fr: string) => (lang === 'fr' ? fr : en);
  switch (p) {
    case 'frequency': return t('Choose the frequency.', 'Choisissez la fréquence.');
    case 'start': return t('Enter the first dose time.', 'Saisissez l’heure de la première dose.');
    case 'duration': return t(`Enter the duration in days (1 to ${MAX_DURATION_DAYS}).`, `Saisissez la durée en jours (1 à ${MAX_DURATION_DAYS}).`);
    case 'too_many': return t(`That makes more than ${MAX_SCHEDULED_TIMES} doses: shorten the duration.`, `Cela fait plus de ${MAX_SCHEDULED_TIMES} doses : raccourcissez la durée.`);
  }
}
