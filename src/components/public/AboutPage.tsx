/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public About Page (/about) — Dedicated company mission, regional healthcare engineering story,
 * Managed Clinical Cloud philosophy, clinical governance, official Medicabria seal & emblem branding,
 * and three flexible deployment paths.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  ArrowRight,
  Building2,
  CheckCircle2,
  Cloud,
  Code2,
  DatabaseBackup,
  HeartPulse,
  Server,
  ShieldCheck,
  WifiOff,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { BRAND_EMBLEM_WHITE, BRAND_NAME, BRAND_SEAL } from '../../brand';
import aboutTeamImg from '../../assets/images/about_african_medical_leadership_1795647129067.webp';

interface AboutPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const AboutPage: React.FC<AboutPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [heroImgErr, setHeroImgErr] = useState(false);

  const pillars = [
    {
      icon: Cloud,
      enTitle: 'Managed Cloud Reliability',
      frTitle: 'Fiabilité Cloud Gérée',
      enBody:
        'We operate the Java 21 Spring Boot & PostgreSQL 16 cloud infrastructure end-to-end — automated daily backups, redundant encrypted storage, 99.95% monitored uptime, and zero-downtime upgrades.',
      frBody:
        'Nous opérons l’infrastructure cloud Java 21 Spring Boot & PostgreSQL 16 de bout en bout : sauvegardes quotidiennes automatiques, stockage chiffré redondant, disponibilité 99,95 % et mises à jour sans coupure.',
    },
    {
      icon: HeartPulse,
      enTitle: 'Patient Safety Built In',
      frTitle: 'Sécurité patient intégrée',
      enBody:
        'WHO surgical checklists, automated ESI 1–5 triage, allergy warnings, FEFO expiry protection, and 2–8°C cold-chain excursion alerts embedded directly into bedside workflows.',
      frBody:
        'Checklist chirurgicale OMS, triage ESI 1–5, alertes allergies, protection FEFO et surveillance chaîne du froid 2–8°C intégrés au quotidien.',
    },
    {
      icon: ShieldCheck,
      enTitle: 'Regional Clinical Compliance',
      frTitle: 'Conformité clinique et OHADA',
      enBody:
        'Native OHADA double-entry accounting, CNPS/DIPE statutory payroll, insurer PEC ceilings, and first-class English and French bilingual screens designed for African healthcare.',
      frBody:
        'Comptabilité OHADA native en partie double, paie statutaire CNPS/DIPE, plafonds PEC assurance et interface bilingue français/anglais.',
    },
    {
      icon: WifiOff,
      enTitle: 'Offline-Resilient Continuity',
      frTitle: 'Continuité hors ligne',
      enBody:
        'Clinicians keep registering patients, recording vitals, and dispensing medicines even when regional links drop, synchronizing cleanly to our cloud once connectivity returns.',
      frBody:
        'Les équipes continuent d’accueillir, prescrire et dispenser même lors des coupures réseau, avec synchronisation fiable vers le cloud dès le retour.',
    },
  ];

  const clinicalStandards = [
    tr('WHO Surgical Safety Checklist & Aldrete PACU scoring', 'Checklist sécurité chirurgicale OMS et score d’Aldrete'),
    tr('HL7 FHIR R4 & SMART on FHIR interoperability gateway', 'Passerelle d’interopérabilité HL7 FHIR R4 & SMART on FHIR'),
    tr('Emergency Severity Index (ESI 1–5) & NEWS2 early warning', 'Triage ESI 1–5 et score d’alerte précoce NEWS2'),
    tr('OHADA general ledger, insurer PEC caps & CNPS/DIPE payroll', 'Grand livre OHADA, plafonds PEC assurance et paie CNPS/DIPE'),
  ];

  const cloudSecurity = [
    tr('Automated encrypted daily PostgreSQL backups & point-in-time recovery (PITR)', 'Sauvegardes PostgreSQL chiffrées automatiques et restauration ponctuelle'),
    tr('Strict PostgreSQL 16 Row-Level Security (RLS) isolating every hospital tenant', 'Isolation stricte par établissement via PostgreSQL 16 Row-Level Security (RLS)'),
    tr('Keycloak OIDC SSO, WebAuthn biometrics & Step-Up MFA for PHI exports', 'Keycloak OIDC, biométrie WebAuthn et MFA renforcée sur les exports PHI'),
    tr('Hash-chained cryptographic audit ledger with 24/7 Prometheus & uptime alerting', 'Journal d’audit cryptographique chaîné avec supervision 24/7'),
  ];

  return (
    <div data-testid="page-about" className="w-full">
      {/* 1. EDITORIAL HERO BAND */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20 space-y-12">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-5">
              <div className="flex items-center gap-3">
                <img
                  src={BRAND_SEAL}
                  alt={`${BRAND_NAME} Official Institutional Seal`}
                  referrerPolicy="no-referrer"
                  className="w-11 h-11 object-contain shrink-0"
                />
                <p className="text-xs font-semibold text-[#008A6E]">
                  Opes Health Systems · {tr('About Medicabria IHIS', 'À propos de Medicabria SIHS')}
                </p>
              </div>

              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr(
                  'Managed cloud healthcare software engineered so hospitals focus on patients, not servers.',
                  'Un logiciel hospitalier cloud géré conçu pour que les équipes se concentrent sur les patients, pas sur les serveurs.',
                )}
              </h1>

              <p className="text-base text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'Opes Health Systems builds and operates Medicabria — a unified clinical cloud platform where we manage automated backups, encrypted storage, 99.95% uptime, and security hardening for hospitals, clinics, pharmacies, laboratories, and imaging centres. For institutions requiring local hardware or source ownership, we also deliver turnkey On-Premise HPE Gen11 deployments and Custom Enterprise platforms.',
                  'Opes Health Systems conçoit et opère Medicabria — une plateforme clinique cloud unifiée dont nous gérons les sauvegardes, le stockage chiffré, la disponibilité 99,95 % et la sécurité pour les hôpitaux, cliniques, pharmacies, laboratoires et centres d’imagerie. Pour les structures souhaitant héberger sur site ou acquérir leur propre plateforme, nous livrons également des déploiements HPE Gen11 et des solutions sur mesure.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => onNavigate('signup')}
                  className="inline-flex items-center gap-2 px-6 h-11 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  <span>{tr('Start 90-Day Cloud Trial', 'Démarrer l’essai cloud 90 jours')}</span>
                  <ArrowRight className="w-4 h-4" strokeWidth={2} />
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('contact')}
                  className="inline-flex items-center gap-2 px-5 h-11 rounded-xl border border-slate-300 bg-white hover:border-[#10345F] hover:text-[#10345F] text-slate-800 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  {tr('Contact Our Team', 'Contacter notre équipe')}
                </button>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 h-full overflow-hidden">
                {heroImgErr ? (
                  <div className="w-full h-full min-h-[280px] rounded-xl bg-[#0B2545] text-white flex items-center justify-center p-8 text-sm font-semibold">
                    Opes Health Systems Clinical Engineering
                  </div>
                ) : (
                  <img
                    src={aboutTeamImg}
                    referrerPolicy="no-referrer"
                    onError={() => setHeroImgErr(true)}
                    alt={tr(
                      'Medical leadership and engineering team reviewing cloud hospital workflow blueprints',
                      'Équipe médicale et ingénierie examinant l’architecture clinique hospitalière',
                    )}
                    className="w-full h-full min-h-[280px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>

          {/* 4 Institutional Metrics Strip */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {[
              {
                value: '99.95%',
                label: tr('Managed cloud uptime SLA', 'Disponibilité cloud supervisée'),
                detail: tr('Automated daily backups, encrypted storage & 24/7 monitoring', 'Sauvegardes automatiques, stockage chiffré et supervision 24/7'),
              },
              {
                value: '6',
                label: tr('Scoped facility editions', 'Éditions par type de structure'),
                detail: tr('Hospital · Clinic · CSI · Pharmacy · Lab · Imaging', 'Hôpital · Clinique · CSI · Pharmacie · Labo · Imagerie'),
              },
              {
                value: '14',
                label: tr('Role-specific dashboards', 'Tableaux de bord métier'),
                detail: tr('Bedside, diagnostic, finance & governance', 'Clinique, diagnostic, finance et gouvernance'),
              },
              {
                value: '3',
                label: tr('Flexible ownership paths', 'Modèles de déploiement'),
                detail: tr('Managed Cloud SaaS · On-Premise Perpetual · Custom Build', 'Cloud SaaS · Sur site perpétuel · Propriété sur mesure'),
              },
            ].map((stat) => (
              <div key={stat.label} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-5 space-y-1.5">
                <p className="text-3xl font-semibold tracking-tight text-[#10345F] tabular-nums">{stat.value}</p>
                <p className="text-sm font-semibold text-slate-900">{stat.label}</p>
                <p className="text-xs text-slate-600 leading-relaxed">{stat.detail}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* 2. MISSION & WHY WE BUILT MEDICABRIA */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
          <div className="lg:col-span-5 space-y-3">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Our Clinical Mission', 'Notre mission clinique')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900" style={{ textWrap: 'balance' }}>
              {tr('Built for the realities of modern African hospital operations.', 'Conçu pour les réalités opérationnelles des hôpitaux africains.')}
            </h2>
          </div>
          <div className="lg:col-span-7 space-y-4 text-sm sm:text-base text-slate-600 leading-relaxed">
            <p>
              {tr(
                'Most imported hospital software assumes fibre broadband never drops, charges prohibitive per-seat USD licensing, and ignores OHADA accounting, CNPS/DIPE payroll, and regional insurer PEC ceilings. Meanwhile, paper registers and disconnected spreadsheets cause lost prescriptions, expiring pharmacy stock, and delayed emergency handoffs.',
                'La plupart des logiciels hospitaliers importés supposent une connexion fibre infaillible, facturent des licences coûteuses par utilisateur et ignorent la comptabilité OHADA, la paie CNPS/DIPE et les plafonds PEC. À l’inverse, les registres papier entraînent pertes de dossiers, péremptions et délais aux urgences.',
              )}
            </p>
            <p>
              {tr(
                'Opes Health Systems engineered Medicabria from the ground up with emergency physicians, chief pharmacists, laboratory scientists, and hospital finance controllers in Douala and Yaoundé — uniting clinical safety, offline resilience, transparent FCFA licensing, and institutional data sovereignty in one platform.',
                'Opes Health Systems a conçu Medicabria avec des urgentistes, pharmaciens chefs, biologistes et directeurs financiers à Douala et Yaoundé — réunissant sécurité clinique, continuité hors ligne, tarification claire en FCFA et souveraineté des données.',
              )}
            </p>
          </div>
        </div>
      </section>

      {/* 3. FOUR ENGINEERING PRINCIPLES */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-2xl space-y-2">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Engineering Discipline', 'Discipline d’ingénierie')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Four engineering principles behind our clinical cloud', 'Quatre principes d’ingénierie au cœur de notre cloud clinique')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600">
              {tr(
                'Designed alongside emergency physicians, chief pharmacists, lab directors, and hospital finance controllers.',
                'Conçu aux côtés de médecins urgentistes, pharmaciens chefs, biologistes et contrôleurs de gestion hospitaliers.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
            {pillars.map((p) => {
              const Icon = p.icon;
              return (
                <article key={p.enTitle} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 space-y-3">
                  <span className="w-10 h-10 rounded-xl bg-white border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                    <Icon className="w-5 h-5" strokeWidth={1.75} />
                  </span>
                  <h3 className="text-base font-semibold text-slate-900">{fr ? p.frTitle : p.enTitle}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">{fr ? p.frBody : p.enBody}</p>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 4. THREE DEPLOYMENT CHOICES & GOVERNANCE */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-12">
          <div className="space-y-6">
            <div className="max-w-2xl space-y-1.5">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Deployment Flexibility', 'Flexibilité de déploiement')}
              </p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('One clinical core, three deployment choices', 'Un seul cœur clinique, trois modes d’acquisition')}
              </h2>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
              <article className="bg-white rounded-2xl border border-slate-200/90 p-6 flex flex-col justify-between gap-5">
                <div className="space-y-2.5">
                  <Cloud className="w-5 h-5 text-[#10345F]" />
                  <h3 className="text-base font-semibold text-[#10345F]">{tr('Managed Cloud SaaS', 'Cloud SaaS Géré')}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">
                    {tr(
                      'From 5 000 FCFA/month. We handle backups, storage, uptime, and security updates with a 90-day free trial.',
                      'Dès 5 000 FCFA/mois. Nous gérons sauvegardes, stockage, disponibilité et sécurité avec 90 jours gratuits.',
                    )}
                  </p>
                </div>
                <button type="button" onClick={() => onNavigate('pricing')} className="text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline self-start cursor-pointer">
                  {tr('View Cloud Pricing →', 'Voir les tarifs Cloud →')}
                </button>
              </article>

              <article className="bg-white rounded-2xl border border-slate-200/90 p-6 flex flex-col justify-between gap-5">
                <div className="space-y-2.5">
                  <Server className="w-5 h-5 text-[#10345F]" />
                  <h3 className="text-base font-semibold text-[#10345F]">{tr('On-Premise Perpetual Licence', 'Licence Perpétuelle Sur Site')}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">
                    {tr(
                      'Run inside your own facility on HPE ProLiant Gen11 servers with full equipment BOM, Doctor/Nurse mobile apps, and 6-week deployment.',
                      'Exploitation locale sur serveur HPE ProLiant Gen11 avec liste d’équipements, apps mobiles, déploiement en 6 semaines et formation.',
                    )}
                  </p>
                </div>
                <button type="button" onClick={() => onNavigate('on_premise')} className="text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline self-start cursor-pointer">
                  {tr('Explore On-Premise Specs →', 'Voir l’offre Sur Site →')}
                </button>
              </article>

              <article className="bg-white rounded-2xl border border-slate-200/90 p-6 flex flex-col justify-between gap-5">
                <div className="space-y-2.5">
                  <Code2 className="w-5 h-5 text-[#008A6E]" />
                  <h3 className="text-base font-semibold text-[#10345F]">{tr('Custom Owned Platform (30M+ FCFA)', 'Plateforme Propriétaire (30M+ FCFA)')}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">
                    {tr(
                      'Buy, own, and maintain the complete platform or commission custom hospital software & mobile apps — development to 24/7 support included.',
                      'Achetez, possédez ou faites développer votre plateforme hospitalière et vos apps mobiles — du code au support 24/7.',
                    )}
                  </p>
                </div>
                <button type="button" onClick={() => onNavigate('custom_enterprise')} className="text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline self-start cursor-pointer">
                  {tr('Explore Custom Ownership →', 'Voir l’offre Sur Mesure →')}
                </button>
              </article>
            </div>
          </div>

          {/* Clinical Governance & Managed Cloud Security */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <article className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 space-y-4">
              <div className="flex items-center gap-3">
                <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center shrink-0">
                  <Building2 className="w-5 h-5" strokeWidth={1.75} />
                </span>
                <div>
                  <h3 className="text-lg font-semibold text-slate-900">
                    {tr('Clinical & Statutory Standards', 'Normes cliniques et réglementaires')}
                  </h3>
                  <p className="text-xs text-slate-500">
                    {tr('Built for Central & West African care networks', 'Pensé pour les réseaux de soins africains')}
                  </p>
                </div>
              </div>
              <ul className="space-y-2.5 text-sm text-slate-700">
                {clinicalStandards.map((item) => (
                  <li key={item} className="flex items-start gap-2.5">
                    <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                    <span>{item}</span>
                  </li>
                ))}
              </ul>
            </article>

            <article className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 space-y-4">
              <div className="flex items-center gap-3">
                <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center shrink-0">
                  <DatabaseBackup className="w-5 h-5" strokeWidth={1.75} />
                </span>
                <div>
                  <h3 className="text-lg font-semibold text-slate-900">
                    {tr('Managed Cloud Security & Backups', 'Sécurité Cloud Gérée et Sauvegardes')}
                  </h3>
                  <p className="text-xs text-slate-500">
                    {tr('Java 21 Spring Boot + PostgreSQL 16 managed operations', 'Exploitation gérée Java 21 Spring Boot + PostgreSQL 16')}
                  </p>
                </div>
              </div>
              <ul className="space-y-2.5 text-sm text-slate-700">
                {cloudSecurity.map((item) => (
                  <li key={item} className="flex items-start gap-2.5">
                    <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                    <span>{item}</span>
                  </li>
                ))}
              </ul>
            </article>
          </div>
        </div>
      </section>

      {/* 5. INSTITUTIONAL SEAL CONVERSION BAND */}
      <section className="relative overflow-hidden bg-[#0B2545] text-white">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-12 -bottom-20 w-80 h-80 object-contain opacity-[0.06]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 flex flex-col lg:flex-row lg:items-center justify-between gap-6">
          <div className="flex items-start gap-5 max-w-2xl">
            <div className="w-16 h-16 rounded-full bg-white p-1.5 shrink-0 hidden sm:block">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-full h-full object-contain rounded-full"
              />
            </div>
            <div className="space-y-2">
              <p className="text-xs font-semibold text-[#5EEAD4]">Opes Health Systems</p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-white">
                {tr('Ready to modernize your hospital or healthcare network?', 'Prêt à moderniser votre hôpital ou votre réseau de soins ?')}
              </h2>
              <p className="text-sm text-slate-300 leading-relaxed">
                {tr(
                  'Launch immediately in our Managed Clinical Cloud with a 90-day free trial, or speak with our architects about On-Premise Perpetual or Custom Owned deployments.',
                  'Démarrez immédiatement sur notre Cloud Clinique Géré avec 90 jours gratuits, ou échangez avec nos architectes pour un déploiement sur site ou sur mesure.',
                )}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={() => onNavigate('contact')}
              className="inline-flex items-center gap-2 px-5 h-11 rounded-xl border border-white/25 text-white hover:bg-white/10 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              {tr('Go to Contact Page', 'Nous contacter')}
            </button>
            <button
              type="button"
              onClick={() => onNavigate('signup')}
              className="inline-flex items-center gap-2 px-6 h-11 rounded-xl bg-white text-[#0B2545] hover:bg-slate-100 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              <span>{tr('Start 90-Day Cloud Trial', 'Démarrer l’essai 90 jours')}</span>
              <ArrowRight className="w-4 h-4" strokeWidth={2} />
            </button>
          </div>
        </div>
      </section>
    </div>
  );
};
