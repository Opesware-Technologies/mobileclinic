/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Insurance: patient policies (verification, paper-certificate override, co-pay estimate), letters of guarantee and payer agreements.
 */

import React, { useState, useEffect, useId, useMemo } from 'react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi } from '../api/moduleSource';
import { createPatientAccessApi, type InsurancePolicy, type InsuranceVerification } from '../api/patientAccessApi';
import { insuranceT } from '../i18n/insuranceScreens';
import { useRevenueSource } from '../api/revenueDataSource';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { errorMessage } from '../api/dataSourceCommon';
import {
  PatientInsurancePolicy,
  InsuranceVerificationLog,
  InsuranceProvider,
  Patient,
  PayerConvention,
  LetterOfGuarantee,
} from '../types/index.ts';
import { Plus, X } from 'lucide-react';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';

const ctl = `${controlCls} min-h-10`;

/** Solid white dialog: one title, a close button, the form's actions at the bottom right. */
const Dialog: React.FC<{ title: string; onClose: () => void; closeLabel: string; children: React.ReactNode }> = ({ title, onClose, closeLabel, children }) => {
  const id = useId();
  return (
    <div className="fixed inset-0 z-50 flex items-start sm:items-center justify-center bg-slate-900/50 p-4 overflow-y-auto">
      <div role="dialog" aria-modal="true" aria-labelledby={id} className="bg-white w-full max-w-md rounded-2xl border border-slate-200 p-5 sm:p-6">
        <div className="flex items-start justify-between gap-3 mb-4">
          <h2 id={id} className="text-base font-semibold text-slate-900 pt-2">{title}</h2>
          <button type="button" onClick={onClose} aria-label={closeLabel}
            className="w-10 h-10 shrink-0 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 cursor-pointer">
            <X className="w-5 h-5" aria-hidden="true" />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
};

function parseCoveragePercentage(coverageLevel?: string): number {
  if (!coverageLevel) return 0;
  if (coverageLevel === 'VIP') return 90;
  if (coverageLevel === 'Premium') return 80;
  if (coverageLevel === 'Standard') return 70;
  const match = coverageLevel.match(/(\d+)\s*%/);
  return match ? Math.min(100, Math.max(0, parseInt(match[1], 10))) : 80;
}

const policyFromServer = (p: InsurancePolicy): PatientInsurancePolicy => ({
  id: p.id, patientId: p.patientId, provider: p.provider, policyNumber: p.policyNumber, groupNumber: p.groupNumber ?? undefined,
  expiryDate: p.expiryDate, coverageLevel: p.coverageLevel, status: p.status, lastVerifiedAt: p.lastVerifiedAt ?? undefined,
});
const verFromServer = (v: InsuranceVerification): InsuranceVerificationLog => ({ ...v });

export const InsuranceVerifier: React.FC = () => {
  const [policies, setPolicies] = useState<PatientInsurancePolicy[]>([]);
  const [patients, setPatients] = useState<Record<string, Patient>>({});
  const [offlinePatientList, setPatientList] = useState<Patient[]>([]);
  // DataSource switch: flag api.revenue_cycle OFF => offlineDb exactly as before; ON => typed client (conventions + letters of guarantee).
  const rev = useRevenueSource('payer');
  const patientSrc = usePatientDirectorySource();
  const apiMode = rev.mode === 'api';
  const [pecError, setPecError] = useState<string | null>(null);
  const paApi = useModuleApi('patient_access', createPatientAccessApi);
  const it = insuranceT(typeof document !== 'undefined' ? document.documentElement.lang : undefined);
  const [apiNote, setApiNote] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [overrideReason, setOverrideReason] = useState('');
  const patientList = apiMode && patientSrc.mode === 'api' && patientSrc.patients ? patientSrc.patients : offlinePatientList;
  const [logs, setLogs] = useState<InsuranceVerificationLog[]>([]);
  const [offlineConventions, setConventions] = useState<PayerConvention[]>(() =>
    offlineDb.getPayerConventions()
  );
  const [offlineLetters, setLettersOfGuarantee] = useState<LetterOfGuarantee[]>(() =>
    offlineDb.getLettersOfGuarantee()
  );
  const conventions = apiMode && !rev.loadError ? (rev.payer?.conventions ?? []) : offlineConventions;
  const lettersOfGuarantee = apiMode && !rev.loadError ? (rev.payer?.letters ?? []) : offlineLetters;
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedPolicy, setSelectedPolicy] = useState<PatientInsurancePolicy | null>(null);
  const [isVerifying, setIsVerifying] = useState(false);

  // Interactive Co-Pay Calculator State
  const [estimateAmountXaf, setEstimateAmountXaf] = useState<number>(25000);

  // New Policy Enrollment Modal State
  const [showEnrollModal, setShowEnrollModal] = useState(false);
  const [enrollPatientId, setEnrollPatientId] = useState('pat-1');
  const [enrollProvider, setEnrollProvider] = useState<InsuranceProvider>('CNPS');
  const [enrollPolicyNumber, setEnrollPolicyNumber] = useState('CNPS-2026-99412');
  const [enrollCoverageLevel, setEnrollCoverageLevel] = useState<'Standard' | 'Premium' | 'VIP'>('Premium');
  const [enrollExpiryDate, setEnrollExpiryDate] = useState('2027-12-31');

  // New Letter of Guarantee (Prise en Charge) Modal State
  const [showPecModal, setShowPecModal] = useState(false);
  const [pecPatientId, setPecPatientId] = useState('p-101');
  const [pecConventionId, setPecConventionId] = useState('conv-01');
  const [pecCeilingXaf, setPecCeilingXaf] = useState(300000);
  const [pecCoveragePct, setPecCoveragePct] = useState(80);
  const [pecExpiresAt, setPecExpiresAt] = useState('2027-03-31');
  const [pecDiagnosis, setPecDiagnosis] = useState('O14.1 — Surveillance CPN & Hospitalisation');

  const apiPatientKey = paApi && patientSrc.mode === 'api' && patientSrc.patients ? patientSrc.patients.map((x) => x.id).join(',') : '';
  // API mode: the contract lists policies per patient only (no facility-wide list), so one call per directory patient (first 50).
  useEffect(() => {
    if (!paApi || !patientSrc.patients) return;
    const pats = patientSrc.patients.slice(0, 50);
    const m: Record<string, Patient> = {};
    pats.forEach((x) => { m[x.id] = x as unknown as Patient; });
    setPatients(m);
    let cancelled = false;
    Promise.all(pats.map((x) => paApi.listPolicies(x.id, { limit: 100 }).then((r) => r.items)))
      .then((lists) => {
        if (cancelled) return;
        const all = lists.flat().map(policyFromServer);
        setPolicies(all);
        setSelectedPolicy((prev) => all.find((q) => q.id === prev?.id) ?? all[0] ?? null);
      })
      .catch((err) => { if (!cancelled) setApiNote({ kind: 'err', text: it('Policies could not be loaded from the server.') }); });
    return () => { cancelled = true; };
  }, [paApi, apiPatientKey]);
  useEffect(() => {
    if (!paApi || !selectedPolicy) return;
    let cancelled = false;
    paApi.listVerifications(selectedPolicy.id, { limit: 100 }).then((r) => { if (!cancelled) setLogs(r.items.map(verFromServer)); }).catch(() => { if (!cancelled) setLogs([]); });
    return () => { cancelled = true; };
  }, [paApi, selectedPolicy?.id]);

  useEffect(() => {
    if (paApi) return;
    const allPolicies = offlineDb.getInsurancePolicies();
    setPolicies(allPolicies);
    setLogs(offlineDb.getInsuranceVerificationLogs());
    setConventions(offlineDb.getPayerConventions());
    setLettersOfGuarantee(offlineDb.getLettersOfGuarantee());
    if (allPolicies.length > 0) {
      setSelectedPolicy(allPolicies[0]);
    }

    const allPats = offlineDb.getPatients();
    setPatientList(allPats);
    if (allPats.length > 0) {
      setEnrollPatientId(allPats[0].id);
      setPecPatientId(allPats[0].id);
    }
    const patientMap: Record<string, Patient> = {};
    allPats.forEach((p) => {
      patientMap[p.id] = p;
    });
    setPatients(patientMap);
  }, []);

  const handleVerify = (isOverride: boolean) => {
    if (!selectedPolicy) return;
    if (paApi) {
      if (isOverride && !overrideReason.trim()) { setApiNote({ kind: 'err', text: it('A reason is required for a paper-certificate override.') }); return; }
      setIsVerifying(true); setApiNote(null);
      paApi.verifyPolicy(selectedPolicy.id, isOverride ? overrideReason.trim() : undefined)
        .then(async (v) => {
          setApiNote({ kind: v.status === 'error' ? 'err' : 'ok', text: `${it('Verification result')}: ${v.status}${v.message ? ` (${v.message})` : ''}` });
          const [pol, vers] = await Promise.all([paApi.getPolicy(selectedPolicy.id), paApi.listVerifications(selectedPolicy.id, { limit: 100 })]);
          const np = policyFromServer(pol);
          setPolicies((prev) => prev.map((q) => (q.id === np.id ? np : q)));
          setSelectedPolicy(np);
          setLogs(vers.items.map(verFromServer));
          if (isOverride) setOverrideReason('');
        })
        .catch((err) => setApiNote({ kind: 'err', text: it('The server refused the request. Nothing was changed.') }))
        .finally(() => setIsVerifying(false));
      return;
    }
    setIsVerifying(true);

    const delay = isOverride ? 150 : 500;

    setTimeout(() => {
      const currentUser = offlineDb.getCurrentUser();
      offlineDb.verifyInsurancePolicy(
        selectedPolicy.id,
        currentUser?.fullName || 'System Admin',
        isOverride
      );

      setLogs(offlineDb.getInsuranceVerificationLogs());
      const updated = offlineDb.getInsurancePolicies();
      setPolicies(updated);
      setSelectedPolicy((prev) => {
        if (!prev) return null;
        return updated.find((p) => p.id === prev.id) || prev;
      });
      setIsVerifying(false);
    }, delay);
  };

  const handleEnrollPolicy = (e: React.FormEvent) => {
    e.preventDefault();
    if (paApi) {
      setApiNote(null);
      paApi.enrollPolicy({ patientId: enrollPatientId, provider: enrollProvider, policyNumber: enrollPolicyNumber, coverageLevel: enrollCoverageLevel, status: 'pending_verification', expiryDate: enrollExpiryDate })
        .then((created) => { const np = policyFromServer(created); setPolicies((prev) => [...prev, np]); setSelectedPolicy(np); setShowEnrollModal(false); })
        .catch((err) => setApiNote({ kind: 'err', text: it('The server refused the request. Nothing was changed.') }));
      return;
    }
    const created = offlineDb.createInsurancePolicy({
      patientId: enrollPatientId,
      provider: enrollProvider,
      policyNumber: enrollPolicyNumber,
      coverageLevel: enrollCoverageLevel,
      status: 'active',
      expiryDate: new Date(enrollExpiryDate).toISOString(),
      lastVerifiedAt: new Date().toISOString(),
    });
    const updated = offlineDb.getInsurancePolicies();
    setPolicies(updated);
    setSelectedPolicy(created);
    setShowEnrollModal(false);
  };

  const handleIssuePec = async (e: React.FormEvent) => {
    e.preventDefault();
    const pat = (apiMode ? patientList.find((x) => x.id === pecPatientId) : undefined) || patients[pecPatientId] || patientList[0];
    const conv = conventions.find((c) => c.id === pecConventionId) || conventions[0];
    if (!pat || !conv) return;

    if (apiMode) {
      setPecError(null);
      try {
        await rev.issueLetter({
          patientId: pat.id,
          conventionId: conv.id,
          coveragePct: pecCoveragePct,
          ceilingAmountXaf: pecCeilingXaf,
          coveredServices: ['consultation', 'laboratory', 'pharmacy', 'inpatient_bed'],
          issuedAt: new Date().toISOString().split('T')[0],
          expiresAt: pecExpiresAt,
          diagnosisCode: pecDiagnosis,
        });
        setShowPecModal(false);
      } catch (err) {
        setPecError(`Letter of guarantee not issued: ${errorMessage(err)}`);
      }
      return;
    }

    offlineDb.issueLetterOfGuarantee({
      patientId: pat.id,
      patientName: pat.fullName,
      payerName: conv.payerName,
      conventionId: conv.id,
      coveragePct: pecCoveragePct,
      ceilingAmountXaf: pecCeilingXaf,
      coveredServices: ['consultation', 'laboratory', 'pharmacy', 'inpatient_bed'],
      issuedAt: new Date().toISOString().split('T')[0],
      expiresAt: pecExpiresAt,
      authorizedBy: conv.contactPerson,
      diagnosisCode: pecDiagnosis,
    });
    setLettersOfGuarantee(offlineDb.getLettersOfGuarantee());
    setShowPecModal(false);
  };

  const lang = typeof document !== 'undefined' ? document.documentElement.lang : undefined;
  const L = (en: string, fr: string) => (lang === 'fr' ? fr : en);
  const [view, setView] = useState<'policies' | 'letters' | 'conventions'>('policies');
  const [letterSearch, setLetterSearch] = useState('');
  const [conventionSearch, setConventionSearch] = useState('');
  const debouncedSearch = useDebouncedValue(searchQuery).trim().toLowerCase();
  const debouncedLetterSearch = useDebouncedValue(letterSearch).trim().toLowerCase();
  const debouncedConventionSearch = useDebouncedValue(conventionSearch).trim().toLowerCase();

  const filteredPolicies = useMemo(() => policies.filter((p) => {
    const patient = patients[p.patientId];
    const patientName = patient?.fullName.toLowerCase() || '';
    const policyNum = p.policyNumber.toLowerCase();
    const provider = p.provider.toLowerCase();
    return (
      patientName.includes(debouncedSearch) ||
      policyNum.includes(debouncedSearch) ||
      provider.includes(debouncedSearch)
    );
  }), [policies, patients, debouncedSearch]);
  const filteredLetters = useMemo(() => {
    if (!debouncedLetterSearch) return lettersOfGuarantee;
    return lettersOfGuarantee.filter((pec) =>
      [pec.pecNumber, pec.patientName, pec.payerName, pec.diagnosisCode].some((v) => (v ?? '').toString().toLowerCase().includes(debouncedLetterSearch)));
  }, [lettersOfGuarantee, debouncedLetterSearch]);
  const filteredConventions = useMemo(() => {
    if (!debouncedConventionSearch) return conventions;
    return conventions.filter((c) =>
      [c.conventionCode, c.payerName, c.claimSubmissionChannel].some((v) => (v ?? '').toString().toLowerCase().includes(debouncedConventionSearch)));
  }, [conventions, debouncedConventionSearch]);
  const policyPg = usePagination(filteredPolicies, { pageSize: 20, resetKey: debouncedSearch });
  const logPg = usePagination(logs, { pageSize: 10, resetKey: paApi ? selectedPolicy?.id : undefined });
  const letterPg = usePagination(filteredLetters, { pageSize: 20, resetKey: debouncedLetterSearch });
  const conventionPg = usePagination(filteredConventions, { pageSize: 20, resetKey: debouncedConventionSearch });

  // Counts always come from the full lists, never from a page or a search.
  const activeCount = policies.filter((p) => p.status === 'active').length;
  const expiredCount = policies.filter((p) => p.status === 'expired').length;
  const pendingCount = policies.length - activeCount - expiredCount;

  const coPayBreakdown = useMemo(() => {
    const pct = selectedPolicy ? parseCoveragePercentage(selectedPolicy.coverageLevel) : 0;
    const insurerShare = Math.round((estimateAmountXaf * pct) / 100);
    const patientCoPay = Math.max(0, estimateAmountXaf - insurerShare);
    return { pct, insurerShare, patientCoPay };
  }, [selectedPolicy, estimateAmountXaf]);

  const statusBadge = (status: string) => {
    if (status === 'active') return <Badge tone="ok">{L('Active', 'Active')}</Badge>;
    if (status === 'expired') return <Badge tone="danger">{L('Expired', 'Expirée')}</Badge>;
    if (status === 'pending_verification') return <Badge tone="warn">{L('To check', 'À contrôler')}</Badge>;
    return <Badge tone="warn">{status.replace('_', ' ')}</Badge>;
  };
  const selectedPatient = selectedPolicy ? patients[selectedPolicy.patientId] : undefined;
  const closeLabel = L('Close', 'Fermer');
  const openPec = () => { setPecError(null); setShowPecModal(true); };

  return (
    <Page>
      {apiMode && rev.loadError && (
        <div role="alert" className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-sm text-amber-900">
          {L('Could not load payer agreements and letters of guarantee from the server', 'Impossible de charger les conventions et les prises en charge depuis le serveur')} ({rev.loadError}). {L('Showing the saved copy, which may be out of date.', 'La copie enregistrée est affichée et peut ne pas être à jour.')}
        </div>
      )}
      <PageHeader
        title={L('Insurance', 'Assurance')}
        subtitle={L('Check a patient’s cover before billing.', 'Contrôlez la couverture d’un patient avant de facturer.')}
        actions={
          <>
            <Button tone="plain" onClick={openPec}>{L('Issue letter of guarantee', 'Émettre une prise en charge')}</Button>
            <Button onClick={() => setShowEnrollModal(true)}><Plus className="w-4 h-4" aria-hidden="true" />{L('Register policy', 'Enregistrer une police')}</Button>
          </>
        }
      />

      <StatGrid className="xl:grid-cols-4!">
        <StatTile label={L('Active policies', 'Polices actives')} value={activeCount} tone="ok" />
        <StatTile label={L('Policies to check', 'Polices à contrôler')} value={pendingCount} tone={pendingCount > 0 ? 'warn' : 'neutral'} />
        <StatTile label={L('Expired policies', 'Polices expirées')} value={expiredCount} tone={expiredCount > 0 ? 'danger' : 'neutral'} />
        <StatTile label={L('Letters of guarantee', 'Prises en charge')} value={lettersOfGuarantee.length} />
      </StatGrid>

      <Segmented
        label={L('Insurance views', 'Vues assurance')}
        value={view}
        onChange={setView}
        options={[
          { value: 'policies', label: L('Policies', 'Polices'), count: policies.length },
          { value: 'letters', label: L('Letters of guarantee', 'Prises en charge'), count: lettersOfGuarantee.length },
          { value: 'conventions', label: L('Payer agreements', 'Conventions'), count: conventions.length },
        ]}
      />

      {view === 'policies' && (
        <>
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
            <Panel className="lg:col-span-2">
              <Toolbar>
                <SearchInput value={searchQuery} onChange={setSearchQuery} label={L('Search policies', 'Rechercher une police')}
                  placeholder={L('Search patient, insurer or policy number', 'Rechercher un patient, un assureur ou un numéro de police')} />
              </Toolbar>
              {filteredPolicies.length === 0 ? (
                <EmptyState
                  title={policies.length === 0 ? L('No policies registered yet.', 'Aucune police enregistrée.') : L('No policy matches this search.', 'Aucune police ne correspond à cette recherche.')}
                  action={policies.length === 0 ? undefined
                    : <Button size="sm" tone="plain" onClick={() => setSearchQuery('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
                />
              ) : (
                <Table label={L('Policies', 'Polices')}>
                  <thead>
                    <tr>
                      <th scope="col">{L('Patient', 'Patient')}</th>
                      <th scope="col">{L('Insurer', 'Assureur')}</th>
                      <th scope="col">{L('Cover', 'Couverture')}</th>
                      <th scope="col">{L('Policy number', 'N° de police')}</th>
                      <th scope="col">{L('Status', 'Statut')}</th>
                      <th scope="col" className="text-right">{L('Action', 'Action')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {policyPg.pageItems.map((p) => {
                      const isSelected = selectedPolicy?.id === p.id;
                      return (
                        <tr key={p.id} className="h-12 cursor-pointer hover:bg-white/70" onClick={() => setSelectedPolicy(p)}>
                          <td>
                            <div className="font-medium text-slate-900">{patients[p.patientId]?.fullName || L('Registered patient', 'Patient enregistré')}</div>
                            <div className="text-xs text-slate-500">{patients[p.patientId]?.clinicNumber}</div>
                          </td>
                          <td className="text-slate-700">{p.provider}</td>
                          <td className="text-slate-700">{p.coverageLevel}</td>
                          <td className="text-slate-700 tabular-nums">{p.policyNumber}</td>
                          <td>{statusBadge(p.status)}</td>
                          <td className="text-right whitespace-nowrap">
                            {isSelected
                              ? <Badge tone="info">{L('Selected', 'Sélectionnée')}</Badge>
                              : <Button size="sm" tone="plain" onClick={() => setSelectedPolicy(p)}>{L('Select', 'Sélectionner')}</Button>}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </Table>
              )}
              <Pagination {...policyPg.bar} language={lang} />
            </Panel>

            <Panel title={L('Selected policy', 'Police sélectionnée')}>
              {selectedPolicy ? (
                <div className="space-y-4">
                  <div>
                    <div className="text-sm font-semibold text-slate-900">{selectedPatient?.fullName}</div>
                    <div className="text-xs text-slate-500">{selectedPatient?.phone}</div>
                  </div>
                  <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-sm border-t border-slate-200/70 pt-4">
                    <div><dt className="text-xs text-slate-500">{L('Insurer', 'Assureur')}</dt><dd className="text-slate-900">{selectedPolicy.provider}</dd></div>
                    <div><dt className="text-xs text-slate-500">{L('Cover', 'Couverture')}</dt><dd className="text-slate-900">{selectedPolicy.coverageLevel}</dd></div>
                    <div><dt className="text-xs text-slate-500">{L('Policy number', 'N° de police')}</dt><dd className="text-slate-900 tabular-nums break-all">{selectedPolicy.policyNumber}</dd></div>
                    <div><dt className="text-xs text-slate-500">{L('Status', 'Statut')}</dt><dd>{statusBadge(selectedPolicy.status)}</dd></div>
                  </dl>

                  {apiNote && <div role={apiNote.kind === 'err' ? 'alert' : 'status'} className={`text-sm ${apiNote.kind === 'err' ? 'text-red-700' : 'text-emerald-700'}`}>{apiNote.text}</div>}
                  {paApi && (
                    <FormField label={it('Override reason (paper certificate)')}>
                      {(f) => <input {...f} type="text" value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} className={ctl} />}
                    </FormField>
                  )}
                  <div className="flex flex-col gap-2">
                    <Button busy={isVerifying} onClick={() => handleVerify(false)}>{L('Verify cover', 'Vérifier la couverture')}</Button>
                    <Button tone="plain" disabled={isVerifying} onClick={() => handleVerify(true)}>{L('Accept paper certificate', 'Accepter le certificat papier')}</Button>
                  </div>

                  <div className="border-t border-slate-200/70 pt-4 space-y-3">
                    <FormField label={L('Bill estimate (XAF)', 'Estimation de la facture (XAF)')}>
                      {(f) => (
                        <input {...f} type="number" min={1000} step={500} value={estimateAmountXaf}
                          onChange={(e) => setEstimateAmountXaf(Number(e.target.value))} className={`${ctl} text-right tabular-nums`} />
                      )}
                    </FormField>
                    <dl className="text-sm space-y-2">
                      <div className="flex justify-between gap-3">
                        <dt className="text-slate-600">{L('Insurer pays', 'Part assureur')} ({coPayBreakdown.pct}%)</dt>
                        <dd className="tabular-nums text-slate-900">{coPayBreakdown.insurerShare.toLocaleString()} XAF</dd>
                      </div>
                      <div className="flex justify-between gap-3 border-t border-slate-200/70 pt-2 font-semibold text-slate-900">
                        <dt>{L('Patient pays', 'Part patient')}</dt>
                        <dd className="tabular-nums">{coPayBreakdown.patientCoPay.toLocaleString()} XAF</dd>
                      </div>
                    </dl>
                  </div>
                </div>
              ) : (
                <EmptyState title={L('No policy selected.', 'Aucune police sélectionnée.')} body={L('Select a policy in the list to verify it.', 'Sélectionnez une police dans la liste pour la vérifier.')} />
              )}
            </Panel>
          </div>

          <Panel title={L('Verification history', 'Historique des vérifications')}>
            {logs.length === 0 ? (
              <EmptyState title={L('No verification recorded yet.', 'Aucune vérification enregistrée.')} />
            ) : (
              <Table label={L('Verification history', 'Historique des vérifications')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Date', 'Date')}</th>
                    <th scope="col">{L('Result', 'Résultat')}</th>
                    <th scope="col">{L('Details', 'Détails')}</th>
                    <th scope="col">{L('Checked by', 'Contrôlé par')}</th>
                  </tr>
                </thead>
                <tbody>
                  {logPg.pageItems.map((log) => (
                    <tr key={log.id} className="h-12">
                      <td className="whitespace-nowrap tabular-nums text-slate-700">{new Date(log.timestamp).toLocaleString()}</td>
                      <td>
                        <span className="inline-flex flex-wrap gap-1">
                          {log.status === 'verified'
                            ? <Badge tone="ok">{L('Confirmed', 'Confirmée')}</Badge>
                            : <Badge tone="danger">{L('Not confirmed', 'Non confirmée')}</Badge>}
                          {log.isOfflineOverride && <Badge tone="warn">{L('Paper certificate', 'Certificat papier')}</Badge>}
                        </span>
                      </td>
                      <td className="text-slate-900">{log.message}</td>
                      <td className="text-slate-700">{log.verifiedBy}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...logPg.bar} language={lang} />
          </Panel>
        </>
      )}

      {view === 'letters' && (
        <Panel>
          <Toolbar>
            <SearchInput value={letterSearch} onChange={setLetterSearch} label={L('Search letters of guarantee', 'Rechercher une prise en charge')}
              placeholder={L('Search number, patient or payer', 'Rechercher un numéro, un patient ou un payeur')} />
          </Toolbar>
          {filteredLetters.length === 0 ? (
            <EmptyState
              title={lettersOfGuarantee.length === 0 ? L('No letter of guarantee issued yet.', 'Aucune prise en charge émise.') : L('No letter matches this search.', 'Aucune prise en charge ne correspond à cette recherche.')}
              action={lettersOfGuarantee.length === 0 ? undefined
                : <Button size="sm" tone="plain" onClick={() => setLetterSearch('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
            />
          ) : (
            <Table label={L('Letters of guarantee', 'Prises en charge')}>
              <thead>
                <tr>
                  <th scope="col">{L('Number', 'Numéro')}</th>
                  <th scope="col">{L('Patient', 'Patient')}</th>
                  <th scope="col">{L('Payer', 'Payeur')}</th>
                  <th scope="col">{L('Indication', 'Indication')}</th>
                  <th scope="col" className="text-right">{L('Cover', 'Couverture')}</th>
                  <th scope="col" className="text-right">{L('Ceiling', 'Plafond')}</th>
                  <th scope="col" className="text-right">{L('Used', 'Consommé')}</th>
                  <th scope="col" className="text-right">{L('Remaining', 'Restant')}</th>
                  <th scope="col">{L('Expires', 'Expire le')}</th>
                </tr>
              </thead>
              <tbody>
                {letterPg.pageItems.map((pec) => {
                  const remainingXaf = Math.max(0, pec.ceilingAmountXaf - pec.consumedAmountXaf);
                  const usedPct = Math.min(
                    100,
                    Math.round((pec.consumedAmountXaf / Math.max(1, pec.ceilingAmountXaf)) * 100)
                  );
                  return (
                    <tr key={pec.id} className="h-12">
                      <td className="whitespace-nowrap font-medium text-slate-900 tabular-nums">{pec.pecNumber}</td>
                      <td className="text-slate-900">{pec.patientName}</td>
                      <td className="text-slate-700">{pec.payerName}</td>
                      <td className="text-slate-700">{pec.diagnosisCode}</td>
                      <td className="text-right tabular-nums">{pec.coveragePct}%</td>
                      <td className="text-right tabular-nums whitespace-nowrap">{pec.ceilingAmountXaf.toLocaleString()} XAF</td>
                      <td className="text-right tabular-nums whitespace-nowrap">
                        {pec.consumedAmountXaf.toLocaleString()} XAF <span className="text-xs text-slate-500">({usedPct}%)</span>
                        <span aria-hidden="true" className="mt-1 ml-auto block h-1.5 w-24 rounded-full bg-slate-100 overflow-hidden">
                          <span className="block h-full bg-teal-600" style={{ width: `${usedPct}%` }} />
                        </span>
                      </td>
                      <td className="text-right tabular-nums whitespace-nowrap font-semibold text-slate-900">{remainingXaf.toLocaleString()} XAF</td>
                      <td className="whitespace-nowrap tabular-nums text-slate-700">{pec.expiresAt}</td>
                    </tr>
                  );
                })}
              </tbody>
            </Table>
          )}
          <Pagination {...letterPg.bar} language={lang} />
        </Panel>
      )}

      {view === 'conventions' && (
        <Panel>
          <Toolbar>
            <SearchInput value={conventionSearch} onChange={setConventionSearch} label={L('Search payer agreements', 'Rechercher une convention')}
              placeholder={L('Search payer or code', 'Rechercher un payeur ou un code')} />
          </Toolbar>
          {filteredConventions.length === 0 ? (
            <EmptyState
              title={conventions.length === 0 ? L('No payer agreement on file.', 'Aucune convention enregistrée.') : L('No agreement matches this search.', 'Aucune convention ne correspond à cette recherche.')}
              action={conventions.length === 0 ? undefined : <Button size="sm" tone="plain" onClick={() => setConventionSearch('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
            />
          ) : (
            <Table label={L('Payer agreements', 'Conventions')}>
              <thead>
                <tr>
                  <th scope="col">{L('Code', 'Code')}</th>
                  <th scope="col">{L('Payer', 'Payeur')}</th>
                  <th scope="col">{L('Claims sent by', 'Envoi des demandes')}</th>
                  <th scope="col" className="text-right">{L('Payment terms', 'Délai de paiement')}</th>
                  <th scope="col" className="text-right">{L('Patient share', 'Part patient')}</th>
                  <th scope="col" className="text-right">{L('Discount', 'Remise')}</th>
                  <th scope="col" className="text-right">{L('Yearly ceiling per patient', 'Plafond annuel par patient')}</th>
                </tr>
              </thead>
              <tbody>
                {conventionPg.pageItems.map((conv) => (
                  <tr key={conv.id} className="h-12">
                    <td className="whitespace-nowrap tabular-nums text-slate-700">{conv.conventionCode}</td>
                    <td className="font-medium text-slate-900">{conv.payerName}</td>
                    <td className="text-slate-700">{conv.claimSubmissionChannel ?? '–'}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{conv.paymentTermsDays != null ? `${conv.paymentTermsDays} ${L('days', 'jours')}` : '–'}</td>
                    <td className="text-right tabular-nums">{conv.defaultCoPayPct}%</td>
                    <td className="text-right tabular-nums">{conv.negotiatedDiscountPct}%</td>
                    <td className="text-right tabular-nums whitespace-nowrap">
                      {typeof conv.annualCeilingPerBeneficiaryXaf === 'number' ? `${conv.annualCeilingPerBeneficiaryXaf.toLocaleString()} XAF` : '–'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...conventionPg.bar} language={lang} />
        </Panel>
      )}

      {showEnrollModal && (
        <Dialog title={L('Register policy', 'Enregistrer une police')} onClose={() => setShowEnrollModal(false)} closeLabel={closeLabel}>
          <form onSubmit={handleEnrollPolicy} className="space-y-4">
            <FormField label={L('Patient', 'Patient')}>
              {(f) => (
                <select {...f} value={enrollPatientId} onChange={(e) => setEnrollPatientId(e.target.value)} className={ctl}>
                  {patientList.map((pat) => (
                    <option key={pat.id} value={pat.id}>
                      {pat.fullName} ({pat.clinicNumber})
                    </option>
                  ))}
                </select>
              )}
            </FormField>
            <FormField label={L('Insurer', 'Assureur')}>
              {(f) => (
                <select {...f} value={enrollProvider} onChange={(e) => setEnrollProvider(e.target.value as InsuranceProvider)} className={ctl}>
                  <option value="CNPS">CNPS</option>
                  <option value="AXA Mansard">AXA Mansard</option>
                  <option value="NSIA">NSIA Assurances</option>
                  <option value="Orange Assurance">Orange Assurance</option>
                  <option value="MTN Save">MTN Save</option>
                  <option value="Allianz">Allianz</option>
                  <option value="Chanas">Chanas Assurances</option>
                </select>
              )}
            </FormField>
            <FormField label={L('Policy number', 'N° de police')}>
              {(f) => <input {...f} type="text" value={enrollPolicyNumber} onChange={(e) => setEnrollPolicyNumber(e.target.value)} required className={ctl} />}
            </FormField>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label={L('Cover', 'Couverture')}>
                {(f) => (
                  <select {...f} value={enrollCoverageLevel} onChange={(e) => setEnrollCoverageLevel(e.target.value as 'Standard' | 'Premium' | 'VIP')} className={ctl}>
                    <option value="Standard">Standard (70%)</option>
                    <option value="Premium">Premium (80%)</option>
                    <option value="VIP">VIP (90%)</option>
                  </select>
                )}
              </FormField>
              <FormField label={L('Expiry date', 'Date d’expiration')}>
                {(f) => <input {...f} type="date" value={enrollExpiryDate} onChange={(e) => setEnrollExpiryDate(e.target.value)} required className={ctl} />}
              </FormField>
            </div>
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setShowEnrollModal(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit">{L('Save policy', 'Enregistrer la police')}</Button>
            </div>
          </form>
        </Dialog>
      )}

      {showPecModal && (
        <Dialog title={L('New letter of guarantee', 'Nouvelle prise en charge')} onClose={() => setShowPecModal(false)} closeLabel={closeLabel}>
          <form onSubmit={handleIssuePec} className="space-y-4">
            {pecError && (
              <div role="alert" className="p-3 rounded-xl bg-red-50 border border-red-200 text-sm text-red-900">{pecError}</div>
            )}
            <FormField label={L('Patient', 'Patient')}>
              {(f) => (
                <select {...f} value={pecPatientId} onChange={(e) => setPecPatientId(e.target.value)} className={ctl}>
                  {patientList.map((pat) => (
                    <option key={pat.id} value={pat.id}>
                      {pat.fullName} ({pat.clinicNumber})
                    </option>
                  ))}
                </select>
              )}
            </FormField>
            <FormField label={L('Payer agreement', 'Convention')}>
              {(f) => (
                <select {...f} value={pecConventionId} onChange={(e) => setPecConventionId(e.target.value)} className={ctl}>
                  {conventions.map((conv) => (
                    <option key={conv.id} value={conv.id}>
                      {conv.payerName} ({conv.defaultCoPayPct}%)
                    </option>
                  ))}
                </select>
              )}
            </FormField>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label={L('Ceiling amount (XAF)', 'Plafond (XAF)')}>
                {(f) => (
                  <input {...f} type="number" required value={pecCeilingXaf}
                    onChange={(e) => setPecCeilingXaf(Number(e.target.value) || 0)} className={`${ctl} text-right tabular-nums`} />
                )}
              </FormField>
              <FormField label={L('Cover (%)', 'Couverture (%)')}>
                {(f) => (
                  <input {...f} type="number" min={10} max={100} required value={pecCoveragePct}
                    onChange={(e) => setPecCoveragePct(Number(e.target.value) || 80)} className={`${ctl} text-right tabular-nums`} />
                )}
              </FormField>
            </div>
            <FormField label={L('Clinical indication', 'Indication clinique')}>
              {(f) => <input {...f} type="text" required value={pecDiagnosis} onChange={(e) => setPecDiagnosis(e.target.value)} className={ctl} />}
            </FormField>
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setShowPecModal(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit">{L('Issue letter', 'Émettre')}</Button>
            </div>
          </form>
        </Dialog>
      )}
    </Page>
  );
};
