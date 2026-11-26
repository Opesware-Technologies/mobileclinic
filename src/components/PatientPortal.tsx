/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Patient portal: what a patient sees (their details, reminders, medicines, visits and bills) and the arrival form.
 */

import React, { useEffect, useState } from 'react';
import { Language, Patient, ClinicalEncounter, BillingInvoice, MobileMoneyProvider } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { useServerLedger, GATEWAY_REFUSED } from '../api/gatewayRefusal';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi } from '../api/moduleSource';
import { createRevenueCycleApi, type Payment } from '../api/revenueCycleApi';
import { newIdempotencyKey } from '../api/apiCommon';
import { gatewayT } from '../i18n/gatewayScreens';
import { PatientVitalsTrend } from './ui/PatientVitalsTrend.tsx';
import { PatientQRCodeModal } from './PatientQRCodeModal.tsx';
import { Badge, Button, EmptyState, FormField, PageHeader, controlCls, Dialog, DialogActions } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Pagination, usePagination } from './ui/list.tsx';
import { useAuth } from '../context/AuthContext.tsx';
import { PatientCommandStrip } from './dashboards/specialized';

interface PatientPortalProps {
  language: Language;
  onDataMutated: () => void;
  /** A signed-in patient sees only their own record: no lookup of other people. Staff opening the kiosk view keep the lookup. */
  ownRecordOnly?: boolean;
}

