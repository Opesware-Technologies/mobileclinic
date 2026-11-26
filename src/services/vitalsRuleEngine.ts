/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Configurable Vitals Threshold Rule-Based Engine & ED Auto-Escalation Service.
 */
import type { VitalSigns } from '../types/index';
import { offlineDb } from '../db/offlineSqlEngine';

export interface VitalsThresholdRule {
  id: string;
  metric: 'spO2Percent' | 'systolicBp' | 'heartRate' | 'temperatureC';
  operator: '<' | '>' | '>=' | '<=';
  thresholdValue: number;
  severity: 'critical' | 'warning';
  titleEn: string;
  titleFr: string;
  action: 'notification' | 'ed_escalation';
}

export const DEFAULT_VITALS_THRESHOLDS: VitalsThresholdRule[] = [
  {
    id: 'rule-hypoxia',
    metric: 'spO2Percent',
    operator: '<',
    thresholdValue: 90,
    severity: 'critical',
    titleEn: 'Critical Hypoxia (SpO₂ < 90%)',
    titleFr: 'Hypoxie critique (SpO₂ < 90%)',
    action: 'ed_escalation',
  },
  {
    id: 'rule-bp-crisis',
    metric: 'systolicBp',
    operator: '>=',
    thresholdValue: 180,
    severity: 'critical',
    titleEn: 'Hypertensive Crisis (Sys BP ≥ 180)',
    titleFr: 'Crise hypertensive (Sys BP ≥ 180)',
    action: 'ed_escalation',
  },
  {
    id: 'rule-tachycardia',
    metric: 'heartRate',
    operator: '>',
    thresholdValue: 125,
    severity: 'critical',
    titleEn: 'Severe Tachycardia (HR > 125)',
    titleFr: 'Tachycardie sévère (FC > 125)',
    action: 'ed_escalation',
  },
  {
    id: 'rule-fever',
    metric: 'temperatureC',
    operator: '>=',
    thresholdValue: 39.5,
    severity: 'warning',
    titleEn: 'High Fever (Temp ≥ 39.5°C)',
    titleFr: 'Forte fièvre (Temp ≥ 39.5°C)',
    action: 'notification',
  },
];

export function evaluateVitalsAgainstRules(
  vitals: VitalSigns | null | undefined,
  patientId: string,
  patientName: string,
  clinicNumber: string,
  rules: VitalsThresholdRule[] = DEFAULT_VITALS_THRESHOLDS,
): Array<{ ruleId: string; title: string; severity: 'critical' | 'warning'; message: string }> {
  if (!vitals) return [];
  const triggered: Array<{ ruleId: string; title: string; severity: 'critical' | 'warning'; message: string }> = [];

  for (const rule of rules) {
    let val: number | undefined = undefined;
    if (rule.metric === 'spO2Percent') val = vitals.spO2Percent ?? undefined;
    else if (rule.metric === 'systolicBp') val = vitals.systolicBp ?? undefined;
    else if (rule.metric === 'heartRate') val = vitals.heartRate ?? undefined;
    else if (rule.metric === 'temperatureC') val = vitals.temperatureC ?? undefined;

    if (val == null) continue;

    let matches = false;
    if (rule.operator === '<') matches = val < rule.thresholdValue;
    else if (rule.operator === '>') matches = val > rule.thresholdValue;
    else if (rule.operator === '>=') matches = val >= rule.thresholdValue;
    else if (rule.operator === '<=') matches = val <= rule.thresholdValue;

    if (matches) {
      const title = languageIsFr() ? rule.titleFr : rule.titleEn;
      const message = `Patient ${patientName} (${clinicNumber}) recorded ${rule.metric} at ${val}. Threshold rule "${rule.id}" triggered.`;
      triggered.push({
        ruleId: rule.id,
        title,
        severity: rule.severity,
        message,
      });

      if (rule.action === 'ed_escalation') {
        try {
          offlineDb.createPublicHealthAlert({
            title,
            category: 'epidemic',
            severity: 'critical',
            description: `Auto-escalation to ED Board: ${message}`,
            region: clinicNumber,
            actionRequired: 'Immediate Emergency Department Resuscitation & Triage Review',
          });
        } catch {
          // fallback
        }
      }
    }
  }

  return triggered;
}

function languageIsFr(): boolean {
  return typeof window !== 'undefined' && localStorage.getItem('medicabria_lang') === 'fr';
}
