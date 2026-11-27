/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paediatrics screen (doctor / admin): pick a child, then measured growth with server z-scores and a saved, plotted growth chart, the
 * vaccination history and due vaccines, weight-based dosing from the MEASURED weight, and a structured IMCI assessment.
 * Server mode uses the existing routes (neonatal form records + growth z-scores, immunisation register + due calculation, paediatric dose
 * arithmetic); each part that needs a server module says so when that module is not enabled (device mode). Nothing is estimated: no weight
 * from age, no demo values. Paediatric early-warning score: not available yet.
 */
import React, { useCallback, useMemo, useState } from 'react';
import { Baby } from 'lucide-react';
import type { AppRole, Patient } from '../types/index.ts';
import { useModuleApi } from '../api/moduleSource';
import { createPaediatricsApi } from '../api/clinicalWiringApi';
import { createPaediatricFormsApi } from '../api/paediatricsApi';
import { createImmunisationApi } from '../api/immunisationApi';
import { usePatientVitalsHistory } from '../api/vitalsHistoryApi';
import { usePharmacyStockSource } from '../api/pharmacyStockSource';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { formatDate } from '../hooks';
import { EmptyState, PageHeader } from './ui/index.tsx';
import { Page, Panel } from './ui/page.tsx';
import { tr } from '../i18n/wiringScreens';
import { ChildPicker } from './paediatrics/ChildPicker.tsx';
import { GrowthSection, type MeasuredWeight } from './paediatrics/GrowthSection.tsx';
import { VaccinesSection } from './paediatrics/VaccinesSection.tsx';
import { ImciSection } from './paediatrics/ImciSection.tsx';
import { PrescriptionHelper } from './PrescriptionHelper.tsx';

/** Most recent measured weight among the candidates; an entered (today's) weight always wins. */
export function pickMeasuredWeight(cands: Array<MeasuredWeight | null | undefined>): MeasuredWeight | null {
  const list = cands.filter((c): c is MeasuredWeight => !!c && Number.isFinite(c.kg) && c.kg > 0);
  const entered = list.find((c) => c.source === 'entered');
  if (entered) return entered;
  return list.sort((a, b) => b.measuredOn.localeCompare(a.measuredOn))[0] ?? null;
}

/** Latest weight in the device's triage vitals for the patient (device mode). */
function deviceWeight(patientId: string): MeasuredWeight | null {
  try {
    const rows = offlineDb.getPreconsultQueue().filter((p) => p.patientId === patientId && typeof p.vitals?.weightKg === 'number' && p.vitals.weightKg > 0);
    rows.sort((a, b) => b.createdAt.localeCompare(a.createdAt));
    const r = rows[0];
    return r ? { kg: r.vitals!.weightKg as number, measuredOn: r.createdAt, source: 'device' } : null;
  } catch { return null; }
}

const ChildWorkspace: React.FC<{ language: 'en' | 'fr'; patient: Patient; canWrite: boolean }> = ({ language, patient, canWrite }) => {
  const t = tr(language);
  const formsApi = useModuleApi('neonatal', createPaediatricFormsApi);
  const zApi = useModuleApi('neonatal', createPaediatricsApi);
  const immApi = useModuleApi('immunisation_cold_chain', createImmunisationApi);
  const stock = usePharmacyStockSource();
  const vitals = usePatientVitalsHistory(patient.id);
  const [dob, setDob] = useState('');
  const [growthWeight, setGrowthWeight] = useState<MeasuredWeight | null>(null);
  const onWeight = useCallback((w: MeasuredWeight | null) => setGrowthWeight((o) => (o?.kg === w?.kg && o?.measuredOn === w?.measuredOn && o?.source === w?.source ? o : w)), []);

  const vitalsWeight = useMemo<MeasuredWeight | null>(() => {
    if (vitals.rows) {
      const r = [...vitals.rows].reverse().find((x) => typeof x.weightKg === 'number' && x.weightKg > 0);
      return r ? { kg: r.weightKg as number, measuredOn: r.recordedAt ?? r.date, source: 'vitals' } : null;
    }
    return deviceWeight(patient.id);
  }, [vitals.rows, patient.id]);
  const weight = pickMeasuredWeight([growthWeight, vitalsWeight]);
  const inventory = stock.items ?? offlineDb.getInventory();
  const sourceText = (w: MeasuredWeight) => (w.source === 'entered' ? t('entered on this screen', 'saisi sur cet écran')
    : w.source === 'growth' ? t('saved growth measurement', 'mesure de croissance enregistrée')
    : w.source === 'vitals' ? t('server vitals', 'constantes du serveur') : t('triage vitals on this device', 'constantes de triage de cet appareil'));

  return (
    <div className="space-y-6">
      <GrowthSection language={language} patient={patient} dob={dob} setDob={setDob} formsApi={formsApi} zApi={zApi} canWrite={canWrite} onWeight={onWeight} />

      <Panel title={t('Weight-based dosing', 'Posologie selon le poids')} data-testid="paed-dosing">
        <div className="space-y-3">
          <p className="text-sm text-slate-700" data-testid="paed-dosing-weight">
            {weight
              ? t(`Weight ${weight.kg} kg, measured on ${formatDate(weight.measuredOn, language)} (${sourceText(weight)}).`, `Poids ${weight.kg} kg, mesuré le ${formatDate(weight.measuredOn, language)} (${sourceText(weight)}).`)
              : t('No measured weight: weigh the child and enter the weight (Growth or below). No dose is calculated without it.', 'Pas de poids mesuré : pesez l’enfant et saisissez le poids (Croissance ou ci-dessous). Aucune dose n’est calculée sans lui.')}
          </p>
          <PrescriptionHelper
            patientAge={typeof patient.age === 'number' ? patient.age : 0}
            patientGender={patient.gender}
            initialWeight={weight?.kg}
            weightMeasuredOn={weight?.measuredOn}
            inventory={inventory}
            language={language}
          />
        </div>
      </Panel>

      <VaccinesSection language={language} patient={patient} dob={dob} api={immApi} canWrite={canWrite} />
      <ImciSection language={language} patient={patient} dob={dob} formsApi={formsApi} canWrite={canWrite} />
    </div>
  );
};

export const PaediatricsScreen: React.FC<{ language: 'en' | 'fr'; roles: AppRole[]; patientId?: string }> = ({ language, roles, patientId }) => {
  const t = tr(language);
  const [patient, setPatient] = useState<Patient | null>(null);
  // Server writes on these routes are clinician-only (form records); admin reads.
  const canWrite = roles.includes('clinician');
  return (
    <Page data-testid="paediatrics-screen">
      <PageHeader title={t('Paediatrics', 'Pédiatrie')} subtitle={t('Growth, vaccinations, dosing by measured weight and IMCI for one child.', 'Croissance, vaccinations, posologie selon le poids mesuré et PCIME pour un enfant.')} />
      <Panel title={t('Child', 'Enfant')}>
        <ChildPicker language={language} value={patient} onChange={setPatient} initialPatientId={patientId} />
      </Panel>
      {patient ? <ChildWorkspace key={patient.id} language={language} patient={patient} canWrite={canWrite} />
        : <EmptyState icon={<Baby className="w-6 h-6" />} title={t('Choose a child to start', 'Choisissez un enfant pour commencer')} body={t('Pick the child from the list above.', 'Sélectionnez l’enfant dans la liste ci-dessus.')} />}
    </Page>
  );
};

export default PaediatricsScreen;
