/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Trigger Emergency Broadcast Modal
 * Developed by Opes Health Systems
 *
 * Locations come from the facility's own wards (server wards when api.inpatient_acute is ON, else this device's wards) and can be
 * typed freely. The initiator is the signed-in user with their real role label (no invented names or titles).
 */

import React, { useState, useMemo } from 'react';
import {
  AlertTriangle,
  Radio,
  Siren,
  Flame,
  HeartPulse,
  Baby,
  ShieldAlert,
  Zap,
} from 'lucide-react';
import type { AppRole, EmergencyCode, Language } from '../types/index.ts';
import { emergencyBroadcastService } from '../services/emergencyBroadcastService.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { ROLE_LABELS } from '../navigation/roles';
import { useWardReads } from '../api/overviewReadSource';
import { usePatientPickerSource } from '../api/patientDataSource';
import { Dialog, DialogActions } from './ui/dialog.tsx';
import { Button, FormField, controlCls } from './ui/index.tsx';

interface TriggerEmergencyModalProps {
  onClose: () => void;
  language: Language;
}

const FR: Record<string, string> = {
  'Emergency broadcast': "Alerte d'urgence",
  'Sends a high-priority audio and visual alarm to every connected staff station.': "Envoie une alarme sonore et visuelle prioritaire à tous les postes connectés.",
  'Close': 'Fermer',
  'Emergency code': "Code d'urgence",
  'Location (ward, room or bed)': 'Lieu (service, salle ou lit)',
  'Where responders must go. Choose a ward below or type the exact place.': 'Où les intervenants doivent se rendre. Choisissez un service ci-dessous ou saisissez le lieu exact.',
  'Facility wards': "Services de l'établissement",
  'No wards are set up for this facility: type the location.': "Aucun service n'est configuré pour cet établissement : saisissez le lieu.",
  'Patient involved (optional)': 'Patient concerné (facultatif)',
  'No specific patient': 'Aucun patient précis',
  'Notes for responders (optional)': 'Notes pour les intervenants (facultatif)',
  'Sent by': 'Envoyé par',
  'Transmitting alerts every signed-in device. Use it for real emergencies only.': "L'envoi alerte tous les appareils connectés. À utiliser uniquement pour une vraie urgence.",
  'Cancel': 'Annuler',
  'Broadcast': 'Diffuser',
  'now': 'maintenant',
  'Enter the location.': 'Saisissez le lieu.',
  'Age': 'Âge',
  'Cardiac or respiratory arrest': 'Arrêt cardiaque ou respiratoire',
  'Major trauma / mass casualty': 'Traumatisme grave / afflux massif',
  'Paediatric or newborn emergency': 'Urgence pédiatrique ou néonatale',
  'Fire / evacuation': 'Incendie / évacuation',
  'Security threat / lockdown': 'Menace de sécurité / confinement',
  'Missing vulnerable patient': 'Patient vulnérable disparu',
  'Code Blue': 'Code bleu',
  'Trauma': 'Traumatisme',
  'Code Pink': 'Code rose',
  'Code Red': 'Code rouge',
  'Code Black': 'Code noir',
  'Code Yellow': 'Code jaune',
};

const CODES: Array<{
  code: EmergencyCode;
  label: string;
  subtitle: string;
  icon: React.ComponentType<{ className?: string }>;
  bgClass: string;
  textClass: string;
  ringClass: string;
}> = [
  { code: 'code_blue', label: 'Code Blue', subtitle: 'Cardiac or respiratory arrest', icon: HeartPulse, bgClass: 'bg-[#1d4f91]', textClass: 'text-[#1d4f91]', ringClass: 'ring-[#1d4f91]' },
  { code: 'trauma', label: 'Trauma', subtitle: 'Major trauma / mass casualty', icon: Siren, bgClass: 'bg-red-700', textClass: 'text-red-700', ringClass: 'ring-red-600' },
  { code: 'code_pink', label: 'Code Pink', subtitle: 'Paediatric or newborn emergency', icon: Baby, bgClass: 'bg-red-700', textClass: 'text-red-700', ringClass: 'ring-red-600' },
  { code: 'code_red', label: 'Code Red', subtitle: 'Fire / evacuation', icon: Flame, bgClass: 'bg-amber-700', textClass: 'text-amber-700', ringClass: 'ring-amber-600' },
  { code: 'code_black', label: 'Code Black', subtitle: 'Security threat / lockdown', icon: ShieldAlert, bgClass: 'bg-[#0f2340]', textClass: 'text-[#0f2340]', ringClass: 'ring-[#0f2340]' },
  { code: 'code_yellow', label: 'Code Yellow', subtitle: 'Missing vulnerable patient', icon: AlertTriangle, bgClass: 'bg-amber-700', textClass: 'text-amber-700', ringClass: 'ring-amber-600' },
];

