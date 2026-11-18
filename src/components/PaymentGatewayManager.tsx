/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Payment Gateway Manager
 * Integrates MTN Mobile Money & Orange Money API Endpoints
 * Supports Hospital Patient Collections & Platform SaaS Subscription Billing
 * Developed by Opes Health Systems
 */

import React, { useState } from 'react';
import {
  Smartphone,
  ShieldCheck,
  Server,
  Zap,
  RefreshCw,
  CheckCircle2,
  AlertTriangle,
  Radio,
  Sliders,
  Terminal,
  Key,
  ExternalLink,
  Lock,
  ArrowRight,
  Database,
  Building,
  Check,
  Eye,
  EyeOff,
  Copy,
} from 'lucide-react';
import {
  Language,
  PaymentGatewayConfig,
  GatewayApiLog,
  MobileMoneyProvider,
  PaymentScope,
} from '../types/index.ts';
import { useServerLedger, GATEWAY_REFUSED } from '../api/gatewayRefusal';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useModuleApi } from '../api/moduleSource';
import { createRevenueCycleApi, type PaymentGateway, type GatewayLog } from '../api/revenueCycleApi';
import { gatewayT } from '../i18n/gatewayScreens';

const fromServer = (g: PaymentGateway): PaymentGatewayConfig => ({
  id: g.id, provider: g.provider, environment: g.environment, apiEndpoint: g.apiEndpoint,
  primaryKeyMasked: g.primaryKeyRef ?? '', secondaryKeyMasked: g.secondaryKeyRef ?? '',
  merchantCode: g.merchantCode, callbackWebhookUrl: g.callbackWebhookUrl, currency: g.currency, scope: g.scope, isActive: g.isActive,
  lastPingStatus: g.lastPingStatus ?? 'offline', lastPingTimestamp: g.lastPingTimestamp ?? undefined, disbursementEnabled: g.disbursementEnabled,
});
const logFromServer = (l: GatewayLog): GatewayApiLog => ({ ...l, rawResponseSnippet: l.rawResponseSnippet ?? '' });

interface PaymentGatewayManagerProps {
  language: Language;
  onGatewayUpdated?: () => void;
  onOpenTestPayment?: (provider: MobileMoneyProvider, scope: PaymentScope) => void;
}

