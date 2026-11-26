/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria printable encounter and discharge slip.
 * The header is the facility's own letterhead: the server document branding when the governance API is on, otherwise the facility account
 * of this device (device-only mode), otherwise the signed-in user's facility. Nothing is hard-coded.
 * Opes Health Systems
 */

import React, { useEffect, useState } from 'react';
import { QRCodeSVG } from 'qrcode.react';
import { Printer, HeartPulse } from 'lucide-react';
import { ClinicalEncounter, Language } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { getApiRuntime } from '../api/apiRuntime';
import { documentsApi, type Letterhead } from './documents/documentsApi';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { Button } from './ui/index.tsx';
import { Dialog } from './ui/dialog.tsx';

interface EncounterSlipModalProps {
  encounter: ClinicalEncounter;
  language: Language;
  onClose: () => void;
}

const FR: Record<string, string> = {
  'Encounter and discharge slip': 'Fiche de consultation et de sortie',
  'Health slip': 'Fiche de santé',
  'Facility name not configured': "Nom de l'établissement non configuré",
  'Date': 'Date', 'Scan for the patient record': 'Scanner pour le dossier du patient',
  'Patient': 'Patient', 'Clinician': 'Clinicien', 'Chief complaint': 'Motif de consultation',
  'Triage vital signs': 'Constantes du triage', 'Not recorded at triage.': 'Non enregistrées au triage.',
  'BP': 'TA', 'HR': 'FC', 'RR': 'FR', 'Temp': 'Temp.', 'Glucose': 'Glycémie', 'Weight': 'Poids',
  'Primary diagnosis': 'Diagnostic principal', 'Secondary diagnosis': 'Diagnostic secondaire', 'Examination notes': "Notes d'examen",
  'Point-of-care test results': 'Résultats des tests au point de soins',
  'Medicines and instructions': 'Médicaments et instructions', 'No medicine prescribed.': 'Aucun médicament prescrit.',
  'Qty': 'Qté', 'days': 'jours',
  'Follow-up visit': 'Visite de suivi', 'Return date': 'Date de retour', 'Reason': 'Motif',
  'Examining clinician': 'Clinicien examinateur', 'doctor': 'médecin', 'nurse': 'infirmier(ère)',
};