/** The signed-in user's role label in the screen language (EN for languages without a label). */
export function initiatorRoleLabel(role: AppRole | undefined | null, language: string): string {
  if (!role) return '';
  const l = ROLE_LABELS[role];
  return l ? (language === 'fr' ? l.fr : l.en) : role;
}

export const TriggerEmergencyModal: React.FC<TriggerEmergencyModalProps> = ({ onClose, language }) => {
  const tx = (k: string) => (language === 'fr' ? FR[k] ?? k : k);
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const currentUser = auth?.currentUser ?? null;
  const role: AppRole | undefined = auth?.role ?? currentUser?.role;

  const [selectedCode, setSelectedCode] = useState<EmergencyCode>('code_blue');
  const [location, setLocation] = useState('');
  const [locationError, setLocationError] = useState<string | null>(null);
  const [patientId, setPatientId] = useState('');
  const [customNotes, setCustomNotes] = useState('');
  const [isTransmitting, setIsTransmitting] = useState(false);

  const pickerSource = usePatientPickerSource();
  const patients = pickerSource.mode === 'api' ? (pickerSource.patients ?? []) : offlineDb.getPatients();
  const serverWards = useWardReads();
  const wardNames = useMemo(() => {
    const list = serverWards.mode === 'api' ? (serverWards.data?.wards ?? []) : offlineDb.getWards();
    return Array.from(new Set(list.map((w) => w.name).filter(Boolean)));
  }, [serverWards.mode, serverWards.data]);

  const initiatorName = currentUser?.fullName ?? '';
  const initiatorRole = initiatorRoleLabel(role, language);

  const handleTransmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!location.trim()) { setLocationError(tx('Enter the location.')); return; }

    setIsTransmitting(true);
    const selectedPat = patients.find((p) => p.id === patientId);
    const def = CODES.find((c) => c.code === selectedCode)!;
    const title = `${tx(def.label)}: ${tx(def.subtitle)}`;

    emergencyBroadcastService.triggerBroadcast({
      codeType: selectedCode,
      title,
      location: location.trim(),
      patientId: selectedPat?.id,
      patientName: selectedPat ? `${selectedPat.fullName} (${selectedPat.clinicNumber})` : undefined,
      initiatorName,
      initiatorRole,
      notes: customNotes.trim() || undefined,
    });

    offlineDb.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Transmitted emergency broadcast: ${def.label} at ${location.trim()}`,
      selectedPat?.id
    );

    setIsTransmitting(false);
    onClose();
  };

  const currentCodeDef = CODES.find((c) => c.code === selectedCode);

  return (
    <Dialog
      title={tx('Emergency broadcast')}
      subtitle={tx('Sends a high-priority audio and visual alarm to every connected staff station.')}
      icon={<Radio className="w-5 h-5 text-rose-600" aria-hidden="true" />}
      onClose={onClose}
      closeLabel={tx('Close')}
      size="2xl"
    >
      <form noValidate onSubmit={handleTransmit} className="flex flex-col gap-5" lang={language === 'fr' ? 'fr' : 'en'}>
        <fieldset className="min-w-0">
          <legend className="text-sm font-medium text-slate-800 mb-2">{tx('Emergency code')}</legend>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
            {CODES.map((cd) => {
              const isSelected = selectedCode === cd.code;
              const IconComp = cd.icon;
              return (
                <button
                  key={cd.code}
                  type="button"
                  aria-pressed={isSelected}
                  onClick={() => setSelectedCode(cd.code)}
                  className={`p-3 min-h-11 rounded-xl border text-left transition-colors cursor-pointer flex items-start gap-2.5 ${
                    isSelected
                      ? `border-transparent ${cd.bgClass} text-white ring-2 ${cd.ringClass}`
                      : 'border-slate-200 bg-white hover:bg-slate-50 text-slate-800'
                  }`}
                >
                  <IconComp className={`w-5 h-5 shrink-0 mt-0.5 ${isSelected ? 'text-white' : cd.textClass}`} aria-hidden="true" />
                  <span className="min-w-0">
                    <span className="block text-sm font-semibold">{tx(cd.label)}</span>
                    <span className={`block text-xs mt-0.5 ${isSelected ? 'text-white/85' : 'text-slate-600'}`}>{tx(cd.subtitle)}</span>
                  </span>
                </button>
              );
            })}
          </div>
        </fieldset>

        <div className="space-y-2">
          <FormField
            label={tx('Location (ward, room or bed)')}
            hint={tx('Where responders must go. Choose a ward below or type the exact place.')}
            error={locationError}
            required
          >
            {(p) => (
              <input
                type="text"
                required
                {...p}
                value={location}
                onChange={(e) => { setLocation(e.target.value); setLocationError(null); }}
                className={`${controlCls} h-10`}
              />
            )}
          </FormField>
          {wardNames.length > 0 ? (
            <div role="group" aria-label={tx('Facility wards')} className="flex flex-wrap gap-1.5">
              {wardNames.map((loc) => (
                <button
                  key={loc}
                  type="button"
                  aria-pressed={location === loc}
                  onClick={() => { setLocation(loc); setLocationError(null); }}
                  className={`min-h-9 px-2.5 rounded-lg border text-xs font-medium transition-colors cursor-pointer ${
                    location === loc ? 'border-slate-900 bg-slate-900 text-white' : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100'
                  }`}
                >
                  {loc}
                </button>
              ))}
            </div>
          ) : (
            <p className="text-xs text-slate-600">{tx('No wards are set up for this facility: type the location.')}</p>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <FormField label={tx('Patient involved (optional)')}>
            {(p) => (
              <select {...p} value={patientId} onChange={(e) => setPatientId(e.target.value)} className={`${controlCls} h-10`}>
                <option value="">{tx('No specific patient')}</option>
                {patients.map((pt) => (
                  <option key={pt.id} value={pt.id}>
                    {pt.fullName} ({pt.clinicNumber}){typeof pt.age === 'number' ? ` · ${tx('Age')} ${pt.age}` : ''}
                  </option>
                ))}
              </select>
            )}
          </FormField>
          <FormField label={tx('Notes for responders (optional)')}>
            {(p) => <input type="text" {...p} value={customNotes} onChange={(e) => setCustomNotes(e.target.value)} className={`${controlCls} h-10`} />}
          </FormField>
        </div>

        {(initiatorName || initiatorRole) && (
          <p className="text-sm text-slate-700" data-testid="emergency-initiator">
            <span className="font-medium">{tx('Sent by')}: </span>
            {[initiatorName, initiatorRole].filter(Boolean).join(' · ')}
          </p>
        )}

        <div role="note" className="p-3 rounded-xl bg-rose-50 border border-rose-200 flex items-start gap-2.5">
          <AlertTriangle className="w-4 h-4 text-rose-700 mt-0.5 shrink-0" aria-hidden="true" />
          <p className="text-sm text-rose-900">{tx('Transmitting alerts every signed-in device. Use it for real emergencies only.')}</p>
        </div>

        <DialogActions>
          <Button tone="plain" onClick={onClose}>{tx('Cancel')}</Button>
          <Button type="submit" tone="danger" disabled={isTransmitting}>
            <Zap className="w-4 h-4" aria-hidden="true" />
            <span>{tx('Broadcast')} {currentCodeDef ? tx(currentCodeDef.label) : ''} {tx('now')}</span>
          </Button>
        </DialogActions>
      </form>
    </Dialog>
  );
};
