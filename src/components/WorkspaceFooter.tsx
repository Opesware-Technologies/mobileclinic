/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Authenticated Workspace Footer — Clean institutional footer bar with
 * site-wide Terms of Service, Privacy Policy, Help Center, and Contact Us links,
 * plus an accessible in-app institutional drawer so clinicians never lose active work.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import { X, Mail, Phone, ShieldCheck, LifeBuoy, FileText } from 'lucide-react';
import type { Language } from '../types/index.ts';
import { BRAND_FOOTER, BRAND_NAME, BRAND_SEAL } from '../brand';

type InfoTopic = 'terms' | 'privacy' | 'help' | 'contact';

interface WorkspaceFooterProps {
  language: Language;
}

export const WorkspaceFooter: React.FC<WorkspaceFooterProps> = ({ language }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [activeTopic, setActiveTopic] = useState<InfoTopic | null>(null);

  const links: Array<{ id: InfoTopic; label: string; href: string }> = [
    { id: 'terms', label: tr('Terms of Service', 'Conditions d’utilisation'), href: '/terms' },
    { id: 'privacy', label: tr('Privacy Policy', 'Politique de confidentialité'), href: '/privacy' },
    { id: 'help', label: tr('Help Center', 'Centre d’aide'), href: '/help' },
    { id: 'contact', label: tr('Contact Us', 'Nous contacter'), href: '/contact' },
  ];

  return (
    <>
      <footer
        role="contentinfo"
        data-testid="workspace-footer"
        className="no-print mt-10 border-t border-[#10345F]/15 bg-white/90 px-4 sm:px-6 lg:px-8 py-4"
      >
        <div className="mx-auto max-w-[1600px] flex flex-col sm:flex-row items-center justify-between gap-3 text-xs">
          <div className="flex items-center gap-2.5 text-[#0B2545]">
            <img
              src={BRAND_SEAL}
              alt=""
              aria-hidden="true"
              referrerPolicy="no-referrer"
              className="w-5 h-5 object-contain shrink-0"
            />
            <span className="font-medium">© 2026 {BRAND_FOOTER}</span>
          </div>

          <nav aria-label={tr('Site-wide institutional links', 'Liens institutionnels')} className="flex flex-wrap items-center justify-center gap-x-4 gap-y-1.5">
            {links.map((item, idx) => (
              <React.Fragment key={item.id}>
                {idx > 0 && <span className="text-slate-300 select-none" aria-hidden="true">·</span>}
                <a
                  href={item.href}
                  data-testid={`workspace-footer-${item.id}`}
                  onClick={(e) => {
                    if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) return;
                    e.preventDefault();
                    setActiveTopic(item.id);
                  }}
                  className="font-medium text-[#10345F] hover:text-[#0B2545] hover:underline whitespace-nowrap transition-colors cursor-pointer"
                >
                  {item.label}
                </a>
              </React.Fragment>
            ))}
          </nav>
        </div>
      </footer>

      {activeTopic && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-slate-950/45 backdrop-blur-[2px]"
          onClick={(e) => {
            if (e.target === e.currentTarget) setActiveTopic(null);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="workspace-info-modal-title"
            className="bg-white rounded-2xl border border-slate-200 max-w-lg w-full shadow-2xl overflow-hidden"
          >
            <div className="bg-[#0B2545] text-white px-6 py-4 flex items-center justify-between gap-4">
              <div className="flex items-center gap-3 min-w-0">
                <div className="w-9 h-9 rounded-full bg-white p-1 shrink-0">
                  <img
                    src={BRAND_SEAL}
                    alt={`${BRAND_NAME} Seal`}
                    referrerPolicy="no-referrer"
                    className="w-full h-full object-contain rounded-full"
                  />
                </div>
                <h2 id="workspace-info-modal-title" className="text-base font-semibold truncate">
                  {activeTopic === 'terms' && tr('Terms of Service', 'Conditions d’utilisation')}
                  {activeTopic === 'privacy' && tr('Privacy Policy', 'Politique de confidentialité')}
                  {activeTopic === 'help' && tr('Help Center', 'Centre d’aide')}
                  {activeTopic === 'contact' && tr('Contact Us', 'Nous contacter')}
                </h2>
              </div>
              <button
                type="button"
                onClick={() => setActiveTopic(null)}
                aria-label={tr('Close dialog', 'Fermer')}
                className="w-8 h-8 rounded-lg text-slate-300 hover:text-white hover:bg-white/10 inline-flex items-center justify-center cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="p-6 space-y-4 text-sm text-slate-700 leading-relaxed">
              {activeTopic === 'terms' && (
                <>
                  <p className="flex items-center gap-2 font-semibold text-[#0B2545]">
                    <FileText className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                    <span>{tr('Institutional Service Charter · MED-TOS-2026.11', 'Charte de service institutionnelle · MED-TOS-2026.11')}</span>
                  </p>
                  <p>
                    {tr(
                      'Access to Medicabria IHIS is restricted to authorized healthcare facility personnel. Your facility retains 100% ownership of clinical records, laboratory reports, imaging studies, and OHADA accounting data at all times.',
                      'L’accès à Medicabria IHIS est réservé au personnel autorisé de l’établissement. Votre établissement conserve l’entière propriété de ses dossiers patients et données comptables OHADA.',
                    )}
                  </p>
                </>
              )}

              {activeTopic === 'privacy' && (
                <>
                  <p className="flex items-center gap-2 font-semibold text-[#0B2545]">
                    <ShieldCheck className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                    <span>{tr('Clinical Data Protection & PHI Governance · MED-PHI-2026.11', 'Protection des données cliniques · MED-PHI-2026.11')}</span>
                  </p>
                  <p>
                    {tr(
                      'All Protected Health Information (PHI) is isolated per facility via PostgreSQL Row-Level Security, encrypted in transit (TLS 1.3) and at rest (AES-256), and logged in tamper-evident clinical audit trails. Opes Health Systems never sells or monetizes patient data.',
                      'Toutes les données de santé sont isolées par établissement (PostgreSQL RLS), chiffrées en transit et au repos, et journalisées de manière immuable.',
                    )}
                  </p>
                </>
              )}

              {activeTopic === 'help' && (
                <>
                  <p className="flex items-center gap-2 font-semibold text-[#0B2545]">
                    <LifeBuoy className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                    <span>{tr('Quick Clinical Workspace Tips', 'Aide rapide de l’espace clinique')}</span>
                  </p>
                  <ul className="space-y-2 list-disc pl-5 text-slate-700">
                    <li>{tr('Press Ctrl+K (or Cmd+K) anywhere to jump to patients, clinical desks, or screens.', 'Appuyez sur Ctrl+K partout pour rechercher un patient ou un écran.')}</li>
                    <li>{tr('Use the Sync Status indicator in the top bar to inspect offline records or force synchronization.', 'Utilisez l’indicateur de synchronisation en haut pour vérifier vos dossiers hors ligne.')}</li>
                    <li>{tr('Administrative controls and audit logs are grouped cleanly under the System menu for authorized roles.', 'Les fonctions d’administration et d’audit sont regroupées dans le menu Système pour les rôles autorisés.')}</li>
                  </ul>
                </>
              )}

              {activeTopic === 'contact' && (
                <>
                  <p>
                    {tr(
                      'Reach our clinical engineering & hospital support desk in Douala and Yaoundé:',
                      'Contactez notre équipe support clinique et ingénierie à Douala et Yaoundé :',
                    )}
                  </p>
                  <div className="space-y-2 rounded-xl border border-slate-200 bg-[#F8FAFC] p-4 text-sm">
                    <p className="flex items-center gap-2 text-[#0B2545] font-medium">
                      <Mail className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                      <span>support@opeshealthsystems.com</span>
                    </p>
                    <p className="flex items-center gap-2 text-[#0B2545] font-medium">
                      <Phone className="w-4 h-4 text-[#008A6E]" aria-hidden="true" />
                      <span className="tabular-nums">+237 6XX 000 000 · 24/7 P1 Clinical Escalation</span>
                    </p>
                  </div>
                </>
              )}
            </div>

            <div className="px-6 py-3.5 border-t border-slate-100 bg-[#F8FAFC] flex justify-end">
              <button
                type="button"
                onClick={() => setActiveTopic(null)}
                className="min-h-9 px-4 rounded-lg bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer"
              >
                {tr('Close', 'Fermer')}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
