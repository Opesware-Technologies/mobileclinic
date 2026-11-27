/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Global frosted-glass right-side Quick-View Slide-Over Drawer.
 * Opens instant clinical, pharmacy, diagnostic, billing, or alert context from any dashboard row or Ctrl+K search
 * without forcing the user to leave their current screen.
 */
import React, { useEffect, useState } from 'react';
import {
  X,
  ArrowUpRight,
  UserRound,
  Stethoscope,
  Pill,
  TestTube2,
  Receipt,
  BellRing,
  Clock,
  MapPin,
  CheckCircle2,
  FileText,
  Printer,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab, hasPermission } from '../../navigation/permissions';
import { TAB_BY_ID, canonicalTab } from '../../navigation/tabs';
import type { AppRole, Patient as UiPatient } from '../../types/index';
import { useModuleApi } from '../../api/moduleSource';
import { createPatientAccessApi } from '../../api/patientAccessApi';
import { toUiPatient } from '../../api/patientDataSource';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { toUiLabOrder, type DiagLabOrder } from '../../api/diagnosticsSource';
import { toProblemInfo } from '../../api/apiCommon';
import { Badge, Button, type BadgeTone } from './index';
import { PatientHealthSummary } from '../clinical/PatientHealthSummary';
import { PatientHistoryPdfModal } from '../PatientHistoryPdfModal';
import {
  BRAND_EMBLEM_WHITE,
  BRAND_LOGO_HORIZONTAL,
  BRAND_NAME,
  BRAND_SEAL,
} from '../../brand';

export type QuickViewKind = 'patient' | 'invoice' | 'lab' | 'prescription' | 'alert' | 'generic';

export interface QuickViewPayload {
  kind: QuickViewKind;
  id: string;
  title: string;
  subtitle?: string;
  badge?: { label: string; tone?: BadgeTone };
  targetTab?: string;
  targetLabel?: string;
  meta?: Array<{ label: string; value: string }>;
  notes?: string;
}

interface QuickViewDrawerProps {
  item: QuickViewPayload | null;
  language: string;
  onClose: () => void;
  onNavigate: (tab: string) => void;
  onOpenConsult?: (patientId: string) => void;
  roles?: readonly AppRole[];
}

const KIND_ICON: Record<QuickViewKind, React.ComponentType<{ className?: string; strokeWidth?: number }>> = {
  patient: UserRound,
  invoice: Receipt,
  lab: TestTube2,
  prescription: Pill,
  alert: BellRing,
  generic: FileText,
};

const formatXaf = (n: number) => `${Math.round(n).toLocaleString('en-US').replace(/,/g, ' ')} XAF`;

