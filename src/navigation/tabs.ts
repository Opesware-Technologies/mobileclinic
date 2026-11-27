/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Screen registry: one canonical id, label (EN/FR), icon and the roles allowed to open each screen.
 * Roles come from the server role sets (src/test/resources/authz/expected-roles.json) of the endpoints each screen reads,
 * narrowed where a screen is an administration screen. src/navigation/__tests__/permissions.test.ts checks every
 * role listed here is allowed by the server for the screen's endpoints.
 * Developed by Opes Health Systems
 */
import type { LucideIcon } from 'lucide-react';
import {
  Stamp, Activity, ShieldAlert, ShieldCheck, DatabaseZap,
  LayoutDashboard, LayoutGrid, ClipboardList, HeartPulse, Stethoscope, Users, CalendarCheck, Video, Bed, HeartHandshake,
  TestTube2, Microscope, ScanLine, ScanSearch, Package, Pill, MessageSquare, FileText, FileBarChart2, BellRing, BadgeCheck,
  CalendarRange, Wallet, Banknote, Building2, Settings2, KeyRound, Network, RefreshCw, ScrollText,
  UserRound, Coins, CheckSquare, HandCoins, Webhook, Rocket, FlaskConical, UserCog, ListChecks, Globe2, Tags,
  BookMarked, ListPlus, Receipt, Gauge, CalendarClock, DoorOpen, PiggyBank, ClipboardPlus, ListOrdered, BookOpen, Puzzle, Boxes, Scale, Server,
  Siren, Scissors, Wrench, ThermometerSnowflake, Syringe, ArrowRightLeft, CalendarDays, Baby,
} from 'lucide-react';
import { TrendingUp, Mail } from 'lucide-react';
import type { AppRole } from '../types/index.ts';

export type ModuleFlag = 'hospital_operations' | 'revenue_cycle' | 'outpatient_clinical' | 'orders_medication' | 'emar' | 'workforce' | 'mobile_practitioner';

export interface TabDef {
  id: string;
  en: string;
  fr: string;
  icon: LucideIcon;
  roles: AppRole[];
  /** GET path prefixes (under /api/v1/) the screen reads; empty for offline-only screens. */
  endpoints: string[];
  /** Tenant module flag the screen needs; when OFF the sidebar shows the item disabled. */
  flag?: ModuleFlag;
  /** Short label for the mobile bottom bar, where long labels truncate into look-alikes ("Triage …" twice). */
  short?: { en: string; fr: string };
}

const STAFF: AppRole[] = ['admin', 'clinician'];

