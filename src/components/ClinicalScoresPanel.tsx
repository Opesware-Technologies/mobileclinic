/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Clinical score calculators on the encounter screen (GCS, qSOFA, CURB-65, SOFA, APACHE II, eGFR). Flag api.outpatient_clinical only; renders
 * nothing and sends nothing when OFF. The server may also refuse (per-tenant gate clinical_scores, 403): the refusal is shown. Nothing is stored.
 * CLINICAL-RISK: every result carries the server's "clinician review required" notice and is decision support only.
 */
import React from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createClinicalScoresApi, type ScoreKind } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { CalcCard, Shell, type CalcField, type PanelProps } from './wiring/kit.tsx';

export const ClinicalScoresPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('outpatient_clinical', createClinicalScoresApi);
  if (!api) return null;
  const t = tr(language);
  const n = (key: string, label: string, required = true, hint?: string): CalcField => ({ key, label, type: 'number', required, hint });
  const b = (key: string, label: string): CalcField => ({ key, label, type: 'checkbox' });
  const card = (kind: ScoreKind, id: string, title: string, fields: CalcField[]) => (
    <CalcCard key={id} testId={`score-${id}`} title={title} fields={fields} language={language}
      run={(body) => api.calculate(kind, body)} submitLabel={t('Calculate', 'Calculer')} failLabel={t('Score not calculated', 'Score non calculé')} />
  );
  const gcsTotal = n('gcsTotal', t('GCS total (3-15)', 'Total Glasgow (3-15)'), false);
  const female = b('female', t('Female', 'Femme'));
  const age = n('ageYears', t('Age (years)', 'Âge (années)'));
  return (
    <Shell testId="clinical-scores-panel" language={language} title={t('Clinical scores (server)', 'Scores cliniques (serveur)')}
      hint={t('Decision support only: clinician review required. Nothing is saved from here.', 'Aide à la décision uniquement : validation par un clinicien requise. Rien n’est enregistré ici.')}>
      {card('gcs', 'gcs', t('Glasgow Coma Scale', 'Échelle de coma de Glasgow'), [
        n('eye', t('Eye response (1-4)', 'Ouverture des yeux (1-4)')), n('verbal', t('Verbal response (1-5)', 'Réponse verbale (1-5)')), n('motor', t('Motor response (1-6)', 'Réponse motrice (1-6)'))])}
      {card('qsofa', 'qsofa', 'qSOFA', [n('respiratoryRate', t('Respiratory rate (/min)', 'Fréquence respiratoire (/min)')), n('systolicBp', t('Systolic BP (mmHg)', 'PA systolique (mmHg)')), gcsTotal, b('alteredMentation', t('Altered mentation', 'Altération de la conscience'))])}
      {card('curb-65', 'curb65', 'CURB-65', [b('confusion', t('Confusion', 'Confusion')), n('ureaMmolL', t('Urea (mmol/L)', 'Urée (mmol/L)')), n('respiratoryRate', t('Respiratory rate (/min)', 'Fréquence respiratoire (/min)')),
        n('systolicBp', t('Systolic BP (mmHg)', 'PA systolique (mmHg)')), n('diastolicBp', t('Diastolic BP (mmHg)', 'PA diastolique (mmHg)')), age])}
      {card('sofa', 'sofa', 'SOFA', [n('paO2FiO2', 'PaO2/FiO2', false), b('respiratorySupport', t('Respiratory support', 'Assistance respiratoire')), n('plateletsK', t('Platelets (x10^3/uL)', 'Plaquettes (x10^3/uL)'), false),
        n('bilirubinMgDl', t('Bilirubin (mg/dL)', 'Bilirubine (mg/dL)'), false), n('meanArterialPressure', t('Mean arterial pressure (mmHg)', 'Pression artérielle moyenne (mmHg)'), false),
        { key: 'vasopressor', label: t('Vasopressor', 'Vasopresseur'), options: ['NONE', 'DOPAMINE', 'DOBUTAMINE', 'EPINEPHRINE', 'NOREPINEPHRINE'] }, n('vasopressorDose', t('Vasopressor dose (mcg/kg/min)', 'Dose de vasopresseur (mcg/kg/min)'), false),
        gcsTotal, n('creatinineMgDl', t('Creatinine (mg/dL)', 'Créatinine (mg/dL)'), false), n('urineOutputMlDay', t('Urine output (mL/day)', 'Diurèse (mL/jour)'), false)])}
      {card('apache-ii', 'apache', 'APACHE II', [n('temperatureC', t('Temperature (C)', 'Température (°C)')), n('meanArterialPressure', t('Mean arterial pressure (mmHg)', 'Pression artérielle moyenne (mmHg)')), n('heartRate', t('Heart rate (/min)', 'Fréquence cardiaque (/min)')),
        n('respiratoryRate', t('Respiratory rate (/min)', 'Fréquence respiratoire (/min)')), n('fio2', 'FiO2 (0-1)'), n('paO2', 'PaO2 (mmHg)', false), n('aaDO2', 'A-a DO2 (mmHg)', false), n('arterialPh', t('Arterial pH', 'pH artériel')),
        n('serumHco3', t('Serum HCO3 (mmol/L)', 'HCO3 sérique (mmol/L)'), false), n('sodium', t('Sodium (mmol/L)', 'Sodium (mmol/L)')), n('potassium', t('Potassium (mmol/L)', 'Potassium (mmol/L)')), n('creatinineMgDl', t('Creatinine (mg/dL)', 'Créatinine (mg/dL)')),
        b('acuteRenalFailure', t('Acute renal failure', 'Insuffisance rénale aiguë')), n('haematocrit', t('Haematocrit (%)', 'Hématocrite (%)')), n('wbcK', t('White cells (x10^3/uL)', 'Globules blancs (x10^3/uL)')), gcsTotal, age,
        b('chronicHealthCondition', t('Chronic health condition', 'Maladie chronique')), { key: 'admissionType', label: t('Admission type (with a chronic condition)', 'Type d’admission (avec maladie chronique)'), options: ['elective_postoperative', 'emergency_postoperative', 'nonoperative'] }])}
      {card('egfr/cockcroft-gault', 'cg', 'Cockcroft-Gault', [age, n('weightKg', t('Weight (kg)', 'Poids (kg)')), n('creatinineMgDl', t('Creatinine (mg/dL)', 'Créatinine (mg/dL)')), female])}
      {card('egfr/ckd-epi-2021', 'ckdepi', 'CKD-EPI 2021', [age, n('creatinineMgDl', t('Creatinine (mg/dL)', 'Créatinine (mg/dL)')), female])}
    </Shell>
  );
};
