/** SYNTHETIC achievement data for demo mode, screenshots and tests. Invented names and numbers. */
import type { AchievementShare, AchievementSummary } from './api';

const m = (key: string, roles: string[], count: number, previousCount: number, kind: 'action' | 'detail' | 'patients' = 'action') =>
  ({ key, kind, roles, source: 'demo', count, previousCount });

export function demoSummary(period: 'week' | 'month' | 'quarter' | 'year' = 'month'): AchievementSummary {
  const f = period === 'week' ? 0.25 : period === 'month' ? 1 : period === 'quarter' ? 3 : 11;
  const n = (v: number) => Math.round(v * f);
  return {
    generatedAt: '2026-11-20T10:00:00Z', zone: 'Africa/Douala',
    period: { key: period, from: '2026-10-31T23:00:00Z', to: '2026-11-20T10:00:00Z', previousFrom: '2026-09-30T23:00:00Z', previousTo: '2026-10-31T23:00:00Z' },
    roles: ['triage_nurse'],
    staff: { displayName: 'Amina Ndongo (demo)', roleLabel: 'Triage Nurse', department: 'Clinical OPD', staffNumber: 'NURS-000214' },
    metrics: [m('triage.patients_triaged', ['triage_nurse'], n(312), n(287), 'patients'), m('triage.vitals_sets', ['triage_nurse'], n(331), n(300)),
      m('vitals.temperature', ['triage_nurse'], n(298), n(270), 'detail'), m('vitals.blood_pressure', ['triage_nurse'], n(301), n(266), 'detail'),
      m('vitals.spo2', ['triage_nurse'], n(305), n(281), 'detail'), m('vitals.pulse', ['triage_nurse'], n(322), n(290), 'detail'), m('vitals.news2', ['triage_nurse'], n(140), n(120), 'detail'),
      m('emar.doses_given', ['triage_nurse'], n(486), n(450)), m('handover.written', ['triage_nurse'], n(22), n(25))],
    distinctPatients: n(312), previousDistinctPatients: n(287), tasks: n(839), previousTasks: n(775),
    streak: { currentDays: 6, activeDaysInPeriod: 16 },
    milestones: [{ kind: 'patients', threshold: 1000, reachedInPeriod: true, message: {
      en: 'Congratulations on reaching 1,000 patients attended! Thank you for every one of them. With gratitude, Medicabria.',
      fr: 'Félicitations : vous avez atteint 1 000 patients accompagnés ! Merci pour chacun d\'entre eux. Avec gratitude, Medicabria.' } }],
    thankYou: { en: 'Thank you, Amina Ndongo (demo). Your care and dedication make a real difference to the people who count on you. With gratitude, Medicabria.',
      fr: 'Merci, Amina Ndongo (demo). Votre engagement et votre dévouement font une vraie différence pour celles et ceux qui comptent sur vous. Avec gratitude, Medicabria.' },
  };
}

export const demoShare: AchievementShare = {
  id: 'as1', code: 'DEMOCODE2345ABCDWXYZ', verificationUrl: 'https://medicabria.com/verify/achievement/DEMOCODE2345ABCDWXYZ', displayName: 'Amina Ndongo (demo)', nameVerified: true,
  roleLabel: 'Triage Nurse', department: 'Clinical OPD', staffNumber: null, organisationName: null, period: 'month', periodFrom: '2026-10-31T23:00:00Z', periodTo: '2026-11-20T10:00:00Z',
  zone: 'Africa/Douala', metrics: [{ key: 'patients.distinct', count: 312 }, { key: 'vitals.temperature', count: 298 }, { key: 'vitals.spo2', count: 305 }],
  message: demoSummary().thankYou, createdAt: '2026-11-19T08:00:00Z', status: 'active', revokedAt: null, version: 1,
};
