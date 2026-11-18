/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paediatrics: WHO growth z-scores and EPI immunisation assessment from the clinic's imported reference data (flag api.neonatal; renders nothing and
 * sends nothing when OFF). No reference data is bundled: with none imported the server refuses and the refusal is shown. Decision support only.
 */
import React from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createPaediatricsApi, type PaedGrowthRequest, type PaedImmunisationRequest } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { CalcCard, Shell, type PanelProps, useList } from './wiring/kit.tsx';

const INDICATORS = ['weight_for_age', 'length_for_age', 'height_for_age', 'bmi_for_age', 'head_circumference_for_age'];

/** `vaccineCode|doseNumber|YYYY-MM-DD` per line. */
export function parseGivenDoses(text: unknown): { given: NonNullable<PaedImmunisationRequest['given']>; bad?: number } {
  const given: NonNullable<PaedImmunisationRequest['given']> = [];
  const rows = String(text ?? '').split('\n').map((l) => l.trim()).filter(Boolean);
  for (let i = 0; i < rows.length; i++) {
    const [vaccineCode, n, givenOn] = rows[i].split('|').map((s) => s.trim());
    const doseNumber = Number(n);
    if (!vaccineCode || !Number.isInteger(doseNumber) || doseNumber < 1 || !/^\d{4}-\d{2}-\d{2}$/.test(givenOn ?? '')) return { given, bad: i + 1 };
    given.push({ vaccineCode, doseNumber, givenOn });
  }
  return { given };
}

export const PaediatricsPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('neonatal', createPaediatricsApi);
  const sets = useList(api, async (x) => [...(await x.growthReferences()).items, ...(await x.immunisationSchedules()).items]);
  if (!api) return null;
  const t = tr(language);
  return (
    <Shell testId="paediatrics-panel" language={language} title={t('Paediatrics: growth and immunisation (server)', 'Pédiatrie : croissance et vaccination (serveur)')}
      hint={t('Uses the reference data this clinic imported. Decision support only: clinician review required.', 'Utilise les données de référence importées par la clinique. Aide à la décision uniquement : validation par un clinicien requise.')}>
      {sets.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load reference data', 'Impossible de charger les données de référence')}: {sets.loadError}</div>}
      <ul aria-label={t('Imported reference data', 'Données de référence importées')}>
        {(sets.items ?? []).map((s) => <li key={s.id}>{s.kind}{s.indicator ? ` · ${s.indicator}` : ''}{s.sex ? ` · ${s.sex}` : ''} · {s.source} {s.version} · {s.rowCount} {t('rows', 'lignes')} · {s.active ? t('active', 'actif') : t('inactive', 'inactif')}</li>)}
      </ul>
      <CalcCard testId="paed-zscore" language={language} title={t('Growth z-score (WHO LMS)', 'Z-score de croissance (LMS OMS)')} submitLabel={t('Calculate', 'Calculer')} failLabel={t('z-score not calculated', 'Z-score non calculé')}
        fields={[
          { key: 'indicator', label: t('Indicator', 'Indicateur'), options: INDICATORS, required: true },
          { key: 'sex', label: t('Sex', 'Sexe'), options: ['female', 'male'], required: true },
          { key: 'dateOfBirth', label: t('Date of birth', 'Date de naissance'), type: 'date', required: true },
          { key: 'measuredOn', label: t('Measured on', 'Mesuré le'), type: 'date', required: true },
          { key: 'value', label: t('Value (kg or cm)', 'Valeur (kg ou cm)'), type: 'number', required: true }]}
        run={(b) => api.growthZScore(b as unknown as PaedGrowthRequest)} />
      <CalcCard testId="paed-epi" language={language} title={t('EPI immunisation assessment', 'Évaluation vaccinale PEV')} submitLabel={t('Assess', 'Évaluer')} failLabel={t('Assessment not completed', 'Évaluation non effectuée')}
        fields={[
          { key: 'dateOfBirth', label: t('Date of birth', 'Date de naissance'), type: 'date', required: true },
          { key: 'asOf', label: t('Assess as of', 'Évaluer au'), type: 'date', required: true },
          { key: 'given', label: t('Doses given', 'Doses administrées'), type: 'textarea', hint: t('One per line: vaccineCode|dose number|YYYY-MM-DD', 'Une par ligne : codeVaccin|numéro de dose|AAAA-MM-JJ') }]}
        run={(b) => {
          const { given, bad } = parseGivenDoses(b.given);
          if (bad) return Promise.reject(new Error(t(`Dose line ${bad} is not vaccineCode|number|date.`, `La ligne de dose ${bad} n’est pas codeVaccin|numéro|date.`)));
          return api.assessImmunisation({ dateOfBirth: String(b.dateOfBirth ?? ''), asOf: String(b.asOf ?? ''), ...(given.length ? { given } : {}) });
        }} />
    </Shell>
  );
};
