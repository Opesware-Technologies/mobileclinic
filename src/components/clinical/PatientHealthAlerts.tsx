/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * PatientHealthAlerts — Clinical vitals monitor that evaluates patient vitals against
 * the configurable threshold rule-based engine and triggers notifications or EmergencyDepartmentBoard escalation.
 */
import React, { useMemo } from 'react';
import { AlertTriangle, ShieldAlert, BellRing } from 'lucide-react';
import type { VitalSigns } from '../../types/index';
import { evaluateVitalsAgainstRules } from '../../services/vitalsRuleEngine';

export interface PatientHealthAlertsProps {
  patientId?: string;
  vitals?: VitalSigns | null;
  patientName: string;
  clinicNumber: string;
  language?: string;
}

export const PatientHealthAlerts: React.FC<PatientHealthAlertsProps> = ({
  patientId = 'p-101',
  vitals,
  patientName,
  clinicNumber,
  language,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const alerts = useMemo(() => {
    if (!vitals) return [];
    return evaluateVitalsAgainstRules(vitals, patientId, patientName, clinicNumber);
  }, [vitals, patientId, patientName, clinicNumber]);

  if (alerts.length === 0) return null;

  return (
    <div
      role="alert"
      aria-live="assertive"
      data-testid="patient-health-alerts"
      className="space-y-2"
    >
      {alerts.map((alert) => {
        const isCrit = alert.severity === 'critical';
        return (
          <div
            key={alert.ruleId}
            className={`rounded-xl border p-3.5 flex items-start gap-3 shadow-sm ${
              isCrit
                ? 'border-red-300 bg-red-50/95 text-red-950'
                : 'border-amber-300 bg-amber-50/95 text-amber-950'
            }`}
          >
            {isCrit ? (
              <ShieldAlert className="w-5 h-5 text-red-700 shrink-0 mt-0.5" strokeWidth={1.9} />
            ) : (
              <AlertTriangle className="w-5 h-5 text-amber-700 shrink-0 mt-0.5" strokeWidth={1.9} />
            )}
            <div className="min-w-0 flex-1">
              <div className="flex items-center justify-between gap-2">
                <h4 className="text-xs font-semibold uppercase tracking-wide truncate">
                  {alert.title}
                </h4>
                <span className="inline-flex items-center gap-1 text-[11px] font-medium shrink-0">
                  <BellRing className="w-3.5 h-3.5" aria-hidden="true" />
                  {tr('ED Board Escalation', 'Escalade ED Board')}
                </span>
              </div>
              <p className="text-xs mt-1 leading-relaxed">{alert.message}</p>
            </div>
          </div>
        );
      })}
    </div>
  );
};
