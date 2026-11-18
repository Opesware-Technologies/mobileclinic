/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Insurance & Mutual Health Coverage Verifier
 * Supports CNPS, Community Mutuelles & Private Insurers with Offline Override,
 * Policy Enrollment & Interactive Co-Pay Estimator
 * Developed by Opes Health Systems
 */

import React, { useState, useEffect, useMemo } from 'react';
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
import {
  CheckCircle,
  XCircle,
  AlertTriangle,
  ShieldCheck,
  Search,
  ShieldAlert,
  History,
  Plus,
  Calculator,
  X,
  FileCheck,
  Building2,
  Printer,
} from 'lucide-react';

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

  const filteredPolicies = policies.filter((p) => {
    const patient = patients[p.patientId];
    const patientName = patient?.fullName.toLowerCase() || '';
    const policyNum = p.policyNumber.toLowerCase();
    const provider = p.provider.toLowerCase();
    const query = searchQuery.toLowerCase();
    return (
      patientName.includes(query) ||
      policyNum.includes(query) ||
      provider.includes(query)
    );
  });

  const coPayBreakdown = useMemo(() => {
    const pct = selectedPolicy ? parseCoveragePercentage(selectedPolicy.coverageLevel) : 0;
    const insurerShare = Math.round((estimateAmountXaf * pct) / 100);
    const patientCoPay = Math.max(0, estimateAmountXaf - insurerShare);
    return { pct, insurerShare, patientCoPay };
  }, [selectedPolicy, estimateAmountXaf]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {apiMode && rev.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-xs font-semibold text-amber-900">
          Could not load payer conventions and letters of guarantee from the server ({rev.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-bold text-slate-900 dark:text-white">
            Insurance & Coverage Verification
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
            Validate patient policy eligibility against CNPS, Community Mutuelles, and corporate insurers with automatic co-pay calculation
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative w-full sm:w-72">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400 h-4 w-4" />
            <input
              type="text"
              placeholder="Search patient, provider, or policy #..."
              className="w-full pl-10 pr-4 py-2 bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-800 rounded-xl text-xs text-slate-900 dark:text-white focus:border-teal-600 outline-none transition-colors"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
            />
          </div>
          <button
            onClick={() => setShowEnrollModal(true)}
            className="px-3.5 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 transition-colors cursor-pointer shrink-0"
          >
            <Plus className="h-4 w-4" />
            <span>Register Policy</span>
          </button>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Policy List & History */}
        <div className="lg:col-span-2 space-y-6">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 flex items-center justify-between">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <ShieldCheck className="h-4 w-4 text-teal-600 dark:text-teal-400" />
                Enrolled Patient Policies ({filteredPolicies.length})
              </h2>
              <span className="text-[11px] font-mono text-slate-500">
                CNPS · Mutuelles · Corporate
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead className="bg-slate-50 dark:bg-slate-800/60 text-slate-500 dark:text-slate-400 text-[11px] uppercase tracking-wider font-semibold border-b border-slate-200 dark:border-slate-800">
                  <tr>
                    <th className="px-5 py-3">Patient</th>
                    <th className="px-5 py-3">Insurer / Mutuelle</th>
                    <th className="px-5 py-3">Coverage Tier</th>
                    <th className="px-5 py-3">Policy Number</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3 text-right">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200/70 dark:divide-slate-800">
                  {filteredPolicies.map((p) => {
                    const isSelected = selectedPolicy?.id === p.id;
                    return (
                      <tr
                        key={p.id}
                        className={`transition-colors cursor-pointer ${
                          isSelected
                            ? 'bg-teal-50/70 dark:bg-teal-950/30'
                            : 'hover:bg-slate-50 dark:hover:bg-slate-800/40'
                        }`}
                        onClick={() => setSelectedPolicy(p)}
                      >
                        <td className="px-5 py-3.5">
                          <div className="text-xs font-bold text-slate-900 dark:text-white">
                            {patients[p.patientId]?.fullName || 'Registered Patient'}
                          </div>
                          <div className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                            {patients[p.patientId]?.clinicNumber}
                          </div>
                        </td>
                        <td className="px-5 py-3.5 text-xs font-semibold text-slate-700 dark:text-slate-300">
                          {p.provider}
                        </td>
                        <td className="px-5 py-3.5 text-xs font-bold text-teal-700 dark:text-teal-400">
                          {p.coverageLevel}
                        </td>
                        <td className="px-5 py-3.5 text-xs font-mono text-slate-600 dark:text-slate-400">
                          {p.policyNumber}
                        </td>
                        <td className="px-5 py-3.5">
                          {p.status === 'active' ? (
                            <span className="inline-flex items-center gap-1 text-emerald-600 dark:text-emerald-400 text-xs font-semibold">
                              <CheckCircle className="h-3.5 w-3.5" /> Active
                            </span>
                          ) : p.status === 'expired' ? (
                            <span className="inline-flex items-center gap-1 text-rose-600 dark:text-rose-400 text-xs font-semibold">
                              <XCircle className="h-3.5 w-3.5" /> Expired
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 text-amber-600 dark:text-amber-400 text-xs font-semibold capitalize">
                              <AlertTriangle className="h-3.5 w-3.5" /> {p.status.replace('_', ' ')}
                            </span>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <button
                            className="text-teal-700 dark:text-teal-400 hover:underline text-xs font-semibold cursor-pointer"
                            onClick={() => setSelectedPolicy(p)}
                          >
                            Select
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                  {filteredPolicies.length === 0 && (
                    <tr>
                      <td colSpan={6} className="px-6 py-10 text-center text-xs text-slate-500 dark:text-slate-400">
                        No insurance policies found matching your search.
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>

          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
            <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40">
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <History className="h-4 w-4 text-slate-500" />
                Verification Audit Log ({logs.length})
              </h2>
            </div>
            <div className="max-h-80 overflow-y-auto divide-y divide-slate-200/70 dark:divide-slate-800">
              {logs.length > 0 ? (
                logs.map((log) => (
                  <div key={log.id} className="px-6 py-3.5 flex items-start justify-between gap-4">
                    <div className="flex gap-3">
                      <div
                        className={`mt-0.5 p-2 rounded-lg shrink-0 ${
                          log.status === 'verified'
                            ? 'bg-emerald-50 dark:bg-emerald-950/50 text-emerald-600 dark:text-emerald-400'
                            : 'bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400'
                        }`}
                      >
                        {log.status === 'verified' ? (
                          <CheckCircle className="h-4 w-4" />
                        ) : (
                          <XCircle className="h-4 w-4" />
                        )}
                      </div>
                      <div>
                        <div className="text-xs font-bold text-slate-900 dark:text-white">
                          {log.message}
                        </div>
                        <div className="text-[11px] text-slate-500 dark:text-slate-400 mt-0.5">
                          <span>Verified by {log.verifiedBy}</span>
                          <span> · </span>
                          <span className="font-mono">{new Date(log.timestamp).toLocaleString()}</span>
                          {log.isOfflineOverride && (
                            <>
                              <span> · </span>
                              <span className="text-amber-600 dark:text-amber-400 font-semibold">
                                Offline Certificate Override
                              </span>
                            </>
                          )}
                        </div>
                      </div>
                    </div>
                  </div>
                ))
              ) : (
                <div className="px-6 py-10 text-center text-xs text-slate-500 dark:text-slate-400">
                  No verification events logged yet.
                </div>
              )}
            </div>
          </div>
        </div>

        {/* Action & Co-Pay Estimator Panel */}
        <div className="space-y-6">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-5">
            <h3 className="text-sm font-bold text-slate-900 dark:text-white">
              Policy Verification Console
            </h3>

            {selectedPolicy ? (
              <div className="space-y-5">
                <div className="p-4 bg-slate-50 dark:bg-slate-800/60 rounded-xl border border-slate-200/80 dark:border-slate-800 space-y-3">
                  <div>
                    <div className="text-[10px] text-slate-400 uppercase font-bold tracking-wider">
                      Beneficiary
                    </div>
                    <div className="text-sm font-bold text-slate-900 dark:text-white mt-0.5">
                      {patients[selectedPolicy.patientId]?.fullName}
                    </div>
                    <div className="text-xs font-mono text-slate-500 dark:text-slate-400">
                      {patients[selectedPolicy.patientId]?.phone}
                    </div>
                  </div>

                  <div className="grid grid-cols-2 gap-3 pt-2 border-t border-slate-200/70 dark:border-slate-700/60">
                    <div>
                      <div className="text-[10px] text-slate-400 uppercase font-semibold">
                        Provider
                      </div>
                      <div className="text-xs font-bold text-slate-900 dark:text-white mt-0.5">
                        {selectedPolicy.provider}
                      </div>
                    </div>
                    <div>
                      <div className="text-[10px] text-slate-400 uppercase font-semibold">
                        Coverage Tier
                      </div>
                      <div className="text-xs font-bold text-teal-700 dark:text-teal-400 mt-0.5">
                        {selectedPolicy.coverageLevel}
                      </div>
                    </div>
                  </div>
                </div>

                <div className="space-y-3">
                  {apiNote && <div role={apiNote.kind === 'err' ? 'alert' : 'status'} className={`text-xs ${apiNote.kind === 'err' ? 'text-rose-700' : 'text-emerald-700'}`}>{apiNote.text}</div>}
                  {paApi && (
                    <label className="block text-[11px] font-semibold text-slate-500">{it('Override reason (paper certificate)')}
                      <input type="text" value={overrideReason} onChange={(e) => setOverrideReason(e.target.value)} className="w-full mt-1 px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800" />
                    </label>
                  )}
                  <button
                    disabled={isVerifying}
                    onClick={() => handleVerify(false)}
                    className="w-full flex items-center justify-center gap-2 py-2.5 px-4 bg-teal-700 hover:bg-teal-800 text-white rounded-xl text-xs font-bold disabled:opacity-50 transition-colors cursor-pointer"
                  >
                    {isVerifying ? (
                      <div className="h-4 w-4 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                    ) : (
                      <ShieldCheck className="h-4 w-4" />
                    )}
                    <span>Verify Eligibility Now</span>
                  </button>

                  <button
                    disabled={isVerifying}
                    onClick={() => handleVerify(true)}
                    className="w-full flex items-center justify-center gap-2 py-2.5 px-4 bg-white dark:bg-slate-800 border border-amber-400 dark:border-amber-700 text-amber-800 dark:text-amber-300 hover:bg-amber-50 dark:hover:bg-amber-950/40 rounded-xl text-xs font-bold disabled:opacity-50 transition-colors cursor-pointer"
                  >
                    <ShieldAlert className="h-4 w-4" />
                    <span>Manual Offline Voucher Override</span>
                  </button>
                </div>

                {/* Interactive Co-Pay Calculator */}
                <div className="pt-4 border-t border-slate-200 dark:border-slate-800 space-y-3">
                  <div className="flex items-center gap-1.5 text-xs font-bold text-slate-900 dark:text-white">
                    <Calculator className="h-4 w-4 text-teal-600" />
                    <span>Point-of-Care Co-Pay Estimator</span>
                  </div>
                  <div>
                    <label className="block text-[10px] font-bold text-slate-400 uppercase mb-1">
                      Estimated Hospital Bill (XAF)
                    </label>
                    <input
                      type="number"
                      min={1000}
                      step={500}
                      value={estimateAmountXaf}
                      onChange={(e) => setEstimateAmountXaf(Number(e.target.value))}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                    />
                  </div>
                  <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800 space-y-1.5 text-xs">
                    <div className="flex justify-between text-slate-600 dark:text-slate-400">
                      <span>Insurer Share ({coPayBreakdown.pct}%):</span>
                      <span className="font-mono font-bold text-blue-600 dark:text-blue-400">
                        {coPayBreakdown.insurerShare.toLocaleString()} XAF
                      </span>
                    </div>
                    <div className="flex justify-between font-bold text-slate-900 dark:text-white pt-1 border-t border-slate-200 dark:border-slate-700">
                      <span>Patient Co-Pay (MoMo/Cash):</span>
                      <span className="font-mono text-teal-700 dark:text-teal-400">
                        {coPayBreakdown.patientCoPay.toLocaleString()} XAF
                      </span>
                    </div>
                  </div>
                </div>
              </div>
            ) : (
              <div className="flex flex-col items-center justify-center py-10 text-center space-y-3">
                <ShieldCheck className="h-8 w-8 text-slate-400" />
                <div>
                  <div className="text-xs font-bold text-slate-700 dark:text-slate-300">
                    No Policy Selected
                  </div>
                  <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                    Select a patient policy from the table to verify coverage.
                  </p>
                </div>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* REGISTER NEW INSURANCE POLICY MODAL */}
      {showEnrollModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 w-full max-w-md rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative">
            <button
              onClick={() => setShowEnrollModal(false)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white rounded-lg cursor-pointer"
            >
              <X className="w-5 h-5" />
            </button>

            <h3 className="text-sm font-bold text-slate-900 dark:text-white mb-1 flex items-center gap-2">
              <ShieldCheck className="w-4 h-4 text-teal-600" />
              Register Patient Insurance Policy
            </h3>
            <p className="text-xs text-slate-500 mb-4">
              Link a patient to CNPS, a community mutuelle, or a corporate insurer for automated billing co-pay deductions.
            </p>

            <form onSubmit={handleEnrollPolicy} className="space-y-4">
              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase mb-1">
                  Patient Beneficiary
                </label>
                <select
                  value={enrollPatientId}
                  onChange={(e) => setEnrollPatientId(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                >
                  {patientList.map((pat) => (
                    <option key={pat.id} value={pat.id}>
                      {pat.fullName} ({pat.clinicNumber})
                    </option>
                  ))}
                </select>
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase mb-1">
                  Insurer / Mutuelle Provider
                </label>
                <select
                  value={enrollProvider}
                  onChange={(e) => setEnrollProvider(e.target.value as InsuranceProvider)}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                >
                  <option value="CNPS">CNPS (National Social Insurance)</option>
                  <option value="AXA Mansard">AXA Mansard Health</option>
                  <option value="NSIA">NSIA Assurances Santé</option>
                  <option value="Orange Assurance">Orange Assurance Santé</option>
                  <option value="MTN Save">MTN Save Mutual Health</option>
                  <option value="Allianz">Allianz Cameroon Health</option>
                  <option value="Chanas">Chanas Assurances</option>
                </select>
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase mb-1">
                  Policy / Matricule Number
                </label>
                <input
                  type="text"
                  value={enrollPolicyNumber}
                  onChange={(e) => setEnrollPolicyNumber(e.target.value)}
                  required
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase mb-1">
                  Coverage Tier Percentage
                </label>
                <select
                  value={enrollCoverageLevel}
                  onChange={(e) => setEnrollCoverageLevel(e.target.value as 'Standard' | 'Premium' | 'VIP')}
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                >
                  <option value="Standard">Standard Tier (70% Coverage)</option>
                  <option value="Premium">Premium Tier (80% Coverage)</option>
                  <option value="VIP">VIP Corporate Tier (90% Coverage)</option>
                </select>
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase mb-1">
                  Expiration Date
                </label>
                <input
                  type="date"
                  value={enrollExpiryDate}
                  onChange={(e) => setEnrollExpiryDate(e.target.value)}
                  required
                  className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:outline-none"
                />
              </div>

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowEnrollModal(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold text-slate-500 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
                >
                  Enroll & Activate Policy
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* =================================================================== */}
      {/* WAVE 1 ENHANCEMENT (MODULE 50 & 52): LETTERS OF GUARANTEE & CONVENTIONS */}
      {/* =================================================================== */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 pt-2">
        {/* Letters of Guarantee (Prise en Charge — Form 2.33) */}
        <div className="lg:col-span-7 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
          <div className="px-6 py-4 border-b border-slate-200 dark:border-slate-800 flex items-center justify-between gap-2">
            <div>
              <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <FileCheck className="h-4 w-4 text-teal-600" />
                Letters of Guarantee / Bons de Prise en Charge ({lettersOfGuarantee.length})
              </h2>
              <p className="text-[11px] text-slate-500">
                Module 52 &amp; Form 2.33 — Guaranteed financial ceilings, consumed balances &amp; expiry dates
              </p>
            </div>
            <button
              onClick={() => { setPecError(null); setShowPecModal(true); }}
              className="px-3 py-1.5 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>Issue Prise en Charge</span>
            </button>
          </div>
          <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
            {lettersOfGuarantee.map((pec) => {
              const remainingXaf = Math.max(0, pec.ceilingAmountXaf - pec.consumedAmountXaf);
              const usedPct = Math.min(
                100,
                Math.round((pec.consumedAmountXaf / Math.max(1, pec.ceilingAmountXaf)) * 100)
              );
              return (
                <div key={pec.id} className="p-4 space-y-2.5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className="font-mono text-xs font-bold text-teal-700 dark:text-teal-400">
                        {pec.pecNumber}
                      </span>
                      <span className="text-xs font-bold text-slate-900 dark:text-white">
                        {pec.patientName}
                      </span>
                      <span className="px-2 py-0.5 rounded text-[10px] font-bold bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800">
                        {pec.coveragePct}% Covered
                      </span>
                    </div>
                    <span className="text-[11px] font-mono text-slate-500">
                      Expires: {pec.expiresAt}
                    </span>
                  </div>
                  <div className="text-xs text-slate-600 dark:text-slate-400">
                    <strong>Payer:</strong> {pec.payerName} · <strong>Diagnosis:</strong>{' '}
                    {pec.diagnosisCode}
                  </div>
                  <div className="space-y-1">
                    <div className="flex items-center justify-between text-[11px] font-mono">
                      <span className="text-slate-500">
                        Consumed: {pec.consumedAmountXaf.toLocaleString()} XAF ({usedPct}%)
                      </span>
                      <span className="font-bold text-slate-900 dark:text-white">
                        Remaining Ceiling: {remainingXaf.toLocaleString()} /{' '}
                        {pec.ceilingAmountXaf.toLocaleString()} XAF
                      </span>
                    </div>
                    <div className="w-full h-2 rounded-full bg-slate-100 dark:bg-slate-800 overflow-hidden">
                      <div
                        className="h-full bg-teal-600"
                        style={{ width: `${usedPct}%` }}
                      />
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </div>

        {/* Payer Conventions (Module 50 & 52 — Form 2.33) */}
        <div className="lg:col-span-5 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
          <div className="px-5 py-4 border-b border-slate-200 dark:border-slate-800">
            <h2 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-2">
              <Building2 className="h-4 w-4 text-teal-600" />
              Negotiated Payer Conventions ({conventions.length})
            </h2>
            <p className="text-[11px] text-slate-500">
              CNPS, Mutuelles de Santé, Corporate Insurers &amp; CSU Universal Health Coverage
            </p>
          </div>
          <div className="divide-y divide-slate-200/70 dark:divide-slate-800">
            {conventions.map((conv) => (
              <div key={conv.id} className="p-4 space-y-1.5 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono text-[11px] font-bold text-teal-700 dark:text-teal-400">
                    {conv.conventionCode}
                  </span>
                  <span className="px-2 py-0.5 rounded text-[10px] font-mono bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300">
                    {conv.claimSubmissionChannel} · {conv.paymentTermsDays}d terms
                  </span>
                </div>
                <div className="font-bold text-slate-900 dark:text-white">{conv.payerName}</div>
                <div className="flex items-center justify-between text-[11px] text-slate-500">
                  <span>
                    Default Co-Pay: <strong>{conv.defaultCoPayPct}%</strong> (Tariff Disc:{' '}
                    {conv.negotiatedDiscountPct}%)
                  </span>
                  <span>
                    Max: {(conv.annualCeilingPerBeneficiaryXaf / 1000).toLocaleString()}k XAF/yr
                  </span>
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Modal: Issue Letter of Guarantee (Prise en Charge) */}
      {showPecModal && (
        <div className="fixed inset-0 z-50 bg-slate-950/60 flex items-center justify-center p-4">
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 max-w-md w-full p-6 space-y-4">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white">
                Issue Letter of Guarantee (Prise en Charge — 2.33)
              </h3>
              <button
                onClick={() => setShowPecModal(false)}
                className="text-slate-400 hover:text-slate-700 cursor-pointer"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <form onSubmit={handleIssuePec} className="space-y-3 text-xs">
              {pecError && (
                <div role="alert" className="p-2.5 rounded-xl bg-red-50 border border-red-300 text-red-900 font-bold">{pecError}</div>
              )}
              <div>
                <label className="block font-bold mb-1">Beneficiary Patient</label>
                <select
                  value={pecPatientId}
                  onChange={(e) => setPecPatientId(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                >
                  {patientList.map((pat) => (
                    <option key={pat.id} value={pat.id}>
                      {pat.fullName} ({pat.clinicNumber})
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block font-bold mb-1">Payer Convention</label>
                <select
                  value={pecConventionId}
                  onChange={(e) => setPecConventionId(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                >
                  {conventions.map((conv) => (
                    <option key={conv.id} value={conv.id}>
                      {conv.payerName} ({conv.defaultCoPayPct}%)
                    </option>
                  ))}
                </select>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-bold mb-1">Ceiling Amount (XAF)</label>
                  <input
                    type="number"
                    required
                    value={pecCeilingXaf}
                    aria-label="Ceiling amount"
                    onChange={(e) => setPecCeilingXaf(Number(e.target.value) || 0)}
                    className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
                <div>
                  <label className="block font-bold mb-1">Coverage (%)</label>
                  <input
                    type="number"
                    min={10}
                    max={100}
                    required
                    value={pecCoveragePct}
                    onChange={(e) => setPecCoveragePct(Number(e.target.value) || 80)}
                    className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 font-mono"
                  />
                </div>
              </div>
              <div>
                <label className="block font-bold mb-1">Authorized Clinical Indication</label>
                <input
                  type="text"
                  required
                  value={pecDiagnosis}
                  onChange={(e) => setPecDiagnosis(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl bg-slate-50 dark:bg-slate-800 border border-slate-200 dark:border-slate-700"
                />
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowPecModal(false)}
                  className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-4 py-2 rounded-xl bg-teal-700 text-white font-bold cursor-pointer"
                >
                  Authorize Prise en Charge
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};