export const TABS: TabDef[] = [
  // Role dashboards (landing screens).
  { id: 'dash-clinician', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, roles: ['clinician'], endpoints: [] },
  { id: 'dash-nurse', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, short: { en: 'Home', fr: 'Accueil' }, roles: ['triage_nurse'], endpoints: [] },
  { id: 'dash-pharmacist', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, roles: ['pharmacist'], endpoints: [] },
  { id: 'dash-lab', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, roles: ['lab_technician'], endpoints: [] },
  { id: 'dash-radiographer', en: 'Radiology dashboard', fr: 'Tableau de bord radiologie', icon: LayoutDashboard, roles: ['radiographer'], endpoints: [] },
  { id: 'dash-research', en: 'Research dashboard', fr: 'Tableau de bord recherche', icon: LayoutDashboard, roles: ['research_officer'], endpoints: [] },
  { id: 'dash-partner', en: 'Interoperability dashboard', fr: 'Tableau de bord interopérabilité', icon: LayoutDashboard, roles: ['fhir_partner'], endpoints: [] },
  { id: 'dash-cashier', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, roles: ['cashier'], endpoints: [] },
  { id: 'dash-accountant', en: 'Finance dashboard', fr: 'Tableau de bord financier', icon: LayoutDashboard, roles: ['accountant'], endpoints: [] },
  { id: 'dash-hr', en: 'My dashboard', fr: 'Mon tableau de bord', icon: LayoutDashboard, roles: ['hr_payroll'], endpoints: [] },
  // Facility-type dashboards (src/platform/facilityTypes.ts): only the matching facility type includes each one.
  { id: 'dash-pharmacy', en: 'Pharmacy dashboard', fr: 'Tableau de bord de la pharmacie', icon: LayoutDashboard, roles: ['admin'], endpoints: [] },
  { id: 'dash-imaging', en: 'Imaging centre dashboard', fr: 'Tableau de bord du centre d’imagerie', icon: LayoutDashboard, roles: ['admin'], endpoints: [] },
  { id: 'dash-laboratory', en: 'Laboratory dashboard', fr: 'Tableau de bord du laboratoire', icon: LayoutDashboard, roles: ['admin'], endpoints: [] },
  { id: 'dash-admin', en: 'Admin dashboard', fr: 'Tableau de bord administrateur', icon: LayoutDashboard, roles: ['admin', 'saas_admin', 'platform_admin'], endpoints: [] },

  // Clinical care.
  { id: 'facility', en: 'Facility overview', fr: 'Vue d’ensemble de l’établissement', icon: LayoutGrid, roles: ['admin', 'clinician', 'saas_admin', 'triage_nurse'], endpoints: ['hospital-operations/queues'] },
  { id: 'triage', en: 'Triage and vitals', fr: 'Triage et constantes', icon: ClipboardList, short: { en: 'Vitals', fr: 'Constantes' }, roles: ['admin', 'clinician', 'triage_nurse'], endpoints: ['outpatient-clinical/patient-queue'] },
  { id: 'intake', en: 'Clinical intake', fr: 'Accueil clinique', icon: HeartPulse, roles: ['admin', 'clinician'], endpoints: ['outpatient-clinical/patient-queue'] },
  { id: 'consult', en: 'Consultation', fr: 'Consultation', icon: Stethoscope, roles: ['clinician'], endpoints: ['outpatient-clinical/encounters'] },   // feat/rbac-tightening: admin reads encounters only via break-glass
  { id: 'directory', en: 'Patient directory', fr: 'Répertoire des patients', icon: Users, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['patient-access/patients'] },
  { id: 'followups', en: 'Follow-up care', fr: 'Suivi des patients', icon: CalendarCheck, roles: STAFF, endpoints: ['outpatient-clinical/referrals'] },
  { id: 'telehealth', en: 'Remote consultation', fr: 'Téléconsultation', icon: Video, roles: STAFF, endpoints: ['telehealth/sessions'] },
  { id: 'ipd', en: 'Wards and admissions', fr: 'Services et hospitalisations', icon: Bed, short: { en: 'Wards', fr: 'Services' }, roles: ['admin', 'clinician', 'saas_admin', 'triage_nurse'], endpoints: ['inpatient-acute/admissions'] },
  // ED board: clinicians read ED visits; the triage nurse reads the ED service points' queue tickets (EmergencyDepartmentBoard.tsx).
  { id: 'ed-board', en: 'ED tracking board', fr: 'Tableau de suivi des urgences', icon: Siren, roles: ['admin', 'clinician', 'triage_nurse'], endpoints: ['outpatient-clinical/emergency/visits', 'outpatient-clinical/patient-queue'] },
  // Paediatrics: measured-weight dosing, growth chart, vaccination history (clinician; vaccination records are the cold-chain register).
  { id: 'paediatrics', en: 'Paediatrics', fr: 'Pédiatrie', icon: Baby, roles: ['admin', 'clinician'], endpoints: ['immunisation-cold-chain/records'] },
  // Nursing: medication rounds (eMAR), shift handover (SBAR) and the staff member's own rota.
  { id: 'emar', en: 'Medication rounds', fr: 'Tournée des médicaments', icon: Syringe, short: { en: 'Meds', fr: 'Médicaments' }, roles: ['clinician', 'triage_nurse'], endpoints: ['orders-medication/emar/administrations'], flag: 'emar' },   // feat/rbac-tightening: no admin on eMAR, lab and radiology worklists (clinical content)
  { id: 'handover', en: 'Shift handover', fr: 'Relève de service', icon: ArrowRightLeft, roles: ['clinician', 'triage_nurse'], endpoints: ['outpatient-clinical/handovers'], flag: 'mobile_practitioner' },
  { id: 'my-shifts', en: 'My shifts and leave', fr: 'Mes gardes et congés', icon: CalendarDays, roles: ['admin', 'clinician', 'triage_nurse', 'pharmacist', 'cashier', 'lab_technician', 'radiographer', 'hr_payroll'], endpoints: ['workforce/my-shifts'], flag: 'workforce' },
  { id: 'operating-theatre', en: 'Operating theatre', fr: 'Bloc opératoire', icon: Scissors, roles: ['admin', 'clinician'], endpoints: ['inpatient-acute/theatre'] },
  { id: 'clinics', en: 'Specialised programmes', fr: 'Programmes spécialisés', icon: HeartHandshake, roles: STAFF, endpoints: ['specialties/maternity'] },
  { id: 'comm', en: 'Internal messaging', fr: 'Messagerie interne', icon: MessageSquare, roles: STAFF, endpoints: ['patient-engagement/messages'] },
  { id: 'templates', en: 'Document templates', fr: 'Modèles de documents', icon: FileText, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['governance/document-templates'] },
  { id: 'reports', en: 'Outreach reports', fr: 'Rapports d’activité', icon: FileBarChart2, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['analytics-bi/reports'] },
  { id: 'alerts', en: 'Public health alerts', fr: 'Alertes de santé publique', icon: BellRing, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['disease-surveillance/alerts'] },
  { id: 'standards', en: 'Standards assessments', fr: 'Évaluations normalisées', icon: ListChecks, roles: ['admin', 'clinician', 'triage_nurse'], endpoints: ['standards-pack/chw-mobile'] },

  // Workflow desks (hospital_operations).
  { id: 'desk-triage', en: 'Triage queue', fr: 'File de triage', icon: ListOrdered, short: { en: 'Queue', fr: 'File' }, roles: ['admin', 'clinician', 'triage_nurse'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-doctor', en: 'Doctor queue', fr: 'File du médecin', icon: ClipboardPlus, roles: STAFF, endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-pharmacy', en: 'Dispensing queue', fr: 'File de dispensation', icon: Pill, roles: ['admin', 'clinician', 'pharmacist'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-lab', en: 'Laboratory worklist', fr: 'Liste de travail du laboratoire', icon: Microscope, roles: ['admin', 'clinician', 'lab_technician'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-imaging', en: 'Imaging worklist', fr: 'Liste de travail d’imagerie', icon: ScanLine, roles: ['admin', 'clinician', 'radiographer'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-admission', en: 'Admission desk', fr: 'Bureau des admissions', icon: DoorOpen, roles: ['admin', 'clinician'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'desk-cashier', en: 'Cashier desk', fr: 'Caisse', icon: HandCoins, roles: ['admin', 'cashier'], endpoints: ['hospital-operations/worklist-items'], flag: 'hospital_operations' },
  { id: 'scheduling-desk', en: 'Appointments and referrals', fr: 'Rendez-vous et références', icon: CalendarClock, roles: ['admin', 'clinician', 'triage_nurse'], endpoints: ['outpatient-clinical/scheduling'], flag: 'outpatient_clinical' },
  { id: 'ordering-desk', en: 'Orders and medication reconciliation', fr: 'Prescriptions et conciliation médicamenteuse', icon: ScrollText, roles: ['admin', 'clinician', 'pharmacist'], endpoints: ['orders-medication/prescription-orders'], flag: 'orders_medication' },

  // Diagnostics and pharmacy.
  { id: 'radiology', en: 'Radiology worklist', fr: 'Liste de travail de radiologie', icon: ScanSearch, roles: ['clinician', 'saas_admin', 'radiographer'], endpoints: ['diagnostics/radiology-studies'] },
  { id: 'lab', en: 'Laboratory and imaging', fr: 'Laboratoire et imagerie', icon: TestTube2, roles: ['clinician', 'saas_admin', 'lab_technician', 'radiographer'], endpoints: ['diagnostics/lab-orders', 'diagnostics/radiology-studies'] },
  { id: 'pharmacy', en: 'Pharmacy stock', fr: 'Stock de la pharmacie', icon: Package, roles: ['admin', 'clinician', 'saas_admin', 'pharmacist'], endpoints: ['orders-medication/stock-lots'] },
  // Procurement (admin, pharmacist) and biomedical equipment (admin): server registers for admin, stock lots for reorder levels.
  { id: 'procurement-biomed', en: 'Procurement and equipment', fr: 'Achats et équipements', icon: Wrench, roles: ['admin', 'pharmacist'], endpoints: ['inventory-procurement/records', 'biomedical-equipment/records', 'orders-medication/stock-lots'] },
  // Fridge log + bedside calculators: the cold-chain register admits admin, clinician and nurse; pharmacists keep readings on the device.
  { id: 'cold-chain-calculators', en: 'Cold chain and calculators', fr: 'Chaîne du froid et calculateurs', icon: ThermometerSnowflake, roles: ['admin', 'clinician', 'pharmacist', 'triage_nurse'], endpoints: [] },

  // Finance.
  { id: 'billing', en: 'Revenue and billing', fr: 'Recettes et facturation', icon: Wallet, roles: ['admin', 'saas_admin', 'cashier', 'accountant'], endpoints: ['revenue-cycle/invoices'] },
  { id: 'insurance', en: 'Insurance and claims', fr: 'Assurances et réclamations', icon: BadgeCheck, roles: ['admin', 'saas_admin', 'cashier', 'accountant'], endpoints: ['revenue-cycle/claims'] },
  { id: 'money-controls', en: 'Money controls', fr: 'Contrôles financiers', icon: Scale, roles: ['admin', 'saas_admin', 'cashier', 'accountant'], endpoints: ['revenue-cycle/money-rules'], flag: 'revenue_cycle' },
  { id: 'facility-offer', en: 'What do you offer?', fr: 'Que proposez-vous ?', icon: ListPlus, roles: ['admin'], endpoints: ['revenue-cycle/catalogue-items', 'revenue-cycle/master-catalogue'], flag: 'revenue_cycle' },
  { id: 'catalogue', en: 'Clinic catalogue', fr: 'Catalogue de la clinique', icon: Tags, roles: ['admin', 'saas_admin'], endpoints: ['revenue-cycle/tariff-changes'], flag: 'revenue_cycle' },
  { id: 'prices-setup', en: 'Prices and setup', fr: 'Prix et configuration', icon: Coins, roles: ['admin', 'saas_admin'], endpoints: ['revenue-cycle/tariff-changes'] },
  { id: 'pricing-ledger', en: 'Pricing ledger', fr: 'Registre des prix', icon: Receipt, roles: ['admin', 'saas_admin', 'accountant'], endpoints: ['revenue-cycle/general-ledger'] },
  { id: 'revenue-analytics', en: 'Revenue analytics', fr: 'Analyse des recettes', icon: TrendingUp, roles: ['admin', 'accountant'], endpoints: ['revenue-cycle/invoices', 'revenue-cycle/payments'] },

  // People.
  { id: 'payroll', en: 'Payroll (CNPS and DIPE)', fr: 'Paie (CNPS et DIPE)', icon: Banknote, roles: ['admin', 'hr_payroll'], endpoints: ['workforce/pay-scales'] },
  { id: 'payroll-approval', en: 'Payroll run and approval', fr: 'Paie : préparation et approbation', icon: Stamp, roles: ['admin', 'hr_payroll', 'accountant'], endpoints: ['workforce/payslips'] },
  { id: 'salaries-setup', en: 'Salary setup', fr: 'Configuration des salaires', icon: PiggyBank, roles: ['admin', 'hr_payroll'], endpoints: ['workforce/pay-scales'] },
  { id: 'hr-management', en: 'Staff records', fr: 'Dossiers du personnel', icon: UserCog, roles: ['admin', 'hr_payroll'], endpoints: ['workforce/staff-employees'] },
  { id: 'scheduling', en: 'Resource planner', fr: 'Planification des ressources', icon: CalendarRange, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['hospital-operations/resources'] },
  { id: 'user-memberships', en: 'User memberships', fr: 'Comptes utilisateurs', icon: Users, roles: ['admin'], endpoints: ['platform/user-memberships'] },
  { id: 'rbac', en: 'Roles and permissions', fr: 'Rôles et autorisations', icon: KeyRound, roles: ['admin'], endpoints: ['platform/roles'] },

  // Facility administration.
  { id: 'admin-hub', en: 'Admin and facility hub', fr: 'Administration de l’établissement', icon: Building2, roles: ['admin', 'saas_admin'], endpoints: ['hospital-operations/facility-account'] },
  { id: 'facility-settings', en: 'Facility settings', fr: 'Paramètres de l’établissement', icon: Settings2, roles: ['admin'], endpoints: ['hospital-operations/facility-account'] },
  { id: 'approvals', en: 'Approvals', fr: 'Approbations', icon: CheckSquare, roles: ['admin', 'clinician', 'saas_admin'], endpoints: ['revenue-cycle/money-rules'] },
  { id: 'rule-policies', en: 'Rule policies', fr: 'Politiques de règles', icon: BookOpen, roles: ['admin', 'clinician', 'saas_admin', 'platform_admin'], endpoints: ['platform/rule-policies'] },

  // Platform and integration.
  { id: 'platform-admin', en: 'Overview', fr: 'Vue d’ensemble', icon: LayoutDashboard, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-hospitals', en: 'Hospitals', fr: 'Hôpitaux', icon: Building2, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-subscriptions', en: 'Subscriptions', fr: 'Abonnements', icon: Wallet, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-features', en: 'Features', fr: 'Fonctionnalités', icon: Puzzle, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-activity', en: 'Activity', fr: 'Activité', icon: Activity, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-audit', en: 'Audit log', fr: 'Journal d’audit', icon: ScrollText, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'platform-email-log', en: 'Email log', fr: 'Journal des e-mails', icon: Mail, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/email-log'] },
  { id: 'tenant-onboarding', en: 'Tenant onboarding', fr: 'Intégration des locataires', icon: Rocket, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'master-catalogue', en: 'Master catalogue', fr: 'Catalogue de référence', icon: BookMarked, roles: ['platform_admin'], endpoints: ['platform/control-plane/master-catalogue'] },
  { id: 'platform-pricing', en: 'Plans and pricing', fr: 'Offres et tarifs', icon: Coins, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },
  { id: 'pharmacy-data-engine', en: 'Pharmacy data engine', fr: 'Moteur de données pharmacie', icon: DatabaseZap, roles: ['admin', 'saas_admin', 'research_officer'], endpoints: ['research-ctms/licensing-agreements'] },
  { id: 'deid-exports', en: 'De-identified research exports', fr: 'Exports de recherche anonymisés', icon: FlaskConical, roles: ['admin', 'clinician', 'saas_admin', 'research_officer'], endpoints: ['research-ctms/deid-exports'] },
  { id: 'gateway', en: 'Interoperability gateway', fr: 'Passerelle d’interopérabilité', icon: Network, roles: ['admin', 'saas_admin', 'fhir_partner'], endpoints: ['research-ctms/fhir'] },
  { id: 'api-access', en: 'API keys and webhooks', fr: 'Clés API et webhooks', icon: Webhook, roles: ['admin'], endpoints: ['platform/api-clients'] },
  { id: 'data-import', en: 'Legacy data import', fr: 'Import des données historiques', icon: Boxes, roles: ['admin'], endpoints: ['platform/sync-review'] },
  { id: 'sync', en: 'Sync manager', fr: 'Gestion de la synchronisation', icon: RefreshCw, roles: ['admin'], endpoints: ['platform/sync'] },
  { id: 'sync-review', en: 'Sync review queue', fr: 'Revue de synchronisation', icon: ListChecks, roles: ['admin'], endpoints: ['platform/sync-review'] },
  { id: 'system', en: 'Audit and governance', fr: 'Audit et gouvernance', icon: ShieldAlert, roles: ['admin', 'saas_admin'], endpoints: ['governance/audit-log-entries', 'governance/platform-audit-entries'] },
  { id: 'access-audit-log', en: 'Access audit log', fr: 'Journal d’audit des accès', icon: ShieldCheck, roles: ['admin', 'saas_admin', 'platform_admin'], endpoints: [] },
  { id: 'go-live', en: 'Go-live status', fr: 'État de mise en service', icon: Gauge, roles: ['admin', 'platform_admin'], endpoints: ['platform/control-plane', 'platform/my-subscription'] },
  { id: 'vps-operations', en: 'Server operations', fr: 'Exploitation du serveur', icon: Server, roles: ['saas_admin', 'platform_admin'], endpoints: ['platform/control-plane', 'governance/platform-audit-entries'] },

  // Patient.
  { id: 'patient-portal', en: 'Patient portal', fr: 'Portail patient', icon: UserRound, roles: ['patient', 'admin'], endpoints: ['patient-access/portal'] },
];

/** Old ids kept for deep links and buttons inside screens; they open the canonical screen. */
export const TAB_ALIASES: Record<string, string> = {
  followup: 'followups',
  audit: 'system',
  outreach: 'reports',
  dhis2: 'reports',
  portal: 'patient-portal',
  'approvals-inbox': 'approvals',
};

/** Dynamic module screens (reg-<module>, clin-<module>): the module screens apply their own per-record role rules. */
export const DYNAMIC_PREFIXES: { prefix: string; roles: AppRole[]; icon: LucideIcon }[] = [
  { prefix: 'reg-', roles: ['admin', 'clinician', 'saas_admin'], icon: Puzzle },
  { prefix: 'clin-', roles: ['admin', 'clinician', 'saas_admin', 'triage_nurse'], icon: Stethoscope },
];

export const TAB_BY_ID: Record<string, TabDef> = Object.fromEntries(TABS.map((t) => [t.id, t]));

export function canonicalTab(id: string): string {
  return TAB_ALIASES[id] ?? id;
}