export const EncounterSlipModal: React.FC<EncounterSlipModalProps> = ({ encounter, language, onClose }) => {
  const t = translations[language];
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);
  const locale = language === 'fr' ? 'fr-FR' : 'en-GB';
  let sessionFacility = '';
  try { sessionFacility = useAuth().currentUser?.facilityName ?? ''; } catch { sessionFacility = ''; }

  // Device-only mode: this device's facility account. Server mode: the server letterhead (loaded below), then the session's facility.
  const serverMode = !!getApiRuntime();
  const [letterhead, setLetterhead] = useState<Letterhead | null>(null);
  useEffect(() => {
    if (!serverMode) return;
    let live = true;
    documentsApi.available().then((ok) => (ok ? documentsApi.letterhead() : null)).then(
      (lh) => { if (live && lh) setLetterhead(lh); },
      () => { /* letterhead not configured: the session facility is shown */ },
    );
    return () => { live = false; };
  }, [serverMode]);
  let deviceFacility: { facilityName?: string; physicalAddress?: string; emergencyHotline?: string } | null = null;
  if (!serverMode) { try { deviceFacility = offlineDb.getFacilityAccount(); } catch { deviceFacility = null; } }
  const facilityName = letterhead?.facilityName || letterhead?.organisationName || deviceFacility?.facilityName || sessionFacility || tx('Facility name not configured');
  const facilityContact = letterhead
    ? [letterhead.address, letterhead.phone].filter(Boolean).join(' · ')
    : [deviceFacility?.physicalAddress, deviceFacility?.emergencyHotline].filter(Boolean).join(' · ');

  const fmtDate = (iso?: string) => { if (!iso) return '—'; const d = new Date(iso); return Number.isNaN(d.getTime()) ? iso : d.toLocaleDateString(locale); };
  const v = encounter.vitals ?? {};
  const vitalBits = [
    v.systolicBp && v.diastolicBp ? <span key="bp">{tx('BP')}: <strong>{v.systolicBp}/{v.diastolicBp}</strong> mmHg</span> : null,
    v.heartRate ? <span key="hr">{tx('HR')}: <strong>{v.heartRate}</strong> bpm</span> : null,
    v.respiratoryRate ? <span key="rr">{tx('RR')}: <strong>{v.respiratoryRate}</strong> /min</span> : null,
    v.temperatureC ? <span key="t">{tx('Temp')}: <strong>{v.temperatureC}°C</strong></span> : null,
    v.spO2Percent ? <span key="s">SpO2: <strong>{v.spO2Percent}%</strong></span> : null,
    v.bloodGlucoseMgDl ? <span key="g">{tx('Glucose')}: <strong>{v.bloodGlucoseMgDl}</strong> mg/dL</span> : null,
    v.weightKg ? <span key="w">{tx('Weight')}: <strong>{v.weightKg}</strong> kg</span> : null,
  ].filter(Boolean);

  const qrPayload = JSON.stringify({ app: 'mobileclinic', id: encounter.patientId, clinicNumber: encounter.clinicNumber, name: encounter.patientName });

  return (
    <Dialog
      title={tx('Encounter and discharge slip')}
      icon={Printer}
      onClose={onClose}
      closeLabel={t.close}
      size="lg"
      printable
      testId="encounter-slip"
      footer={
        <div className="flex flex-wrap justify-end gap-2 no-print">
          <Button tone="plain" onClick={onClose}>{t.close}</Button>
          <Button onClick={() => window.print()}>
            <Printer className="w-4 h-4" aria-hidden="true" />
            <span>{t.printSlip}</span>
          </Button>
        </div>
      }
    >
      <div className="space-y-5 print-card">
        <div className="border-b border-slate-200 pb-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3 min-w-0">
            {letterhead?.logoDataUrl ? (
              <img src={letterhead.logoDataUrl} alt="" className="h-10 w-auto max-w-[96px] object-contain" />
            ) : (
              <div className="w-10 h-10 rounded-xl bg-teal-700 text-white flex items-center justify-center shrink-0" aria-hidden="true">
                <HeartPulse className="w-6 h-6" />
              </div>
            )}
            <div className="min-w-0">
              <p className="text-base font-bold text-slate-900 break-words" data-testid="slip-facility">{facilityName}</p>
              <span className="text-xs text-slate-500 block break-words">{facilityContact || tx('Health slip')}</span>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <div className="text-right">
              <span className="text-xs font-mono font-bold text-slate-900 block">{encounter.clinicNumber}</span>
              <span className="text-xs text-slate-500 block">{tx('Date')}: {fmtDate(encounter.date)}</span>
              <span className="text-xs text-teal-700 block font-medium">{tx('Scan for the patient record')}</span>
            </div>
            <div className="p-1.5 bg-white border border-slate-200 rounded-lg shrink-0">
              <QRCodeSVG value={qrPayload} size={54} level="M" />
            </div>
          </div>
        </div>

        <dl className="bg-slate-50 p-4 rounded-xl border border-slate-100 grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
          <div><dt className="text-slate-500 font-medium">{tx('Patient')}</dt><dd className="font-bold text-slate-900 text-sm break-words">{encounter.patientName}</dd></div>
          <div><dt className="text-slate-500 font-medium">{tx('Clinician')}</dt><dd className="font-semibold text-slate-900 break-words">{encounter.clinicianName} ({tx(encounter.clinicianRole)})</dd></div>
          <div><dt className="text-slate-500 font-medium">{tx('Chief complaint')}</dt><dd className="font-semibold text-slate-900 break-words">{encounter.chiefComplaint}</dd></div>
        </dl>

        <section className="border border-slate-200 rounded-xl p-3.5 space-y-1.5 text-xs">
          <h3 className="font-bold text-slate-900 uppercase tracking-wider text-xs">{tx('Triage vital signs')}</h3>
          {vitalBits.length ? (
            <div className="flex flex-wrap gap-4 tabular-nums text-slate-700">{vitalBits}</div>
          ) : (
            <p className="text-slate-600">{tx('Not recorded at triage.')}</p>
          )}
        </section>

        <section className="space-y-2 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-bold text-slate-700">{tx('Primary diagnosis')}:</span>
            <span className="font-bold text-teal-800 text-sm break-words">{encounter.primaryDiagnosis}</span>
          </div>
          {encounter.secondaryDiagnosis && (
            <div className="text-slate-600">{tx('Secondary diagnosis')}: <strong>{encounter.secondaryDiagnosis}</strong></div>
          )}
          {encounter.examinationNotes && (
            <div className="text-slate-600 bg-slate-50 p-2.5 rounded-lg border border-slate-100">
              <span className="font-semibold block mb-0.5 text-slate-700">{tx('Examination notes')}:</span>
              <span className="break-words">{encounter.examinationNotes}</span>
            </div>
          )}
        </section>

        {encounter.labTests.length > 0 && (
          <section className="space-y-2 text-xs">
            <h3 className="font-bold text-slate-900 uppercase tracking-wider text-xs">{tx('Point-of-care test results')}</h3>
            <ul className="divide-y divide-slate-100 border border-slate-200 rounded-xl overflow-hidden">
              {encounter.labTests.map((lt) => (
                <li key={lt.id} className="px-3.5 py-2 flex items-center justify-between gap-3">
                  <span className="font-semibold text-slate-900">{lt.testName}</span>
                  <span className="font-mono font-bold text-teal-700">{lt.result}</span>
                </li>
              ))}
            </ul>
          </section>
        )}

        <section className="space-y-2 text-xs">
          <h3 className="font-bold text-slate-900 uppercase tracking-wider text-xs">{tx('Medicines and instructions')}</h3>
          {encounter.prescriptions.length === 0 ? (
            <p className="text-slate-600">{tx('No medicine prescribed.')}</p>
          ) : (
            <ul className="border border-slate-200 rounded-xl overflow-hidden divide-y divide-slate-100">
              {encounter.prescriptions.map((p, idx) => (
                <li key={idx} className="p-3 bg-white">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-bold text-slate-900 text-sm">{p.medicationName} — <span className="font-normal">{p.dosage}</span></span>
                    <span className="font-mono text-xs font-semibold text-teal-700">{tx('Qty')}: {p.quantityDispensed}</span>
                  </div>
                  <div className="text-slate-600 text-xs mt-1">
                    <span>{p.frequency}</span>
                    <span className="mx-1.5">·</span>
                    <span>{p.durationDays} {tx('days')}</span>
                    {p.instructions && (<><span className="mx-1.5">·</span><span className="italic text-slate-700 font-medium">{p.instructions}</span></>)}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>

        {encounter.followUpRequired && encounter.followUpDate && (
          <section className="bg-teal-50 p-3.5 rounded-xl border border-teal-100 text-xs space-y-1">
            <h3 className="font-bold text-teal-950">{tx('Follow-up visit')}</h3>
            <p className="text-teal-900">
              {tx('Return date')}: <strong>{fmtDate(encounter.followUpDate)}</strong>
              {encounter.followUpReason && <span> — {tx('Reason')}: {encounter.followUpReason}</span>}
            </p>
          </section>
        )}

        <div className="pt-6 border-t border-slate-200 flex flex-wrap items-end justify-between gap-3 text-xs text-slate-500">
          <div>
            <span className="block font-semibold text-slate-800">{tx('Examining clinician')}:</span>
            <div className="mt-3 pt-1 border-t border-dashed border-slate-400 w-44 font-medium">{encounter.clinicianName}</div>
          </div>
          <span className="text-xs text-slate-400">Medicabria · Developed by Opes Health Systems</span>
        </div>
      </div>
    </Dialog>
  );
};