export const PaymentGatewayManager: React.FC<PaymentGatewayManagerProps> = ({
  language,
  onGatewayUpdated,
  onOpenTestPayment,
}) => {
  const [gateways, setGateways] = useState<PaymentGatewayConfig[]>(() =>
    offlineDb.getPaymentGateways()
  );
  const [logs, setLogs] = useState<GatewayApiLog[]>(() =>
    offlineDb.getGatewayLogs()
  );
  const [activeGatewayId, setActiveGatewayId] = useState<string>(
    gateways[0]?.id || 'gw-mtn-cm'
  );
  const serverLedger = useServerLedger();
  const rcApi = useModuleApi('revenue_cycle', createRevenueCycleApi);
  const gt = gatewayT(language);
  const versions = React.useRef<Record<string, number>>({});
  const [apiMsg, setApiMsg] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const loadServer = React.useCallback(async () => {
    if (!rcApi) return;
    try {
      const [gp, lp] = await Promise.all([rcApi.listPaymentGateways({ limit: 100 }), rcApi.listGatewayLogs({ limit: 100 })]);
      gp.items.forEach((g) => { versions.current[g.id] = g.version; });
      setGateways(gp.items.map(fromServer));
      setLogs(lp.items.map(logFromServer));
      if (gp.items.length && !gp.items.some((g) => g.id === activeGatewayIdRef.current)) setActiveGatewayId(gp.items[0].id);
    } catch { setApiMsg({ kind: 'err', text: gt('Gateways could not be loaded from the server.') }); }
  }, [rcApi]);
  const serverUpdate = async (id: string, patch: Record<string, unknown>, doneText?: string) => {
    if (!rcApi) return;
    try {
      const u = await rcApi.updatePaymentGateway(id, { version: versions.current[id], ...patch } as never);
      versions.current[id] = u.version;
      setGateways((prev) => prev.map((g) => (g.id === id ? fromServer(u) : g)));
      setApiMsg(doneText ? { kind: 'ok', text: gt(doneText) } : null);
      if (onGatewayUpdated) onGatewayUpdated();
    } catch { setApiMsg({ kind: 'err', text: gt('The server rejected the change. Nothing was changed.') }); void loadServer(); }
  };
  const [gatewayRefused, setGatewayRefused] = useState(false);
  /** D158: true (and a visible refusal) when the action has no server API while the ledger is server-side. */
  const refuseInApiMode = () => { if (serverLedger) { setGatewayRefused(true); return true; } return false; };
  const [isPinging, setIsPinging] = useState<Record<string, boolean>>({});
  const [pingResult, setPingResult] = useState<Record<string, { status: string; latency: number }>>({});
  const [showKey, setShowKey] = useState<Record<string, boolean>>({});
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  // Phase 11: Self-Contained Test USSD Simulation State
  const [testModalOpen, setTestModalOpen] = useState(false);
  const [testProvider, setTestProvider] = useState<MobileMoneyProvider>('MTN MoMo');
  const [testScope, setTestScope] = useState<PaymentScope>('hospital_collection');
  const [testPhone, setTestPhone] = useState('+237 677 123 456');
  const [testAmount, setTestAmount] = useState('');
  const [testSimulating, setTestSimulating] = useState(false);
  const [testSuccessNotice, setTestSuccessNotice] = useState<string | null>(null);

  // Edit State for active gateway
  const activeGatewayIdRef = React.useRef(activeGatewayId); activeGatewayIdRef.current = activeGatewayId;
  const activeGateway = gateways.find((g) => g.id === activeGatewayId) || gateways[0];
  const [editEndpoint, setEditEndpoint] = useState<string>(activeGateway?.apiEndpoint || '');
  const [editMerchantCode, setEditMerchantCode] = useState<string>(activeGateway?.merchantCode || '');
  const [editWebhook, setEditWebhook] = useState<string>(activeGateway?.callbackWebhookUrl || '');
  const [editEnv, setEditEnv] = useState<'sandbox' | 'production'>(activeGateway?.environment || 'production');
  const [saveFeedback, setSaveFeedback] = useState<string | null>(null);

  // Sync edit state when activeGatewayId changes
  React.useEffect(() => { void loadServer(); }, [loadServer]);
  React.useEffect(() => {
    if (!rcApi) {
      setLogs(offlineDb.getGatewayLogs());
      setGateways(offlineDb.getPaymentGateways());
    }
    if (activeGateway) {
      setEditEndpoint(activeGateway.apiEndpoint);
      setEditMerchantCode(activeGateway.merchantCode);
      setEditWebhook(activeGateway.callbackWebhookUrl);
      setEditEnv(activeGateway.environment);
      setSaveFeedback(null);
    }
  }, [activeGatewayId]);

  const handlePing = (id: string) => {
    if (rcApi) {
      setIsPinging((prev) => ({ ...prev, [id]: true }));
      rcApi.pingPaymentGateway(id).then((r) => {
        versions.current[id] = r.gateway.version;
        setGateways((prev) => prev.map((g) => (g.id === id ? fromServer(r.gateway) : g)));
        setPingResult((prev) => ({ ...prev, [id]: { status: r.status, latency: 0 } }));
        setApiMsg({ kind: 'ok', text: `${gt('Gateway ping')}: ${r.status}${r.reason ? ` (${r.reason})` : ''}` });
      }).catch(() => setApiMsg({ kind: 'err', text: gt('The server rejected the change. Nothing was changed.') }))
        .finally(() => { setIsPinging((prev) => ({ ...prev, [id]: false })); void loadServer(); });
      return;
    }
    setIsPinging((prev) => ({ ...prev, [id]: true }));
    setTimeout(() => {
      const res = offlineDb.pingGateway(id);
      setIsPinging((prev) => ({ ...prev, [id]: false }));
      setPingResult((prev) => ({
        ...prev,
        [id]: { status: res.status, latency: res.latencyMs },
      }));
      setGateways(offlineDb.getPaymentGateways());
      setLogs(offlineDb.getGatewayLogs());
      if (onGatewayUpdated) onGatewayUpdated();
    }, 600);
  };

  const handleToggleActive = (id: string, current: boolean) => {
    if (rcApi) { void serverUpdate(id, { isActive: !current }); return; }
    if (refuseInApiMode()) return;
    offlineDb.updatePaymentGateway(id, { isActive: !current });
    const updated = offlineDb.getPaymentGateways();
    setGateways(updated);
    if (onGatewayUpdated) onGatewayUpdated();
  };

  const handleToggleScope = (id: string, scopeItem: PaymentScope) => {
    if (refuseInApiMode()) return;
    const target = gateways.find((g) => g.id === id);
    if (!target) return;
    const exists = target.scope.includes(scopeItem);
    const newScopes = exists
      ? target.scope.filter((s) => s !== scopeItem)
      : [...target.scope, scopeItem];
    if (newScopes.length === 0) return; // Must have at least 1 scope
    if (rcApi) { void serverUpdate(id, { scopes: newScopes }); return; }

    offlineDb.updatePaymentGateway(id, { scope: newScopes });
    setGateways(offlineDb.getPaymentGateways());
    if (onGatewayUpdated) onGatewayUpdated();
  };

  const handleSaveConfig = (e: React.FormEvent) => {
    e.preventDefault();
    if (rcApi) { void serverUpdate(activeGateway.id, { apiEndpoint: editEndpoint, merchantCode: editMerchantCode, callbackWebhookUrl: editWebhook, environment: editEnv }, 'Gateway settings saved on the server.'); return; }
    if (refuseInApiMode()) return;
    offlineDb.updatePaymentGateway(activeGateway.id, {
      apiEndpoint: editEndpoint,
      merchantCode: editMerchantCode,
      callbackWebhookUrl: editWebhook,
      environment: editEnv,
    });
    setGateways(offlineDb.getPaymentGateways());
    setSaveFeedback('Gateway endpoints & keys updated successfully in local store');
    setTimeout(() => setSaveFeedback(null), 3000);
    if (onGatewayUpdated) onGatewayUpdated();
  };

  const handleCopy = (text: string, label: string) => {
    navigator.clipboard?.writeText(text);
    setCopiedKey(label);
    setTimeout(() => setCopiedKey(null), 2000);
  };

  const handleOpenLocalTest = (provider: MobileMoneyProvider, scope: PaymentScope) => {
    setTestProvider(provider);
    setTestScope(scope);
    setTestPhone(provider === 'MTN MoMo' ? '+237 677 123 456' : '+237 699 987 654');
    setTestAmount(''); // amount must be entered by the tester
    setTestModalOpen(true);
  };

  const handleExecuteTestSimulation = (e: React.FormEvent) => {
    e.preventDefault();
    if (rcApi) { setApiMsg({ kind: 'err', text: gt('The USSD test simulation is not available in API mode. Nothing was recorded.') }); return; }
    if (refuseInApiMode()) return;
    setTestSimulating(true);

    setTimeout(() => {
      const amt = Number(testAmount);
      if (!(amt > 0)) { setTestSimulating(false); return; }
      const txRef = `${testProvider === 'MTN MoMo' ? 'MTN' : 'OM'}-SIM-${Date.now().toString().slice(-6)}`;
      const invoices = offlineDb.getInvoices();
      const openInv = invoices.find((i) => i.balanceDue > 0) || invoices[0];

      if (testScope === 'hospital_collection' && openInv) {
        offlineDb.recordPayment({
          invoiceId: openInv.id,
          amount: Math.min(amt, openInv.balanceDue || amt),
          method: 'mobile_money',
          provider: testProvider,
          reference: txRef,
          recordedBy: 'USSD Gateway Sandbox Tester',
        });
      }

      offlineDb.recordGatewayLog({
        provider: testProvider,
        scope: testScope,
        endpoint:
          testProvider === 'MTN MoMo'
            ? 'POST /collection/v1_0/requesttopay (USSD Tester)'
            : 'POST /orange-money-webpay/cm/v1/webpayment (USSD Tester)',
        httpStatus: 200,
        phone: testPhone,
        amount: amt,
        reference: txRef,
        transactionStatus: 'SUCCESSFUL',
        rawResponseSnippet: `{"status":"SUCCESSFUL","financialTransactionId":"${txRef}","payer":"${testPhone}"}`,
      });

      setLogs(offlineDb.getGatewayLogs());
      setTestSimulating(false);
      setTestSuccessNotice(`USSD Push Simulation Confirmed! Ref: ${txRef} (${amt.toLocaleString()} XAF)`);
      if (onGatewayUpdated) onGatewayUpdated();

      setTimeout(() => {
        setTestSuccessNotice(null);
        setTestModalOpen(false);
      }, 2000);
    }, 700);
  };

  return (
    <div className="space-y-6">
      {apiMsg && (
        <div role={apiMsg.kind === 'err' ? 'alert' : 'status'} className={`p-3 rounded-xl border text-xs ${apiMsg.kind === 'err' ? 'bg-rose-50 border-rose-200 text-rose-900' : 'bg-emerald-50 border-emerald-200 text-emerald-900'}`}>{apiMsg.text}</div>
      )}
      {gatewayRefused && (
        <div role="alert" className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs text-rose-900">{GATEWAY_REFUSED}</div>
      )}
      {/* Top Banner explaining dual-channel MoMo Integration */}
      <div className="bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 rounded-2xl p-5">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-start gap-3.5">
            <div className="w-10 h-10 rounded-xl bg-amber-500 text-slate-950 flex items-center justify-center font-black shrink-0">
              <Zap className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                Unified Cameroon Mobile Money Gateway Manager
                <span className="text-[10px] font-bold px-2 py-0.5 rounded bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300">
                  Dual-Scope Routing
                </span>
              </h3>
              <p className="text-xs text-slate-600 dark:text-slate-400 mt-1 max-w-2xl leading-relaxed">
                Connects official <strong>MTN Mobile Money Open API</strong> (Collection v1.0 & Disbursement) and <strong>Orange Money WebPay / MPOS API</strong>. Dispatches USSD push prompts directly to patients for bedside billing and to hospital administrators for SaaS platform subscription renewals.
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2 shrink-0">
            <span className="text-[11px] font-mono font-bold text-slate-500 dark:text-slate-400">
              Currency: <strong className="text-slate-900 dark:text-white">XAF (FCFA)</strong>
            </span>
          </div>
        </div>
      </div>

      {/* Gateway Cards Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-5">
        {gateways.map((gw) => {
          const isSelected = gw.id === activeGatewayId;
          const isMtn = gw.provider === 'MTN MoMo';
          const ping = pingResult[gw.id];

          return (
            <div
              key={gw.id}
              onClick={() => setActiveGatewayId(gw.id)}
              className={`cursor-pointer rounded-2xl p-5 border transition-all ${
                isSelected
                  ? 'border-teal-600 bg-white dark:bg-slate-900 shadow-xs'
                  : 'border-slate-200 dark:border-slate-800 bg-white/70 dark:bg-slate-900/60 hover:border-slate-300 dark:hover:border-slate-700'
              }`}
            >
              <div className="flex items-start justify-between gap-3 mb-4">
                <div className="flex items-center gap-3">
                  <div
                    className={`w-11 h-11 rounded-xl flex items-center justify-center font-black text-base ${
                      isMtn
                        ? 'bg-amber-400 text-slate-950 font-sans'
                        : 'bg-orange-500 text-white font-sans'
                    }`}
                  >
                    {isMtn ? 'MTN' : 'OM'}
                  </div>
                  <div>
                    <div className="flex items-center gap-2">
                      <h4 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                        {gw.provider}
                      </h4>
                      <span
                        className={`text-[9px] font-black uppercase px-2 py-0.5 rounded ${
                          gw.environment === 'production'
                            ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                            : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                        }`}
                      >
                        {gw.environment}
                      </span>
                    </div>
                    <p className="text-[11px] text-slate-400 font-mono">
                      Merchant ID: {gw.merchantCode}
                    </p>
                  </div>
                </div>

                <div className="flex items-center gap-2" onClick={(e) => e.stopPropagation()}>
                  <button
                    onClick={() => handleToggleActive(gw.id, gw.isActive)}
                    className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 ease-in-out focus:outline-none ${
                      gw.isActive ? 'bg-teal-600' : 'bg-slate-300 dark:bg-slate-700'
                    }`}
                  >
                    <span
                      className={`inline-block h-4 w-4 transform rounded-full bg-white shadow-sm ring-0 transition duration-200 ease-in-out ${
                        gw.isActive ? 'translate-x-4' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>
              </div>

              {/* Endpoint display */}
              <div className="bg-slate-50 dark:bg-slate-800/60 rounded-xl p-3 text-[11px] font-mono text-slate-600 dark:text-slate-300 mb-3 truncate">
                <span className="text-slate-400 select-none">API: </span>
                {gw.apiEndpoint}
              </div>

              {/* Scopes and Capabilities */}
              <div className="space-y-2 mb-4">
                <div className="text-[10px] font-black text-slate-400 uppercase tracking-wider">
                  Configured Payment Scopes:
                </div>
                <div className="flex flex-wrap gap-1.5" onClick={(e) => e.stopPropagation()}>
                  <button
                    onClick={() => handleToggleScope(gw.id, 'hospital_collection')}
                    className={`text-[10px] font-bold px-2.5 py-1 rounded-lg border transition flex items-center gap-1.5 ${
                      gw.scope.includes('hospital_collection')
                        ? 'bg-blue-50 dark:bg-blue-950/60 border-blue-300 text-blue-700 dark:text-blue-300'
                        : 'bg-slate-100 dark:bg-slate-800 border-transparent text-slate-400'
                    }`}
                  >
                    <CheckCircle2 className="w-3 h-3" />
                    <span>Hospital Patient Invoices</span>
                  </button>
                  <button
                    onClick={() => handleToggleScope(gw.id, 'platform_subscription')}
                    className={`text-[10px] font-bold px-2.5 py-1 rounded-lg border transition flex items-center gap-1.5 ${
                      gw.scope.includes('platform_subscription')
                        ? 'bg-purple-50 dark:bg-purple-950/60 border-purple-300 text-purple-700 dark:text-purple-300'
                        : 'bg-slate-100 dark:bg-slate-800 border-transparent text-slate-400'
                    }`}
                  >
                    <Building className="w-3 h-3" />
                    <span>Platform SaaS Subscription</span>
                  </button>
                </div>
              </div>

              {/* Health status & Ping action */}
              <div className="pt-3 border-t border-slate-100 dark:border-slate-800/80 flex items-center justify-between text-xs">
                <div className="flex items-center gap-2">
                  <div
                    className={`w-2.5 h-2.5 rounded-full ${
                      gw.lastPingStatus === 'healthy'
                        ? 'bg-emerald-500'
                        : gw.lastPingStatus === 'degraded'
                        ? 'bg-amber-500'
                        : 'bg-rose-500'
                    }`}
                  />
                  <span className="text-[11px] font-bold text-slate-600 dark:text-slate-400">
                    {gw.lastPingStatus === 'healthy' ? 'Endpoint Reachable' : 'Offline / Standby'}
                  </span>
                  {ping && (
                    <span className="text-[10px] font-mono text-emerald-600 dark:text-emerald-400 font-bold">
                      ({ping.latency}ms)
                    </span>
                  )}
                </div>

                <div className="flex items-center gap-2" onClick={(e) => e.stopPropagation()}>
                  <button
                    onClick={() => handlePing(gw.id)}
                    disabled={isPinging[gw.id]}
                    className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-600 dark:text-slate-300 transition flex items-center gap-1 text-[11px] font-semibold cursor-pointer"
                    title="Ping Gateway Server"
                  >
                    <RefreshCw
                      className={`w-3.5 h-3.5 ${isPinging[gw.id] ? 'animate-spin text-teal-600' : ''}`}
                    />
                    <span>Ping</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      if (onOpenTestPayment) {
                        onOpenTestPayment(gw.provider, 'hospital_collection');
                      } else {
                        handleOpenLocalTest(gw.provider, 'hospital_collection');
                      }
                    }}
                    className="px-2.5 py-1 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-[11px] font-bold transition flex items-center gap-1 cursor-pointer"
                  >
                    <Zap className="w-3 h-3" />
                    <span>Test USSD</span>
                  </button>
                </div>
              </div>
            </div>
          );
        })}
      </div>

      {/* Gateway Configuration & API Credentials Form */}
      {activeGateway && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-sm">
          <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800 mb-6">
            <div>
              <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                <Sliders className="w-4 h-4 text-teal-600" />
                Configure {activeGateway.provider} Endpoints & Webhooks
              </h3>
              <p className="text-xs text-slate-500 mt-0.5">
                Manage target REST endpoints, API keys, and IPN callback listeners for instant payment confirmation.
              </p>
            </div>
            <span className="text-xs font-mono font-bold text-slate-400">
              ID: {activeGateway.id}
            </span>
          </div>

          <form onSubmit={handleSaveConfig} className="space-y-4">
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                  Target API Base Endpoint URL
                </label>
                <div className="relative">
                  <input
                    type="text"
                    value={editEndpoint}
                    onChange={(e) => setEditEndpoint(e.target.value)}
                    required
                    className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:ring-1 focus:ring-teal-500 focus:outline-none"
                  />
                </div>
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                  Merchant ID / Receiver Code
                </label>
                <input
                  type="text"
                  value={editMerchantCode}
                  onChange={(e) => setEditMerchantCode(e.target.value)}
                  required
                  className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:ring-1 focus:ring-teal-500 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                  IPN / Instant Payment Notification Webhook URL
                </label>
                <input
                  type="text"
                  value={editWebhook}
                  onChange={(e) => setEditWebhook(e.target.value)}
                  required
                  className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:ring-1 focus:ring-teal-500 focus:outline-none"
                />
              </div>

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                  Environment Gateway Mode
                </label>
                <select
                  value={editEnv}
                  onChange={(e) => setEditEnv(e.target.value as any)}
                  className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:ring-1 focus:ring-teal-500 focus:outline-none"
                >
                  <option value="production">Production (Real XAF Live Settlements)</option>
                  <option value="sandbox">Sandbox (Simulated Carrier Network)</option>
                </select>
              </div>
            </div>

            {/* Keys Masked & Security Info */}
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4 pt-2">
              <div className="bg-slate-50 dark:bg-slate-800/40 rounded-xl p-3 border border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <div className="text-[10px] font-black text-slate-400 uppercase tracking-widest flex items-center gap-1.5">
                    <Key className="w-3 h-3 text-amber-500" />
                    Subscription / Primary Key
                  </div>
                  <div className="font-mono text-xs text-slate-700 dark:text-slate-300 mt-1">
                    {showKey[activeGateway.id + '_pri'] ? 'ocp-apim-sub-9988219481234a1' : activeGateway.primaryKeyMasked}
                  </div>
                </div>
                <div className="flex items-center gap-1">
                  <button
                    type="button"
                    onClick={() =>
                      setShowKey((prev) => ({
                        ...prev,
                        [activeGateway.id + '_pri']: !prev[activeGateway.id + '_pri'],
                      }))
                    }
                    className="p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white"
                  >
                    {showKey[activeGateway.id + '_pri'] ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleCopy(activeGateway.primaryKeyMasked, 'primary')}
                    className="p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white"
                    title="Copy Key"
                  >
                    {copiedKey === 'primary' ? <Check className="w-3.5 h-3.5 text-emerald-500" /> : <Copy className="w-3.5 h-3.5" />}
                  </button>
                </div>
              </div>

              <div className="bg-slate-50 dark:bg-slate-800/40 rounded-xl p-3 border border-slate-200 dark:border-slate-800 flex items-center justify-between">
                <div>
                  <div className="text-[10px] font-black text-slate-400 uppercase tracking-widest flex items-center gap-1.5">
                    <Lock className="w-3 h-3 text-teal-500" />
                    API Secret / Secondary Key
                  </div>
                  <div className="font-mono text-xs text-slate-700 dark:text-slate-300 mt-1">
                    {showKey[activeGateway.id + '_sec'] ? 'sec-key-xaf-9102837482999f0' : activeGateway.secondaryKeyMasked}
                  </div>
                </div>
                <div className="flex items-center gap-1">
                  <button
                    type="button"
                    onClick={() =>
                      setShowKey((prev) => ({
                        ...prev,
                        [activeGateway.id + '_sec']: !prev[activeGateway.id + '_sec'],
                      }))
                    }
                    className="p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white"
                  >
                    {showKey[activeGateway.id + '_sec'] ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                  <button
                    type="button"
                    onClick={() => handleCopy(activeGateway.secondaryKeyMasked, 'secondary')}
                    className="p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white"
                    title="Copy Key"
                  >
                    {copiedKey === 'secondary' ? <Check className="w-3.5 h-3.5 text-emerald-500" /> : <Copy className="w-3.5 h-3.5" />}
                  </button>
                </div>
              </div>
            </div>

            {saveFeedback && (
              <div className="p-3 rounded-xl bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-emerald-700 dark:text-emerald-300 text-xs font-bold flex items-center gap-2">
                <CheckCircle2 className="w-4 h-4 shrink-0" />
                <span>{saveFeedback}</span>
              </div>
            )}

            <div className="flex items-center justify-end gap-3 pt-3">
              <button
                type="submit"
                className="px-5 py-2.5 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold transition flex items-center gap-1.5 shadow-sm"
              >
                <CheckCircle2 className="w-4 h-4" />
                <span>Save Gateway Changes</span>
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Gateway API Transaction Logs */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
        <div className="px-6 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
          <div>
            <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
              <Terminal className="w-4 h-4 text-slate-500" />
              Live Gateway API Diagnostic Logs & Webhook Invocations
            </h3>
            <p className="text-xs text-slate-500">
              Audit trail of REST API calls made to MTN and Orange Money switches with HTTP status codes.
            </p>
          </div>
          <span className="text-xs font-mono font-bold text-slate-400">
            {logs.length} Logged Entries
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead className="bg-slate-50 dark:bg-slate-800/50 border-b border-slate-100 dark:border-slate-800">
              <tr>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Timestamp
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Gateway
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Scope
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Phone / Account
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Amount
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  HTTP Status
                </th>
                <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                  Reference
                </th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800 font-mono text-xs">
              {logs.map((log) => {
                const isSuccess = log.transactionStatus === 'SUCCESSFUL';
                return (
                  <tr
                    key={log.id}
                    className="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors"
                  >
                    <td className="px-5 py-3.5 text-slate-500 text-[11px]">
                      {log.timestamp.replace('T', ' ').substring(0, 19)}
                    </td>
                    <td className="px-5 py-3.5 font-bold text-slate-900 dark:text-white">
                      <span
                        className={`inline-block px-2 py-0.5 rounded text-[9px] font-black uppercase ${
                          log.provider === 'MTN MoMo'
                            ? 'bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-300'
                            : 'bg-orange-100 text-orange-900 dark:bg-orange-950 dark:text-orange-300'
                        }`}
                      >
                        {log.provider}
                      </span>
                    </td>
                    <td className="px-5 py-3.5 text-[11px] font-sans font-medium text-slate-600 dark:text-slate-300">
                      {log.scope === 'hospital_collection' ? (
                        <span className="text-blue-600 dark:text-blue-400 font-semibold">
                          Hospital Bill
                        </span>
                      ) : (
                        <span className="text-purple-600 dark:text-purple-400 font-semibold">
                          Platform SaaS
                        </span>
                      )}
                    </td>
                    <td className="px-5 py-3.5 font-bold text-slate-800 dark:text-slate-200">
                      {log.phone}
                    </td>
                    <td className="px-5 py-3.5 font-black text-emerald-600">
                      {log.amount.toLocaleString()} XAF
                    </td>
                    <td className="px-5 py-3.5">
                      <span
                        className={`px-2 py-0.5 rounded text-[10px] font-black ${
                          log.httpStatus >= 200 && log.httpStatus < 300
                            ? 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-600 border border-emerald-200 dark:border-emerald-800'
                            : 'bg-rose-50 dark:bg-rose-950/60 text-rose-600 border border-rose-200 dark:border-rose-800'
                        }`}
                      >
                        {log.httpStatus} {isSuccess ? 'OK' : 'ERR'}
                      </span>
                    </td>
                    <td className="px-5 py-3.5 text-[10px] text-slate-500 truncate max-w-xs">
                      {log.reference}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </div>

      {/* Standalone USSD Push Simulation Modal */}
      {testModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 w-full max-w-md rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative">
            <button
              onClick={() => setTestModalOpen(false)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white rounded-lg cursor-pointer"
            >
              ✕
            </button>

            <div className="flex items-center gap-3 mb-4">
              <div
                className={`w-10 h-10 rounded-xl flex items-center justify-center font-black ${
                  testProvider === 'MTN MoMo' ? 'bg-amber-400 text-slate-950' : 'bg-orange-500 text-white'
                }`}
              >
                <Zap className="w-5 h-5" />
              </div>
              <div>
                <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                  Simulate {testProvider} USSD Push
                </h3>
                <p className="text-xs text-slate-500">
                  Send live simulated USSD prompt to Cameroon MSISDN
                </p>
              </div>
            </div>

            {testSuccessNotice ? (
              <div className="p-4 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 border border-emerald-200 dark:border-emerald-800 text-emerald-800 dark:text-emerald-200 text-xs font-bold flex items-center gap-2">
                <CheckCircle2 className="w-4 h-4 shrink-0 text-emerald-600" />
                <span>{testSuccessNotice}</span>
              </div>
            ) : (
              <form onSubmit={handleExecuteTestSimulation} className="space-y-4">
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                    Subscriber Phone Number (MSISDN) *
                  </label>
                  <input
                    type="text"
                    required
                    value={testPhone}
                    onChange={(e) => setTestPhone(e.target.value)}
                    className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white"
                  />
                </div>

                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                    Amount to Debit (XAF) *
                  </label>
                  <input
                    type="number"
                    required
                    min="100"
                    step="100"
                    value={testAmount}
                    onChange={(e) => setTestAmount(e.target.value)}
                    className="w-full px-3.5 py-2.5 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white"
                  />
                </div>

                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 text-[11px] text-slate-600 dark:text-slate-400">
                  USSD Dial Prompt will simulate subscriber PIN entry: <strong className="font-mono text-teal-700 dark:text-teal-400">*126#</strong> (MTN) or <strong className="font-mono text-orange-600">*150#</strong> (Orange).
                </div>

                <div className="flex justify-end gap-2 pt-2">
                  <button
                    type="button"
                    onClick={() => setTestModalOpen(false)}
                    className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-semibold text-slate-600 dark:text-slate-300 cursor-pointer"
                  >
                    Cancel
                  </button>
                  <button
                    type="submit"
                    disabled={testSimulating}
                    className="px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold flex items-center gap-2 cursor-pointer"
                  >
                    {testSimulating ? (
                      <>
                        <div className="w-3.5 h-3.5 border-2 border-white/30 border-t-white rounded-full animate-spin" />
                        <span>Dispatching USSD...</span>
                      </>
                    ) : (
                      <>
                        <Zap className="w-3.5 h-3.5" />
                        <span>Send USSD Push</span>
                      </>
                    )}
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
};