export const PatientPortal: React.FC<PatientPortalProps> = ({
  language,
  onDataMutated,
  ownRecordOnly = false,
}) => {
  let authUser: { id?: string; email?: string; fullName?: string } | null = null;
  try { authUser = useAuth().currentUser ?? null; } catch { authUser = null; }
  const ownName = authUser?.fullName ?? null;
  const ownId = authUser?.id ?? null;
  const ownEmail = authUser?.email ?? null;
  const t = translations[language];
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);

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

  const selectPatientProfile = (found: Patient) => {
    setSearchKey(found.clinicNumber);
    setSearchPerformed(true);
    setActivePatient(found);
    setMomoPhone(found.phone || '+237 677-412-890');
    const encounters = offlineDb.getEncounters().filter((enc) => enc.patientId === found.id);
    setPatientEncounters(encounters);
  };

  // A signed-in patient: open their own record (preferring exact ID/clinicNumber/email match, then full name) and nothing else.
  useEffect(() => {
    if (!ownRecordOnly) return;
    const all = offlineDb.getPatients();
    const normId = (ownId || '').trim().toLowerCase();
    const normEmail = (ownEmail || '').trim().toLowerCase();
    const normName = (ownName || '').trim().toLowerCase();
    const me =
      (normId ? all.find((p) => p.id.toLowerCase() === normId || p.clinicNumber.toLowerCase() === normId) : undefined) ??
      (normEmail ? all.find((p) => p.clinicNumber.toLowerCase() === normEmail.split('@')[0]) : undefined) ??
      (normName ? all.find((p) => p.fullName.trim().toLowerCase() === normName) : undefined);
    setSearchPerformed(true);
    if (me) selectPatientProfile(me);
  }, [ownRecordOnly, ownId, ownEmail, ownName]);

  const handleConfirmFollowUp = (followUpId: string) => {
    offlineDb.updateFollowUpStatus(followUpId, 'contacted', 'Patient confirmed attendance via Patient Portal');
    onDataMutated();
    setPortalTick((t) => t + 1);
    setAlertToast(tr('Thank you. Your visit is confirmed.', 'Merci. Votre visite est confirmée.'));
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
    setAlertToast(tr(`Your refill request for ${medicationName} has been sent.`, `Votre demande de renouvellement pour ${medicationName} a été envoyée.`));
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
    setAlertToast(tr(`Payment of ${balance.toLocaleString()} XAF received (${momoProvider}, reference ${txRef}).`, `Paiement de ${balance.toLocaleString()} XAF reçu (${momoProvider}, référence ${txRef}).`));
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

  // ---- view helpers (presentation only) ----
  const visitsPg = usePagination(patientEncounters, { pageSize: 10, resetKey: activePatient?.id });
  const fieldCls = `${controlCls} min-h-11 text-base`;
  const doseText = (on: boolean) => (on ? tr('1 dose', '1 dose') : '—');
  const money = (n: number) => `${n.toLocaleString()} XAF`;
  const sentenceCase = (s: unknown) => { const v = String(s ?? '').replace(/_/g, ' ').toLowerCase(); return v ? v[0].toUpperCase() + v.slice(1) : '—'; };

  return (
    <Page narrow>
      <PageHeader
        title={activePatient && !showSelfIntake ? tr(`Hello, ${activePatient.fullName}`, `Bonjour, ${activePatient.fullName}`) : tr('Welcome', 'Bienvenue')}
        subtitle={tr('Your health record, medicines and next visits.', 'Votre dossier de santé, vos médicaments et vos prochaines visites.')}
      />

      {activePatient && !showSelfIntake && (
        <div className="flex items-center gap-2 mb-4 -mt-2">
          <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold">
            Age: {activePatient.age}
          </span>
          <span className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 text-xs font-semibold uppercase">
            Gender: {activePatient.gender === 'male' ? 'M' : activePatient.gender === 'female' ? 'F' : activePatient.gender}
          </span>
          <span className="px-2 py-0.5 rounded bg-[#1d4f91]/10 text-[#1d4f91] text-xs font-semibold tabular-nums">
            ID: {activePatient.clinicNumber}
          </span>
        </div>
      )}

      {gatewayRefused && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900">{GATEWAY_REFUSED}</div>
      )}

      <Segmented
        label={tr('What would you like to do?', 'Que souhaitez-vous faire ?')}
        value={showSelfIntake ? 'intake' : 'record'}
        onChange={(v) => { setShowSelfIntake(v === 'intake'); setIntakeSuccess(false); }}
        options={[
          { value: 'record', label: tr('My record', 'Mon dossier') },
          { value: 'intake', label: tr('I am here for a visit', 'Je viens en consultation') },
        ]}
      />

      {!showSelfIntake ? (
        <>
          {ownRecordOnly ? (
            !activePatient && (
              <Panel title={tr('Your record', 'Votre dossier')}>
                <p data-testid="portal-not-linked" className="text-sm text-slate-600">
                  {tr('Your account is not linked to a patient record yet. Please ask the front desk to link it.', 'Votre compte n’est pas encore relié à un dossier patient. Veuillez demander à l’accueil de le relier.')}
                </p>
              </Panel>
            )
          ) : (
            <Panel title={tr('Find my record', 'Trouver mon dossier')}>
              <form onSubmit={handleLookup} className="flex flex-wrap items-end gap-3">
                <div className="flex-1 basis-64 min-w-0">
                  <FormField label={tr('Clinic number, phone number or name', 'Numéro de dossier, téléphone ou nom')}>
                    {(p) => (
                      <input
                        type="text"
                        required
                        {...p}
                        value={searchKey}
                        onChange={(e) => setSearchKey(e.target.value)}
                        className={fieldCls}
                      />
                    )}
                  </FormField>
                </div>
                <Button type="submit" className="min-h-11">{tr('Find my record', 'Trouver mon dossier')}</Button>
              </form>
            </Panel>
          )}

          {searchPerformed && !activePatient && (
            <EmptyState
              title={tr('We could not find your record.', "Nous n'avons pas trouvé votre dossier.")}
              body={tr('Check your clinic number or ask a nurse for help.', 'Vérifiez votre numéro de dossier ou demandez de l’aide à un infirmier.')}
            />
          )}

          {activePatient && (
            <>
              {alertToast && (
                <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-base text-emerald-900">{alertToast}</div>
              )}

              <PatientCommandStrip
                language={language}
                patientId={activePatient.id}
                encounters={patientEncounters}
                onShowQr={() => setShowQRModal(true)}
                onStartSelfCheckIn={() => {
                  setShowSelfIntake(true);
                  setIntakeSuccess(false);
                }}
              />

              <Panel
                title={tr('My details', 'Mes informations')}
                actions={<Button tone="plain" onClick={() => setShowQRModal(true)}>{tr('Show my QR code', 'Afficher mon code QR')}</Button>}
              >
                <dl className="grid grid-cols-2 sm:grid-cols-4 gap-4 text-base">
                  <div className="min-w-0">
                    <dt className="text-sm text-slate-600">{tr('Clinic number', 'Numéro de dossier')}</dt>
                    <dd className="font-semibold text-slate-900 break-words">{activePatient.clinicNumber}</dd>
                  </div>
                  <div className="min-w-0">
                    <dt className="text-sm text-slate-600">{tr('Age', 'Âge')}</dt>
                    <dd className="font-semibold text-slate-900">{activePatient.age} {tr('years', 'ans')}</dd>
                  </div>
                  <div className="min-w-0">
                    <dt className="text-sm text-slate-600">{tr('Village', 'Village')}</dt>
                    <dd className="font-semibold text-slate-900 break-words">{activePatient.village || '—'}</dd>
                  </div>
                  <div className="min-w-0">
                    <dt className="text-sm text-slate-600">{tr('Phone', 'Téléphone')}</dt>
                    <dd className="font-semibold text-slate-900 break-words">{activePatient.phone || '—'}</dd>
                  </div>
                </dl>
              </Panel>

              {/* Follow-up and refill reminders */}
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
                const row = 'py-3 flex flex-wrap items-center justify-between gap-3';

                return (
                  <Panel title={tr('Coming up', 'À venir')}>
                    <ul className="divide-y divide-slate-200/70 text-base">
                      {overdueFollowUps.map((fu) => (
                        <li key={fu.id} className={row}>
                          <div className="min-w-0 flex-1 basis-56">
                            <p className="font-medium text-slate-900 flex flex-wrap items-center gap-2">
                              {tr('Follow-up visit', 'Visite de suivi')} <Badge tone="danger">{tr('Overdue', 'En retard')}</Badge>
                            </p>
                            <p className="text-sm text-slate-600">{tr('Was due on', 'Prévue le')} {fu.dueDate} · {fu.reason}</p>
                          </div>
                          <Button tone="plain" onClick={() => handleConfirmFollowUp(fu.id)}>{tr('Confirm I will come', 'Confirmer ma présence')}</Button>
                        </li>
                      ))}

                      {refillAlerts.filter((r) => r.isOverdue).map((refill, idx) => (
                        <li key={`refill-overdue-${idx}`} className={row}>
                          <div className="min-w-0 flex-1 basis-56">
                            <p className="font-medium text-slate-900 flex flex-wrap items-center gap-2">
                              {refill.medicationName} ({refill.dosage}) <Badge tone="warn">{tr('Finished', 'Terminé')}</Badge>
                            </p>
                            <p className="text-sm text-slate-600">{tr('Your medicine has run out. Please ask for more.', 'Votre médicament est terminé. Veuillez en redemander.')}</p>
                          </div>
                          <Button tone="plain" onClick={() => handleRequestRefill(refill.medicationName)}>{tr('Ask for a refill', 'Demander un renouvellement')}</Button>
                        </li>
                      ))}

                      {upcomingFollowUps.map((fu) => (
                        <li key={fu.id} className={row}>
                          <div className="min-w-0 flex-1 basis-56">
                            <p className="font-medium text-slate-900 flex flex-wrap items-center gap-2">
                              {tr('Follow-up visit', 'Visite de suivi')} <Badge tone="info">{fu.dueDate}</Badge>
                            </p>
                            <p className="text-sm text-slate-600">{fu.reason}</p>
                          </div>
                          <Button tone="plain" onClick={() => handleConfirmFollowUp(fu.id)}>{tr('Confirm I will come', 'Confirmer ma présence')}</Button>
                        </li>
                      ))}

                      {refillAlerts.filter((r) => !r.isOverdue).map((refill, idx) => (
                        <li key={`refill-upcoming-${idx}`} className={row}>
                          <div className="min-w-0 flex-1 basis-56">
                            <p className="font-medium text-slate-900">{refill.medicationName}</p>
                            <p className="text-sm text-slate-600">
                              {tr(
                                `${refill.remainingDays} days of medicine left (until ${refill.runoutDate}).`,
                                `Il reste ${refill.remainingDays} jours de traitement (jusqu'au ${refill.runoutDate}).`,
                              )}
                            </p>
                          </div>
                          <Button tone="plain" onClick={() => handleRequestRefill(refill.medicationName)}>{tr('Ask for a refill', 'Demander un renouvellement')}</Button>
                        </li>
                      ))}

                      {!hasAlerts && (
                        <li className="py-3 text-slate-600">{tr('Nothing to do right now. Your visits and medicines are up to date.', 'Rien à faire pour le moment. Vos visites et vos médicaments sont à jour.')}</li>
                      )}

                      <li className="py-3">
                        <p className="font-medium text-slate-900">{tr('Next clinic visit in your area', 'Prochain passage de la clinique près de chez vous')}</p>
                        <p className="text-sm text-slate-600">
                          {tr(
                            `Community Center Pavilion, ${activePatient.village}. Next Tuesday at 08:30.`,
                            `Pavillon du centre communautaire, ${activePatient.village}. Mardi prochain à 08 h 30.`,
                          )}
                        </p>
                      </li>
                    </ul>
                  </Panel>
                );
              })()}

              <Panel title={tr('My medicines', 'Mes médicaments')}>
                {patientEncounters.length === 0 || patientEncounters[0].prescriptions.length === 0 ? (
                  <p className="text-base text-slate-600">{tr('You have no medicines to take right now.', "Vous n'avez aucun médicament à prendre pour le moment.")}</p>
                ) : (
                  <ul className="divide-y divide-slate-200/70">
                    {patientEncounters[0].prescriptions.map((p, idx) => {
                      const three = p.frequency.includes('3 times') || p.frequency.includes('fois') || p.frequency.includes('veces');
                      const morning = p.frequency.includes('OD') || p.frequency.includes('BD') || three;
                      const night = p.frequency.includes('BD') || three;
                      return (
                        <li key={idx} className="py-4 first:pt-0 last:pb-0 space-y-3">
                          <p className="text-base font-semibold text-slate-900">
                            {p.medicationName} <span className="font-normal text-slate-600">({p.dosage})</span>
                          </p>
                          {p.quantityDispensed ? <p className="text-sm text-slate-600 tabular-nums">{tr(`${p.quantityDispensed} given to you`, `${p.quantityDispensed} remis`)}</p> : null}
                          <dl className="grid grid-cols-3 gap-3 text-center">
                            {[
                              { label: tr('Morning', 'Matin'), on: morning },
                              { label: tr('Midday', 'Midi'), on: three },
                              { label: tr('Night', 'Soir'), on: night },
                            ].map((slot) => (
                              <div key={slot.label} className="rounded-lg border border-slate-200/70 py-2">
                                <dt className="text-sm text-slate-600">{slot.label}</dt>
                                <dd className={`text-base font-semibold ${slot.on ? 'text-slate-900' : 'text-slate-400'}`}>{doseText(slot.on)}</dd>
                              </div>
                            ))}
                          </dl>
                          {p.instructions && <p className="text-base text-slate-700">{p.instructions}</p>}
                        </li>
                      );
                    })}
                  </ul>
                )}
              </Panel>

              <Panel title={tr('Recent visits', 'Visites récentes')}>
                {patientEncounters.length === 0 ? (
                  <p className="text-base text-slate-600">{tr('No visits yet.', 'Aucune visite pour le moment.')}</p>
                ) : (
                  <ul className="divide-y divide-slate-200/70 text-base">
                    {visitsPg.pageItems.map((enc) => (
                      <li key={enc.id} className="py-3 first:pt-0 flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
                        <div className="min-w-0">
                          <p className="font-medium text-slate-900">{enc.primaryDiagnosis || enc.chiefComplaint}</p>
                          <p className="text-sm text-slate-600">{enc.clinicianName}</p>
                        </div>
                        <span className="text-sm text-slate-600 tabular-nums whitespace-nowrap">{enc.date}</span>
                      </li>
                    ))}
                  </ul>
                )}
                <Pagination {...visitsPg.bar} language={language} />
              </Panel>

              {/* Insurance and bills */}
              {(() => {
                void portalTick;
                const policies = offlineDb
                  .getInsurancePolicies()
                  .filter((pol) => pol.patientId === activePatient.id);
                const invoices = offlineDb
                  .getInvoices()
                  .filter((inv) => inv.patientId === activePatient.id);

                return (
                  <Panel title={tr('My bills', 'Mes factures')}>
                    <p className="text-base text-slate-700 mb-3">
                      {policies.length > 0
                        ? tr(
                          `Insurance: ${policies[0].provider}, policy ${policies[0].policyNumber} (${policies[0].coverageLevel}).`,
                          `Assurance : ${policies[0].provider}, police ${policies[0].policyNumber} (${policies[0].coverageLevel}).`,
                        )
                        : tr('No insurance on file.', 'Aucune assurance enregistrée.')}
                    </p>

                    {invoices.length === 0 ? (
                      <p className="text-base text-slate-600">{tr('You have no bills.', "Vous n'avez aucune facture.")}</p>
                    ) : (
                      <ul className="divide-y divide-slate-200/70">
                        {invoices.map((inv) => {
                          const balance = Math.max(0, inv.balanceDue);
                          return (
                            <li key={inv.id} className="py-4 first:pt-0 last:pb-0 space-y-3">
                              <div className="flex flex-wrap items-center justify-between gap-3">
                                <div className="min-w-0">
                                  <p className="text-base font-medium text-slate-900 flex flex-wrap items-center gap-2">
                                    {tr('Bill', 'Facture')} {inv.id.toUpperCase()}
                                    <Badge tone={balance === 0 ? 'ok' : 'warn'}>
                                      {balance === 0 ? tr('Paid', 'Payée') : tr(`${money(balance)} to pay`, `${money(balance)} à payer`)}
                                    </Badge>
                                  </p>
                                  <p className="text-sm text-slate-600 tabular-nums">
                                    {tr('Total', 'Total')} {money(inv.totalAmount)}
                                    {inv.discount > 0 && <> · {tr('insurance paid', 'assurance')} {money(inv.discount)}</>}
                                  </p>
                                </div>

                                <div className="flex flex-wrap items-center gap-2">
                                  {balance > 0 && payingInvoiceId !== inv.id && (
                                    <Button onClick={() => setPayingInvoiceId(inv.id)}>{tr('Pay with mobile money', 'Payer par Mobile Money')}</Button>
                                  )}
                                  <Button tone="plain" onClick={() => setViewingReceiptInvoice(inv)}>{tr('View details', 'Voir le détail')}</Button>
                                </div>
                              </div>

                              {payingInvoiceId === inv.id && (
                                <div className="border-t border-slate-200/70 pt-3 space-y-3">
                                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                                    <FormField label={tr('Mobile money service', 'Service Mobile Money')}>
                                      {(p) => (
                                        <select {...p} value={momoProvider} onChange={(e) => setMomoProvider(e.target.value as MobileMoneyProvider)} className={fieldCls}>
                                          <option value="MTN MoMo">MTN Mobile Money</option>
                                          <option value="Orange Money">Orange Money</option>
                                        </select>
                                      )}
                                    </FormField>
                                    <FormField label={tr('Phone number', 'Numéro de téléphone')}>
                                      {(p) => (
                                        <input type="text" inputMode="tel" {...p} value={momoPhone} onChange={(e) => setMomoPhone(e.target.value)} className={fieldCls} />
                                      )}
                                    </FormField>
                                  </div>
                                  {rcApi && (
                                    <div className="space-y-3" aria-label={gt('Manual mobile-money entry')}>
                                      <FormField label={gt('Transaction reference (from the SMS or receipt)')}>
                                        {(p) => <input type="text" {...p} value={momoRef} onChange={(e) => setMomoRef(e.target.value)} className={fieldCls} />}
                                      </FormField>
                                      <FormField label={gt('Proof (SMS text or receipt number)')}>
                                        {(p) => <input type="text" maxLength={500} {...p} value={momoProof} onChange={(e) => setMomoProof(e.target.value)} className={fieldCls} />}
                                      </FormField>
                                      {manualPayment && <div data-testid="reconciliation-state" className="text-sm text-slate-700">{gt('Reconciliation')}: {gt('Pending reconciliation')} ({manualPayment.reference})</div>}
                                      {manualMsg && <div role={manualMsg.kind === 'err' ? 'alert' : 'status'} className={`text-sm ${manualMsg.kind === 'err' ? 'text-red-700' : 'text-emerald-700'}`}>{manualMsg.text}</div>}
                                    </div>
                                  )}
                                  <div className="flex flex-wrap justify-end gap-2">
                                    <Button tone="plain" onClick={() => setPayingInvoiceId(null)}>{tr('Cancel', 'Annuler')}</Button>
                                    <Button onClick={() => handlePayPatientInvoice(inv)}>{tr(`Pay ${money(balance)}`, `Payer ${money(balance)}`)}</Button>
                                  </div>
                                </div>
                              )}
                            </li>
                          );
                        })}
                      </ul>
                    )}
                  </Panel>
                );
              })()}

              <PatientVitalsTrend
                patient={activePatient}
                language={language}
              />
            </>
          )}
        </>
      ) : (
        <Panel title={intakeSuccess ? undefined : tr('Tell us about your visit', 'Parlez-nous de votre visite')}>
          {intakeSuccess ? (
            <div className="py-8 text-center space-y-3">
              <h2 className="text-xl font-semibold text-slate-900">{tr('Thank you. You are on the waiting list.', "Merci. Vous êtes sur la liste d'attente.")}</h2>
              <p className="text-base text-slate-700 max-w-md mx-auto">
                {tr('Your clinic number is', 'Votre numéro de dossier est')} <strong>{activePatient?.clinicNumber}</strong>.{' '}
                {tr('Please take a seat. A nurse will call your name.', 'Veuillez vous asseoir. Un infirmier vous appellera.')}
              </p>
              <Button
                className="min-h-11"
                onClick={() => {
                  setShowSelfIntake(false);
                  setIntakeSuccess(false);
                }}
              >
                {tr('Done', 'Terminer')}
              </Button>
            </div>
          ) : (
            <form onSubmit={handleSelfIntakeSubmit} className="space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <FormField label={tr('Full name', 'Nom complet')} required>
                  {(p) => <input type="text" required {...p} value={intakeName} onChange={(e) => setIntakeName(e.target.value)} className={fieldCls} />}
                </FormField>
                <FormField label={tr('Village or neighbourhood', 'Village ou quartier')} required>
                  {(p) => <input type="text" required {...p} value={intakeVillage} onChange={(e) => setIntakeVillage(e.target.value)} className={fieldCls} />}
                </FormField>
              </div>

              <div className="grid grid-cols-2 sm:grid-cols-3 gap-4">
                <FormField label={tr('Age', 'Âge')}>
                  {(p) => (
                    <input type="number" min="1" max="110" {...p} value={intakeAge} onChange={(e) => setIntakeAge(parseInt(e.target.value, 10))} className={`${fieldCls} tabular-nums`} />
                  )}
                </FormField>
                <FormField label={tr('Sex', 'Sexe')}>
                  {(p) => (
                    <select {...p} value={intakeGender} onChange={(e) => setIntakeGender(e.target.value as any)} className={fieldCls}>
                      <option value="female">{tr('Female', 'Femme')}</option>
                      <option value="male">{tr('Male', 'Homme')}</option>
                      <option value="other">{tr('Other', 'Autre')}</option>
                    </select>
                  )}
                </FormField>
                <div className="col-span-2 sm:col-span-1">
                  <FormField label={tr('Phone number', 'Numéro de téléphone')}>
                    {(p) => <input type="text" inputMode="tel" {...p} value={intakePhone} onChange={(e) => setIntakePhone(e.target.value)} className={fieldCls} />}
                  </FormField>
                </div>
              </div>

              <FormField label={t.qReasonForVisit} required>
                {(p) => (
                  <textarea rows={3} required {...p} value={intakeReason} onChange={(e) => setIntakeReason(e.target.value)} placeholder={t.qReasonPlaceholder} className={`${controlCls} text-base`} />
                )}
              </FormField>

              <div className="grid grid-cols-2 gap-4">
                <FormField label={t.qDuration}>
                  {(p) => (
                    <input type="number" min="1" {...p} value={intakeDuration} onChange={(e) => setIntakeDuration(parseInt(e.target.value, 10))} className={`${fieldCls} tabular-nums`} />
                  )}
                </FormField>
                <FormField label={tr('Unit', 'Unité')}>
                  {(p) => (
                    <select {...p} value={intakeDurationUnit} onChange={(e) => setIntakeDurationUnit(e.target.value as any)} className={fieldCls}>
                      <option value="hours">{t.durationHours}</option>
                      <option value="days">{t.durationDays}</option>
                      <option value="weeks">{t.durationWeeks}</option>
                    </select>
                  )}
                </FormField>
              </div>

              <div className="space-y-2">
                <p className="text-sm font-medium text-slate-800">{t.qPriorMeds}</p>
                <Segmented
                  label={t.qPriorMeds}
                  value={intakePriorMeds ? 'yes' : 'no'}
                  onChange={(v) => setIntakePriorMeds(v === 'yes')}
                  options={[{ value: 'no', label: t.no }, { value: 'yes', label: t.yes }]}
                />
                {intakePriorMeds && (
                  <input
                    type="text"
                    aria-label={t.qMedDetailsPlaceholder}
                    value={intakeMedDetails}
                    onChange={(e) => setIntakeMedDetails(e.target.value)}
                    placeholder={t.qMedDetailsPlaceholder}
                    className={fieldCls}
                  />
                )}
              </div>

              <div className="flex justify-end pt-2">
                <Button type="submit" className="min-h-11">{tr('Send', 'Envoyer')}</Button>
              </div>
            </form>
          )}
        </Panel>
      )}

      {showQRModal && activePatient && (
        <PatientQRCodeModal
          patient={activePatient}
          language={language}
          onClose={() => setShowQRModal(false)}
        />
      )}

      {/* Dialog: bill details, printable */}
      {viewingReceiptInvoice && (
        <Dialog
          title={`${tr('Bill', 'Facture')} ${viewingReceiptInvoice.id.toUpperCase()}`}
          subtitle={`${viewingReceiptInvoice.patientName} · ${tr('Status', 'Statut')}: ${sentenceCase(viewingReceiptInvoice.status)}`}
          onClose={() => setViewingReceiptInvoice(null)}
          size="xl"
          printable
          footer={
            <div className="no-print flex flex-wrap items-center justify-between gap-3 w-full">
              <Badge tone={viewingReceiptInvoice.balanceDue === 0 ? 'ok' : 'warn'}>
                {viewingReceiptInvoice.balanceDue === 0 ? tr('Paid', 'Payée') : tr('To pay', 'À payer')}
              </Badge>
              <div className="flex gap-2">
                <Button tone="plain" onClick={() => setViewingReceiptInvoice(null)}>{tr('Close', 'Fermer')}</Button>
                <Button onClick={() => window.print()}>{tr('Print', 'Imprimer')}</Button>
              </div>
            </div>
          }
        >
          <div className="space-y-4">
            <ul className="divide-y divide-slate-200/70 text-sm">
              {viewingReceiptInvoice.lines.map((ln) => (
                <li key={ln.id} className="py-2 flex items-start justify-between gap-3">
                  <span className="min-w-0 text-slate-900">
                    {ln.description} <span className="text-slate-500 tabular-nums">({ln.quantity} × {money(ln.unitPrice)})</span>
                  </span>
                  <span className="shrink-0 font-medium text-slate-900 tabular-nums">{money(ln.total)}</span>
                </li>
              ))}
            </ul>

            <dl className="space-y-1.5 text-sm border-t border-slate-200 pt-3">
              <div className="flex justify-between gap-3 text-slate-600">
                <dt>{tr('Subtotal', 'Sous-total')}</dt>
                <dd className="tabular-nums">{money(viewingReceiptInvoice.subtotal)}</dd>
              </div>
              {viewingReceiptInvoice.discount > 0 && (
                <div className="flex justify-between gap-3 text-slate-600">
                  <dt>{tr('Paid by insurance', "Pris en charge par l'assurance")}</dt>
                  <dd className="tabular-nums">-{money(viewingReceiptInvoice.discount)}</dd>
                </div>
              )}
              <div className="flex justify-between gap-3 text-slate-900 font-semibold">
                <dt>{tr('Total', 'Total')}</dt>
                <dd className="tabular-nums">{money(viewingReceiptInvoice.totalAmount)}</dd>
              </div>
              <div className="flex justify-between gap-3 text-base text-slate-900 font-semibold">
                <dt>{tr('Left to pay', 'Reste à payer')}</dt>
                <dd className="tabular-nums">{money(viewingReceiptInvoice.balanceDue)}</dd>
              </div>
            </dl>
          </div>
        </Dialog>
      )}
    </Page>
  );
};
