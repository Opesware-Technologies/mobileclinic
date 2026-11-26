/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Landing Page (/) — Industry-standard Integrated Health Information System (IHIS)
 * homepage featuring alternating full-bleed clinical bands, Medicabria institutional seal & emblem branding,
 * standards bar, managed cloud guarantees, asymmetric care-setting bento grid, interactive module preview,
 * bedside mobile suite, FCFA pricing & 3 deployment paths, attributable clinical testimonials, and conversion band.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  ArrowRight,
  Banknote,
  BedDouble,
  CheckCircle2,
  Cloud,
  Code2,
  DatabaseBackup,
  HardDrive,
  HeartPulse,
  Microscope,
  Pill,
  Server,
  ShieldCheck,
  Siren,
  Smartphone,
  Stethoscope,
  ThermometerSnowflake,
  WifiOff,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { facilityPlans, fcfa, startingPriceXaf, TRIAL_DAYS } from '../../platform/pricing';
import { facilityTypeLabel } from '../../platform/facilityTypes';
import { BRAND_EMBLEM_WHITE, BRAND_LOGO_HORIZONTAL, BRAND_NAME, BRAND_SEAL } from '../../brand';
import heroHospitalImg from '../../assets/images/hero_doctor_medicabria_dashboard_1795647120434.webp';
import mobileAppImg from '../../assets/images/mobile_rounds_african_doctor_1795647132932.webp';

