/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Floating WhatsApp contact for the public website. The visitor picks their facility type (and optionally what they need);
 * WhatsApp then opens (app on phones, WhatsApp Web on computers) with a pre-written message to the Medicabria line.
 * Nothing is sent or stored by the site itself: the visitor reviews and sends the message in WhatsApp.
 */
import React, { useEffect, useRef, useState } from 'react';
import { X } from 'lucide-react';

export const WHATSAPP_NUMBER = '237670416238';
export const WHATSAPP_DISPLAY = '+237 670 416 238';

type Lang = 'en' | 'fr';

const FACILITIES: Array<{ id: string; en: string; fr: string }> = [
  { id: 'hospital', en: 'Hospital (district or referral)', fr: 'Hôpital (district ou référence)' },
  { id: 'clinic', en: 'Clinic or polyclinic', fr: 'Clinique ou polyclinique' },
  { id: 'health_centre', en: 'Health centre (CSI / CMA)', fr: 'Centre de santé (CSI / CMA)' },
  { id: 'laboratory', en: 'Laboratory', fr: 'Laboratoire' },
  { id: 'imaging_centre', en: 'Imaging centre', fr: 'Centre d’imagerie' },
  { id: 'pharmacy', en: 'Pharmacy or dispensary', fr: 'Pharmacie ou dépôt' },
  { id: 'network', en: 'Group of facilities / health programme', fr: 'Groupe d’établissements / programme de santé' },
];

const TOPICS: Array<{ id: string; en: string; fr: string }> = [
  { id: 'demo', en: 'A demo of the platform', fr: 'Une démonstration de la plateforme' },
  { id: 'trial', en: 'Starting the 90-day cloud trial', fr: 'Démarrer l’essai cloud de 90 jours' },
  { id: 'pricing', en: 'Pricing (cloud subscription)', fr: 'Les tarifs (abonnement cloud)' },
  { id: 'onprem', en: 'On-premise perpetual licence', fr: 'La licence perpétuelle sur site' },
  { id: 'custom', en: 'Custom build and source code / IP transfer', fr: 'Le développement sur mesure et la cession du code / PI' },
  { id: 'support', en: 'Support for an existing account', fr: 'Le support pour un compte existant' },
];

/** The WhatsApp click-to-chat link with the pre-written message. */
export function whatsAppLink(lang: Lang, facilityId: string, topicId: string, name: string): string {
  const f = FACILITIES.find((x) => x.id === facilityId);
  const t = TOPICS.find((x) => x.id === topicId);
  const who = name.trim();
  const msg = lang === 'fr'
    ? `Bonjour Medicabria,${who ? ` je suis ${who}.` : ''} Je vous contacte pour un établissement de type : ${f ? f.fr : 'non précisé'}.${t ? ` Je souhaite en savoir plus sur : ${t.fr}.` : ''} Merci.`
    : `Hello Medicabria,${who ? ` my name is ${who}.` : ''} I am contacting you about a ${f ? f.en.toLowerCase() : 'healthcare facility'}.${t ? ` I would like to know more about: ${t.en.toLowerCase()}.` : ''} Thank you.`;
  return `https://wa.me/${WHATSAPP_NUMBER}?text=${encodeURIComponent(msg)}`;
}

const WaGlyph: React.FC<{ className?: string }> = ({ className }) => (
  <svg viewBox="0 0 32 32" className={className} aria-hidden="true" fill="currentColor">
    <path d="M16.04 3C8.86 3 3.03 8.82 3.03 16c0 2.3.6 4.55 1.75 6.53L3 29l6.64-1.74A12.94 12.94 0 0 0 16.04 29C23.2 29 29 23.18 29 16S23.2 3 16.04 3Zm0 23.7c-2.02 0-4-.55-5.72-1.58l-.41-.24-3.94 1.03 1.05-3.84-.27-.4A10.68 10.68 0 0 1 5.34 16c0-5.9 4.8-10.7 10.7-10.7 5.89 0 10.67 4.8 10.67 10.7 0 5.9-4.79 10.7-10.67 10.7Zm5.86-8.01c-.32-.16-1.9-.94-2.2-1.04-.29-.11-.5-.16-.72.16-.21.32-.83 1.04-1.01 1.25-.19.21-.37.24-.69.08-.32-.16-1.36-.5-2.59-1.6-.96-.85-1.6-1.9-1.79-2.22-.19-.32-.02-.5.14-.65.15-.15.32-.37.48-.56.16-.19.21-.32.32-.53.1-.21.05-.4-.03-.56-.08-.16-.72-1.73-.98-2.37-.26-.62-.52-.54-.72-.55h-.61c-.21 0-.56.08-.85.4-.29.32-1.12 1.09-1.12 2.66 0 1.57 1.14 3.09 1.3 3.3.16.21 2.25 3.43 5.45 4.81.76.33 1.36.53 1.82.67.77.24 1.46.21 2.01.13.61-.09 1.9-.78 2.16-1.53.27-.75.27-1.39.19-1.53-.08-.13-.29-.21-.61-.37Z" />
  </svg>
);