export const QuickViewDrawer: React.FC<QuickViewDrawerProps> = ({
  item,
  language,
  onClose,
  onNavigate,
  onOpenConsult,
  roles: rolesProp,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const [showEncounterSummary, setShowEncounterSummary] = useState(false);
  const [printToast, setPrintToast] = useState<string | null>(null);

  let contextRoles: readonly AppRole[] | null = null;
  try {
    contextRoles = useAuth().roles;
  } catch {
    contextRoles = null;
  }

  useEffect(() => {
    setShowEncounterSummary(false);
  }, [item?.id, item?.kind]);

  // Server mode (api.patient_access / api.diagnostics ON): the patient and the lab order are read from the server, never only from the
  // device copy, so a row from a server widget, the ED board or the top-bar search opens the right record. Device mode is unchanged.
  const patientsApi = useModuleApi('patient_access', createPatientAccessApi);
  const diagApi = useModuleApi('diagnostics', createDiagnosticsApi);
  const [serverLab, setServerLab] = useState<{ id: string; order: DiagLabOrder | null; error: string | null } | null>(null);
  const [serverPatient, setServerPatient] = useState<{ id: string; patient: UiPatient | null; error: string | null } | null>(null);
  const itemKind = item?.kind;
  const itemId = item?.id;
  useEffect(() => {
    if (itemKind !== 'lab' || !itemId || !diagApi) { setServerLab(null); return; }
    let live = true;
    setServerLab({ id: itemId, order: null, error: null });
    diagApi.getLabOrder(itemId).then(
      (o) => { if (live) setServerLab({ id: itemId, order: toUiLabOrder(o), error: null }); },
      (e) => { if (live) setServerLab({ id: itemId, order: null, error: toProblemInfo(e).message }); },
    );
    return () => { live = false; };
  }, [itemKind, itemId, diagApi]);
  const serverPatientId = itemKind === 'patient' ? itemId : itemKind === 'lab' ? serverLab?.order?.patientId : undefined;
  useEffect(() => {
    if (!serverPatientId || !patientsApi) { setServerPatient(null); return; }
    let live = true;
    setServerPatient({ id: serverPatientId, patient: null, error: null });
    patientsApi.getPatient(serverPatientId).then(
      (p) => { if (live) setServerPatient({ id: serverPatientId, patient: toUiPatient(p), error: null }); },
      (e) => { if (live) setServerPatient({ id: serverPatientId, patient: null, error: toProblemInfo(e).message }); },
    );
    return () => { live = false; };
  }, [serverPatientId, patientsApi]);

  useEffect(() => {
    if (!printToast) return;
    const timerId = window.setTimeout(() => setPrintToast(null), 4000);
    return () => window.clearTimeout(timerId);
  }, [printToast]);

  useEffect(() => {
    if (!item) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (showEncounterSummary) setShowEncounterSummary(false);
        else onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [item, onClose, showEncounterSummary]);

  if (!item) return null;

  const resolvedRoles: readonly AppRole[] | null = rolesProp ?? contextRoles;
  const roles: readonly AppRole[] = resolvedRoles ?? [];
  const hasVerifiedRoles = roles.length > 0;
  const isInvoiceView = item.kind === 'invoice';
  // Fail-closed: strictly verify user roles before displaying Open Consultation, Triage, or Print buttons
  const canOpenConsult = hasVerifiedRoles && canSeeTab(roles, 'consult');
  const canOpenTriage = hasVerifiedRoles && canSeeTab(roles, 'triage');
  const canPrint = hasVerifiedRoles && hasPermission(roles, 'can_print', offlineDb.getRbacRoleMatrix());
  // Explicitly hide PatientHealthSummary when quick-view payload kind is 'invoice' to prevent clinical PHI leakage
  const canViewClinicalPhi =
    !isInvoiceView &&
    (resolvedRoles === null ||
      (hasVerifiedRoles &&
        (canSeeTab(roles, 'consult') ||
          canSeeTab(roles, 'triage') ||
          canSeeTab(roles, 'ipd') ||
          canSeeTab(roles, 'lab') ||
          canSeeTab(roles, 'pharmacy'))));
  const canOpenBilling = hasVerifiedRoles && canSeeTab(roles, 'billing');
  const targetCandidate =
    item.targetTab && hasVerifiedRoles && canSeeTab(roles, item.targetTab) ? item.targetTab : undefined;
  const Icon = KIND_ICON[item.kind];

  const serverPatients = !!patientsApi;
  const serverPatientRecord = serverPatient && serverPatient.id === serverPatientId ? serverPatient : null;
  const serverPatientLoading = serverPatients && !!serverPatientId && !serverPatientRecord?.patient && !serverPatientRecord?.error;
  // Device mode: hydrate rich context from local clinical records. Server mode: the record read from the server only.
  const patient =
    item.kind === 'patient'
      ? serverPatients
        ? serverPatientRecord?.patient ?? undefined
        : offlineDb.getPatients().find((p) => p.id === item.id || p.fullName === item.title)
      : undefined;

  // The dedicated Triage / Open Consultation buttons already go there: no second button to the same screen.
  const coveredByDedicated =
    !!targetCandidate && !!patient && (
      (canonicalTab(targetCandidate) === 'triage' && canOpenTriage) ||
      (canonicalTab(targetCandidate) === 'consult' && canOpenConsult && !!onOpenConsult)
    );
  const allowedTargetTab = coveredByDedicated ? undefined : targetCandidate;
  // The button names the screen it really opens (never a caller label that may name another screen).
  const targetDef = allowedTargetTab ? TAB_BY_ID[canonicalTab(allowedTargetTab)] : undefined;
  const targetButtonLabel = targetDef
    ? tr(`Open ${targetDef.en.charAt(0).toLowerCase()}${targetDef.en.slice(1)}`, `Ouvrir : ${targetDef.fr.charAt(0).toLowerCase()}${targetDef.fr.slice(1)}`)
    : item.targetLabel || tr('Open Full Workspace', 'Ouvrir l’espace complet');

  // The device keeps encounters and invoices; in server mode they are not read here (the chart and billing screens have them).
  const patientEncounters = patient && !serverPatients
    ? offlineDb.getEncounters().filter((e) => e.patientId === patient.id).slice(0, 4)
    : [];

  const patientInvoices = patient && !serverPatients
    ? offlineDb.getInvoices().filter((inv) => inv.patientId === patient.id)
    : [];
  const unpaidBalance = patientInvoices.reduce((sum, inv) => sum + (inv.balanceDue ?? 0), 0);

  const invoice =
    item.kind === 'invoice'
      ? offlineDb.getInvoices().find((inv) => inv.id === item.id)
      : undefined;

  const serverLabRecord = serverLab && serverLab.id === item.id ? serverLab : null;
  const labOrder =
    item.kind === 'lab'
      ? diagApi
        ? serverLabRecord?.order ?? undefined
        : offlineDb.getLabOrders().find((o) => o.id === item.id)
      : undefined;
  const serverLoadError = (item.kind === 'lab' && diagApi ? serverLabRecord?.error : null) ?? (serverPatients ? serverPatientRecord?.error : null) ?? null;
  const serverLoading = (item.kind === 'lab' && !!diagApi && !serverLabRecord?.order && !serverLabRecord?.error) || (item.kind === 'patient' && serverPatientLoading);

  // Never hydrate linked clinical patient records when viewing an invoice quick-view
  const linkedPatient = isInvoiceView
    ? undefined
    : patient ??
      (labOrder
        ? serverPatients
          ? serverPatientRecord?.patient ?? undefined
          : offlineDb.getPatients().find((p) => p.id === labOrder.patientId || p.clinicNumber === labOrder.clinicNumber)
        : undefined);

  const stockLot =
    item.kind === 'prescription'
      ? offlineDb.getInventory().find((s) => s.id === item.id)
      : undefined;

  const alertRecord =
    item.kind === 'alert'
      ? offlineDb.getPublicHealthAlerts().find((a) => a.id === item.id)
      : undefined;

  const go = (tab: string) => {
    onNavigate(tab);
    onClose();
  };

  const renderPatientHealthSummary = (
    targetPatient: typeof patient,
    compact = false,
  ): React.ReactNode => {
    if (item.kind === 'invoice' || invoice || !targetPatient || !canViewClinicalPhi) {
      return null;
    }
    return compact ? (
      <div className="pt-2 border-t border-slate-200/70">
        <PatientHealthSummary patient={targetPatient} language={language} onNavigate={go} compact />
      </div>
    ) : (
      <PatientHealthSummary patient={targetPatient} language={language} onNavigate={go} />
    );
  };

  const summaryPatient = !isInvoiceView && canViewClinicalPhi ? (patient ?? linkedPatient) : undefined;

  const notifySentToPrinter = (isEncounter: boolean) => {
    setPrintToast(
      isEncounter
        ? tr('Encounter summary sent to printer.', 'Résumé de consultation envoyé à l’imprimante.')
        : tr('Summary sent to printer.', 'Résumé envoyé à l’imprimante.'),
    );
  };

  const handleOpenPrintPreview = () => {
    if (!canPrint) return;
    setShowEncounterSummary(true);
  };

  const handleConfirmGenericPrint = () => {
    if (!canPrint) return;
    try {
      window.print();
    } catch {
      // Sandbox environments may block native print dialog; still show feedback.
    }
    notifySentToPrinter(false);
  };

  return (
    <>
      <div
        className="fixed inset-0 z-50 flex justify-end bg-slate-950/30 backdrop-blur-[2px]"
        onClick={(e) => {
          if (e.target === e.currentTarget) onClose();
        }}
      >
        <aside
          role="dialog"
          aria-modal="true"
          aria-label={item.title}
          data-testid="quick-view-drawer"
          className={`relative flex flex-col w-full max-w-md h-full bg-white/95 backdrop-blur-xl border-l border-slate-200/90 shadow-2xl ${
            showEncounterSummary ? 'no-print' : 'print-document-container'
          }`}
        >
          {/* Drawer Header */}
          <div className="shrink-0 px-5 py-4 border-b border-slate-200/80 flex items-start justify-between gap-3 bg-white/80">
            <div className="flex items-start gap-3 min-w-0">
              <span
                aria-hidden="true"
                className="w-10 h-10 rounded-xl bg-[#1d4f91]/10 text-[#1d4f91] inline-flex items-center justify-center shrink-0"
              >
                <Icon className="w-5 h-5" strokeWidth={1.75} />
              </span>
              <div className="min-w-0">
                <div className="flex items-center gap-2 flex-wrap">
                  <h2 className="text-base font-semibold text-slate-900 truncate">{item.title}</h2>
                  {item.badge && <Badge tone={item.badge.tone}>{item.badge.label}</Badge>}
                </div>
                {item.subtitle && <p className="text-xs text-slate-500 mt-0.5 truncate">{item.subtitle}</p>}
              </div>
            </div>
            <div className="flex items-center gap-1 shrink-0">
              {canPrint && (
                <button
                  type="button"
                  data-testid="quick-view-print-btn"
                  onClick={handleOpenPrintPreview}
                  aria-label={
                    summaryPatient
                      ? tr('Preview & print encounter summary', 'Aperçu et impression du résumé de consultation')
                      : tr('Preview & print summary', 'Aperçu et impression du résumé')
                  }
                  title={
                    summaryPatient
                      ? tr('Preview & print patient encounter summary', 'Prévisualiser et imprimer le résumé de consultation')
                      : tr('Preview & print summary', 'Prévisualiser et imprimer le résumé')
                  }
                  className="h-9 px-2.5 inline-flex items-center gap-1.5 rounded-lg text-slate-600 hover:bg-slate-100 hover:text-slate-900 transition-colors text-xs font-semibold cursor-pointer"
                >
                  <Printer className="w-4 h-4 text-[#1d4f91]" />
                  <span className="hidden sm:inline">{tr('Print', 'Imprimer')}</span>
                </button>
              )}
              <button
                type="button"
                onClick={onClose}
                aria-label={tr('Close quick view', 'Fermer l’aperçu rapide')}
                className="w-9 h-9 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 hover:text-slate-800 transition-colors cursor-pointer shrink-0"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          </div>

        {/* Drawer Body */}
        <div className="flex-1 overflow-y-auto p-5 space-y-5 text-sm">
          {serverLoading && (
            <p role="status" className="text-xs text-slate-500" data-testid="quick-view-loading">
              {tr('Loading the record from the server…', 'Chargement du dossier depuis le serveur…')}
            </p>
          )}
          {serverLoadError && (
            <p role="alert" className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900" data-testid="quick-view-load-error">
              {tr('Could not load this record from the server.', 'Impossible de charger ce dossier depuis le serveur.')} {serverLoadError}
            </p>
          )}
          {/* Patient Rich Context */}
          {patient && (
            <>
              <div className="grid grid-cols-2 gap-3">
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('Clinic ID', 'N° Dossier')}</span>
                  <span className="font-semibold text-slate-900 tabular-nums">{patient.clinicNumber}</span>
                </div>
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('Age / Gender', 'Âge / Sexe')}</span>
                  <span className="font-semibold text-slate-900 tabular-nums">
                    {patient.age} {tr('yrs', 'ans')} · {patient.gender}
                  </span>
                </div>
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3 flex items-center gap-2">
                  <MapPin className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
                  <div className="min-w-0">
                    <span className="text-xs text-slate-500 block">{tr('Location', 'Localité')}</span>
                    <span className="font-medium text-slate-800 truncate block">{patient.village || '—'}</span>
                  </div>
                </div>
                {canOpenBilling && !serverPatients && (
                  <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                    <span className="text-xs text-slate-500 block">{tr('Open Balance', 'Solde ouvert')}</span>
                    <span
                      className={`font-semibold tabular-nums ${unpaidBalance > 0 ? 'text-amber-700' : 'text-emerald-700'}`}
                    >
                      {formatXaf(unpaidBalance)}
                    </span>
                  </div>
                )}
              </div>

              {/* Full Patient Health Summary: restricted to clinical roles and explicitly returns null on invoice quick-views */}
              {renderPatientHealthSummary(patient)}

              {canViewClinicalPhi && !serverPatients && (
                <div className="space-y-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                    {tr('Recent Clinical Encounters', 'Consultations récentes')}
                  </h3>
                  {patientEncounters.length === 0 ? (
                    <p className="text-xs text-slate-500 rounded-xl border border-dashed border-slate-200 p-3">
                      {tr('No prior encounters recorded on this device.', 'Aucune consultation précédente sur cet appareil.')}
                    </p>
                  ) : (
                    <ul className="divide-y divide-slate-100 rounded-xl border border-slate-200/80 bg-white">
                      {patientEncounters.map((enc) => (
                        <li key={enc.id} className="px-3.5 py-2.5 flex items-start justify-between gap-2">
                          <div className="min-w-0">
                            <p className="text-sm font-medium text-slate-900 truncate">
                              {enc.primaryDiagnosis || enc.chiefComplaint}
                            </p>
                            <p className="text-xs text-slate-500 truncate">{enc.chiefComplaint}</p>
                          </div>
                          <span className="text-xs text-slate-400 tabular-nums shrink-0">{enc.date}</span>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              )}
            </>
          )}

          {/* Invoice Rich Context */}
          {invoice && (
            <div className="space-y-4">
              <div className="grid grid-cols-2 gap-3">
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('Total Amount', 'Montant total')}</span>
                  <span className="font-semibold text-slate-900 tabular-nums">{formatXaf(invoice.totalAmount)}</span>
                </div>
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('Balance Due', 'Reste à payer')}</span>
                  <span
                    className={`font-semibold tabular-nums ${invoice.balanceDue > 0 ? 'text-amber-700' : 'text-emerald-700'}`}
                  >
                    {formatXaf(invoice.balanceDue)}
                  </span>
                </div>
              </div>
              <div className="rounded-xl border border-slate-200/80 bg-white divide-y divide-slate-100">
                <div className="px-3.5 py-2.5 flex justify-between text-xs">
                  <span className="text-slate-500">{tr('Invoice #', 'Facture N°')}</span>
                  <span className="font-medium text-slate-900 tabular-nums">{invoice.id}</span>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between text-xs">
                  <span className="text-slate-500">{tr('Status', 'Statut')}</span>
                  <Badge tone={invoice.status === 'paid' ? 'ok' : invoice.status === 'unpaid' ? 'danger' : 'warn'}>
                    {invoice.status}
                  </Badge>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between text-xs">
                  <span className="text-slate-500">{tr('Due Date', 'Échéance')}</span>
                  <span className="font-medium text-slate-800 tabular-nums">{invoice.dueDate}</span>
                </div>
              </div>
            </div>
          )}

          {/* Lab Order Rich Context */}
          {labOrder && (
            <div className="space-y-3">
              <div className="rounded-xl border border-slate-200/80 bg-white divide-y divide-slate-100 text-xs">
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Test', 'Analyse')}</span>
                  <span className="font-semibold text-slate-900">{labOrder.testName}</span>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Patient', 'Patient')}</span>
                  <span className="font-medium text-slate-800">{labOrder.patientName}</span>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Specimen', 'Prélèvement')}</span>
                  <Badge tone={labOrder.specimenStatus === 'completed' ? 'ok' : 'info'}>
                    {labOrder.specimenStatus}
                  </Badge>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Status', 'Statut')}</span>
                  <Badge tone={labOrder.status === 'completed' ? 'ok' : 'warn'}>{labOrder.status}</Badge>
                </div>
              </div>
              {!patient && renderPatientHealthSummary(linkedPatient, true)}
            </div>
          )}

          {/* Pharmacy Stock Lot Rich Context */}
          {stockLot && (
            <div className="space-y-3">
              <div className="grid grid-cols-2 gap-3">
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('On-Hand Qty', 'Quantité en stock')}</span>
                  <span
                    className={`text-lg font-semibold tabular-nums ${
                      stockLot.stockQuantity <= stockLot.minThreshold ? 'text-amber-700' : 'text-slate-900'
                    }`}
                  >
                    {stockLot.stockQuantity} {stockLot.unit}
                  </span>
                </div>
                <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3">
                  <span className="text-xs text-slate-500 block">{tr('Min Threshold', 'Seuil minimal')}</span>
                  <span className="text-lg font-semibold tabular-nums text-slate-900">{stockLot.minThreshold}</span>
                </div>
              </div>
              <div className="rounded-xl border border-slate-200/80 bg-white divide-y divide-slate-100 text-xs">
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Batch / Lot', 'Lot')}</span>
                  <span className="font-mono text-slate-900">{stockLot.batchNumber}</span>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Expiry Date (FEFO)', 'Date d’expiration')}</span>
                  <span className="font-medium text-slate-900 tabular-nums">{stockLot.expiryDate}</span>
                </div>
                <div className="px-3.5 py-2.5 flex justify-between">
                  <span className="text-slate-500">{tr('Category', 'Catégorie')}</span>
                  <span className="text-slate-800">{stockLot.category}</span>
                </div>
              </div>
            </div>
          )}

          {/* Alert Rich Context */}
          {alertRecord && (
            <div className="space-y-3">
              <div className="rounded-xl border border-amber-200 bg-amber-50/70 p-3.5 space-y-1.5">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-amber-900">{alertRecord.category}</span>
                  <Badge tone={alertRecord.severity === 'critical' || alertRecord.severity === 'high' ? 'danger' : 'warn'}>
                    {alertRecord.severity}
                  </Badge>
                </div>
                <p className="text-sm text-slate-800 leading-relaxed">{alertRecord.description}</p>
              </div>
            </div>
          )}

          {/* Structured Metadata Fallback / Supplement */}
          {item.meta && item.meta.length > 0 && (
            <div className="rounded-xl border border-slate-200/80 bg-white divide-y divide-slate-100 text-xs">
              {item.meta.map((m) => (
                <div key={m.label} className="px-3.5 py-2.5 flex items-center justify-between gap-3">
                  <span className="text-slate-500">{m.label}</span>
                  <span className="font-medium text-slate-900 text-right tabular-nums">{m.value}</span>
                </div>
              ))}
            </div>
          )}

          {item.notes && (
            <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-3.5 text-xs text-slate-700 leading-relaxed">
              {item.notes}
            </div>
          )}

          {!serverLoading && !serverLoadError && !patient && !invoice && !labOrder && !stockLot && !alertRecord && (!item.meta || item.meta.length === 0) && (
            <div className="rounded-xl border border-slate-200/80 bg-slate-50/70 p-4 flex items-center gap-3 text-xs text-slate-600">
              <Clock className="w-4 h-4 text-[#1d4f91] shrink-0" strokeWidth={1.75} />
              <span>
                {tr(
                  'Live record summary from the active queue. Open the full workspace below to inspect or take action.',
                  'Résumé en direct depuis la file active. Ouvrez l’espace complet ci-dessous pour consulter ou agir.',
                )}
              </span>
            </div>
          )}
        </div>

        {/* Footer Quick Actions (strictly RBAC-filtered) */}
        <div className="shrink-0 px-5 py-4 border-t border-slate-200/80 bg-white/90 flex flex-wrap items-center gap-2">
          {patient && onOpenConsult && canOpenConsult && (
            <Button
              tone="primary"
              size="md"
              className="flex-1 whitespace-nowrap"
              onClick={() => {
                onOpenConsult(patient.id);
                onClose();
              }}
            >
              <Stethoscope className="w-4 h-4" strokeWidth={1.75} />
              {tr('Open Consultation', 'Ouvrir consultation')}
            </Button>
          )}
          {patient && canOpenTriage && (
            <Button tone="plain" size="md" className="whitespace-nowrap" onClick={() => go('triage')}>
              {tr('Triage', 'Triage')}
            </Button>
          )}
          {allowedTargetTab && (
            <Button
              tone={patient && onOpenConsult && canOpenConsult ? 'plain' : 'primary'}
              size="md"
              className={patient && onOpenConsult && canOpenConsult ? 'whitespace-nowrap' : 'flex-1 whitespace-nowrap'}
              onClick={() => go(allowedTargetTab)}
            >
              <span>{targetButtonLabel}</span>
              <ArrowUpRight className="w-4 h-4" strokeWidth={1.75} />
            </Button>
          )}
          {!allowedTargetTab && !(patient && (canOpenConsult || canOpenTriage)) && (
            <Button tone="plain" size="md" className="w-full" onClick={onClose}>
              <CheckCircle2 className="w-4 h-4" strokeWidth={1.75} />
              {tr('Done', 'Fermer')}
            </Button>
          )}
        </div>
        </aside>
      </div>

      {canPrint && showEncounterSummary && summaryPatient && (
        <div className="relative z-[60]" data-testid="quick-view-print-preview">
          <div data-testid="quick-view-encounter-summary-modal">
            <PatientHistoryPdfModal
              patient={summaryPatient}
              encounters={offlineDb.getEncounters()}
              followUps={offlineDb.getFollowUps()}
              language={fr ? 'fr' : 'en'}
              onClose={() => setShowEncounterSummary(false)}
              onPrinted={() => notifySentToPrinter(true)}
            />
          </div>
        </div>
      )}

      {canPrint && showEncounterSummary && !summaryPatient && (
        <div
          className="fixed inset-0 z-[60] flex items-center justify-center p-4 bg-slate-950/55 backdrop-blur-[2px]"
          data-testid="quick-view-print-preview"
          onClick={(e) => {
            if (e.target === e.currentTarget) setShowEncounterSummary(false);
          }}
        >
          <div
            role="dialog"
            aria-modal="true"
            aria-label={tr('Pre-Print Preview', 'Aperçu avant impression')}
            className="w-full max-w-2xl rounded-2xl bg-white border border-slate-200 shadow-2xl flex flex-col max-h-[90vh] print-document-container"
          >
            <div className="no-print px-5 py-4 border-b border-slate-200 flex items-center justify-between gap-3 bg-slate-50 rounded-t-2xl">
              <div className="min-w-0">
                <div className="flex items-center gap-2 flex-wrap">
                  <h3 className="text-sm sm:text-base font-semibold text-slate-900 truncate">{item.title}</h3>
                  <span className="text-xs font-semibold px-2 py-0.5 rounded bg-[#1d4f91]/10 text-[#1d4f91] border border-[#1d4f91]/20">
                    {tr('Pre-Print Preview', 'Aperçu avant impression')}
                  </span>
                </div>
                <p className="text-xs text-slate-500 mt-0.5">
                  {tr('Verify document contents before sending to the printer.', 'Vérifiez le contenu avant de lancer l’impression.')}
                </p>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <Button
                  tone="primary"
                  size="sm"
                  data-testid="quick-view-confirm-print-btn"
                  onClick={handleConfirmGenericPrint}
                >
                  <Printer className="w-4 h-4" strokeWidth={1.75} />
                  {tr('Confirm & Print', 'Confirmer et imprimer')}
                </Button>
                <button
                  type="button"
                  onClick={() => setShowEncounterSummary(false)}
                  aria-label={tr('Close preview', 'Fermer l’aperçu')}
                  className="w-8 h-8 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-200/70 hover:text-slate-800 cursor-pointer"
                >
                  <X className="w-4 h-4" />
                </button>
              </div>
            </div>

            <div className="relative p-6 overflow-y-auto text-sm text-slate-800">
              <div
                aria-hidden="true"
                className="pointer-events-none select-none absolute inset-0 flex items-center justify-center overflow-hidden"
              >
                <img
                  src={BRAND_EMBLEM_WHITE}
                  alt=""
                  referrerPolicy="no-referrer"
                  className="w-64 h-64 object-contain brightness-0 opacity-[0.045]"
                />
              </div>

              <div className="relative z-10 space-y-4">
              <div className="border-b-2 border-[#10345F] pb-3 flex items-start justify-between gap-4">
                <div className="space-y-1.5">
                  <img
                    src={BRAND_LOGO_HORIZONTAL}
                    alt={`${BRAND_NAME} Integrated Healthcare Information System`}
                    referrerPolicy="no-referrer"
                    className="h-7 w-auto object-contain"
                  />
                  <h4 className="text-lg font-bold text-slate-900">{item.title}</h4>
                  {item.subtitle && <p className="text-xs text-slate-500 mt-0.5">{item.subtitle}</p>}
                </div>
                <div className="flex flex-col items-end gap-1.5 shrink-0">
                  <img
                    src={BRAND_SEAL}
                    alt={`${BRAND_NAME} Official Seal`}
                    referrerPolicy="no-referrer"
                    className="w-10 h-10 object-contain"
                  />
                  <span className="text-xs text-slate-500 tabular-nums">
                    {new Date().toLocaleDateString(fr ? 'fr-FR' : 'en-GB')}
                  </span>
                </div>
              </div>

              {invoice && (
                <div className="grid grid-cols-2 gap-3 text-xs">
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Invoice #', 'Facture N°')}</span>
                    <span className="font-semibold text-slate-900 tabular-nums">{invoice.id}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Status', 'Statut')}</span>
                    <span className="font-semibold text-slate-900 uppercase">{invoice.status}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Total Amount', 'Montant total')}</span>
                    <span className="font-semibold text-slate-900 tabular-nums">{formatXaf(invoice.totalAmount)}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Balance Due', 'Reste à payer')}</span>
                    <span className="font-semibold text-slate-900 tabular-nums">{formatXaf(invoice.balanceDue)}</span>
                  </div>
                </div>
              )}

              {stockLot && (
                <div className="grid grid-cols-2 gap-3 text-xs">
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Batch / Lot', 'Lot')}</span>
                    <span className="font-mono font-semibold text-slate-900">{stockLot.batchNumber}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('On-Hand Qty', 'Quantité en stock')}</span>
                    <span className="font-semibold text-slate-900 tabular-nums">{stockLot.stockQuantity} {stockLot.unit}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Expiry Date (FEFO)', 'Date d’expiration')}</span>
                    <span className="font-semibold text-slate-900 tabular-nums">{stockLot.expiryDate}</span>
                  </div>
                  <div className="rounded-lg border border-slate-200 p-3">
                    <span className="text-slate-500 block">{tr('Category', 'Catégorie')}</span>
                    <span className="font-semibold text-slate-900">{stockLot.category}</span>
                  </div>
                </div>
              )}

              {alertRecord && (
                <div className="rounded-lg border border-amber-200 bg-amber-50/60 p-3.5 space-y-1">
                  <p className="text-xs font-semibold uppercase text-amber-900">
                    {alertRecord.category} · {alertRecord.severity}
                  </p>
                  <p className="text-sm text-slate-800">{alertRecord.description}</p>
                </div>
              )}

              {item.meta && item.meta.length > 0 && (
                <div className="rounded-lg border border-slate-200 divide-y divide-slate-100 text-xs">
                  {item.meta.map((m) => (
                    <div key={m.label} className="px-3.5 py-2 flex items-center justify-between gap-3">
                      <span className="text-slate-500">{m.label}</span>
                      <span className="font-medium text-slate-900 tabular-nums">{m.value}</span>
                    </div>
                  ))}
                </div>
              )}

              {item.notes && (
                <div className="rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs text-slate-700">
                  {item.notes}
                </div>
              )}
              </div>
            </div>
          </div>
        </div>
      )}

      {printToast && (
        <div
          role="status"
          aria-live="polite"
          data-testid="quick-view-print-toast"
          className="no-print fixed bottom-5 right-5 z-[70] flex items-center gap-2.5 rounded-xl border border-emerald-200 bg-emerald-950/95 text-white px-4 py-3 shadow-xl text-xs font-medium"
        >
          <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" aria-hidden="true" />
          <span>{printToast}</span>
          <button
            type="button"
            onClick={() => setPrintToast(null)}
            aria-label={tr('Dismiss notification', 'Fermer la notification')}
            className="ml-1 text-emerald-200 hover:text-white cursor-pointer"
          >
            <X className="w-3.5 h-3.5" />
          </button>
        </div>
      )}
    </>
  );
};
