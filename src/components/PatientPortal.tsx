/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Patient Portal & Self-Intake Kiosk
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  Heart,
  Pill,
  Calendar,
  Search,
  CheckCircle2,
  Clock,
  Sun,
  Sunset,
  Moon,
  MapPin,
  ClipboardCheck,
  ShieldCheck,
  User,
  ArrowRight,
  AlertTriangle,
  Bell,
  CalendarClock,
  AlertCircle,
  QrCode,
  CreditCard,
  Smartphone,
  Printer,
  FileText,
  X,
} from 'lucide-react';
import { Language, Patient, ClinicalEncounter, BillingInvoice, MobileMoneyProvider } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { useServerLedger, GATEWAY_REFUSED } from '../api/gatewayRefusal';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi } from '../api/moduleSource';
import { createRevenueCycleApi, type Payment } from '../api/revenueCycleApi';
import { newIdempotencyKey } from '../api/apiCommon';
import { gatewayT } from '../i18n/gatewayScreens';
import { VitalsTrendChart } from './VitalsTrendChart.tsx';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';

interface PatientPortalProps {
  language: Language;
  onDataMutated: () => void;
}

export const PatientPortal: React.FC<PatientPortalProps> = ({
  language,
  onDataMutated,
}) => {
  const t = translations[language];

  const serverLedger = useServerLedger();
  const rcApi = useModuleApi('revenue_cycle', createRevenueCycleApi);
  const gt = gatewayT(language);
  const [momoRef, setMomoRef] = useState('');
  const [manualMsg, setManualMsg] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [momoProof, setMomoProof] = useState('');
  const [manualPayment, setManualPayment] = useState<Payment | null>(null);
  const manualKey = React.useRef<string | null>(null);
  const [gatewayRefused, setGatewayRefused] = useState(false);
  const [searchKey, setSearchKey] = useState('');
  const [activePatient, setActivePatient] = useState<Patient | null>(null);
  const [patientEncounters, setPatientEncounters] = useState<ClinicalEncounter[]>([]);
  const [searchPerformed, setSearchPerformed] = useState(false);
  const [showQRModal, setShowQRModal] = useState(false);

  // Self-Intake State
  const [showSelfIntake, setShowSelfIntake] = useState(false);
  const [intakeName, setIntakeName] = useState('');
  const [intakeAge, setIntakeAge] = useState<number>(28);
  const [intakeGender, setIntakeGender] = useState<'male' | 'female' | 'other'>('female');
  const [intakeVillage, setIntakeVillage] = useState('');
  const [intakePhone, setIntakePhone] = useState('');
  const [intakeReason, setIntakeReason] = useState('');
  const [intakePain, setIntakePain] = useState<number>(4);
  const [intakeDuration, setIntakeDuration] = useState<number>(3);
  const [intakeDurationUnit, setIntakeDurationUnit] = useState<'hours' | 'days' | 'weeks'>('days');
  const [intakePriorMeds, setIntakePriorMeds] = useState(false);
  const [intakeMedDetails, setIntakeMedDetails] = useState('');
  const [intakeSuccess, setIntakeSuccess] = useState(false);
  const [alertToast, setAlertToast] = useState<string | null>(null);

  const [payingInvoiceId, setPayingInvoiceId] = useState<string | null>(null);
  const [momoProvider, setMomoProvider] = useState<MobileMoneyProvider>('MTN MoMo');
  const [momoPhone, setMomoPhone] = useState('+237 677-412-890');
  const [portalTick, setPortalTick] = useState(0);
  const [viewingReceiptInvoice, setViewingReceiptInvoice] = useState<BillingInvoice | null>(null);

  const allPatients = offlineDb.getPatients();

  const selectPatientProfile = (found: Patient) => {
    setSearchKey(found.clinicNumber);
    setSearchPerformed(true);
    setActivePatient(found);
    setMomoPhone(found.phone || '+237 677-412-890');
    const encounters = offlineDb.getEncounters().filter((enc) => enc.patientId === found.id);
    setPatientEncounters(encounters);
  };

  const handleConfirmFollowUp = (followUpId: string) => {
    offlineDb.updateFollowUpStatus(followUpId, 'contacted', 'Patient confirmed attendance via Patient Portal');
    onDataMutated();
    setPortalTick((t) => t + 1);
    setAlertToast(`${t.confirmVisit} — Attendance registered for next mobile clinic!`);
    setTimeout(() => setAlertToast(null), 3500);
  };

  const handleRequestRefill = (medicationName: string) => {
    if (activePatient) {
      offlineDb.logSms({
        patientId: activePatient.id,
        phone: activePatient.phone,
        message: `Patient Portal Refill Request: ${activePatient.fullName} (${activePatient.clinicNumber}) requested refill for ${medicationName}.`,
        type: 'medication_alert',
        status: 'delivered',
      });
      onDataMutated();
    }
    setAlertToast(`${t.refillRequestedMsg} (${medicationName})`);
    setTimeout(() => setAlertToast(null), 3500);
  };

  /**
   * API mode: manual MTN/Orange entry through main's money rules (W4): the payment is recorded on the invoice with the operator
   * transaction reference (duplicate-checked) and its proofReference; it stays unreconciled until a cashier reconciles it against
   * the operator statement (POST /payments/{id}/reconciliation, MoneyControlsController). No gateway log is written here.
   */
  const handleManualEntry = async (inv: BillingInvoice) => {
    if (!rcApi) return;
    const ref = momoRef.trim(); const proof = momoProof.trim();
    if (!ref) { setManualMsg({ kind: 'err', text: gt('A transaction reference is required.') }); return; }
    if (!proof) { setManualMsg({ kind: 'err', text: gt('A proof (SMS text or receipt number) is required.') }); return; }
    const balance = Math.max(0, Math.round(inv.balanceDue));
    if (balance <= 0) return;
    manualKey.current = manualKey.current ?? newIdempotencyKey(); // same key on retry: never record the money twice
    try {
      const pay = await rcApi.recordPayment(inv.id, { amount: balance, method: 'mobile_money', provider: momoProvider, reference: ref, proofReference: proof }, manualKey.current);
      manualKey.current = null;
      setManualPayment(pay);
      setManualMsg({ kind: 'ok', text: gt('Recorded with reference {ref}. Status: pending reconciliation. A cashier must reconcile it against the operator statement.').replace('{ref}', ref) });
      setMomoRef(''); setMomoProof('');
    } catch { setManualMsg({ kind: 'err', text: gt('Server unreachable or refused. Nothing was recorded.') }); }
  };

  const handlePayPatientInvoice = (inv: BillingInvoice) => {
    if (rcApi) { void handleManualEntry(inv); return; }
    if (serverLedger) { setGatewayRefused(true); return; } // D158: no gateway API; never record an offline payment
    const balance = Math.max(0, inv.balanceDue);
    if (balance <= 0) return;

    const txRef = `${momoProvider === 'MTN MoMo' ? 'MTN-PORTAL' : 'OM-PORTAL'}-${Date.now().toString().slice(-6)}`;
    offlineDb.recordPayment({
      invoiceId: inv.id,
      amount: balance,
      method: 'mobile_money',
      provider: momoProvider,
      reference: txRef,
      recordedBy: 'Patient Self-Service Portal',
    });

    offlineDb.recordGatewayLog({
      provider: momoProvider,
      scope: 'hospital_collection',
      endpoint:
        momoProvider === 'MTN MoMo'
          ? 'POST /collection/v1_0/requesttopay (Patient Portal)'
          : 'POST /orange-money-webpay/cm/v1/webpayment (Patient Portal)',
      httpStatus: 200,
      phone: momoPhone,
      amount: balance,
      reference: txRef,
      transactionStatus: 'SUCCESSFUL',
      rawResponseSnippet: `{"status":"SUCCESSFUL","financialTransactionId":"${txRef}","payer":"${momoPhone}"}`,
    });

    setPayingInvoiceId(null);
    setPortalTick((t) => t + 1);
    onDataMutated();
    setAlertToast(`Payment of ${balance.toLocaleString()} XAF confirmed via ${momoProvider} (${txRef}).`);
    setTimeout(() => setAlertToast(null), 4000);
  };

  const handleLookup = (e: React.FormEvent) => {
    e.preventDefault();
    setSearchPerformed(true);
    const q = searchKey.trim().toLowerCase();
    if (!q) return;

    const patients = offlineDb.getPatients();
    const found = patients.find(
      (p) =>
        p.clinicNumber.toLowerCase().includes(q) ||
        p.phone.replace(/[^0-9]/g, '').includes(q.replace(/[^0-9]/g, '')) ||
        p.fullName.toLowerCase().includes(q)
    );

    if (found) {
      selectPatientProfile(found);
    } else {
      setActivePatient(null);
      setPatientEncounters([]);
    }
  };

  const handleSelfIntakeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!intakeName.trim() || !intakeVillage.trim() || !intakeReason.trim()) return;

    // 1. Create patient record
    const patient = offlineDb.createPatient({
      fullName: intakeName.trim(),
      age: Number(intakeAge) || 25,
      gender: intakeGender,
      phone: intakePhone.trim() || 'N/A',
      village: intakeVillage.trim(),
      knownAllergies: ['None declared at self-kiosk'],
      chronicConditions: [],
    });

    // 2. Create preconsult record
    offlineDb.createPreconsult(
      {
        patientId: patient.id,
        patientName: patient.fullName,
        clinicNumber: patient.clinicNumber,
        reasonForVisit: intakeReason.trim(),
        symptoms: ['Reported via Self-Intake Kiosk'],
        durationValue: Number(intakeDuration) || 1,
        durationUnit: intakeDurationUnit,
        tookPriorMedication: intakePriorMeds,
        priorMedicationDetails: intakePriorMeds ? intakeMedDetails.trim() : undefined,
        painScore: intakePain,
      },
      undefined,
      'Self-Intake Kiosk'
    );

    onDataMutated();
    setIntakeSuccess(true);
    setActivePatient(patient);
  };

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 py-8 space-y-8">
      {gatewayRefused && (
        <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{GATEWAY_REFUSED}</div>
      )}
      {/* Banner */}
      <div className="text-center space-y-2">
        <div className="w-12 h-12 rounded-2xl bg-teal-600 text-white flex items-center justify-center mx-auto shadow-sm">
          <Heart className="w-6 h-6" />
        </div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
          {t.patientPortalTitle}
        </h1>
        <p className="text-sm text-slate-500 max-w-md mx-auto">
          {t.patientPortalSubtitle}
        </p>
      </div>

      {/* Action Switch: Look Up Records or Start Self-Intake */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <button
          onClick={() => {
            setShowSelfIntake(false);
            setIntakeSuccess(false);
          }}
          className={`p-5 rounded-2xl border text-left transition-all ${
            !showSelfIntake
              ? 'border-teal-600 bg-teal-50/50 dark:bg-teal-950/20 shadow-xs'
              : 'border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300'
          }`}
        >
          <Search className="w-6 h-6 text-teal-600 mb-2" />
          <div className="font-bold text-slate-900 dark:text-white text-base">
            Check My Medical Record
          </div>
          <div className="text-xs text-slate-500 mt-1">
            View prescribed medicines, instructions, and next clinic dates.
          </div>
        </button>

        <button
          onClick={() => {
            setShowSelfIntake(true);
            setIntakeSuccess(false);
          }}
          className={`p-5 rounded-2xl border text-left transition-all ${
            showSelfIntake
              ? 'border-teal-600 bg-teal-50/50 dark:bg-teal-950/20 shadow-xs'
              : 'border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 hover:border-slate-300'
          }`}
        >
          <ClipboardCheck className="w-6 h-6 text-teal-600 mb-2" />
          <div className="font-bold text-slate-900 dark:text-white text-base">
            {t.startSelfIntake}
          </div>
          <div className="text-xs text-slate-500 mt-1">
            {t.selfIntakePrompt}
          </div>
        </button>
      </div>

      {!showSelfIntake ? (
        /* Path A: Lookup Records */
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs">
            <form onSubmit={handleLookup} className="space-y-4">
              <label className="block text-xs font-semibold text-slate-700 dark:text-slate-300">
                {t.enterClinicIdOrPhone}
              </label>
              <div className="flex gap-2">
                <input
                  type="text"
                  required
                  value={searchKey}
                  onChange={(e) => setSearchKey(e.target.value)}
                  placeholder="e.g. MC-2026-081 or phone number"
                  className="flex-1 px-4 py-2.5 text-sm rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500"
                />
                <button
                  type="submit"
                  className="px-6 py-2.5 rounded-xl bg-teal-600 hover:bg-teal-700 text-white font-semibold text-xs transition-colors shrink-0 shadow-xs cursor-pointer"
                >
                  {t.lookup}
                </button>
              </div>
              <div className="pt-2 flex flex-wrap items-center gap-2">
                <span className="text-[11px] font-semibold text-slate-400">
                  Quick Kiosk Patient Profiles:
                </span>
                {allPatients.slice(0, 4).map((pat) => (
                  <button
                    key={pat.id}
                    type="button"
                    onClick={() => selectPatientProfile(pat)}
                    className={`px-2.5 py-1 rounded-lg border text-[11px] font-semibold transition cursor-pointer ${
                      activePatient?.id === pat.id
                        ? 'border-teal-600 bg-teal-50 dark:bg-teal-950/60 text-teal-800 dark:text-teal-300'
                        : 'border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/60 text-slate-700 dark:text-slate-300 hover:border-teal-500'
                    }`}
                  >
                    {pat.fullName} ({pat.clinicNumber})
                  </button>
                ))}
              </div>
            </form>
          </div>

          {/* Results Card */}
          {searchPerformed && !activePatient && (
            <div className="p-8 text-center bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 text-xs text-slate-500">
              No matching clinical record found. Please verify your clinic number (e.g. MC-2026-081) or speak with a field nurse.
            </div>
          )}

          {activePatient && (
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 border border-slate-200 dark:border-slate-800 shadow-xs space-y-6">
              {/* Patient Header */}
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
                <div>
                  <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                    {activePatient.fullName}
                  </h2>
                  <div className="text-xs text-slate-500 dark:text-slate-400 mt-1">
                    <span>Expediente: {activePatient.clinicNumber}</span>
                    <span className="mx-2">·</span>
                    <span>{activePatient.village}</span>
                    <span className="mx-2">·</span>
                    <span>{activePatient.age} yrs</span>
                  </div>
                </div>

                <div className="flex items-center gap-2 self-start sm:self-auto">
                  <button
                    type="button"
                    onClick={() => setShowQRModal(true)}
                    className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-teal-50 dark:bg-teal-950/60 border border-teal-200 dark:border-teal-800 text-teal-700 dark:text-teal-300 hover:bg-teal-100 dark:hover:bg-teal-900/60 text-xs font-semibold transition-colors shadow-2xs"
                  >
                    <QrCode className="w-3.5 h-3.5" />
                    <span>QR Health Pass</span>
                  </button>
                  <div className="px-3 py-1.5 rounded-lg bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-300 text-xs font-semibold">
                    Active Care Profile
                  </div>
                </div>
              </div>

              {/* Automated Alert System (Follow-up & Refill Reminders) */}
              {(() => {
                const today = new Date('2026-11-10T00:00:00Z');
                const todayStr = '2026-11-10';

                const patientFollowUps = offlineDb.getFollowUps().filter((f) => f.patientId === activePatient.id);
                const overdueFollowUps = patientFollowUps.filter((f) => f.status === 'pending' && f.dueDate < todayStr);
                const upcomingFollowUps = patientFollowUps.filter((f) => f.status === 'pending' && f.dueDate >= todayStr);

                const refillAlerts: Array<{
                  medicationName: string;
                  dosage: string;
                  remainingDays: number;
                  runoutDate: string;
                  isOverdue: boolean;
                }> = [];

                patientEncounters.forEach((enc) => {
                  const encDate = new Date(enc.date);
                  enc.prescriptions.forEach((p) => {
                    const runout = new Date(encDate);
                    runout.setDate(runout.getDate() + p.durationDays);
                    const diffTime = runout.getTime() - today.getTime();
                    const diffDays = Math.ceil(diffTime / (1000 * 60 * 60 * 24));

                    if (diffDays <= 0) {
                      refillAlerts.push({
                        medicationName: p.medicationName,
                        dosage: p.dosage,
                        remainingDays: 0,
                        runoutDate: runout.toISOString().split('T')[0],
                        isOverdue: true,
                      });
                    } else if (diffDays <= 4) {
                      refillAlerts.push({
                        medicationName: p.medicationName,
                        dosage: p.dosage,
                        remainingDays: diffDays,
                        runoutDate: runout.toISOString().split('T')[0],
                        isOverdue: false,
                      });
                    }
                  });
                });

                const hasAlerts = overdueFollowUps.length > 0 || upcomingFollowUps.length > 0 || refillAlerts.length > 0;

                if (!hasAlerts) {
                  return (
                    <div className="p-3.5 rounded-xl bg-emerald-50/60 dark:bg-emerald-950/30 border border-emerald-100 dark:border-emerald-900/50 flex items-center justify-between text-xs">
                      <div className="flex items-center gap-2 text-emerald-800 dark:text-emerald-300">
                        <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
                        <span>All appointments and prescriptions are up to date. No pending clinical alerts.</span>
                      </div>
                      <span className="text-[11px] font-mono text-emerald-600 font-semibold">Active Care Normal</span>
                    </div>
                  );
                }

                return (
                  <div className="space-y-3">
                    <div className="flex items-center gap-2">
                      <Bell className="w-4 h-4 text-teal-600" />
                      <h3 className="text-xs font-bold uppercase tracking-wider text-slate-900 dark:text-white">
                        {t.alertsHeader}
                      </h3>
                    </div>

                    {/* Overdue Follow-Up Alert */}
                    {overdueFollowUps.map((fu) => (
                      <div
                        key={fu.id}
                        className="p-4 rounded-xl border border-rose-200 dark:border-rose-900/60 bg-rose-50/70 dark:bg-rose-950/30 text-rose-950 dark:text-rose-200 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3 shadow-xs"
                      >
                        <div className="flex items-start gap-2.5">
                          <AlertTriangle className="w-5 h-5 text-rose-600 shrink-0 mt-0.5" />
                          <div>
                            <div className="flex items-center gap-2">
                              <span className="font-bold text-rose-700 dark:text-rose-300">
                                {t.overdueFollowUpTitle}
                              </span>
                              <span className="text-[10px] uppercase font-bold tracking-wider px-1.5 py-0.5 rounded bg-rose-200 text-rose-900 dark:bg-rose-900 dark:text-rose-100 font-mono">
                                OVERDUE
                              </span>
                            </div>
                            <p className="text-xs text-rose-800 dark:text-rose-300 mt-1">
                              {t.overdueFollowUpDesc} <strong>{fu.dueDate}</strong> ({fu.reason}).
                            </p>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={() => handleConfirmFollowUp(fu.id)}
                          className="shrink-0 px-3.5 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white font-semibold text-xs transition-colors self-start sm:self-auto shadow-xs"
                        >
                          {t.confirmVisit}
                        </button>
                      </div>
                    ))}

                    {/* Overdue Refill Alerts */}
                    {refillAlerts.filter((r) => r.isOverdue).map((refill, idx) => (
                      <div
                        key={`refill-overdue-${idx}`}
                        className="p-4 rounded-xl border border-amber-200 dark:border-amber-900/60 bg-amber-50/70 dark:bg-amber-950/30 text-amber-950 dark:text-amber-200 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3 shadow-xs"
                      >
                        <div className="flex items-start gap-2.5">
                          <Pill className="w-5 h-5 text-amber-600 shrink-0 mt-0.5" />
                          <div>
                            <div className="flex items-center gap-2">
                              <span className="font-bold text-amber-800 dark:text-amber-300">
                                {t.overdueRefillTitle}: {refill.medicationName} ({refill.dosage})
                              </span>
                              <span className="text-[10px] uppercase font-bold tracking-wider px-1.5 py-0.5 rounded bg-amber-200 text-amber-900 dark:bg-amber-900 dark:text-amber-100 font-mono">
                                SUPPLY DEPLETED
                              </span>
                            </div>
                            <p className="text-xs text-amber-800 dark:text-amber-300 mt-1">
                              {t.refillDueNow}
                            </p>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={() => handleRequestRefill(refill.medicationName)}
                          className="shrink-0 px-3.5 py-1.5 rounded-lg bg-amber-600 hover:bg-amber-700 text-white font-semibold text-xs transition-colors self-start sm:self-auto shadow-xs"
                        >
                          {t.requestRefill}
                        </button>
                      </div>
                    ))}

                    {/* Upcoming Follow-Up Alerts */}
                    {upcomingFollowUps.map((fu) => (
                      <div
                        key={fu.id}
                        className="p-3.5 rounded-xl border border-blue-200 dark:border-blue-900/60 bg-blue-50/60 dark:bg-blue-950/30 text-blue-950 dark:text-blue-200 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                      >
                        <div className="flex items-start gap-2.5">
                          <CalendarClock className="w-4 h-4 text-blue-600 shrink-0 mt-0.5" />
                          <div>
                            <div className="flex items-center gap-2">
                              <span className="font-bold text-blue-800 dark:text-blue-300">
                                {t.upcomingFollowUpTitle}
                              </span>
                              <span className="text-[10px] font-mono px-1.5 py-0.5 rounded bg-blue-100 dark:bg-blue-900 text-blue-800 dark:text-blue-200 font-semibold">
                                {fu.dueDate}
                              </span>
                            </div>
                            <p className="text-xs text-blue-800 dark:text-blue-300 mt-0.5">
                              {t.upcomingFollowUpDesc} {fu.dueDate} — {fu.reason}.
                            </p>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={() => handleConfirmFollowUp(fu.id)}
                          className="shrink-0 px-3 py-1.5 rounded-lg bg-blue-600 hover:bg-blue-700 text-white font-semibold text-xs transition-colors self-start sm:self-auto"
                        >
                          {t.confirmVisit}
                        </button>
                      </div>
                    ))}

                    {/* Upcoming Refill Reminders */}
                    {refillAlerts.filter((r) => !r.isOverdue).map((refill, idx) => (
                      <div
                        key={`refill-upcoming-${idx}`}
                        className="p-3.5 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/70 dark:bg-slate-800/40 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                      >
                        <div className="flex items-start gap-2.5">
                          <Clock className="w-4 h-4 text-teal-600 shrink-0 mt-0.5" />
                          <div>
                            <span className="font-bold text-slate-900 dark:text-white">
                              {t.upcomingRefillTitle}: {refill.medicationName}
                            </span>
                            <p className="text-xs text-slate-600 dark:text-slate-400 mt-0.5">
                              <strong>{refill.remainingDays}</strong> {t.refillDueIn} (Estimated runout: {refill.runoutDate}).
                            </p>
                          </div>
                        </div>

                        <button
                          type="button"
                          onClick={() => handleRequestRefill(refill.medicationName)}
                          className="shrink-0 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white font-semibold text-xs transition-colors self-start sm:self-auto"
                        >
                          {t.requestRefill}
                        </button>
                      </div>
                    ))}
                  </div>
                );
              })()}

              {alertToast && (
                <div className="p-3.5 rounded-xl bg-teal-600 text-white text-xs font-semibold flex items-center gap-2 shadow-md">
                  <CheckCircle2 className="w-4 h-4 shrink-0" />
                  <span>{alertToast}</span>
                </div>
              )}

              {/* Next Mobile Clinic Visit Date */}
              <div className="bg-teal-50/70 dark:bg-teal-950/30 rounded-xl p-4 border border-teal-100 dark:border-teal-900/50 flex items-center gap-3">
                <MapPin className="w-5 h-5 text-teal-600 shrink-0" />
                <div className="text-xs">
                  <span className="font-semibold text-teal-900 dark:text-teal-200 block">
                    {t.nextVanVisit}
                  </span>
                  <span className="text-teal-700 dark:text-teal-300">
                    Community Center Pavilion, <strong>{activePatient.village}</strong> — Next Tuesday at 08:30 AM
                  </span>
                </div>
              </div>

              {/* Prescriptions & Dosing Visual Instructions */}
              <div className="space-y-4">
                <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                  <Pill className="w-5 h-5 text-teal-600" />
                  <span>{t.myCarePlan}</span>
                </h3>

                {patientEncounters.length === 0 || patientEncounters[0].prescriptions.length === 0 ? (
                  <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 text-xs text-slate-500 text-center">
                    No active medications recorded for this patient.
                  </div>
                ) : (
                  <div className="space-y-3">
                    {patientEncounters[0].prescriptions.map((p, idx) => (
                      <div
                        key={idx}
                        className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 space-y-3"
                      >
                        <div className="flex items-center justify-between">
                          <div>
                            <span className="text-sm font-bold text-slate-900 dark:text-white">
                              {p.medicationName}
                            </span>
                            <span className="text-xs text-slate-500 ml-2 font-mono">
                              ({p.dosage})
                            </span>
                          </div>
                          <span className="text-xs font-mono font-bold text-teal-600">
                            {p.quantityDispensed} dispensed
                          </span>
                        </div>

                        {/* Visual Dosing Icons */}
                        <div className="grid grid-cols-3 gap-2 pt-2 border-t border-slate-200 dark:border-slate-700/60 text-center">
                          <div className="p-2 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700">
                            <Sun className="w-4 h-4 text-amber-500 mx-auto mb-1" />
                            <span className="text-[11px] font-semibold text-slate-700 dark:text-slate-300 block">
                              Morning
                            </span>
                            <span className="text-[10px] text-slate-500">
                              {p.frequency.includes('OD') || p.frequency.includes('BD') || p.frequency.includes('3 times') || p.frequency.includes('fois') || p.frequency.includes('veces') ? '1 Dose' : '—'}
                            </span>
                          </div>

                          <div className="p-2 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700">
                            <Sunset className="w-4 h-4 text-orange-500 mx-auto mb-1" />
                            <span className="text-[11px] font-semibold text-slate-700 dark:text-slate-300 block">
                              Midday
                            </span>
                            <span className="text-[10px] text-slate-500">
                              {p.frequency.includes('3 times') || p.frequency.includes('fois') || p.frequency.includes('veces') ? '1 Dose' : '—'}
                            </span>
                          </div>

                          <div className="p-2 rounded-lg bg-white dark:bg-slate-800 border border-slate-200 dark:border-slate-700">
                            <Moon className="w-4 h-4 text-indigo-400 mx-auto mb-1" />
                            <span className="text-[11px] font-semibold text-slate-700 dark:text-slate-300 block">
                              Night
                            </span>
                            <span className="text-[10px] text-slate-500">
                              {p.frequency.includes('BD') || p.frequency.includes('3 times') || p.frequency.includes('fois') || p.frequency.includes('veces') ? '1 Dose' : '—'}
                            </span>
                          </div>
                        </div>

                        <div className="text-xs text-slate-600 dark:text-slate-300 italic bg-white dark:bg-slate-800 p-2 rounded-md">
                          Advice: {p.instructions}
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              {/* My Insurance Coverage & Hospital Bills (Self-Service MoMo Settlement) */}
              {(() => {
                void portalTick;
                const policies = offlineDb
                  .getInsurancePolicies()
                  .filter((pol) => pol.patientId === activePatient.id);
                const invoices = offlineDb
                  .getInvoices()
                  .filter((inv) => inv.patientId === activePatient.id);

                return (
                  <div className="pt-4 border-t border-slate-100 dark:border-slate-800 space-y-4">
                    <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                      <h3 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                        <CreditCard className="w-5 h-5 text-teal-600" />
                        <span>Insurance Coverage & Hospital Statements</span>
                      </h3>
                      {policies.length > 0 ? (
                        <div className="px-3 py-1 rounded-lg bg-teal-50 dark:bg-teal-950/50 border border-teal-200 dark:border-teal-800 text-teal-800 dark:text-teal-300 text-xs font-bold flex items-center gap-1.5">
                          <ShieldCheck className="w-3.5 h-3.5 text-teal-600" />
                          <span>
                            {policies[0].provider} Policy #{policies[0].policyNumber} ({policies[0].coverageLevel} Tier)
                          </span>
                        </div>
                      ) : (
                        <span className="text-xs text-slate-400">
                          Self-Pay Tier (No active CNPS/Mutuelle policy linked)
                        </span>
                      )}
                    </div>

                    {invoices.length === 0 ? (
                      <div className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/40 text-xs text-slate-500 text-center">
                        No open or historical hospital invoices for this patient record.
                      </div>
                    ) : (
                      <div className="space-y-3">
                        {invoices.map((inv) => {
                          const balance = Math.max(0, inv.balanceDue);
                          return (
                            <div
                              key={inv.id}
                              className="p-4 rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 space-y-3"
                            >
                              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                                <div>
                                  <div className="flex items-center gap-2">
                                    <span className="text-xs font-mono font-bold text-slate-900 dark:text-white">
                                      Invoice #{inv.id.toUpperCase()}
                                    </span>
                                    <span
                                      className={`text-[10px] font-bold uppercase px-2 py-0.5 rounded-md ${
                                        balance === 0
                                          ? 'bg-emerald-100 dark:bg-emerald-950 text-emerald-800 dark:text-emerald-300'
                                          : 'bg-amber-100 dark:bg-amber-950 text-amber-800 dark:text-amber-300'
                                      }`}
                                    >
                                      {balance === 0 ? 'PAID IN FULL' : `${balance.toLocaleString()} XAF DUE`}
                                    </span>
                                  </div>
                                  <div className="text-[11px] text-slate-500 mt-0.5">
                                    Subtotal: {inv.subtotal.toLocaleString()} XAF · Insurance Deduction:{' '}
                                    {inv.discount.toLocaleString()} XAF · Net Payable:{' '}
                                    {inv.totalAmount.toLocaleString()} XAF
                                  </div>
                                </div>

                                <div className="flex items-center gap-2 self-start sm:self-auto">
                                  <button
                                    type="button"
                                    onClick={() => setViewingReceiptInvoice(inv)}
                                    className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 text-xs font-semibold flex items-center gap-1 cursor-pointer"
                                  >
                                    <FileText className="w-3.5 h-3.5" />
                                    <span>Statement</span>
                                  </button>

                                  {balance > 0 && payingInvoiceId !== inv.id && (
                                    <button
                                      type="button"
                                      onClick={() => setPayingInvoiceId(inv.id)}
                                      className="px-3.5 py-1.5 rounded-lg bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                                    >
                                      <Smartphone className="w-3.5 h-3.5" />
                                      <span>Pay via USSD</span>
                                    </button>
                                  )}
                                </div>
                              </div>

                              {payingInvoiceId === inv.id && (
                                <div className="p-3.5 rounded-xl bg-white dark:bg-slate-900 border border-teal-200 dark:border-teal-800 space-y-3 text-xs">
                                  <div className="font-bold text-slate-900 dark:text-white">
                                    Instant Mobile Money USSD Settlement ({balance.toLocaleString()} XAF)
                                  </div>
                                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                    <div>
                                      <label className="block text-[11px] font-semibold text-slate-500 mb-1">
                                        Mobile Money Operator
                                      </label>
                                      <select
                                        value={momoProvider}
                                        onChange={(e) => setMomoProvider(e.target.value as MobileMoneyProvider)}
                                        className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-semibold"
                                      >
                                        <option value="MTN MoMo">MTN Mobile Money (*126#)</option>
                                        <option value="Orange Money">Orange Money (*150#)</option>
                                      </select>
                                    </div>
                                    <div>
                                      <label className="block text-[11px] font-semibold text-slate-500 mb-1">
                                        Subscriber Phone Number
                                      </label>
                                      <input
                                        type="text"
                                        value={momoPhone}
                                        onChange={(e) => setMomoPhone(e.target.value)}
                                        className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-slate-900 dark:text-white font-mono"
                                      />
                                    </div>
                                  </div>
                                  {rcApi && (
                                    <div className="space-y-2" aria-label={gt('Manual mobile-money entry')}>
                                      <label className="block text-[11px] font-semibold text-slate-500 mb-1">
                                        {gt('Transaction reference (from the SMS or receipt)')}
                                        <input type="text" value={momoRef} onChange={(e) => setMomoRef(e.target.value)} className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono" />
                                      </label>
                                      <label className="block text-[11px] font-semibold text-slate-500 mb-1">
                                        {gt('Proof (SMS text or receipt number)')}
                                        <input type="text" maxLength={500} value={momoProof} onChange={(e) => setMomoProof(e.target.value)} className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono" />
                                      </label>
                                      {manualPayment && <div data-testid="reconciliation-state">{gt('Reconciliation')}: {gt('Pending reconciliation')} ({manualPayment.reference})</div>}
                                      {manualMsg && <div role={manualMsg.kind === 'err' ? 'alert' : 'status'} className={manualMsg.kind === 'err' ? 'text-rose-700' : 'text-emerald-700'}>{manualMsg.text}</div>}
                                    </div>
                                  )}
                                  <div className="flex justify-end gap-2">
                                    <button
                                      type="button"
                                      onClick={() => setPayingInvoiceId(null)}
                                      className="px-3 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-600 dark:text-slate-300 font-semibold cursor-pointer"
                                    >
                                      Cancel
                                    </button>
                                    <button
                                      type="button"
                                      onClick={() => handlePayPatientInvoice(inv)}
                                      className="px-4 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white font-bold cursor-pointer"
                                    >
                                      Confirm USSD Push ({balance.toLocaleString()} XAF)
                                    </button>
                                  </div>
                                </div>
                              )}
                            </div>
                          );
                        })}
                      </div>
                    )}
                  </div>
                );
              })()}

              {/* Historical Vitals Trend Line Chart */}
              <div className="pt-2 border-t border-slate-100 dark:border-slate-800">
                <VitalsTrendChart
                  patientId={activePatient.id}
                  patientName={activePatient.fullName}
                  language={language}
                />
              </div>
            </div>
          )}
        </div>
      ) : (
        /* Path B: Self-Intake Pre-Consultation Form */
        <div className="bg-white dark:bg-slate-900 rounded-2xl p-6 sm:p-8 border border-slate-200 dark:border-slate-800 shadow-xs space-y-6">
          {intakeSuccess ? (
            <div className="py-12 text-center space-y-4">
              <div className="w-14 h-14 rounded-full bg-emerald-100 text-emerald-600 flex items-center justify-center mx-auto">
                <CheckCircle2 className="w-8 h-8" />
              </div>
              <h2 className="text-xl font-bold text-slate-900 dark:text-white">
                Pre-Consultation Submitted!
              </h2>
              <p className="text-xs text-slate-600 dark:text-slate-400 max-w-sm mx-auto">
                Your intake number is <strong>{activePatient?.clinicNumber}</strong>. Please take a seat in the waiting tent. The triage nurse will call your name next.
              </p>
              <button
                onClick={() => {
                  setShowSelfIntake(false);
                  setIntakeSuccess(false);
                }}
                className="px-6 py-2.5 rounded-xl bg-teal-600 text-white font-semibold text-xs shadow-xs"
              >
                Done
              </button>
            </div>
          ) : (
            <form onSubmit={handleSelfIntakeSubmit} className="space-y-5 text-xs">
              <h2 className="text-lg font-bold text-slate-900 dark:text-white border-b border-slate-100 dark:border-slate-800 pb-3">
                Pre-Consultation Self-Intake Form
              </h2>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Your Full Name *
                  </label>
                  <input
                    type="text"
                    required
                    value={intakeName}
                    onChange={(e) => setIntakeName(e.target.value)}
                    placeholder="e.g. Jean Baptiste"
                    className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Your Village / Community *
                  </label>
                  <input
                    type="text"
                    required
                    value={intakeVillage}
                    onChange={(e) => setIntakeVillage(e.target.value)}
                    placeholder="e.g. Maya Valley"
                    className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                </div>
              </div>

              <div className="grid grid-cols-3 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Age
                  </label>
                  <input
                    type="number"
                    min="1"
                    max="110"
                    value={intakeAge}
                    onChange={(e) => setIntakeAge(parseInt(e.target.value, 10))}
                    className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Gender
                  </label>
                  <select
                    value={intakeGender}
                    onChange={(e) => setIntakeGender(e.target.value as any)}
                    className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  >
                    <option value="female">Female</option>
                    <option value="male">Male</option>
                    <option value="other">Other</option>
                  </select>
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Phone Number
                  </label>
                  <input
                    type="text"
                    value={intakePhone}
                    onChange={(e) => setIntakePhone(e.target.value)}
                    placeholder="+1 555-..."
                    className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                </div>
              </div>

              {/* Reason for visit */}
              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1 text-sm">
                  {t.qReasonForVisit} *
                </label>
                <textarea
                  rows={2}
                  required
                  value={intakeReason}
                  onChange={(e) => setIntakeReason(e.target.value)}
                  placeholder={t.qReasonPlaceholder}
                  className="w-full px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
              </div>

              {/* Duration */}
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.qDuration}
                  </label>
                  <input
                    type="number"
                    min="1"
                    value={intakeDuration}
                    onChange={(e) => setIntakeDuration(parseInt(e.target.value, 10))}
                    className="w-full px-3.5 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Unit
                  </label>
                  <select
                    value={intakeDurationUnit}
                    onChange={(e) => setIntakeDurationUnit(e.target.value as any)}
                    className="w-full px-3.5 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  >
                    <option value="hours">{t.durationHours}</option>
                    <option value="days">{t.durationDays}</option>
                    <option value="weeks">{t.durationWeeks}</option>
                  </select>
                </div>
              </div>

              {/* Prior Meds */}
              <div className="space-y-2 pt-2 border-t border-slate-100 dark:border-slate-800">
                <label className="block font-semibold text-slate-700 dark:text-slate-300">
                  {t.qPriorMeds}
                </label>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => setIntakePriorMeds(false)}
                    className={`px-4 py-2 rounded-lg font-medium border ${
                      !intakePriorMeds ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900' : 'bg-slate-100 dark:bg-slate-800 text-slate-700'
                    }`}
                  >
                    {t.no}
                  </button>
                  <button
                    type="button"
                    onClick={() => setIntakePriorMeds(true)}
                    className={`px-4 py-2 rounded-lg font-medium border ${
                      intakePriorMeds ? 'bg-teal-600 text-white' : 'bg-slate-100 dark:bg-slate-800 text-slate-700'
                    }`}
                  >
                    {t.yes}
                  </button>
                </div>
                {intakePriorMeds && (
                  <input
                    type="text"
                    value={intakeMedDetails}
                    onChange={(e) => setIntakeMedDetails(e.target.value)}
                    placeholder={t.qMedDetailsPlaceholder}
                    className="w-full px-3.5 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white mt-1 text-sm"
                  />
                )}
              </div>

              <button
                type="submit"
                className="w-full py-3 rounded-xl bg-teal-600 hover:bg-teal-700 text-white font-bold text-sm shadow-md transition-colors mt-4"
              >
                Submit Self-Intake
              </button>
            </form>
          )}
        </div>
      )}

      {showQRModal && activePatient && (
        <PatientQRCodeModal
          patient={activePatient}
          language={language}
          onClose={() => setShowQRModal(false)}
        />
      )}

      {/* Printable Official Statement & MoMo Receipt Modal */}
      {viewingReceiptInvoice && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 w-full max-w-xl rounded-2xl border border-slate-200 dark:border-slate-800 p-6 sm:p-7 shadow-xl space-y-4 my-6">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div>
                <div className="text-[10px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-widest">
                  MINSANTE Health Facility Statement
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight">
                  Official Patient Receipt & Invoice #{viewingReceiptInvoice.id.toUpperCase()}
                </h3>
                <p className="text-xs font-mono text-slate-500">
                  Beneficiary: {viewingReceiptInvoice.patientName} ({viewingReceiptInvoice.patientId})
                </p>
              </div>
              <button
                type="button"
                onClick={() => setViewingReceiptInvoice(null)}
                className="p-1 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="space-y-2 border border-slate-200 dark:border-slate-800 rounded-xl p-3 bg-slate-50/50 dark:bg-slate-800/30 text-xs">
              <div className="font-bold text-slate-700 dark:text-slate-300 text-[11px] uppercase tracking-wider mb-1">
                Itemized Clinical Services
              </div>
              {viewingReceiptInvoice.lines.map((ln) => (
                <div key={ln.id} className="flex justify-between items-center py-1 border-b border-slate-100 dark:border-slate-800/60 last:border-none">
                  <div>
                    <span className="font-semibold text-slate-900 dark:text-white">{ln.description}</span>
                    <span className="text-[11px] text-slate-400 ml-1.5 font-mono">({ln.quantity}x @ {ln.unitPrice.toLocaleString()} XAF)</span>
                  </div>
                  <span className="font-mono font-bold text-slate-900 dark:text-white">{ln.total.toLocaleString()} XAF</span>
                </div>
              ))}
            </div>

            <div className="space-y-1.5 text-xs pt-1 border-t border-slate-100 dark:border-slate-800">
              <div className="flex justify-between text-slate-500">
                <span>Gross Subtotal:</span>
                <span className="font-mono font-semibold">{viewingReceiptInvoice.subtotal.toLocaleString()} XAF</span>
              </div>
              {viewingReceiptInvoice.discount > 0 && (
                <div className="flex justify-between text-teal-700 dark:text-teal-400 font-semibold">
                  <span>Insurance Co-Pay Deduction:</span>
                  <span className="font-mono">-{viewingReceiptInvoice.discount.toLocaleString()} XAF</span>
                </div>
              )}
              <div className="flex justify-between text-sm font-bold text-slate-900 dark:text-white pt-1 border-t border-slate-200 dark:border-slate-800">
                <span>Net Amount:</span>
                <span className="font-mono text-emerald-600 dark:text-emerald-400">{viewingReceiptInvoice.totalAmount.toLocaleString()} XAF</span>
              </div>
              <div className="flex justify-between text-xs font-semibold text-slate-600 dark:text-slate-300">
                <span>Current Balance Due:</span>
                <span className={`font-mono font-bold ${viewingReceiptInvoice.balanceDue === 0 ? 'text-emerald-600' : 'text-amber-600'}`}>
                  {viewingReceiptInvoice.balanceDue.toLocaleString()} XAF
                </span>
              </div>
            </div>

            <div className="flex items-center justify-between pt-3 border-t border-slate-200 dark:border-slate-800">
              <span className="text-[11px] font-mono text-slate-400">
                Status: {viewingReceiptInvoice.status.toUpperCase()}
              </span>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={() => window.print()}
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                >
                  <Printer className="w-3.5 h-3.5" />
                  <span>Print Receipt</span>
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
