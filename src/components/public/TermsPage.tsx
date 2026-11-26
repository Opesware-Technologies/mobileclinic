/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Dedicated Terms & Conditions Page (/terms) — Authoritative, print-ready institutional
 * governance document featuring the official Medicabria seal, horizontal brand lockup, key commitments
 * summary, sticky Table of Contents, and 8 comprehensive clauses.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import { ArrowRight, CheckCircle2, FileText, Printer } from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { Button } from '../ui/index';
import { BRAND_LOGO_HORIZONTAL, BRAND_NAME, BRAND_SEAL } from '../../brand';

interface TermsPageProps {
  language: Language;
  onNavigate?: (route: PublicRoute) => void;
}

export const TermsPage: React.FC<TermsPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [activeId, setActiveId] = useState('scope');

  const sections = [
    {
      id: 'scope',
      enTitle: '1. Platform Scope & 90-Day Trial',
      frTitle: '1. Champ d’application et essai de 90 jours',
      enBody:
        'Medicabria is an Integrated Health Information System (IHIS) and clinical operations platform developed and operated by Opes Health Systems. Every newly registered hospital, clinic, health centre, pharmacy, laboratory, or imaging centre receives a 90-day trial period with access to all modules scoped to its facility edition. Monthly FCFA subscription billing begins only after the 90-day trial concludes and the facility confirms continued production operation.',
      frBody:
        'Medicabria est un Système d’Information Hospitalier Intégré (SIHS) développé et opéré par Opes Health Systems. Tout nouvel établissement bénéficie d’une période d’essai gratuite de 90 jours sur l’ensemble des modules de sa formule. La facturation mensuelle en FCFA ne démarre qu’à l’issue de cette période après confirmation de mise en production.',
    },
    {
      id: 'licensing',
      enTitle: '2. Per-Facility Licensing & Unlimited Staff Accounts',
      frTitle: '2. Licence par établissement et utilisateurs illimités',
      enBody:
        'Managed Cloud SaaS subscriptions are priced per physical healthcare facility in FCFA with unlimited licensed clinicians, nurses, pharmacists, laboratory scientists, cashiers, and administrative staff within that facility. Multi-site hospital networks require one tenant license per distinct physical facility so clinical audit trails, FEFO pharmacy inventory, and OHADA general ledgers remain cleanly isolated.',
      frBody:
        'Les abonnements Cloud SaaS Géré sont facturés par établissement physique en FCFA avec un nombre illimité de médecins, infirmiers, pharmaciens, biologistes et agents administratifs. Les réseaux multi-sites disposent d’un locataire distinct par structure afin de garantir l’isolation des stocks FEFO, journaux d’audit et comptes OHADA.',
    },
    {
      id: 'sla',
      enTitle: '3. Managed Cloud SLA, Backups & Scheduled Maintenance',
      frTitle: '3. SLA Cloud Géré, sauvegardes et maintenance planifiée',
      enBody:
        'For active Managed Cloud SaaS subscribers, Opes Health Systems maintains a 99.95% monthly uptime commitment, automated encrypted daily PostgreSQL backups with point-in-time recovery (PITR), redundant storage, and zero-downtime security patching. Scheduled upgrades requiring brief restarts are announced at least 72 hours in advance and executed during off-peak WAT night windows while offline-resilient clinical sync keeps bedside care running.',
      frBody:
        'Pour les abonnés Cloud SaaS Géré, Opes Health Systems s’engage sur une disponibilité mensuelle de 99,95 %, des sauvegardes PostgreSQL quotidiennes chiffrées avec restauration ponctuelle, un stockage redondant et des correctifs de sécurité sans coupure. Toute maintenance planifiée est annoncée au moins 72 heures à l’avance hors heures de pointe.',
    },
    {
      id: 'clinical',
      enTitle: '4. Clinical Decision Responsibility',
      frTitle: '4. Responsabilité médicale et clinique',
      enBody:
        'Bedside calculators (GCS, SOFA, APACHE II, Mosteller BSA, paediatric weight-based dosing), ESI triage prompts, allergy notices, critical lab alerts, and WHO surgical safety checklists assist qualified clinicians and never replace independent professional medical judgment. Licensed practitioners remain solely responsible for verifying diagnoses, dosages, and treatment orders prior to execution.',
      frBody:
        'Les calculateurs cliniques (GCS, SOFA, APACHE II, surface corporelle, posologie pédiatrique), aides au triage ESI, alertes labo critiques et checklists chirurgicales OMS accompagnent les professionnels sans jamais remplacer le jugement médical indépendant. Tout praticien habilité doit valider ses diagnostics et prescriptions avant exécution.',
    },
    {
      id: 'security',
      enTitle: '5. Facility Account Governance & Acceptable Use',
      frTitle: '5. Gouvernance des comptes et usage autorisé',
      enBody:
        'Subscribing facilities are responsible for provisioning staff roles under least-privilege RBAC, safeguarding Keycloak OIDC and WebAuthn passkey credentials, and revoking departing staff promptly. Attempting to bypass tenant Row-Level Security, tamper with hash-chained audit logs, or extract unauthorized patient records is strictly prohibited and may result in immediate account suspension.',
      frBody:
        'Chaque établissement abonné est responsable de l’attribution des rôles selon le principe du moindre privilège, de la protection des identifiants Keycloak OIDC / WebAuthn et de la révocation rapide des accès du personnel sortant. Toute tentative de contournement de l’isolation RLS ou d’altération du journal d’audit est strictement interdite.',
    },
    {
      id: 'onpremise',
      enTitle: '6. On-Premise Perpetual Licences & Custom Owned Builds',
      frTitle: '6. Licences perpétuelles sur site et plateformes propriétaires',
      enBody:
        'Facilities procuring an On-Premise Perpetual Licence (HPE ProLiant Gen11 hospital server edition) or commissioning a Custom Owned Enterprise Platform (starting at 30,000,000 FCFA) execute a dedicated Master Deployment & Intellectual Property Agreement detailing hardware bills of materials, milestone acceptance criteria, source-code escrow or handover rights, and optional renewable maintenance SLAs.',
      frBody:
        'Les établissements acquérant une Licence Perpétuelle Sur Site (serveur HPE ProLiant Gen11) ou une Plateforme Propriétaire Sur Mesure (à partir de 30 000 000 FCFA) signent un contrat dédié précisant l’inventaire matériel, les jalons de recette, la remise du code source et le contrat de maintenance optionnel.',
    },
    {
      id: 'offboarding',
      enTitle: '7. Data Portability & Tenant Offboarding',
      frTitle: '7. Portabilité des données et sortie de plateforme',
      enBody:
        'Subscribing facilities retain 100% ownership of their clinical and OHADA financial records and may export their complete archive at any time without penalty. Upon formal offboarding, Medicabria generates an encrypted, checksummed PostgreSQL and FHIR R4 export paired with cryptographic audit-chain proofs and observes a 30-day verification window prior to irreversible personal identifier anonymisation.',
      frBody:
        'Les établissements conservent 100 % de la propriété de leurs dossiers cliniques et comptables OHADA et peuvent exporter leur archive complète à tout moment sans pénalité. En cas de sortie, Medicabria génère une archive chiffrée vérifiée (PostgreSQL & FHIR R4) accompagnée des preuves d’audit avant anonymisation définitive après 30 jours.',
    },
    {
      id: 'governing',
      enTitle: '8. Governing Law, Disputes & Amendments',
      frTitle: '8. Droit applicable, litiges et modifications',
      enBody:
        'These Terms & Conditions are governed by applicable OHADA Uniform Acts and CEMAC healthcare and electronic-transaction regulations. Material updates to these Terms are communicated to designated facility administrators in writing at least 30 days before taking effect.',
      frBody:
        'Les présentes Conditions générales sont régies par les Actes Uniformes OHADA applicables ainsi que la réglementation CEMAC en vigueur. Toute modification substantielle est notifiée par écrit aux administrateurs d’établissement au moins 30 jours avant son entrée en vigueur.',
    },
  ];

  return (
    <div data-testid="page-terms" className="w-full">
      {/* Institutional Legal Header */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-10 sm:py-14 space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-4 pb-6 border-b border-slate-200/80">
            <div className="flex items-center gap-3.5">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-12 h-12 object-contain shrink-0"
              />
              <span className="h-8 w-px bg-slate-200 shrink-0" aria-hidden="true" />
              <img
                src={BRAND_LOGO_HORIZONTAL}
                alt={`${BRAND_NAME} IHIS`}
                referrerPolicy="no-referrer"
                className="h-8 w-auto object-contain"
              />
            </div>

            <div className="flex items-center gap-2 no-print">
              {onNavigate && (
                <Button tone="plain" size="sm" onClick={() => onNavigate('privacy')}>
                  {tr('Read Privacy Policy', 'Lire la Politique de confidentialité')}
                  <ArrowRight className="w-3.5 h-3.5" />
                </Button>
              )}
              <Button tone="plain" size="sm" onClick={() => window.print()}>
                <Printer className="w-4 h-4" strokeWidth={1.75} />
                {tr('Print', 'Imprimer')}
              </Button>
            </div>
          </div>

          <div className="max-w-3xl space-y-3">
            <p className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#008A6E]">
              <FileText className="w-3.5 h-3.5" strokeWidth={2} />
              <span>{tr('Legal Governance · Terms of Service', 'Cadre légal · Conditions générales')}</span>
            </p>
            <h1 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900">
              {tr('Terms & Conditions', 'Conditions générales d’utilisation')}
            </h1>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-500">
              <span>{tr('Document ID: MED-TOS-2026.11', 'Réf. document : MED-TOS-2026.11')}</span>
              <span aria-hidden="true">·</span>
              <span>{tr('Effective November 2026', 'En vigueur en novembre 2026')}</span>
              <span aria-hidden="true">·</span>
              <span>{tr('Jurisdiction: OHADA / CEMAC', 'Juridiction : OHADA / CEMAC')}</span>
            </div>
          </div>

          {/* Plain-Language Commitments Summary */}
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-2">
            {[
              tr('90-day full trial at 0 FCFA with zero per-seat charges', 'Essai complet de 90 jours à 0 FCFA sans frais par utilisateur'),
              tr('100% facility ownership of all clinical & OHADA records', 'Propriété à 100 % des dossiers cliniques et comptables OHADA'),
              tr('99.95% Managed Cloud SLA with encrypted daily backups', 'SLA Cloud Géré 99,95 % avec sauvegardes quotidiennes chiffrées'),
            ].map((point) => (
              <div key={point} className="bg-[#F8FAFC] rounded-xl border border-slate-200/90 px-4 py-3 flex items-start gap-2.5 text-xs sm:text-sm text-slate-700">
                <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" />
                <span>{point}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* Main Legal Body & Sticky TOC */}
      <section className="bg-[#F8FAFC]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 lg:py-16 grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          <aside className="lg:col-span-4 lg:sticky lg:top-24 bg-white rounded-2xl border border-slate-200/90 p-5 space-y-3 no-print">
            <h2 className="text-xs font-semibold text-slate-500 px-3">
              {tr('Document Sections', 'Sommaire du document')}
            </h2>
            <ul className="space-y-1 text-sm">
              {sections.map((s) => {
                const active = activeId === s.id;
                return (
                  <li key={s.id}>
                    <a
                      href={`#terms-${s.id}`}
                      onClick={() => setActiveId(s.id)}
                      className={`block px-3 py-2 rounded-lg transition-colors ${
                        active
                          ? 'bg-[#10345F]/8 text-[#10345F] font-semibold'
                          : 'text-slate-700 hover:bg-slate-50 hover:text-[#10345F]'
                      }`}
                    >
                      {fr ? s.frTitle : s.enTitle}
                    </a>
                  </li>
                );
              })}
            </ul>
            {onNavigate && (
              <div className="pt-3 mt-3 border-t border-slate-200/80 px-3 flex flex-col gap-2 text-xs">
                <button
                  type="button"
                  onClick={() => onNavigate('privacy')}
                  className="text-left font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                >
                  {tr('View Privacy & PHI Policy →', 'Voir la Politique de confidentialité →')}
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('contact')}
                  className="text-left font-medium text-slate-600 hover:text-[#10345F] hover:underline cursor-pointer"
                >
                  {tr('Contact Legal & Compliance Desk →', 'Contacter le service juridique →')}
                </button>
              </div>
            )}
          </aside>

          <div className="lg:col-span-8 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-10 divide-y divide-slate-200/70">
            {sections.map((s) => (
              <section key={s.id} id={`terms-${s.id}`} className="scroll-mt-24 py-6 first:pt-0 last:pb-0 space-y-2.5">
                <h2 className="text-lg font-semibold text-[#10345F]">{fr ? s.frTitle : s.enTitle}</h2>
                <p className="text-sm sm:text-base text-slate-700 leading-relaxed">{fr ? s.frBody : s.enBody}</p>
              </section>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
};