export const WhatsAppContact: React.FC<{ language: Lang }> = ({ language }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [open, setOpen] = useState(false);
  const [facility, setFacility] = useState('');
  const [topic, setTopic] = useState('');
  const [name, setName] = useState('');
  const panelRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setOpen(false); };
    window.addEventListener('keydown', onKey);
    panelRef.current?.querySelector<HTMLElement>('button[data-facility]')?.focus();
    return () => window.removeEventListener('keydown', onKey);
  }, [open]);

  const send = () => {
    window.open(whatsAppLink(language, facility, topic, name), '_blank', 'noopener,noreferrer');
    setOpen(false);
  };

  return (
    <div className="no-print">
      {open && (
        <div
          ref={panelRef}
          role="dialog"
          aria-modal="false"
          aria-labelledby="wa-title"
          data-testid="whatsapp-panel"
          className="fixed z-50 bottom-24 right-4 sm:right-6 w-[calc(100vw-2rem)] max-w-sm bg-white rounded-2xl shadow-2xl border border-slate-200 overflow-hidden"
        >
          <div className="bg-[#128C4B] text-white px-5 py-4 flex items-start justify-between gap-3">
            <div className="flex items-center gap-3">
              <WaGlyph className="w-8 h-8 shrink-0" />
              <div>
                <p id="wa-title" className="font-semibold text-base leading-tight">{tr('Chat with Medicabria on WhatsApp', 'Discuter avec Medicabria sur WhatsApp')}</p>
                <p className="text-sm text-white/85">{WHATSAPP_DISPLAY}</p>
              </div>
            </div>
            <button type="button" onClick={() => setOpen(false)} aria-label={tr('Close', 'Fermer')} className="p-1.5 rounded-lg hover:bg-white/15 cursor-pointer">
              <X className="w-5 h-5" />
            </button>
          </div>
          <div className="p-5 space-y-4 max-h-[60vh] overflow-y-auto">
            <fieldset>
              <legend className="text-sm font-semibold text-slate-900 mb-2">{tr('1. Your facility type', '1. Type d’établissement')}</legend>
              <div className="grid gap-2">
                {FACILITIES.map((f) => (
                  <button
                    key={f.id}
                    type="button"
                    data-facility={f.id}
                    aria-pressed={facility === f.id}
                    onClick={() => setFacility(f.id)}
                    className={`text-left min-h-11 px-3.5 rounded-xl border text-sm cursor-pointer transition-colors ${facility === f.id ? 'border-[#128C4B] bg-[#128C4B]/10 text-[#0B5E33] font-semibold' : 'border-slate-200 hover:border-[#128C4B]/60 text-slate-800'}`}
                  >
                    {fr ? f.fr : f.en}
                  </button>
                ))}
              </div>
            </fieldset>
            <label className="block">
              <span className="text-sm font-semibold text-slate-900">{tr('2. What would you like? (optional)', '2. Votre besoin (facultatif)')}</span>
              <select value={topic} onChange={(e) => setTopic(e.target.value)} className="mt-2 w-full min-h-11 rounded-xl border border-slate-300 px-3 text-sm bg-white">
                <option value="">{tr('Choose a topic', 'Choisir un sujet')}</option>
                {TOPICS.map((t) => <option key={t.id} value={t.id}>{fr ? t.fr : t.en}</option>)}
              </select>
            </label>
            <label className="block">
              <span className="text-sm font-semibold text-slate-900">{tr('3. Your name', '3. Votre nom')} <span className="text-red-600" aria-hidden="true">*</span></span>
              <input value={name} onChange={(e) => setName(e.target.value.slice(0, 80))} autoComplete="name" required aria-required="true" data-testid="whatsapp-name" className="mt-2 w-full min-h-11 rounded-xl border border-slate-300 px-3 text-sm" />
            </label>
            <button
              type="button"
              onClick={send}
              disabled={!facility || name.trim().length < 2}
              data-testid="whatsapp-send"
              className="w-full min-h-12 rounded-xl bg-[#128C4B] hover:bg-[#0F7A41] disabled:opacity-50 disabled:cursor-not-allowed text-white font-semibold flex items-center justify-center gap-2 cursor-pointer"
            >
              <WaGlyph className="w-5 h-5" />
              {tr('Open WhatsApp', 'Ouvrir WhatsApp')}
            </button>
            <p className="text-xs text-slate-500">{facility && name.trim().length < 2 ? tr('Please enter your name to continue.', 'Veuillez saisir votre nom pour continuer.') : tr('WhatsApp opens with your message ready. You can edit it before sending.', 'WhatsApp s’ouvre avec votre message prêt. Vous pouvez le modifier avant de l’envoyer.')}</p>
          </div>
        </div>
      )}
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-expanded={open}
        aria-label={tr('Contact us on WhatsApp', 'Nous contacter sur WhatsApp')}
        data-testid="whatsapp-button"
        className="fixed z-50 bottom-5 right-4 sm:right-6 h-14 pl-4 pr-5 rounded-full bg-[#128C4B] hover:bg-[#0F7A41] text-white shadow-xl flex items-center gap-2 font-semibold cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#128C4B]"
      >
        <WaGlyph className="w-7 h-7" />
        <span className="hidden sm:inline">WhatsApp</span>
      </button>
    </div>
  );
};
