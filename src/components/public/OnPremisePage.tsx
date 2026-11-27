/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria On-Premise Perpetual Licence Page (/on-premise) — Complete hospital server deployment blueprint:
 * HPE ProLiant Gen11 server specifications, balanced hospital facility equipment BOM, Doctors & Nurses mobile apps
 * (iOS & Android over hospital Wi-Fi), perpetual licence terms, 6-week deployment schedule, clinical + IT training,
 * and Spring Boot + PostgreSQL proposal intake form.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  ArrowRight,
  BatteryCharging,
  CalendarClock,
  CheckCircle2,
  Cpu,
  GraduationCap,
  HardDrive,
  Laptop,
  Network,
  Printer,
  Send,
  Server,
  ShieldCheck,
  Smartphone,
  Stethoscope,
  Wifi,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { FormField, controlCls, Button } from '../ui/index';
import { submitContactInquiry } from '../../platform/signup';
import { BRAND_EMBLEM_WHITE, BRAND_NAME, BRAND_SEAL } from '../../brand';
import serverRoomImg from '../../assets/images/onpremise_african_server_room_1795647132573.webp';
import mobileAppImg from '../../assets/images/mobile_rounds_african_doctor_1795647132932.webp';

interface OnPremisePageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const OnPremisePage: React.FC<OnPremisePageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const [serverImgErr, setServerImgErr] = useState(false);
  const [mobileImgErr, setMobileImgErr] = useState(false);

  // Proposal form state (persists to Spring Boot PostgreSQL /api/v1/public/contact-inquiries)
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [organization, setOrganization] = useState('');
  const [bedCount, setBedCount] = useState('80');
  const [hardwareStatus, setHardwareStatus] = useState('need_supply');
  const [includeMobileApps, setIncludeMobileApps] = useState(true);
  const [notes, setNotes] = useState('');
  const [honeypot, setHoneypot] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [submittedRef, setSubmittedRef] = useState<string | null>(null);

  const serverTiers = [
    {
      tier: tr('Tier 1 · Clinics & Polyclinics (15 – 60 Beds)', 'Niveau 1 · Cliniques et Polycliniques (15 – 60 lits)'),
      model: 'HPE ProLiant DL360 Gen11 (1U Rack)',
      specs: [
        { k: tr('Processor', 'Processeur'), v: '1× Intel Xeon Silver 4510 (12-Core, 2.4 GHz, 5th Gen)' },
        { k: tr('Memory (RAM)', 'Mémoire (RAM)'), v: '64 GB DDR5-4800 ECC Registered SmartMemory (2× 32 GB)' },
        { k: tr('Primary Storage', 'Stockage principal'), v: '4× 1.92 TB Enterprise NVMe/SAS SSD in Hardware RAID 10 (3.84 TB usable)' },
        { k: tr('Power & Management', 'Alimentation & gestion'), v: 'Dual 800W Hot-Plug Redundant PSU · HPE iLO 6 Standard · 4-port 1GbE + 2× 10GbE' },
        { k: tr('Software Stack', 'Pile logicielle'), v: 'Ubuntu Server 24.04 LTS · Java 21 Spring Boot · PostgreSQL 16 · Keycloak OIDC · Nginx TLS' },
        { k: tr('Warranty', 'Garantie'), v: tr('3-Year HPE Foundation Care Next-Business-Day', 'Garantie HPE 3 ans J+1 sur site') },
      ],
    },
    {
      tier: tr('Tier 2 · District & Referral Hospitals (60 – 300+ Beds)', 'Niveau 2 · Hôpitaux de District et Référence (60 – 300+ lits)'),
      model: 'HPE ProLiant DL380 Gen11 (2U Rack) + Optional HA Standby',
      specs: [
        { k: tr('Processor', 'Processeur'), v: '2× Intel Xeon Silver 4514Y or Gold 5515+ (32 Cores total, 5th Gen)' },
        { k: tr('Memory (RAM)', 'Mémoire (RAM)'), v: '128 GB – 256 GB DDR5-5600 ECC Registered SmartMemory' },
        { k: tr('Primary Storage', 'Stockage principal'), v: '6× 3.84 TB Enterprise NVMe SSD in RAID 10 + 1× Dedicated Hot Spare (11.5 TB usable)' },
        { k: tr('Power & Management', 'Alimentation & gestion'), v: 'Dual 1000W Titanium Hot-Plug PSU · HPE iLO 6 Advanced · Dual 10GbE SFP+ LACP bonding' },
        { k: tr('High Availability', 'Haute disponibilité'), v: 'Streaming PostgreSQL 16 synchronous standby replica (RPO = 0, RTO < 90 seconds)' },
        { k: tr('Warranty', 'Garantie'), v: tr('3-Year HPE Tech Care 24×7 4-Hour Response', 'Garantie HPE Tech Care 3 ans 24×7 (4h)') },
      ],
    },
  ];

  const facilityEquipment = [
    {
      icon: Server,
      title: tr('01. Server Rack, Cooling & Physical Security', '01. Baie serveur, climatisation et sécurité physique'),
      items: [
        tr('18U – 24U lockable ventilated steel server cabinet with dual roof fans & 24-port Cat6A patch panel', 'Baie serveur verrouillable 18U–24U ventilée avec panneau de brassage 24 ports Cat6A'),
        tr('Dedicated split-inverter air conditioning unit keeping server room at 18°C – 22°C with temperature alert sensor', 'Climatisation dédiée maintenant la salle serveur entre 18°C et 22°C avec sonde d’alerte'),
        tr('Biometric or keypad server room access lock restricting physical hardware entry to authorized IT staff', 'Contrôle d’accès physique sécurisé limitant l’entrée salle serveur au personnel IT autorisé'),
      ],
    },
    {
      icon: BatteryCharging,
      title: tr('02. Power Continuity (UPS & Generator Transfer)', '02. Continuité électrique (Onduleur UPS et groupe électrogène)'),
      items: [
        tr('Online Double-Conversion Rackmount UPS (3 kVA for Tier 1 · 6 kVA with Extended Battery Module for Tier 2)', 'Onduleur On-Line Double Conversion rackable (3 kVA Niveau 1 · 6 kVA avec pack batterie Niveau 2)'),
        tr('Automatic Transfer Switch (ATS) linking hospital solar inverter or diesel generator with zero voltage dip', 'Inverseur automatique (ATS) relié au groupe électrogène ou solaire sans micro-coupure'),
        tr('Automated NUT/UPS safe-shutdown daemon protecting PostgreSQL WAL integrity during prolonged outages', 'Arrêt propre automatisé protégeant l’intégrité PostgreSQL en cas de coupure prolongée'),
      ],
    },
    {
      icon: HardDrive,
      title: tr('03. Off-Box 3-2-1 Backup & Disaster Recovery Kit', '03. Équipement de sauvegarde 3-2-1 et reprise d’activité'),
      items: [
        tr('4-Bay Enterprise NAS (Synology RackStation / QNAP) with 4× 8 TB NAS HDDs in RAID 5 for hourly encrypted pgBackRest snapshots', 'NAS rackable 4 baies (4× 8 To RAID 5) recevant les sauvegardes chiffrées pgBackRest chaque heure'),
        tr('3× Rotating ruggedized 4 TB AES-256 encrypted external drives for weekly off-site medical director vault storage', '3× disques externes chiffrés AES-256 de 4 To en rotation hebdomadaire hors site'),
        tr('Optional encrypted off-site night mirror over fibre/Starlink to Opes Health encrypted DR vault', 'Réplication nocturne chiffrée optionnelle vers coffre-fort distant Opes Health'),
      ],
    },
    {
      icon: Wifi,
      title: tr('04. Hospital LAN, VLANs & Ward Wi-Fi 6/6E', '04. Réseau LAN hospitalier, VLANs et Wi-Fi 6/6E en services'),
      items: [
        tr('Managed 24/48-port Gigabit PoE+ Layer-2/3 Switches (Aruba Instant On / Ubiquiti UniFi Pro) with dedicated Clinical, Mobile & Admin VLANs', 'Switchs manageables 24/48 ports PoE+ avec VLANs isolés Clinique, Mobile et Administration'),
        tr('Ceiling-mounted Enterprise Wi-Fi 6 Access Points covering ED, Wards, OR corridors, Pharmacy & Lab for seamless Doctor/Nurse mobile roaming', 'Bornes Wi-Fi 6 professionnelles couvrant Urgences, Hospitalisation, Bloc, Pharmacie et Labo'),
        tr('Next-Gen Hardware Firewall / VPN appliance (FortiGate / pfSense Netgate) with Cat6A structured cabling to every nursing station', 'Pare-feu matériel VPN dédié et câblage structuré Cat6A vers chaque poste de soins'),
      ],
    },
    {
      icon: Printer,
      title: tr('05. Clinical Workstations & Department Peripherals', '05. Postes de travail et périphériques cliniques'),
      items: [
        tr('Front-desk, Cashier, Pharmacy, Lab & Consultation PCs (Intel Core i5 / 16 GB RAM / SSD / 24″ IPS monitor) + 800VA desktop UPS per station', 'PC Accueil, Caisse, Pharmacie, Labo et Consultation (Core i5 / 16 Go / SSD / écran 24″) avec mini-UPS'),
        tr('80mm Thermal POS Receipt Printers (Cashier & Pharmacy) · Direct-Thermal Barcode Printers (Lab specimen labels & Patient wristbands)', 'Imprimantes thermiques reçus 80mm (Caisse/Pharmacie) et imprimantes codes-barres (tubes labo & bracelets)'),
        tr('2D USB/Bluetooth Barcode Scanners (Pharmacy FEFO lot verification & Nurse eMAR bedside scanning) + Rugged Clinical Tablets (10″–11″)', 'Scanners codes-barres 2D (FEFO & eMAR) et tablettes cliniques durcies (10″–11″) pour tournées de garde'),
      ],
    },
  ];

  const deploymentWeeks = [
    {
      week: tr('Week 1', 'Semaine 1'),
      title: tr('Site Audit, Network Blueprint & Hardware Readiness', 'Audit de site, plan réseau et réception matériel'),
      detail: tr(
        'Physical inspection of server room cooling, UPS/generator power, ward Wi-Fi coverage heatmap, and verification of HPE ProLiant Gen11 + NAS hardware.',
        'Inspection salle serveur (climatisation, UPS, groupe), cartographie Wi-Fi des services et validation du serveur HPE ProLiant Gen11 et NAS.',
      ),
    },
    {
      week: tr('Week 2', 'Semaine 2'),
      title: tr('Rack Installation, Spring Boot + PostgreSQL Provisioning & Backups', 'Installation en baie, déploiement Spring Boot + PostgreSQL et sauvegardes'),
      detail: tr(
        'Rack-mount HPE Gen11, configure RAID 10, harden Ubuntu LTS, deploy Java 21 Spring Boot, PostgreSQL 16 RLS, Keycloak SSO, local TLS certificates, and test 3-2-1 backup restoration.',
        'Montage en baie HPE Gen11, RAID 10, installation Java 21 Spring Boot, PostgreSQL 16 RLS, Keycloak SSO, certificats TLS locaux et tests de restauration.',
      ),
    },
    {
      week: tr('Week 3', 'Semaine 3'),
      title: tr('Clinical Configuration, OHADA Tariffs & Legacy Data Import', 'Paramétrage clinique, tarifs OHADA et reprise de données'),
      detail: tr(
        'Load hospital wards & beds, pharmacy drug formulary & FEFO opening stock, lab test reference ranges, insurer PEC tariffs, OHADA chart of accounts, and migrate historical patient directories.',
        'Chargement des lits/services, livret thérapeutique FEFO, grilles labo, conventions assurance PEC, plan comptable OHADA et reprise des dossiers patients.',
      ),
    },
    {
      week: tr('Week 4', 'Semaine 4'),
      title: tr('Role-Based Staff Training & Mobile App Provisioning', 'Formation par métier et déploiement des apps mobiles'),
      detail: tr(
        'Hands-on departmental workshops for doctors, nurses, pharmacists, lab techs, radiographers, cashiers, accountants, HR, and enrollment of Doctor & Nurse mobile devices on hospital Wi-Fi.',
        'Ateliers pratiques par service (médecins, infirmiers, pharmaciens, labo, radiologie, caisse, compta, RH) et enrôlement des mobiles Médecins & Infirmiers.',
      ),
    },
    {
      week: tr('Week 5', 'Semaine 5'),
      title: tr('Controlled Parallel Run & Hospital IT Failover Drills', 'Marche à blanc parallèle et exercices IT'),
      detail: tr(
        'Full dress rehearsal across ED triage, inpatient admissions, lab/pharmacy orders, and cashier shift closing; local IT team executes live backup restore and UPS failover drills.',
        'Répétition complète Urgences → Hospitalisation → Pharmacie/Labo → Caisse ; exercices de restauration PostgreSQL et bascule UPS avec l’équipe IT.',
      ),
    },
    {
      week: tr('Week 6', 'Semaine 6'),
      title: tr('Full Go-Live, Floor Support & Perpetual Licence Handover', 'Mise en production, support terrain et transfert officiel'),
      detail: tr(
        'Opes Health engineers remain on the hospital floor across day and night shifts during launch week, followed by formal perpetual licence certificate and operational runbook handover.',
        'Présence terrain de nos ingénieurs jour et nuit la semaine de lancement, suivie de la remise du certificat de licence perpétuelle et du manuel d’exploitation.',
      ),
    },
  ];

  const trainingTracks = [
    {
      audience: tr('Physicians & Specialists (2 Days)', 'Médecins et spécialistes (2 jours)'),
      topics: tr(
        'Consultation SOAP charting, Patient Health Summary quick-view, digital lab/imaging orders, WHO surgical checklists, and Doctor Mobile App ward-round workflow.',
        'Consultations SOAP, fiche synthèse patient, prescriptions labo/imagerie, checklist OMS et utilisation de l’app mobile Médecin en visite.',
      ),
    },
    {
      audience: tr('Nurses & Midwives (2 Days)', 'Infirmiers et sages-femmes (2 jours)'),
      topics: tr(
        'ESI 1–5 emergency triage, bedside vitals capture, barcode eMAR medication administration, NEWS2 alerts, shift handovers, and Nurse Mobile App offline sync.',
        'Triage ESI 1–5, prise des constantes au lit, administration eMAR par code-barres, alertes NEWS2, transmissions et app mobile Infirmier.',
      ),
    },
    {
      audience: tr('Pharmacy, Lab & Radiology (2 Days)', 'Pharmacie, laboratoire et imagerie (2 jours)'),
      topics: tr(
        'FEFO lot verification, 2–8°C cold-chain logging, specimen collection-to-validation worklist, critical lab alert escalation, and modality reporting.',
        'Contrôle FEFO par lot, chaîne du froid 2–8°C, chaîne prélèvement-validation labo, alertes critiques et comptes-rendus radiologie.',
      ),
    },
    {
      audience: tr('Cashiers, OHADA Accountants & HR (2 Days)', 'Caissiers, comptables OHADA et RH (2 jours)'),
      topics: tr(
        'Shift opening/closing reconciliation, insurer PEC co-pay splits, atomic OHADA general ledger entries, revenue analytics, and CNPS/DIPE payroll approvals.',
        'Clôture de caisse, part assurance PEC, écritures OHADA automatiques, analyse des revenus et validation paie CNPS/DIPE.',
      ),
    },
    {
      audience: tr('Local Hospital IT Administrators (3 Days)', 'Administrateurs IT de l’hôpital (3 jours)'),
      topics: tr(
        'HPE ProLiant Gen11 iLO 6 health monitoring, PostgreSQL 16 backup verification & point-in-time restore drills, Keycloak user/MFA governance, VLAN & Wi-Fi diagnostics.',
        'Supervision HPE iLO 6, tests de restauration PostgreSQL 16, gestion des comptes/MFA Keycloak, diagnostic réseau VLAN/Wi-Fi.',
      ),
    },
  ];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const trimmedEmail = email.trim();
    if (!fullName.trim() || !organization.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError(
        tr(
          'Please enter your name, hospital/facility name, and a valid work email address.',
          'Veuillez saisir votre nom, le nom de votre hôpital et un e-mail professionnel valide.',
        ),
      );
      return;
    }

    setSubmitting(true);
    const parsedBeds = Number.parseInt(bedCount, 10);
    const hwLabel =
      hardwareStatus === 'need_supply'
        ? 'Need HPE ProLiant Gen11 & facility hardware supply'
        : hardwareStatus === 'have_server'
          ? 'Hospital already owns server hardware'
          : 'Need site audit before hardware procurement';

    const resp = await submitContactInquiry({
      language,
      fullName: fullName.trim(),
      email: trimmedEmail,
      organization: organization.trim(),
      facilityType: 'hospital',
      inquiryType: 'on_premise_perpetual',
      estimatedBudgetXaf: 'Perpetual Licence + On-Premise Rollout',
      bedCapacity: Number.isFinite(parsedBeds) ? parsedBeds : undefined,
      siteCount: 1,
      mobileAppRequired: includeMobileApps,
      message: `[On-Premise Perpetual Licence] Hardware: ${hwLabel} · Beds: ${bedCount || 'N/A'} · Doctor/Nurse Mobile Apps: ${includeMobileApps ? 'Yes' : 'No'}. ${notes.trim() || 'Requested perpetual licence & HPE ProLiant Gen11 deployment blueprint.'}`,
      websiteHoneypot: honeypot,
    });
    setSubmitting(false);

    if (resp.ok) {
      setSubmittedRef(resp.referenceCode);
    } else {
      setError(resp.error);
    }
  };

  return (
    <div data-testid="page-on-premise" className="w-full">
      {/* 1. HERO BAND */}
      <section className="relative overflow-hidden bg-white border-b border-slate-200/80">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-24 -top-24 w-[480px] h-[480px] object-contain brightness-0 opacity-[0.025]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20 space-y-12">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-5">
              <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <span>{tr('Facility On-Premise Deployment', 'Déploiement serveur sur site')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-[#10345F]">{tr('Perpetual Licence', 'Licence perpétuelle')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-slate-600">Java 21 Spring Boot & PostgreSQL 16</span>
              </div>

              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr(
                  'Run Medicabria inside your hospital server room with a Perpetual Licence.',
                  'Exploitez Medicabria sur votre propre serveur hospitalier en licence perpétuelle.',
                )}
              </h1>

              <p className="text-base text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'Prefer complete physical data residency inside your hospital walls with zero monthly SaaS rent? We supply the full deployment architecture: HPE ProLiant Gen11 server specifications, hospital LAN & UPS equipment bill of materials, Doctors & Nurses mobile apps, 6-week turnkey installation, and full staff + IT training.',
                  'Vous souhaitez héberger toutes vos données dans votre propre salle serveur sans loyer SaaS mensuel ? Nous fournissons l’architecture complète : spécifications HPE ProLiant Gen11, liste exhaustive des équipements, applications mobiles Médecins & Infirmiers, déploiement clé en main en 6 semaines et formation complète.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-3 pt-1">
                <a
                  href="#on-premise-quote"
                  className="inline-flex items-center gap-2 px-6 h-12 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap transition-colors"
                >
                  <span>{tr('Request Perpetual Licence Proposal', 'Demander un devis licence perpétuelle')}</span>
                  <ArrowRight className="w-4 h-4" strokeWidth={2} />
                </a>
                <button
                  type="button"
                  onClick={() => onNavigate('pricing')}
                  className="inline-flex items-center gap-2 px-5 h-12 rounded-xl border border-slate-300 bg-white hover:border-[#10345F] hover:text-[#10345F] text-slate-800 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  {tr('Compare With Cloud SaaS', 'Comparer avec le Cloud SaaS')}
                </button>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 h-full overflow-hidden">
                {serverImgErr ? (
                  <div className="w-full h-full min-h-[280px] rounded-xl bg-[#0B2545] text-white flex flex-col items-center justify-center p-8 text-center gap-3">
                    <Server className="w-10 h-10 text-[#5EEAD4]" />
                    <p className="text-sm font-semibold">HPE ProLiant Gen11 · Hospital Server Infrastructure</p>
                  </div>
                ) : (
                  <img
                    src={serverRoomImg}
                    referrerPolicy="no-referrer"
                    onError={() => setServerImgErr(true)}
                    alt={tr(
                      'Modern glass-walled hospital on-premise server room with enterprise rackmount HPE servers and structured blue cabling',
                      'Salle serveur hospitalière moderne équipée de serveurs rackables HPE et de câblage réseau structuré',
                    )}
                    className="w-full h-full min-h-[280px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>

          {/* 4 Perpetual Licence Key Facts */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {[
              {
                value: tr('One-Time', 'Unique'),
                label: tr('Perpetual Facility Licence', 'Licence perpétuelle établissement'),
                detail: tr('Zero recurring monthly per-seat or per-bed SaaS rent', 'Aucun loyer mensuel par utilisateur ou par lit'),
              },
              {
                value: '100% LAN',
                label: tr('Zero-Internet Operation', 'Autonomie sans Internet'),
                detail: tr('Runs at gigabit speed inside your hospital even if ISP drops', 'Vitesse gigabit locale même en cas de coupure Internet'),
              },
              {
                value: '4 – 6 wks',
                label: tr('Turnkey Go-Live Timeline', 'Délai clé en main'),
                detail: tr('Site audit, HPE Gen11 setup, data import & full team training', 'Audit, HPE Gen11, migration et formation des équipes'),
              },
              {
                value: 'iOS & Android',
                label: tr('Doctor & Nurse Mobile Apps', 'Apps Médecins & Infirmiers'),
                detail: tr('Bedside rounds, barcode eMAR & vitals over local hospital Wi-Fi', 'Visites, eMAR code-barres et constantes sur Wi-Fi hôpital'),
              },
            ].map((stat) => (
              <div key={stat.label} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-5 space-y-1.5">
                <p className="text-2xl sm:text-3xl font-semibold tracking-tight text-[#10345F] tabular-nums">{stat.value}</p>
                <p className="text-sm font-semibold text-slate-900">{stat.label}</p>
                <p className="text-xs text-slate-600 leading-relaxed">{stat.detail}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* 2. HPE PROLIANT GEN11 SERVER SPECIFICATIONS */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-3xl space-y-2">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
              <Cpu className="w-4 h-4" strokeWidth={1.9} />
              <span>{tr('Certified Server Hardware Specifications', 'Spécifications matérielles certifiées')}</span>
            </div>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Recommended HPE ProLiant Gen11 Server Configurations', 'Configurations serveur HPE ProLiant Gen11 recommandées')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Medicabria’s Java 21 Spring Boot and PostgreSQL 16 engine is benchmarked on HPE ProLiant Gen11 enterprise servers for 24/7 hospital workloads, ECC memory protection, and hot-swap disk resilience. You may procure directly from an authorized HPE partner or have Opes Health Systems supply and pre-stage the hardware.',
                'Le moteur Java 21 Spring Boot et PostgreSQL 16 de Medicabria est certifié sur serveurs HPE ProLiant Gen11 pour fonctionner 24h/24 avec mémoire ECC et disques remplaçables à chaud. Vous pouvez acheter chez votre revendeur HPE agréé ou confier la fourniture pré-configurée à Opes Health Systems.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {serverTiers.map((tier, idx) => (
              <article
                key={tier.model}
                className={`bg-white rounded-2xl p-6 sm:p-7 space-y-5 ${
                  idx === 1 ? 'border-2 border-[#10345F]' : 'border border-slate-200/90'
                }`}
              >
                <div className="space-y-1">
                  <p className="text-xs font-semibold text-[#008A6E]">{tier.tier}</p>
                  <h3 className="text-xl font-semibold text-[#10345F]">{tier.model}</h3>
                </div>
                <dl className="divide-y divide-slate-200/70 text-sm">
                  {tier.specs.map((row) => (
                    <div key={row.k} className="py-3 grid grid-cols-1 sm:grid-cols-12 gap-1.5 sm:gap-3">
                      <dt className="sm:col-span-4 font-semibold text-slate-800">{row.k}</dt>
                      <dd className="sm:col-span-8 text-slate-600 tabular-nums leading-relaxed">{row.v}</dd>
                    </div>
                  ))}
                </dl>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* 3. COMPLETE HOSPITAL FACILITY EQUIPMENT BOM (BALANCED 6-COL BENTO) */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-3xl space-y-2">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
              <Laptop className="w-4 h-4" strokeWidth={1.9} />
              <span>{tr('Full Facility Equipment Checklist', 'Liste complète des équipements hospitaliers')}</span>
            </div>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Everything Your Hospital Needs Beyond the Server', 'Tout l’équipement nécessaire autour du serveur')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'A hospital server is only as dependable as its power, cooling, backup drives, ward Wi-Fi, and front-desk peripherals. We provide a complete bill of materials so there are zero surprises on deployment day.',
                'Un serveur hospitalier dépend de son alimentation, de sa climatisation, de ses sauvegardes, du Wi-Fi en services et des périphériques. Voici l’inventaire complet pour un déploiement sans imprévu.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-6 gap-5">
            {facilityEquipment.map((group, idx) => {
              const Icon = group.icon;
              const colSpan = idx < 3 ? 'lg:col-span-2' : 'lg:col-span-3';
              return (
                <article
                  key={group.title}
                  className={`${colSpan} bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 space-y-4`}
                >
                  <div className="flex items-center gap-3">
                    <span className="w-10 h-10 rounded-xl bg-white border border-slate-200 text-[#10345F] inline-flex items-center justify-center shrink-0">
                      <Icon className="w-5 h-5" strokeWidth={1.75} />
                    </span>
                    <h3 className="text-base font-semibold text-slate-900 leading-snug">{group.title}</h3>
                  </div>
                  <ul className="space-y-2.5 text-sm text-slate-600 leading-relaxed">
                    {group.items.map((item) => (
                      <li key={item} className="flex items-start gap-2.5">
                        <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                        <span>{item}</span>
                      </li>
                    ))}
                  </ul>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 4. DOCTORS & NURSES MOBILE APPS + PERPETUAL LICENCE DELIVERABLES */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-12">
          <div className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-8 lg:p-10 grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
            <div className="lg:col-span-6 space-y-5">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <Smartphone className="w-4 h-4" strokeWidth={1.9} />
                <span>{tr('Included Clinical Mobility · iOS & Android', 'Mobilité clinique incluse · iOS et Android')}</span>
              </div>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-[#10345F]">
                {tr('Doctors & Nurses Mobile Apps Connected Directly to Your Local Server', 'Applications mobiles Médecins et Infirmiers connectées à votre serveur local')}
              </h2>
              <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
                {tr(
                  'Clinicians carry Medicabria right to the patient’s bedside over your encrypted hospital Wi-Fi. Every note, vital sign, medication scan, and lab review syncs straight to your HPE ProLiant Gen11 PostgreSQL server with seamless offline queueing in dead zones.',
                  'Vos équipes emportent Medicabria au chevet du patient via le Wi-Fi chiffré de l’hôpital. Chaque constante, prescription et administration eMAR se synchronise en direct avec votre serveur HPE ProLiant Gen11, même dans les zones sans signal.',
                )}
              </p>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 pt-1">
                <div className="rounded-xl border border-slate-200 bg-[#F8FAFC] p-4 space-y-2">
                  <div className="flex items-center gap-2 text-sm font-semibold text-[#10345F]">
                    <Stethoscope className="w-4 h-4 text-[#008A6E]" />
                    <span>{tr('Doctors Mobile App', 'App Mobile Médecins')}</span>
                  </div>
                  <ul className="space-y-1.5 text-xs text-slate-600 leading-relaxed">
                    <li>• {tr('Ward round patient list & 1-tap Patient Health Summary', 'Liste de visite et synthèse patient en 1 clic')}</li>
                    <li>• {tr('Instant push notifications for critical lab & radiology results', 'Alertes instantanées résultats critiques labo/imagerie')}</li>
                    <li>• {tr('Bedside e-prescribing, lab orders & voice-assisted SOAP notes', 'Ordonnances électroniques, demandes labo et notes SOAP')}</li>
                    <li>• {tr('On-call surgical & ED escalation sign-off with biometric PIN', 'Validation urgences/bloc de garde avec biométrie')}</li>
                  </ul>
                </div>

                <div className="rounded-xl border border-slate-200 bg-[#F8FAFC] p-4 space-y-2">
                  <div className="flex items-center gap-2 text-sm font-semibold text-[#10345F]">
                    <Network className="w-4 h-4 text-[#008A6E]" />
                    <span>{tr('Nurses Mobile App', 'App Mobile Infirmiers')}</span>
                  </div>
                  <ul className="space-y-1.5 text-xs text-slate-600 leading-relaxed">
                    <li>• {tr('Bedside vitals entry with automated NEWS2 & ESI triage alerts', 'Saisie des constantes au lit avec alertes NEWS2 et ESI')}</li>
                    <li>• {tr('Barcode wristband & medication verification (eMAR 5-Rights)', 'Vérification bracelet patient et eMAR par code-barres')}</li>
                    <li>• {tr('Due & overdue medication schedule with nursing shift handover', 'Planning des doses dues/retard et transmissions de garde')}</li>
                    <li>• {tr('Offline room-to-room queue with automatic Wi-Fi reconciliation', 'File hors ligne de chambre en chambre avec synchro auto')}</li>
                  </ul>
                </div>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl overflow-hidden border border-slate-200 bg-slate-50 p-2">
                {mobileImgErr ? (
                  <div className="w-full aspect-[16/9] rounded-xl bg-[#0B2545] text-white flex flex-col items-center justify-center p-8 text-center gap-3">
                    <Smartphone className="w-10 h-10 text-[#5EEAD4]" />
                    <p className="text-sm font-semibold">Medicabria Doctors & Nurses Mobile Suite</p>
                  </div>
                ) : (
                  <img
                    src={mobileAppImg}
                    referrerPolicy="no-referrer"
                    onError={() => setMobileImgErr(true)}
                    alt={tr(
                      'Hospital physician and nurse walking along a bright ward corridor reviewing patient charts on a smartphone and clinical tablet',
                      'Médecin et infirmier dans un couloir d’hôpital consultant les dossiers patients sur smartphone et tablette clinique',
                    )}
                    className="w-full aspect-[16/9] object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>

          {/* Perpetual Licence Deliverables */}
          <div className="space-y-6">
            <div className="max-w-3xl space-y-2">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <ShieldCheck className="w-4 h-4" strokeWidth={1.9} />
                <span>{tr('Perpetual Licence Deliverables', 'Contenu détaillé de la licence perpétuelle')}</span>
              </div>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('What Your Perpetual On-Premise Licence Includes', 'Ce que comprend votre licence perpétuelle sur site')}
              </h2>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
              <article className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 space-y-4">
                <h3 className="text-lg font-semibold text-[#10345F]">
                  {tr('Permanent Facility Software Rights', 'Droits logiciels permanents pour l’établissement')}
                </h3>
                <ul className="space-y-2.5 text-sm text-slate-700">
                  {[
                    tr('Lifetime perpetual usage right for your licensed hospital campus — no recurring monthly SaaS fees', 'Droit d’utilisation perpétuel à vie sur le site de votre hôpital — zéro abonnement SaaS mensuel'),
                    tr('All 14 role workspaces: ED, OR, Inpatient Wards, Outpatient, Pharmacy FEFO, Lab, Radiology, OHADA Finance & CNPS Payroll', 'Les 14 espaces métiers complets : Urgences, Bloc, Hospitalisation, Consultation, Pharmacie FEFO, Labo, Imagerie, OHADA et Paie CNPS'),
                    tr('Unlimited staff accounts, patient records, encounters, invoices, and local workstations', 'Comptes personnel, dossiers patients, consultations, factures et postes locaux illimités'),
                    tr('Doctors & Nurses iOS and Android companion apps paired directly to your local server', 'Applications mobiles Médecins et Infirmiers (iOS & Android) connectées à votre serveur local'),
                    tr('Automated encrypted 3-2-1 backup orchestration (PostgreSQL pgBackRest + NAS + cold drive rotation)', 'Sauvegarde automatisée chiffrée 3-2-1 (PostgreSQL pgBackRest + NAS + rotation disques)'),
                  ].map((item) => (
                    <li key={item} className="flex items-start gap-2.5">
                      <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </article>

              <article className="bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 space-y-4">
                <h3 className="text-lg font-semibold text-[#10345F]">
                  {tr('Installation, Warranty & Optional Annual Maintenance', 'Installation, garantie et maintenance annuelle optionnelle')}
                </h3>
                <ul className="space-y-2.5 text-sm text-slate-700">
                  {[
                    tr('Full on-site server installation, Linux security hardening, TLS setup & VLAN validation', 'Installation complète sur site, durcissement sécurité Linux, certificats TLS et validation VLAN'),
                    tr('Initial legacy data migration (patients, tariffs, pharmacy stock, OHADA accounts & staff roster)', 'Reprise initiale des données (patients, tarifs, stock pharmacie, plan OHADA et personnel)'),
                    tr('Complete 2-week on-site clinical & hospital IT administrator training with printed quick-reference guides', 'Formation sur site des équipes cliniques et administrateurs IT avec guides pratiques'),
                    tr('12 months of included warranty, security patches, regulatory OHADA/CNPS updates & priority support', '12 mois inclus de garantie, correctifs de sécurité, mises à jour OHADA/CNPS et support prioritaire'),
                    tr('Optional renewable Annual Maintenance & Upgrade SLA (15%–18%/yr) from Year 2 onward — never mandatory to keep running', 'Contrat annuel de maintenance et mises à jour optionnel dès la 2e année — jamais obligatoire pour continuer à utiliser le logiciel'),
                  ].map((item) => (
                    <li key={item} className="flex items-start gap-2.5">
                      <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              </article>
            </div>
          </div>
        </div>
      </section>

      {/* 5. 6-WEEK TIMELINE & ROLE-BASED TRAINING */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-14">
          <div className="space-y-6">
            <div className="max-w-3xl space-y-2">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <CalendarClock className="w-4 h-4" strokeWidth={1.9} />
                <span>{tr('Predictable Implementation Schedule', 'Calendrier de déploiement maîtrisé')}</span>
              </div>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('From Hardware Delivery to Full Hospital Go-Live in 4 – 6 Weeks', 'De la réception du serveur à la mise en production en 4 à 6 semaines')}
              </h2>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
              {deploymentWeeks.map((step) => (
                <article key={step.week} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 space-y-2.5">
                  <p className="text-xs font-semibold text-[#008A6E] tabular-nums">{step.week}</p>
                  <h3 className="text-base font-semibold text-[#10345F] leading-snug">{step.title}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">{step.detail}</p>
                </article>
              ))}
            </div>
          </div>

          <div className="space-y-6">
            <div className="max-w-3xl space-y-2">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <GraduationCap className="w-4 h-4" strokeWidth={1.9} />
                <span>{tr('On-Site Role-Based Training & Certification', 'Formation sur site par métier et certification')}</span>
              </div>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('Structured Training for Every Clinical Department and Your IT Team', 'Programme de formation dédié à chaque service et à votre équipe IT')}
              </h2>
            </div>

            <div className="bg-white rounded-2xl border border-slate-200/90 overflow-hidden">
              <div className="divide-y divide-slate-200/80">
                {trainingTracks.map((track) => (
                  <div key={track.audience} className="p-5 sm:p-6 grid grid-cols-1 md:grid-cols-12 gap-2 md:gap-6 items-start">
                    <div className="md:col-span-4 font-semibold text-sm sm:text-base text-[#10345F]">
                      {track.audience}
                    </div>
                    <div className="md:col-span-8 text-sm text-slate-600 leading-relaxed">
                      {track.topics}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 6. ON-PREMISE PERPETUAL LICENCE QUOTE FORM */}
      <section id="on-premise-quote" className="bg-[#F8FAFC] scroll-mt-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
          <div className="lg:col-span-5 space-y-5">
            <div className="flex items-center gap-3.5">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-12 h-12 object-contain shrink-0"
              />
              <div>
                <p className="text-xs font-semibold text-[#008A6E]">{tr('On-Premise Engineering Desk', 'Ingénierie déploiement sur site')}</p>
                <p className="text-xs text-slate-500">HPE ProLiant Gen11 · Perpetual Licence</p>
              </div>
            </div>

            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Request Your On-Premise Server & Perpetual Licence Quote', 'Demandez votre devis serveur sur site et licence perpétuelle')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Share your bed capacity and hardware readiness. Our hospital infrastructure engineers will send a complete itemized proposal covering the perpetual software licence, HPE ProLiant Gen11 BOM, mobile app deployment, and on-site training schedule within 1 business day.',
                'Partagez votre capacité en lits et votre niveau d’équipement. Nos ingénieurs vous transmettront sous 1 jour ouvré une proposition chiffrée incluant la licence perpétuelle, le matériel HPE ProLiant Gen11, les apps mobiles et le planning de formation.',
              )}
            </p>
            <div className="bg-white rounded-2xl border border-slate-200/90 p-5 space-y-2.5 text-sm">
              <p className="font-semibold text-[#10345F]">
                {tr('Want full source code ownership or custom features built for your network?', 'Besoin de la propriété du code source ou d’un développement sur mesure ?')}
              </p>
              <p className="text-xs text-slate-600 leading-relaxed">
                {tr(
                  'Explore our Custom Software & Enterprise Ownership programme starting at 30,000,000 FCFA.',
                  'Découvrez notre programme Propriété Complète et Développement Sur Mesure dès 30 000 000 FCFA.',
                )}
              </p>
              <button
                type="button"
                onClick={() => onNavigate('custom_enterprise')}
                className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
              >
                <span>{tr('Explore Custom Ownership (From 30M FCFA)', 'Voir l’offre sur mesure (dès 30M FCFA)')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </div>
          </div>

          <div className="lg:col-span-7 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-8">
            {submittedRef ? (
              <div role="status" data-testid="onpremise-quote-confirmation" className="py-8 text-center space-y-4">
                <span className="w-12 h-12 rounded-2xl bg-[#008A6E]/10 text-[#008A6E] inline-flex items-center justify-center mx-auto">
                  <CheckCircle2 className="w-6 h-6" />
                </span>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('On-premise perpetual licence request recorded', 'Demande de licence perpétuelle enregistrée')}
                </h3>
                <p className="text-xs font-mono text-[#10345F]">
                  {tr('Reference', 'Référence')}: <strong>{submittedRef}</strong>
                </p>
                <p className="text-sm font-medium text-[#008A6E]" data-testid="intake-thanks">
                  {tr(`Thank you, our team will contact you at ${email.trim()}.`, `Merci, notre équipe vous contactera à l’adresse ${email.trim()}.`)}
                </p>
                <p className="text-sm text-slate-600 max-w-md mx-auto leading-relaxed">
                  {tr(
                    `Our hospital deployment engineers received your inquiry for ${organization} and will send your HPE ProLiant Gen11 BOM & perpetual licence proposal to ${email}.`,
                    `Nos ingénieurs ont reçu votre demande pour ${organization} et vous enverront le devis HPE ProLiant Gen11 et licence perpétuelle à ${email}.`,
                  )}
                </p>
                <div className="pt-2">
                  <Button tone="plain" onClick={() => setSubmittedRef(null)}>
                    {tr('Submit Another Facility Request', 'Envoyer une autre demande')}
                  </Button>
                </div>
              </div>
            ) : (
              <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4" noValidate>
                <div className="sr-only" aria-hidden="true">
                  <label htmlFor="onprem-hp">Website</label>
                  <input id="onprem-hp" type="text" tabIndex={-1} autoComplete="off" value={honeypot} onChange={(e) => setHoneypot(e.target.value)} />
                </div>

                {error && (
                  <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-800">
                    {error}
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField label={tr('Full Name', 'Nom complet')} required>
                    {(props) => (
                      <input {...props} className={controlCls} value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Dr. Paul Ndiaye" required />
                    )}
                  </FormField>
                  <FormField label={tr('Work Email', 'E-mail professionnel')} required>
                    {(props) => (
                      <input {...props} type="email" className={controlCls} value={email} onChange={(e) => setEmail(e.target.value)} placeholder="director@hospital.org" required />
                    )}
                  </FormField>
                  <FormField label={tr('Hospital / Facility Name', 'Nom de l’hôpital / établissement')} required>
                    {(props) => (
                      <input {...props} className={controlCls} value={organization} onChange={(e) => setOrganization(e.target.value)} placeholder={tr('St. Jude Referral Hospital', 'Hôpital de Référence…')} required />
                    )}
                  </FormField>
                  <FormField label={tr('Bed Capacity', 'Capacité en lits')}>
                    {(props) => (
                      <input {...props} type="number" min={0} className={controlCls} value={bedCount} onChange={(e) => setBedCount(e.target.value)} placeholder="80" />
                    )}
                  </FormField>
                  <div className="sm:col-span-2">
                    <FormField label={tr('Server & Infrastructure Hardware Status', 'État du serveur et des équipements')}>
                      {(props) => (
                        <select {...props} className={controlCls} value={hardwareStatus} onChange={(e) => setHardwareStatus(e.target.value)}>
                          <option value="need_supply">{tr('Please quote HPE ProLiant Gen11 + UPS + Network equipment together', 'Inclure HPE ProLiant Gen11 + UPS + équipements réseau dans le devis')}</option>
                          <option value="need_audit">{tr('We need an on-site network & server room audit first', 'Nous souhaitons d’abord un audit salle serveur et réseau sur site')}</option>
                          <option value="have_server">{tr('We already own enterprise server hardware and need software + deployment', 'Nous disposons déjà du serveur et souhaitons le logiciel + déploiement')}</option>
                        </select>
                      )}
                    </FormField>
                  </div>
                  <div className="sm:col-span-2">
                    <label className="inline-flex items-center gap-2.5 text-sm text-slate-800 cursor-pointer select-none">
                      <input
                        type="checkbox"
                        checked={includeMobileApps}
                        onChange={(e) => setIncludeMobileApps(e.target.checked)}
                        className="w-4 h-4 rounded border-slate-300 text-[#10345F] focus:ring-[#10345F]"
                      />
                      <span>{tr('Include Doctors & Nurses Mobile Apps (iOS & Android over hospital Wi-Fi)', 'Inclure les applications mobiles Médecins et Infirmiers (iOS & Android)')}</span>
                    </label>
                  </div>
                  <div className="sm:col-span-2">
                    <FormField label={tr('Departments, City & Target Go-Live Window', 'Services, ville et date cible')}>
                      {(props) => (
                        <textarea
                          {...props}
                          rows={3}
                          className={controlCls}
                          value={notes}
                          onChange={(e) => setNotes(e.target.value)}
                          placeholder={tr(
                            'Tell us your city, active departments (ED, OR, Lab, Pharmacy, Imaging), and preferred deployment month…',
                            'Précisez votre ville, services actifs et le mois souhaité pour le déploiement…',
                          )}
                        />
                      )}
                    </FormField>
                  </div>
                </div>

                <div className="flex justify-end pt-1">
                  <button
                    type="submit"
                    disabled={submitting}
                    data-testid="onpremise-quote-submit"
                    className="inline-flex items-center justify-center gap-2 px-6 h-11 rounded-xl bg-[#10345F] hover:bg-[#0B2545] disabled:opacity-60 text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                  >
                    <Send className="w-4 h-4" strokeWidth={1.75} />
                    <span>
                      {submitting
                        ? tr('Sending…', 'Envoi…')
                        : tr('Request Perpetual Licence Proposal', 'Demander la proposition complète')}
                    </span>
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      </section>
    </div>
  );
};
