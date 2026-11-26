/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Help Center (/help) — Searchable institutional documentation,
 * onboarding guides, offline-sync troubleshooting, and support escalation.
 * Developed by Opes Health Systems.
 */
import React, { useMemo, useState } from 'react';
import {
  ArrowRight,
  BookOpen,
  ChevronDown,
  ChevronUp,
  Headphones,
  LifeBuoy,
  Search,
  Server,
  ShieldCheck,
  WifiOff,
  type LucideIcon,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { BRAND_EMBLEM_WHITE, BRAND_NAME, BRAND_SEAL } from '../../brand';

interface HelpCenterPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

type HelpCategoryId = 'all' | 'onboarding' | 'offline' | 'security' | 'billing';

interface HelpArticle {
  id: string;
  category: Exclude<HelpCategoryId, 'all'>;
  titleEn: string;
  titleFr: string;
  summaryEn: string;
  summaryFr: string;
  answerEn: string;
  answerFr: string;
}

const ARTICLES: HelpArticle[] = [
  {
    id: 'trial-activation',
    category: 'onboarding',
    titleEn: 'How does the 90-day managed cloud trial work?',
    titleFr: 'Comment fonctionne l’essai cloud géré de 90 jours ?',
    summaryEn: 'Account provisioning, module activation, and moving to paid billing.',
    summaryFr: 'Création d’espace, activation des modules et passage en abonnement.',
    answerEn:
      'Every newly registered facility receives full access to its care-setting modules for 90 calendar days at 0 FCFA. No payment card is collected during onboarding. Before day 90, our operations team confirms your active facility tier and issues an OHADA-compliant invoice or Mobile Money / bank transfer schedule.',
    answerFr:
      'Chaque établissement inscrit bénéficie de tous les modules de sa catégorie pendant 90 jours à 0 FCFA, sans carte bancaire. Avant le 90e jour, notre équipe confirme votre formule et émet une facture conforme OHADA réglable par virement ou Mobile Money.',
  },
  {
    id: 'role-setup',
    category: 'onboarding',
    titleEn: 'Adding clinicians, nurses, pharmacists, and cashiers',
    titleFr: 'Ajouter des médecins, infirmiers, pharmaciens et caissiers',
    summaryEn: 'Configuring least-privilege access across all 14 hospital roles.',
    summaryFr: 'Configuration des accès par rôle sur les 14 profils hospitaliers.',
    answerEn:
      'Facility Administrators open System → User Memberships & RBAC to invite staff by work email and assign one or more roles. Every menu item, clinical desk, and API endpoint automatically scopes to the assigned role so billing desks cannot alter medical charts and clinical desks cannot modify payroll ledgers.',
    answerFr:
      'Les administrateurs ouvrent Système → Membres et RBAC pour inviter le personnel par e-mail et attribuer un ou plusieurs rôles. Chaque menu et point d’accès s’adapte automatiquement au rôle attribué.',
  },
  {
    id: 'offline-sync',
    category: 'offline',
    titleEn: 'Working during internet outages with offline SQLite continuity',
    titleFr: 'Continuer à travailler sans internet grâce au mode hors ligne',
    summaryEn: 'Automatic local persistence, conflict resolution, and sync queue monitoring.',
    summaryFr: 'Enregistrement local automatique, résolution de conflits et file de synchronisation.',
    answerEn:
      'Clinical notes, triage vitals, prescriptions, and receipts continue saving locally to the encrypted offline SQLite store whenever facility connectivity drops. The header Sync Status indicator switches to Offline while confirming local safety. Once connectivity returns, open Sync Queue or click Sync Now to reconcile queued records cleanly.',
    answerFr:
      'Les notes cliniques, constantes de triage, ordonnances et reçus continuent d’être enregistrés localement en cas de coupure internet. Dès le retour du réseau, la file de synchronisation réconcilie automatiquement les dossiers en attente.',
  },
  {
    id: 'keycloak-sso',
    category: 'security',
    titleEn: 'Setting up Keycloak OIDC Single Sign-On and Biometric Passkeys',
    titleFr: 'Configurer le SSO Keycloak OIDC et la connexion biométrique',
    summaryEn: 'Enterprise identity federation, MFA enforcement, and immutable audit logs.',
    summaryFr: 'Fédération d’identité, MFA et journaux d’audit immuables.',
    answerEn:
      'Managed cloud and on-premise deployments support Keycloak OIDC federation with TOTP multi-factor authentication. Individual clinicians can also enrol device passkeys (Face ID, Touch ID, Windows Hello) from the top bar biometric button. Every sign-in and clinical edit is recorded in the tamper-evident Access Audit Log.',
    answerFr:
      'Les déploiements cloud et sur site prennent en charge Keycloak OIDC avec MFA TOTP. Chaque praticien peut aussi activer la biométrie depuis la barre supérieure. Toutes les connexions sont tracées dans le journal d’audit.',
  },
  {
    id: 'ohada-billing',
    category: 'billing',
    titleEn: 'Configuring facility price lists, insurance tariffs, and OHADA journals',
    titleFr: 'Configurer les tarifs, conventions d’assurance et journaux OHADA',
    summaryEn: 'Service catalogues, split patient/insurer billing, and monthly revenue exports.',
    summaryFr: 'Catalogues d’actes, tiers-payant et exports comptables mensuels.',
    answerEn:
      'Accountants and Facility Admins manage consultation, lab, imaging, and pharmacy tariffs in Prices & Setup. Invoices automatically split insurer coverage from patient co-pays, issue printable thermal/A4 receipts, and post balanced debit/credit entries to your OHADA general ledger.',
    answerFr:
      'Les comptables et administrateurs gèrent les tarifs dans Tarifs et configuration. Les factures répartissent automatiquement la part assurance et le ticket modérateur, puis alimentent vos journaux comptables OHADA.',
  },
  {
    id: 'on-premise-hpe',
    category: 'offline',
    titleEn: 'On-Premise HPE ProLiant Gen11 server maintenance and LAN mobile apps',
    titleFr: 'Maintenance serveur sur site HPE ProLiant Gen11 et applications Wi-Fi',
    summaryEn: 'RAID health checks, encrypted USB/NAS backups, and hospital Wi-Fi tablet pairing.',
    summaryFr: 'Contrôle RAID, sauvegardes chiffrées et connexion des tablettes sur Wi-Fi local.',
    answerEn:
      'For facilities operating an in-house HPE ProLiant DL360 or DL380 Gen11 server, doctors and nurses connect directly over local hospital Wi-Fi with zero internet dependency. Automated nightly snapshots write to dual RAID storage and external encrypted backup targets, monitored through System → VPS & Server Operations.',
    answerFr:
      'Sur serveur sur site HPE ProLiant DL360 ou DL380 Gen11, médecins et infirmiers travaillent directement sur le Wi-Fi interne sans dépendance internet, avec sauvegardes chiffrées automatiques chaque nuit.',
  },
];

export const HelpCenterPage: React.FC<HelpCenterPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<HelpCategoryId>('all');
  const [openId, setOpenId] = useState<string | null>(ARTICLES[0].id);

  const categories: Array<{ id: HelpCategoryId; label: string; icon: LucideIcon }> = [
    { id: 'all', label: tr('All Topics', 'Tous les thèmes'), icon: BookOpen },
    { id: 'onboarding', label: tr('Onboarding & Roles', 'Mise en service et rôles'), icon: LifeBuoy },
    { id: 'offline', label: tr('Offline & On-Premise', 'Hors ligne et sur site'), icon: WifiOff },
    { id: 'security', label: tr('Security & SSO', 'Sécurité et SSO'), icon: ShieldCheck },
    { id: 'billing', label: tr('Billing & OHADA', 'Facturation et OHADA'), icon: Server },
  ];

  const filteredArticles = useMemo(() => {
    const q = query.trim().toLowerCase();
    return ARTICLES.filter((a) => {
      if (category !== 'all' && a.category !== category) return false;
      if (!q) return true;
      const hay = `${a.titleEn} ${a.titleFr} ${a.summaryEn} ${a.summaryFr} ${a.answerEn} ${a.answerFr}`.toLowerCase();
      return hay.includes(q);
    });
  }, [category, query]);

  return (
    <div data-testid="page-help" className="w-full">
      {/* Institutional Navy Header Band */}
      <section className="relative overflow-hidden bg-[#0B2545] text-white">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-24 -bottom-24 w-96 h-96 object-contain opacity-[0.06]"
        />
        <div className="relative z-10 mx-auto max-w-5xl px-4 sm:px-6 lg:px-8 py-14 sm:py-18 space-y-6">
          <div className="flex items-center gap-4">
            <div className="w-14 h-14 rounded-full bg-white p-1.5 shadow-sm shrink-0">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-full h-full object-contain rounded-full"
              />
            </div>
            <div>
              <p className="text-xs font-semibold text-[#5EEAD4]">
                {tr('Clinical Operations & Technical Documentation', 'Documentation clinique et support technique')}
              </p>
              <h1
                className="text-3xl sm:text-4xl font-bold tracking-tight text-white mt-0.5"
                style={{ textWrap: 'balance' }}
              >
                {tr('Medicabria Help Center', 'Centre d’aide Medicabria')}
              </h1>
            </div>
          </div>

          <p className="text-base text-slate-300 max-w-2xl leading-relaxed">
            {tr(
              'Operational guides for hospital administrators, clinicians, laboratory teams, and IT engineers running Medicabria Cloud or On-Premise.',
              'Guides opérationnels pour les administrateurs, médecins, équipes de laboratoire et ingénieurs IT utilisant Medicabria Cloud ou Sur site.',
            )}
          </p>

          {/* Search Input */}
          <div className="max-w-xl relative">
            <Search
              className="w-4 h-4 text-slate-400 absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              aria-label={tr('Search Help Center articles', 'Rechercher dans le Centre d’aide')}
              placeholder={tr(
                'Search offline sync, Keycloak SSO, OHADA billing, HPE servers…',
                'Rechercher synchronisation, SSO Keycloak, facturation OHADA…',
              )}
              className="w-full min-h-12 pl-11 pr-4 rounded-xl bg-white text-slate-900 text-sm placeholder:text-slate-400 border border-white/20 focus:outline-none focus:ring-2 focus:ring-[#5EEAD4]"
            />
          </div>
        </div>
      </section>

      {/* Main Documentation & Accordion Band */}
      <section className="bg-[#F8FAFC] py-12 sm:py-16 border-b border-slate-200/80">
        <div className="mx-auto max-w-5xl px-4 sm:px-6 lg:px-8 space-y-8">
          {/* Category Segmented Controls */}
          <div className="flex flex-wrap gap-2" role="tablist" aria-label={tr('Help categories', 'Catégories d’aide')}>
            {categories.map((cat) => {
              const Icon = cat.icon;
              const active = category === cat.id;
              return (
                <button
                  key={cat.id}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => setCategory(cat.id)}
                  className={`min-h-10 px-4 rounded-xl text-sm font-medium transition-colors cursor-pointer inline-flex items-center gap-2 whitespace-nowrap ${
                    active
                      ? 'bg-[#10345F] text-white'
                      : 'bg-white text-slate-700 border border-slate-200 hover:border-[#10345F]/40 hover:text-[#10345F]'
                  }`}
                >
                  <Icon className="w-4 h-4 shrink-0" aria-hidden="true" />
                  <span>{cat.label}</span>
                </button>
              );
            })}
          </div>

          {/* Articles List */}
          {filteredArticles.length === 0 ? (
            <div className="rounded-2xl border border-slate-200 bg-white p-8 text-center space-y-2">
              <p className="text-base font-semibold text-[#0B2545]">
                {tr('No documentation matched your search.', 'Aucun article ne correspond à votre recherche.')}
              </p>
              <p className="text-sm text-slate-600">
                {tr(
                  'Try a broader keyword or contact our clinical deployment engineers directly.',
                  'Essayez un terme plus large ou contactez directement notre équipe support.',
                )}
              </p>
            </div>
          ) : (
            <div className="divide-y divide-slate-200 rounded-2xl border border-slate-200 bg-white overflow-hidden">
              {filteredArticles.map((article) => {
                const isOpen = openId === article.id;
                return (
                  <article key={article.id}>
                    <button
                      type="button"
                      aria-expanded={isOpen}
                      onClick={() => setOpenId(isOpen ? null : article.id)}
                      className="w-full px-6 py-5 text-left flex items-start justify-between gap-4 hover:bg-slate-50/70 transition-colors cursor-pointer"
                    >
                      <div className="space-y-1 min-w-0">
                        <h2 className="text-base font-semibold text-[#0B2545]">
                          {fr ? article.titleFr : article.titleEn}
                        </h2>
                        <p className="text-sm text-slate-600">
                          {fr ? article.summaryFr : article.summaryEn}
                        </p>
                      </div>
                      <span className="w-8 h-8 rounded-lg bg-[#10345F]/8 text-[#10345F] flex items-center justify-center shrink-0 mt-0.5">
                        {isOpen ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
                      </span>
                    </button>
                    {isOpen && (
                      <div className="px-6 pb-6 pt-1 text-sm text-slate-700 leading-relaxed border-t border-slate-100 bg-[#F8FAFC]/60">
                        {fr ? article.answerFr : article.answerEn}
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
          )}

          {/* Direct Support Escalation Strip */}
          <div className="rounded-2xl border border-slate-200 bg-white p-6 sm:p-8 flex flex-col md:flex-row md:items-center justify-between gap-6">
            <div className="flex items-start gap-4">
              <span className="w-11 h-11 rounded-xl bg-[#10345F]/8 text-[#10345F] flex items-center justify-center shrink-0">
                <Headphones className="w-5 h-5" aria-hidden="true" />
              </span>
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-[#0B2545]">
                  {tr('Need direct engineering or clinical support?', 'Besoin d’une assistance clinique ou technique directe ?')}
                </h2>
                <p className="text-sm text-slate-600">
                  {tr(
                    'Douala & Yaoundé response desk · 24/7 P1 emergency escalation for active hospital deployments.',
                    'Équipe Douala & Yaoundé · Astreinte P1 24h/24 pour les établissements en production.',
                  )}
                </p>
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-3 shrink-0">
              <button
                type="button"
                onClick={() => onNavigate('contact')}
                className="min-h-11 px-5 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold transition-colors cursor-pointer inline-flex items-center gap-2 whitespace-nowrap"
              >
                <span>{tr('Contact Us', 'Nous contacter')}</span>
                <ArrowRight className="w-4 h-4" aria-hidden="true" />
              </button>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
};