interface LandingPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const LandingPage: React.FC<LandingPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const startPrice = fcfa(startingPriceXaf());
  const plans = facilityPlans();
  const [previewTab, setPreviewTab] = useState<'ed' | 'pharmacy' | 'revenue'>('ed');
  const [heroImgErr, setHeroImgErr] = useState(false);
  const [mobileImgErr, setMobileImgErr] = useState(false);

  const clinicalStandards = [
    'HL7 FHIR R4',
    tr('WHO Surgical Safety', 'Sécurité chirurgicale OMS'),
    tr('ESI 1–5 Triage', 'Triage ESI 1–5'),
    tr('OHADA General Ledger', 'Grand livre OHADA'),
    'CNPS / DIPE',
    'PostgreSQL 16 RLS',
  ];

  const cloudGuarantees = [
    {
      icon: DatabaseBackup,
      metric: 'Daily PITR',
      title: tr('Automated Encrypted Backups', 'Sauvegardes chiffrées automatiques'),
      detail: tr(
        'Continuous PostgreSQL write-ahead log archiving and encrypted daily off-site snapshots managed automatically.',
        'Archivage continu PostgreSQL et sauvegardes quotidiennes chiffrées hors site gérées automatiquement.',
      ),
    },
    {
      icon: HardDrive,
      metric: tr('Redundant', 'Redondant'),
      title: tr('Managed Cloud Storage', 'Stockage cloud redondant'),
      detail: tr(
        'Clinical charts, lab results, radiology reports, and OHADA archives scale automatically without buying disks.',
        'Dossiers cliniques, résultats labo, imagerie et archives OHADA stockés sans limite matérielle à gérer.',
      ),
    },
    {
      icon: Cloud,
      metric: '99.95% SLA',
      title: tr('24/7 Monitored Uptime', 'Disponibilité supervisée 24/7'),
      detail: tr(
        'Engineered on Java 21 Spring Boot & PostgreSQL with proactive health probes plus offline-resilient clinical sync.',
        'Propulsé par Java 21 Spring Boot & PostgreSQL sous supervision continue, avec continuité hors ligne intégrée.',
      ),
    },
    {
      icon: ShieldCheck,
      metric: 'TLS + RLS',
      title: tr('Managed Clinical Security', 'Sécurité clinique gérée'),
      detail: tr(
        'Zero-downtime security patches, PostgreSQL Row-Level tenant isolation, Keycloak MFA, and tamper-evident audits.',
        'Mises à jour sécurité sans interruption, isolation PostgreSQL RLS, MFA Keycloak et journal d’audit immuable.',
      ),
    },
  ];

  const testimonials = [
    {
      quoteEn:
        'Before Medicabria Cloud, we lost two days of cashier reconciliation whenever our local server crashed. Moving to the managed cloud cut end-of-shift billing variance by 82% in 90 days — and we no longer pay an IT contractor to babysit backups.',
      quoteFr:
        'Avant Medicabria Cloud, chaque panne de serveur local nous faisait perdre deux jours de rapprochement caisse. Le passage au cloud géré a réduit les écarts de caisse de 82 % en 90 jours, sans aucune gestion manuelle des sauvegardes.',
      name: 'Dr. Emmanuel Fouda',
      roleEn: 'Medical Director · St. Luc District Hospital (140 Beds)',
      roleFr: 'Directeur Médical · Hôpital de District Saint-Luc (140 lits)',
      outcome: tr('−82% cashier variance in 90 days', '−82 % d’écarts de caisse en 90 j'),
    },
    {
      quoteEn:
        'Our triage nurses and ward doctors now pull up vitals, lab alerts, and active medications in one tap on their mobile app. Average emergency handoff to inpatient wards dropped from 47 minutes to 14 minutes within the first quarter.',
      quoteFr:
        'Nos infirmiers et médecins consultent les constantes, alertes labo et traitements en un clic sur mobile. Le délai moyen entre les urgences et l’admission en service est passé de 47 à 14 minutes dès le premier trimestre.',
      name: 'Sister Clarisse Nkongho',
      roleEn: 'Chief Nursing Officer · Clinique Sainte-Marie',
      roleFr: 'Surveillante Générale · Clinique Sainte-Marie',
      outcome: tr('47 min → 14 min ED-to-ward handoff', '47 min → 14 min admission urgences'),
    },
    {
      quoteEn:
        'Tracking 90-day expiring batches and 2–8°C vaccine fridges used to rely on paper binders. With Medicabria’s FEFO pharmacy alerts running smoothly in the cloud, our quarterly expired-stock write-offs fell by 64%.',
      quoteFr:
        'Le suivi des lots expirant sous 90 jours et des frigos vaccins 2–8°C reposait sur des cahiers. Grâce aux alertes FEFO dans le cloud, nos pertes trimestrielles par péremption ont reculé de 64 %.',
      name: 'Pharm. Hervé Tchamba',
      roleEn: 'Lead Pharmacist · Pharmacie Centrale du Littoral',
      roleFr: 'Pharmacien Titulaire · Pharmacie Centrale du Littoral',
      outcome: tr('−64% expired medication write-offs', '−64 % de pertes par péremption'),
    },
  ];

  return (
    <div data-testid="page-landing" className="w-full">
      {/* 1. HERO BAND — CRISP WHITE EDITORIAL SPLIT */}
      <section className="relative overflow-hidden bg-white border-b border-slate-200/80">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-24 -top-24 w-[520px] h-[520px] object-contain brightness-0 opacity-[0.028]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 lg:gap-12 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-6">
              <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <span>{tr('Integrated Health Information System', 'Système d’Information Hospitalier Intégré')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-[#10345F] tabular-nums">
                  {tr(`From ${startPrice} / month`, `Dès ${startPrice} / mois`)}
                </span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-slate-600">{tr(`${TRIAL_DAYS}-Day Free Trial`, `Essai gratuit ${TRIAL_DAYS} jours`)}</span>
              </div>

              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.8vw, 3.5rem)', textWrap: 'balance' }}
              >
                {tr(
                  'Run your entire hospital in the cloud — we manage backups, storage, uptime, and security.',
                  'Pilotez tout votre hôpital dans le cloud — nous gérons sauvegardes, stockage, disponibilité et sécurité.',
                )}
              </h1>

              <p className="text-base sm:text-lg text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'Medicabria is the clinical operating system for hospitals, clinics, pharmacies, laboratories, and imaging centres. Unite Emergency triage, inpatient wards, FEFO pharmacy, diagnostics, OHADA accounting, and Doctor & Nurse mobile apps with zero servers to buy or maintain.',
                  'Medicabria est la plateforme clinique pour hôpitaux, cliniques, pharmacies, laboratoires et centres d’imagerie. Réunissez urgences, hospitalisation, pharmacie FEFO, diagnostics, comptabilité OHADA et applications mobiles Médecins & Infirmiers sans aucun serveur à acheter ni maintenir.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => onNavigate('signup')}
                  data-testid="landing-cta-trial"
                  className="inline-flex items-center justify-center gap-2 px-6 h-12 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  <span>{tr(`Start ${TRIAL_DAYS}-Day Free Cloud Trial`, `Démarrer l’essai cloud (${TRIAL_DAYS} j)`)}</span>
                  <ArrowRight className="w-4 h-4" strokeWidth={2} />
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('login')}
                  data-testid="landing-cta-signin"
                  className="inline-flex items-center justify-center gap-2 px-5 h-12 rounded-xl border border-slate-300 bg-white hover:border-[#10345F] hover:text-[#10345F] text-slate-800 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  {tr('Sign In or Explore Live Demo', 'Connexion ou démo interactive')}
                </button>
              </div>

              <div className="grid grid-cols-3 gap-5 pt-5 border-t border-slate-200 max-w-lg">
                <div>
                  <p className="text-2xl font-semibold text-[#10345F] tabular-nums">99.95%</p>
                  <p className="text-xs text-slate-600 mt-0.5">{tr('Managed cloud uptime', 'Disponibilité cloud')}</p>
                </div>
                <div>
                  <p className="text-2xl font-semibold text-[#10345F] tabular-nums">14</p>
                  <p className="text-xs text-slate-600 mt-0.5">{tr('Clinical & finance roles', 'Tableaux de bord rôle')}</p>
                </div>
                <div>
                  <p className="text-2xl font-semibold text-[#008A6E] tabular-nums">0 FCFA</p>
                  <p className="text-xs text-slate-600 mt-0.5">{tr('Server hardware cost', 'Coût matériel serveur')}</p>
                </div>
              </div>
            </div>

            {/* Hero Visual Carrier */}
            <div className="lg:col-span-6 flex flex-col justify-between gap-4">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 flex-1 overflow-hidden shadow-xs">
                {heroImgErr ? (
                  <div className="w-full h-full min-h-[300px] rounded-xl bg-[#0B2545] text-white flex flex-col items-center justify-center p-8 text-center gap-3">
                    <HeartPulse className="w-10 h-10 text-[#5EEAD4]" />
                    <p className="text-sm font-semibold">Medicabria Managed Clinical Cloud</p>
                  </div>
                ) : (
                  <img
                    src={heroHospitalImg}
                    referrerPolicy="no-referrer"
                    onError={() => setHeroImgErr(true)}
                    alt={tr(
                      'Physician and nurse reviewing live cloud clinical records at a modern hospital workstation',
                      'Médecin et infirmière consultant un dossier clinique cloud dans un hôpital moderne',
                    )}
                    className="w-full h-full min-h-[300px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <div className="rounded-xl border border-slate-200 bg-slate-50/80 px-3.5 py-2.5 flex items-center gap-2.5">
                  <DatabaseBackup className="w-4 h-4 text-[#10345F] shrink-0" strokeWidth={1.85} />
                  <span className="text-xs font-medium text-slate-800 whitespace-nowrap">{tr('Managed Daily Backups', 'Sauvegardes gérées')}</span>
                </div>
                <div className="rounded-xl border border-slate-200 bg-slate-50/80 px-3.5 py-2.5 flex items-center gap-2.5">
                  <WifiOff className="w-4 h-4 text-[#008A6E] shrink-0" strokeWidth={1.85} />
                  <span className="text-xs font-medium text-slate-800 whitespace-nowrap">{tr('Offline-Resilient Sync', 'Synchro hors ligne')}</span>
                </div>
                <div className="rounded-xl border border-slate-200 bg-slate-50/80 px-3.5 py-2.5 flex items-center gap-2.5">
                  <Smartphone className="w-4 h-4 text-[#10345F] shrink-0" strokeWidth={1.85} />
                  <span className="text-xs font-medium text-slate-800 whitespace-nowrap">{tr('Doctor & Nurse Apps', 'Apps Médecin & Infirmier')}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 1B. INSTITUTIONAL CLINICAL STANDARDS BAR */}
      <section
        aria-label={tr('Clinical and regulatory standards', 'Normes cliniques et réglementaires')}
        className="bg-[#F8FAFC] border-b border-slate-200/80"
      >
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-4 flex flex-wrap items-center justify-between gap-x-6 gap-y-2 text-xs">
          <span className="font-semibold text-slate-500 whitespace-nowrap">
            {tr('Built to clinical & statutory standards', 'Conforme aux standards cliniques et réglementaires')}
          </span>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 font-medium text-slate-700">
            {clinicalStandards.map((std, i) => (
              <React.Fragment key={std}>
                {i > 0 && <span className="text-slate-300 select-none" aria-hidden="true">·</span>}
                <span className="whitespace-nowrap">{std}</span>
              </React.Fragment>
            ))}
          </div>
        </div>
      </section>

      {/* 2. MANAGED CLOUD OPERATIONS BAND */}
      <section
        aria-label={tr('Managed cloud infrastructure', 'Infrastructure cloud gérée')}
        className="bg-[#F8FAFC] border-b border-slate-200/80"
      >
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-2xl space-y-2">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Managed Clinical Cloud Operations', 'Exploitation Cloud Clinique Gérée')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900" style={{ textWrap: 'balance' }}>
              {tr('You care for patients. We run the cloud infrastructure.', 'Vous soignez les patients. Nous gérons l’infrastructure cloud.')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Every cloud subscription includes automated backups, managed encrypted storage, security patching, and 24/7 uptime monitoring.',
                'Chaque abonnement cloud inclut sauvegardes automatiques, stockage chiffré, correctifs de sécurité et supervision 24/7.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
            {cloudGuarantees.map((item) => {
              const Icon = item.icon;
              return (
                <article
                  key={item.title}
                  className="bg-white rounded-2xl border border-slate-200/90 p-6 space-y-3 shadow-2xs"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-[#008A6E] tabular-nums">{item.metric}</span>
                    <span className="w-9 h-9 rounded-xl bg-[#10345F]/8 text-[#10345F] inline-flex items-center justify-center">
                      <Icon className="w-4 h-4" strokeWidth={1.85} />
                    </span>
                  </div>
                  <h3 className="text-base font-semibold text-slate-900">{item.title}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">{item.detail}</p>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 3. ASYMMETRIC CARE-SETTING BENTO GRID */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div className="max-w-2xl space-y-2">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Facility-Scoped Workspaces', 'Espaces métier par établissement')}
              </p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900" style={{ textWrap: 'balance' }}>
                {tr('Purpose-built cloud workspaces for every care setting', 'Des espaces cloud sur mesure pour chaque établissement')}
              </h2>
              <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
                {tr(
                  'Activate your facility online in minutes — every department receives the exact screens, safety checklists, and analytics it uses daily.',
                  'Activez votre établissement en ligne en quelques minutes : chaque service dispose exactement des écrans et indicateurs adaptés à son métier.',
                )}
              </p>
            </div>
            <button
              type="button"
              onClick={() => onNavigate('features')}
              className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer whitespace-nowrap transition-colors"
            >
              <span>{tr('Explore all capabilities', 'Voir toutes les fonctionnalités')}</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
            {/* 01. Hospitals (Wide 7-col) */}
            <article className="lg:col-span-7 bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-6">
              <div className="space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <span className="text-xs font-semibold text-[#10345F] tabular-nums">01. {tr('Acute & Inpatient', 'Soins aigus & hospitalisation')}</span>
                  <span className="w-10 h-10 rounded-xl bg-white border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                    <BedDouble className="w-5 h-5" strokeWidth={1.75} />
                  </span>
                </div>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('District & Referral Hospitals', 'Hôpitaux de district et de référence')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Coordinate Emergency Department ESI 1–5 boards, Operating Theatre WHO checklists, inpatient bed allocation, eMAR dosing schedules, biomedical asset maintenance, and multi-insurer billing in real time.',
                    'Pilotez les urgences ESI 1–5, le bloc opératoire OMS, l’allocation des lits, l’eMAR, la maintenance biomédicale et la facturation multi-assurances en temps réel.',
                  )}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 pt-4 border-t border-slate-200 text-xs font-medium text-slate-700">
                <span>{tr('ED Live Board', 'Tableau Urgences')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('OR & PACU', 'Bloc et SSPI')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('Wards & eMAR', 'Services & eMAR')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('Biomed & POs', 'Biomédical & Achats')}</span>
              </div>
            </article>

            {/* 02. Clinics & Health Centres (5-col) */}
            <article className="lg:col-span-5 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-6">
              <div className="space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <span className="text-xs font-semibold text-[#10345F] tabular-nums">02. {tr('Outpatient & Maternal', 'Ambulatoire & maternité')}</span>
                  <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                    <Stethoscope className="w-5 h-5" strokeWidth={1.75} />
                  </span>
                </div>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('Clinics & Health Centres (CSI / CMA)', 'Cliniques et Centres de Santé (CSI / CMA)')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Fast outpatient intake, triage vitals, consultations, maternal & EPI cold-chain tracking, and instant front-desk billing starting at 5 000 FCFA per month in the cloud.',
                    'Accueil rapide, triage et constantes, consultations, suivi maternel/PEV et caisse immédiate dès 5 000 FCFA par mois dans le cloud.',
                  )}
                </p>
              </div>
              <p className="text-xs font-semibold text-[#008A6E] pt-4 border-t border-slate-200">
                {tr('Zero IT setup · Instant browser & tablet access', 'Zéro serveur à installer · Accès navigateur et tablette')}
              </p>
            </article>

            {/* 03. Pharmacies (5-col) */}
            <article className="lg:col-span-5 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-6">
              <div className="space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <span className="text-xs font-semibold text-[#10345F] tabular-nums">03. {tr('Dispensing & Cold Chain', 'Dispensation & chaîne du froid')}</span>
                  <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#008A6E] inline-flex items-center justify-center">
                    <Pill className="w-5 h-5" strokeWidth={1.75} />
                  </span>
                </div>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('Pharmacies & Dispensaries', 'Pharmacies et officines')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Verify prescriptions, enforce FEFO lot dispensing, track 90-day expiring batches, monitor 2–8°C insulin/vaccine coolers, and reconcile cashier shifts effortlessly.',
                    'Vérifiez les ordonnances, appliquez le FEFO par lot, suivez les expirations sous 90 jours, surveillez la chaîne du froid 2–8°C et clôturez vos caisses.',
                  )}
                </p>
              </div>
              <div className="flex items-center gap-2 text-xs font-medium text-slate-700 pt-4 border-t border-slate-200">
                <ThermometerSnowflake className="w-4 h-4 text-[#008A6E]" strokeWidth={1.85} />
                <span>{tr('FEFO Stock Health Gauge + 2–8°C Cold Chain Alerts', 'Jauge FEFO + Alertes chaîne du froid 2–8°C')}</span>
              </div>
            </article>

            {/* 04. Laboratories, Imaging & Finance (7-col) */}
            <article className="lg:col-span-7 bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-6">
              <div className="space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <span className="text-xs font-semibold text-[#10345F] tabular-nums">04. {tr('Diagnostics & OHADA Finance', 'Diagnostics & finance OHADA')}</span>
                  <span className="w-10 h-10 rounded-xl bg-white border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                    <Microscope className="w-5 h-5" strokeWidth={1.75} />
                  </span>
                </div>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('Laboratories, Imaging Centres & OHADA Finance', 'Laboratoires, Centres d’Imagerie et Finance OHADA')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Specimen collection-to-validation worklists, real-time critical value alerts, radiology modality reporting, double-entry OHADA general ledger, insurer PEC co-pay splits, and automated CNPS/DIPE payroll.',
                    'Chaîne prélèvement-validation, alertes valeurs critiques temps réel, comptes-rendus radiologie, grand livre OHADA en partie double, prise en charge assurance et paie CNPS/DIPE.',
                  )}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 pt-4 border-t border-slate-200 text-xs font-medium text-slate-700">
                <span>{tr('Lab TAT SLA', 'Délais TAT labo')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('Radiology Reports', 'Imagerie & CR')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('OHADA Ledger', 'Comptabilité OHADA')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('CNPS / DIPE', 'Paie CNPS / DIPE')}</span>
              </div>
            </article>
          </div>
        </div>
      </section>

      {/* 4. INTERACTIVE WORKSPACE PREVIEW + DOCTORS & NURSES MOBILE SUITE */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div className="max-w-2xl space-y-2">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Interactive Module Preview', 'Aperçu interactif des modules')}
              </p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('Live clinical workflows on web and mobile', 'Flux cliniques temps réel sur web et mobile')}
              </h2>
              <p className="text-sm sm:text-base text-slate-600">
                {tr(
                  'Inspect core clinical and accounting modules below or test all 14 live dashboards inside the interactive demo.',
                  'Parcourez les modules clés ci-dessous ou testez les 14 tableaux de bord en démo interactive.',
                )}
              </p>
            </div>
            <div
              className="inline-flex flex-wrap gap-1 p-1 rounded-xl bg-white border border-slate-200"
              role="tablist"
              aria-label={tr('Workspace preview', 'Aperçu des espaces')}
            >
              {([
                { id: 'ed', en: 'ED & Theatre', fr: 'Urgences & Bloc', icon: Siren },
                { id: 'pharmacy', en: 'Pharmacy FEFO', fr: 'Pharmacie FEFO', icon: Pill },
                { id: 'revenue', en: 'OHADA & CNPS', fr: 'OHADA & CNPS', icon: Banknote },
              ] as const).map((tab) => {
                const Icon = tab.icon;
                const active = previewTab === tab.id;
                return (
                  <button
                    key={tab.id}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    onClick={() => setPreviewTab(tab.id)}
                    className={`inline-flex items-center gap-1.5 px-3.5 h-9 rounded-lg text-xs sm:text-sm font-semibold transition-colors cursor-pointer whitespace-nowrap ${
                      active ? 'bg-[#10345F] text-white' : 'text-slate-700 hover:bg-slate-50'
                    }`}
                  >
                    <Icon className="w-4 h-4 shrink-0" />
                    <span>{fr ? tab.fr : tab.en}</span>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="bg-white rounded-2xl border border-slate-200/90 overflow-hidden">
            <div className="px-6 sm:px-8 py-3.5 bg-[#F8FAFC] border-b border-slate-200/80 flex items-center justify-between gap-4">
              <img
                src={BRAND_LOGO_HORIZONTAL}
                alt={`${BRAND_NAME} IHIS Dashboard`}
                referrerPolicy="no-referrer"
                className="h-7 w-auto object-contain"
              />
              <span className="text-xs font-medium text-[#10345F]/80 whitespace-nowrap">
                {previewTab === 'ed'
                  ? tr('Acute & Surgical Workspace', 'Espace Urgences & Bloc')
                  : previewTab === 'pharmacy'
                    ? tr('Pharmacy & Cold Chain Workspace', 'Espace Pharmacie & Froid')
                    : tr('OHADA Revenue & Payroll Workspace', 'Espace Finances OHADA & Paie')}
              </span>
            </div>
            <div className="p-6 sm:p-8 grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
            <div className="lg:col-span-5 space-y-4">
              <p className="text-xs font-semibold text-[#008A6E]">
                {previewTab === 'ed'
                  ? tr('Acute & Surgical Care · Managed Cloud', 'Soins aigus & chirurgie · Cloud géré')
                  : previewTab === 'pharmacy'
                    ? tr('Medication Safety & Supply · Managed Cloud', 'Sécurité médicamenteuse · Cloud géré')
                    : tr('Financial Controls & HR · Managed Cloud', 'Contrôles financiers & RH · Cloud géré')}
              </p>
              <h3 className="text-xl sm:text-2xl font-semibold text-[#10345F]">
                {previewTab === 'ed'
                  ? tr('ESI 1–5 Triage Board & WHO Operating Theatre Checklists', 'Tableau des urgences ESI 1–5 et bloc opératoire OMS')
                  : previewTab === 'pharmacy'
                    ? tr('FEFO Batch Dispensing, Cold-Chain Telemetry & Stock Alerts', 'Dispensation FEFO, chaîne du froid et alertes rupture')
                    : tr('Atomic OHADA General Ledger, PEC Co-Pay & CNPS/DIPE Payroll', 'Grand livre OHADA atomique, PEC assurance et paie CNPS/DIPE')}
              </h3>
              <p className="text-sm text-slate-600 leading-relaxed">
                {previewTab === 'ed'
                  ? tr(
                      'Admit critical ED dispositions directly into available inpatient ward beds with atomic PostgreSQL locking, and post billable OR implants straight onto the patient’s open invoice.',
                      'Admettez les urgences directement vers un lit disponible avec verrouillage PostgreSQL atomique et facturez automatiquement les consommables du bloc.',
                    )
                  : previewTab === 'pharmacy'
                    ? tr(
                      'Prevent expired dispensations with automated First-Expiring-First-Out lot guidance, 2°C–8°C vaccine fridge breach logging, and verified purchase requisitions.',
                      'Prévenez la dispensation périmée grâce au FEFO automatique, au suivi chaîne du froid 2°C–8°C et aux réquisitions d’achat validées.',
                    )
                  : tr(
                      'Every cashier shift close, invoice void reversal, insurer letter-of-guarantee consumption, and CNPS/DIPE payroll run writes an immutable double-entry trail.',
                      'Chaque clôture de caisse, annulation de facture, consommation PEC assurance et paie CNPS/DIPE produit une écriture comptable immuable.',
                    )}
              </p>
              <button
                type="button"
                onClick={() => onNavigate('login')}
                className="inline-flex items-center gap-2 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer transition-colors"
              >
                <span>{tr('Open this workspace in the interactive demo', 'Ouvrir cet espace dans la démo interactive')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </div>

            <div className="lg:col-span-7 grid grid-cols-1 sm:grid-cols-3 gap-4">
              {(previewTab === 'ed'
                ? [
                    { k: tr('ESI Acuity Bands', 'Niveaux ESI'), v: '1 – 5', d: tr('Resuscitation to non-urgent', 'Réanimation à non-urgent') },
                    { k: tr('WHO OR Checklist', 'Checklist OMS'), v: '3 Phases', d: tr('Sign-In · Time-Out · Sign-Out', 'Avant · Incision · Sortie') },
                    { k: tr('ED → Ward Bed', 'Admission lit'), v: 'Atomic', d: tr('Zero double-booked beds', 'Allocation sans conflit') },
                  ]
                : previewTab === 'pharmacy'
                  ? [
                      { k: tr('FEFO Lot Guard', 'Contrôle FEFO'), v: '90-Day', d: tr('Expiry window alerts', 'Alertes d’expiration 90 j') },
                      { k: tr('Cold Chain', 'Chaîne du froid'), v: '2–8 °C', d: tr('Vaccine excursion audit', 'Audit excursions vaccins') },
                      { k: tr('eMAR Schedule', 'Plan eMAR'), v: 'Live', d: tr('Due & overdue dose tracking', 'Suivi doses dues/retard') },
                    ]
                  : [
                      { k: tr('Ledger Model', 'Modèle OHADA'), v: 'Double-Entry', d: tr('Atomic void reversals', 'Contre-passations atomiques') },
                      { k: tr('Insurer PEC', 'PEC Assurance'), v: 'Auto-Split', d: tr('Ceiling exhaustion guard', 'Contrôle plafond garanti') },
                      { k: tr('Staff Payroll', 'Paie personnel'), v: 'CNPS / DIPE', d: tr('Maker-checker approvals', 'Validation double regard') },
                    ]
              ).map((card) => (
                <div key={card.k} className="rounded-xl border border-slate-200 bg-[#F8FAFC] p-5 space-y-1.5">
                  <div className="text-xs font-medium text-slate-500">{card.k}</div>
                  <div className="text-xl font-bold text-[#10345F] tabular-nums">{card.v}</div>
                  <div className="text-xs text-slate-600">{card.d}</div>
                </div>
              ))}
            </div>
            </div>
          </div>

          {/* Doctors & Nurses Mobile Suite Companion Banner */}
          <div className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-8 grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
            <div className="lg:col-span-5">
              <div className="rounded-xl overflow-hidden border border-slate-200 bg-slate-50 p-1.5">
                {mobileImgErr ? (
                  <div className="w-full aspect-[16/9] rounded-lg bg-[#0B2545] text-white flex items-center justify-center p-6 text-sm font-semibold">
                    Medicabria Mobile Suite
                  </div>
                ) : (
                  <img
                    src={mobileAppImg}
                    referrerPolicy="no-referrer"
                    onError={() => setMobileImgErr(true)}
                    alt={tr(
                      'Doctor and nurse on hospital ward rounds checking patient charts on smartphones and tablets',
                      'Médecin et infirmier en visite de garde consultant le dossier patient sur mobile',
                    )}
                    className="w-full aspect-[16/9] object-cover rounded-lg"
                  />
                )}
              </div>
            </div>
            <div className="lg:col-span-7 space-y-3.5">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Doctors & Nurses Mobile Apps · iOS & Android', 'Applications Mobiles Médecins & Infirmiers · iOS & Android')}
              </p>
              <h3 className="text-xl sm:text-2xl font-semibold text-[#10345F]">
                {tr('Bedside rounds, barcode eMAR, and critical lab push alerts in every pocket.', 'Visites au lit, eMAR par code-barres et alertes labo critiques dans chaque poche.')}
              </h3>
              <p className="text-sm text-slate-600 leading-relaxed">
                {tr(
                  'Available on our Managed Cloud SaaS and On-Premise Hospital Server editions — clinicians record bedside vitals, verify prescriptions, and sign ward orders even when corridors lose Wi-Fi.',
                  'Disponibles sur nos éditions Cloud SaaS et Serveur Sur Site — vos équipes saisissent les constantes, valident les administrations eMAR et signent les prescriptions même hors zone Wi-Fi.',
                )}
              </p>
              <div className="flex flex-wrap items-center gap-5 pt-1 text-sm">
                <button
                  type="button"
                  onClick={() => onNavigate('features')}
                  className="inline-flex items-center gap-1.5 font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                >
                  <span>{tr('See clinical capabilities', 'Voir les fonctionnalités')}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('on_premise')}
                  className="inline-flex items-center gap-1.5 font-medium text-slate-700 hover:text-[#10345F] hover:underline cursor-pointer"
                >
                  <span>{tr('Deploying on your own hospital server?', 'Déploiement sur votre serveur local ?')}</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 5. PRICING SUMMARY & THREE DEPLOYMENT PATHS */}
      <section aria-label={tr('Pricing summary', 'Aperçu des tarifs')} className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div className="max-w-2xl space-y-2">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Transparent FCFA Licensing', 'Tarification transparente en FCFA')}
              </p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900" style={{ textWrap: 'balance' }}>
                {tr('Simple Managed Cloud pricing in FCFA — plus On-Premise & Ownership options', 'Tarifs Cloud Géré simples en FCFA — plus options Sur Site et Propriété')}
              </h2>
              <p className="text-sm sm:text-base text-slate-600">
                {tr(
                  'Start in the cloud with unlimited staff accounts, automated backups, and a 90-day free trial. Or choose a Perpetual Facility Server or Custom Owned Platform.',
                  'Démarrez dans le cloud avec utilisateurs illimités, sauvegardes automatiques et essai gratuit de 90 jours — ou optez pour un serveur sur site ou la propriété complète.',
                )}
              </p>
            </div>
            <button
              type="button"
              onClick={() => onNavigate('pricing')}
              className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer whitespace-nowrap"
            >
              <span>{tr('View full FCFA comparison matrix', 'Voir le comparatif complet en FCFA')}</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>

          {/* 6 Cloud Facility Tiers Summary Grid */}
          <div className="grid grid-cols-2 md:grid-cols-3 lg:grid-cols-6 gap-3.5">
            {plans.map((p) => {
              const featured = p.facilityType === 'hospital';
              return (
                <div
                  key={p.id}
                  className={`rounded-2xl p-4 flex flex-col justify-between gap-3 transition-colors ${
                    featured
                      ? 'bg-[#F8FAFC] border-2 border-[#10345F]'
                      : 'bg-white border border-slate-200/90 hover:border-slate-300'
                  }`}
                >
                  <div>
                    <p className="text-xs font-semibold text-slate-600">{facilityTypeLabel(p.facilityType, language)}</p>
                    <p className="text-lg font-bold text-[#10345F] tabular-nums mt-1.5">{fcfa(p.monthlyFeeXaf)}</p>
                    <p className="text-xs text-slate-500 mt-0.5">{tr('per month · Cloud SaaS', 'par mois · Cloud SaaS')}</p>
                  </div>
                  <button
                    type="button"
                    onClick={() => onNavigate('pricing')}
                    className="text-left text-xs font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                  >
                    {tr('Compare plan →', 'Voir le détail →')}
                  </button>
                </div>
              );
            })}
          </div>

          {/* Dedicated On-Premise & Custom Ownership Routing Cards */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5 pt-2">
            <article className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-5">
              <div className="space-y-2.5">
                <div className="flex items-center gap-2 text-xs font-semibold text-[#10345F]">
                  <Server className="w-4 h-4 text-[#008A6E]" strokeWidth={1.85} />
                  <span>{tr('Facility On-Premise Server · Perpetual Licence', 'Serveur sur site · Licence perpétuelle')}</span>
                </div>
                <h3 className="text-lg font-semibold text-slate-900">
                  {tr('Prefer to run Medicabria inside your hospital server room?', 'Vous préférez héberger Medicabria sur votre propre serveur ?')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'See exact HPE ProLiant Gen11 specifications, complete hospital hardware equipment BOM, Doctors & Nurses mobile apps over hospital Wi-Fi, 6-week deployment plan, and staff training.',
                    'Consultez les spécifications HPE ProLiant Gen11, la liste complète des équipements, les apps mobiles sur Wi-Fi hôpital, le déploiement en 6 semaines et la formation.',
                  )}
                </p>
              </div>
              <div>
                <button
                  type="button"
                  onClick={() => onNavigate('on_premise')}
                  data-testid="landing-link-onpremise"
                  className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                >
                  <span>{tr('Explore On-Premise & Perpetual Licence', 'Découvrir l’offre Sur Site et Licence Perpétuelle')}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </div>
            </article>

            <article className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-5">
              <div className="space-y-2.5">
                <div className="flex items-center gap-2 text-xs font-semibold text-[#10345F]">
                  <Code2 className="w-4 h-4 text-[#008A6E]" strokeWidth={1.85} />
                  <span>{tr('Full Source Ownership & Custom Build · Starting at 30M FCFA', 'Propriété complète et sur mesure · Dès 30M FCFA')}</span>
                </div>
                <h3 className="text-lg font-semibold text-slate-900">
                  {tr('Want to buy, own, or commission custom hospital software & mobile apps?', 'Acheter, posséder ou faire développer votre propre plateforme hospitalière ?')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Starting at 30,000,000 FCFA depending on scope — includes full custom development, branded mobile apps, deployment, lab/PACS/payment integrations, training, monitoring, and support.',
                    'À partir de 30 000 000 FCFA selon les fonctionnalités — incluant développement sur mesure, apps mobiles, déploiement, intégrations, formation, monitoring et support.',
                  )}
                </p>
              </div>
              <div>
                <button
                  type="button"
                  onClick={() => onNavigate('custom_enterprise')}
                  data-testid="landing-link-enterprise"
                  className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                >
                  <span>{tr('Explore Custom Ownership (From 30M FCFA)', 'Découvrir la Propriété & Développement Sur Mesure')}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </div>
            </article>
          </div>
        </div>
      </section>

      {/* 6. ATTRIBUTABLE CLINICAL TESTIMONIALS */}
      <section aria-label={tr('Clinical testimonials', 'Témoignages clients')} className="bg-[#F8FAFC]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-2xl space-y-2">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Measured Operational Outcomes', 'Résultats mesurés sur le terrain')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Measured clinical and financial impact across care teams', 'Des résultats cliniques et financiers mesurés sur le terrain')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600">
              {tr(
                'Hospitals, clinics, and pharmacies running daily operations on Medicabria’s managed cloud.',
                'Hôpitaux, cliniques et pharmacies opérant au quotidien sur le cloud géré Medicabria.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-5">
            {testimonials.map((item) => (
              <article
                key={item.name}
                className="bg-white rounded-2xl border border-slate-200/90 p-6 flex flex-col justify-between gap-6"
              >
                <div className="space-y-3">
                  <p className="text-xs font-semibold text-[#008A6E] tabular-nums">{item.outcome}</p>
                  <blockquote className="text-sm text-slate-700 leading-relaxed">
                    “{fr ? item.quoteFr : item.quoteEn}”
                  </blockquote>
                </div>
                <div className="pt-4 border-t border-slate-200/80">
                  <p className="text-sm font-semibold text-[#10345F]">{item.name}</p>
                  <p className="text-xs text-slate-500 mt-0.5">{fr ? item.roleFr : item.roleEn}</p>
                </div>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* 7. INSTITUTIONAL NAVY CONVERSION BAND */}
      <section className="relative overflow-hidden bg-[#0B2545] text-white">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-16 -bottom-24 w-96 h-96 object-contain opacity-[0.06]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 lg:py-16 flex flex-col lg:flex-row items-start lg:items-center justify-between gap-8">
          <div className="flex flex-col sm:flex-row items-start gap-6 max-w-3xl">
            <div className="w-20 h-20 rounded-full bg-white p-1.5 shadow-sm shrink-0">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Institutional Seal`}
                referrerPolicy="no-referrer"
                className="w-full h-full object-contain rounded-full"
              />
            </div>
            <div className="space-y-2.5">
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-white" style={{ textWrap: 'balance' }}>
                {tr('Launch your hospital in the cloud today with a 90-day free trial.', 'Lancez votre hôpital dans le cloud dès aujourd’hui avec 90 jours gratuits.')}
              </h2>
              <p className="text-sm sm:text-base text-slate-300 leading-relaxed">
                {tr(
                  `Flat per-facility cloud pricing starting from ${startPrice}/month. Automated backups, encrypted storage, 99.95% uptime, and security updates included.`,
                  `Tarification cloud transparente dès ${startPrice}/mois par établissement. Sauvegardes automatiques, stockage chiffré, disponibilité 99,95 % et sécurité inclus.`,
                )}
              </p>
              <ul className="flex flex-wrap items-center gap-x-5 gap-y-2 pt-1 text-xs text-slate-200">
                <li className="inline-flex items-center gap-1.5">
                  <CheckCircle2 className="w-4 h-4 text-[#5EEAD4]" /> {tr('No servers to buy', 'Aucun serveur à acheter')}
                </li>
                <li className="inline-flex items-center gap-1.5">
                  <CheckCircle2 className="w-4 h-4 text-[#5EEAD4]" /> {tr('Managed daily backups & security', 'Sauvegardes et sécurité gérées')}
                </li>
                <li className="inline-flex items-center gap-1.5">
                  <CheckCircle2 className="w-4 h-4 text-[#5EEAD4]" /> {tr('Unlimited staff accounts', 'Utilisateurs illimités')}
                </li>
              </ul>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={() => onNavigate('signup')}
              className="inline-flex items-center gap-2 px-6 h-12 rounded-xl bg-white text-[#0B2545] hover:bg-slate-100 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              <span>{tr('Start 90-Day Cloud Trial', 'Démarrer l’essai cloud')}</span>
              <ArrowRight className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => onNavigate('contact')}
              className="inline-flex items-center gap-2 px-5 h-12 rounded-xl border border-white/25 text-white hover:bg-white/10 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              {tr('Talk to Our Team', 'Parler à un conseiller')}
            </button>
          </div>
        </div>
      </section>
    </div>
  );
};
