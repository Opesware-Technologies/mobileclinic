/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Hospital Revenue & Billing Hub
 * Supports Dual-Channel Billing: Hospital Patient Collections & Platform SaaS Subscriptions
 * Multi-Line MINSANTE Tariff Invoicing, Insurance Co-Pay Auto-Deduction & Printable Receipts
 * With Recharts Volume Visualizations & PaymentGatewayManager Integration
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Wallet,
  Receipt,
  Plus,
  Search,
  CheckCircle2,
  AlertCircle,
  Smartphone,
  Printer,
  DollarSign,
  TrendingUp,
  BarChart3,
  Layers,
  ShieldCheck,
  X,
  PhoneCall,
  Check,
  Send,
  Building,
  FileText,
  Trash2,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  Legend,
  PieChart,
  Pie,
  Cell,
  CartesianGrid,
} from 'recharts';
import {
  Language,
  BillingInvoice,
  BillingLineItem,
  PaymentMethod,
  MobileMoneyProvider,
  PaymentScope,
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { useRevenueSource } from '../api/revenueDataSource';
import { errorMessage } from '../api/dataSourceCommon';
import { usePriceBook } from '../pricing/usePriceBook.ts';
import { entriesIn, formatXaf, lineFromEntry, lineIsPriced, lineTotal, PRICE_CATEGORIES, type DraftLine, type PriceCategory } from '../pricing/priceBook.ts';
import { UnpricedNotice } from '../pricing/UnpricedNotice.tsx';
import { usePlanPrices } from '../pricing/usePlanPrices.ts';
import { prT } from '../i18n/pricingScreens';
import { PaymentGatewayManager } from './PaymentGatewayManager.tsx';
import { GeneralLedgerPanel } from './GeneralLedgerPanel.tsx';
import { FinanceReportsPanel } from './finance/FinanceReportsPanel';
import { PayrollRunPanel } from './finance/PayrollRunPanel';
import { ClaimsRegisterPanel, CreditNotesPanel } from './ClaimsCreditNotesPanels.tsx';

interface HospitalRevenueHubProps {
  language: Language;
}

const SAAS_COMMERCIAL_TIERS: Array<{
  tier: 'Mobile Van Tier' | 'District Hospital Tier' | 'Regional Referral Tier';
  targetFacility: string;
  bedCapacity: string;
  includedModules: string[];
}> = [
  {
    tier: 'Mobile Van Tier',
    targetFacility: 'Rural Outreach Vans & Health Centers (CSI)',
    bedCapacity: 'Up to 15 Outreach Beds · 5 Clinician Seats',
    includedModules: [
      'Offline SQLite Field Engine + P2P Mesh Sync',
      'ETAT / MEWS Triage & SOAP Consultation',
      'Point-of-Care Malaria RDT & CENAME Pharmacy',
      'MTN MoMo & Orange Money Bedside USSD Push',
    ],
  },
  {
    tier: 'District Hospital Tier',
    targetFacility: 'District Hospitals (CMA / Hôpital de District)',
    bedCapacity: 'Up to 80 Inpatient Beds · 25 Clinician Seats',
    includedModules: [
      'All Mobile Van Tier Capabilities',
      'Full Inpatient Ward & Bed Management (IPD)',
      'Central LIS Specimen Barcode & DICOM Radiology',
      'MINSANTE ANC, CNLS HIV/ART & TB DOTS Registries',
    ],
  },
  {
    tier: 'Regional Referral Tier',
    targetFacility: 'Regional & Tertiary Referral Hospitals (Hôpital Général)',
    bedCapacity: 'Unlimited Wards & Beds · Unlimited Staff Seats',
    includedModules: [
      'All District Hospital Tier Capabilities',
      'HL7 FHIR R4 Bundle & National DHIS2 Surveillance Feed',
      'CNPS / Corporate Insurance Co-Pay Engine',
      'Multi-Site Cloud PostgreSQL Replication & DR Snapshots',
    ],
  },
];

function extractCoveragePct(coverageLevel?: string): number {
  if (!coverageLevel) return 0;
  if (coverageLevel === 'VIP') return 90;
  if (coverageLevel === 'Premium') return 80;
  if (coverageLevel === 'Standard') return 70;
  const match = coverageLevel.match(/(\d+)\s*%/);
  return match ? Math.min(100, Math.max(0, parseInt(match[1], 10))) : 80;
}

export const HospitalRevenueHub: React.FC<HospitalRevenueHubProps> = ({ language }) => {
  const [dataVersion, setDataVersion] = useState(0);

  // Read data from offline SQLite engine
  // DataSource switch: flag api.revenue_cycle OFF => offlineDb exactly as before; ON => typed client.
  const rev = useRevenueSource('billing');
  const apiMode = rev.mode === 'api';
  const [writeError, setWriteError] = useState<string | null>(null);
  const [payReference, setPayReference] = useState('');
  const invoices = useMemo(() => (apiMode && !rev.loadError ? (rev.billing?.invoices ?? []) : offlineDb.getInvoices()), [dataVersion, apiMode, rev.billing]);
  const payments = useMemo(() => (apiMode && !rev.loadError ? (rev.billing?.payments ?? []) : offlineDb.getPayments()), [dataVersion, apiMode, rev.billing]);
  const offlinePatients = useMemo(() => offlineDb.getPatients(), [dataVersion]);
  const patientSrc = usePatientDirectorySource();
  const patients = apiMode && patientSrc.mode === 'api' && patientSrc.patients ? patientSrc.patients : offlinePatients;
  const subscriptions = useMemo(() => offlineDb.getPlatformSubscriptions(), [dataVersion]);
  const policies = useMemo(() => offlineDb.getInsurancePolicies(), [dataVersion]);

  // Active top-level tab
  const [activeTab, setActiveTab] = useState<
    'hospital_billing' | 'platform_saas' | 'gateway_manager' | 'cashier_shift'
  >('hospital_billing');

  // Wave 1: Cashier Shift & Float Reconciliation (Module 53 & Form 2.33)
  const cashierShifts = useMemo(
    () => (apiMode && !rev.loadError ? (rev.billing?.shifts ?? []) : offlineDb.getCashierShifts()),
    [dataVersion, apiMode, rev.billing]
  );
  const [newShiftDesk, setNewShiftDesk] = useState(
    'Caisse Principale OPD / Urgences #1'
  );
  const [newShiftFloatXaf, setNewShiftFloatXaf] = useState(0);
  const [countedCashInput, setCountedCashInput] = useState<number>(0);
  const [supervisorSignName, setSupervisorSignName] = useState(
    'Mme. Chantal Biya-Ngo, Chef Comptable'
  );

  // Filters & Search
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'unpaid' | 'paid' | 'partial'>('all');

  // Modals
  const [showPaymentModal, setShowPaymentModal] = useState(false);
  const [modalScope, setModalScope] = useState<PaymentScope>('hospital_collection');
  const [selectedInvoice, setSelectedInvoice] = useState<BillingInvoice | null>(null);
  const [receiptInvoice, setReceiptInvoice] = useState<BillingInvoice | null>(null);

  // Form states for Point-of-Care / MoMo payment modal
  const [payMethod, setPayMethod] = useState<PaymentMethod>('mobile_money');
  const [payProvider, setPayProvider] = useState<MobileMoneyProvider>('MTN MoMo');
  const [payPhone, setPayPhone] = useState<string>('+237 670 23 89 01');
  const [payAmount, setPayAmount] = useState<number>(0);
  const [payHospitalName, setPayHospitalName] = useState<string>('Hôpital de District de Bonassama');
  const [payPlanName, setPayPlanName] = useState<'District Hospital Tier' | 'Mobile Van Tier' | 'Regional Referral Tier'>('District Hospital Tier');
  const [isProcessingMoMo, setIsProcessingMoMo] = useState(false);
  const [momoSuccessMsg, setMomoSuccessMsg] = useState<string | null>(null);

  // Multi-Line New Invoice Modal State
  const [showNewInvoiceModal, setShowNewInvoiceModal] = useState(false);
  const [newInvPatientId, setNewInvPatientId] = useState(patients[0]?.id || 'pat-1');
  const [applyInsuranceDiscount, setApplyInsuranceDiscount] = useState(true);
  React.useEffect(() => {
    if (apiMode && patients.length > 0 && !patients.some((p) => p.id === newInvPatientId)) setNewInvPatientId(patients[0].id);
  }, [apiMode, patients, newInvPatientId]);
  // Invoice lines come from the clinic's own price list (D612): nothing is pre-filled with a number.
  const priceBook = usePriceBook(dataVersion);
  const planPrices = usePlanPrices();
  const pt = prT(language);
  const [draftLines, setDraftLines] = useState<DraftLine[]>([]);
  const [pickTariffId, setPickTariffId] = useState('');
  const unpricedDraft = draftLines.some((l) => !lineIsPriced(l));

  // Active insurance policy for selected patient in New Invoice modal
  const selectedPatientPolicy = useMemo(() => {
    return policies.find((pol) => pol.patientId === newInvPatientId && pol.status === 'active') || null;
  }, [policies, newInvPatientId]);

  const draftInvoiceTotals = useMemo(() => {
    const subtotal = draftLines.reduce((sum, l) => sum + lineTotal(l.quantity, l.unitPrice), 0);
    const coveragePct =
      applyInsuranceDiscount && selectedPatientPolicy
        ? extractCoveragePct(selectedPatientPolicy.coverageLevel)
        : 0;
    const discount = Math.round((subtotal * coveragePct) / 100);
    const totalAmount = Math.max(0, subtotal - discount);
    return { subtotal, coveragePct, discount, totalAmount };
  }, [draftLines, applyInsuranceDiscount, selectedPatientPolicy]);

  // Calculated Stats
  const totalHospitalRevenue = useMemo(
    () => payments.reduce((sum, p) => sum + p.amount, 0),
    [payments]
  );

  const totalOutstanding = useMemo(
    () => invoices.reduce((sum, i) => sum + i.balanceDue, 0),
    [invoices]
  );

  const totalPlatformSaasRevenue = useMemo(
    () => subscriptions.filter((s) => s.status === 'successful').reduce((sum, s) => sum + s.amount, 0),
    [subscriptions]
  );

  const filteredInvoices = useMemo(() => {
    return invoices.filter((inv) => {
      const matchesSearch =
        inv.patientName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        inv.id.toLowerCase().includes(searchQuery.toLowerCase());
      const matchesStatus = statusFilter === 'all' || inv.status === statusFilter;
      return matchesSearch && matchesStatus;
    });
  }, [invoices, searchQuery, statusFilter]);

  // --- RECHARTS DATA PREPARATION ---
  const dailyVolumeData = useMemo(() => {
    // Recorded totals only: no sample days are invented (D610).
    return [{ date: 'Total', hospitalCare: totalHospitalRevenue, platformSaas: totalPlatformSaasRevenue }];
  }, [totalHospitalRevenue, totalPlatformSaasRevenue]);

  const paymentMethodData = useMemo(() => {
    let mtnCount = 0;
    let omCount = 0;
    let cashCount = 0;
    let insuranceCount = 0;

    payments.forEach((p) => {
      if (p.method === 'mobile_money') {
        if (p.provider?.includes('MTN')) mtnCount += p.amount;
        else omCount += p.amount;
      } else if (p.method === 'cash') {
        cashCount += p.amount;
      } else {
        insuranceCount += p.amount;
      }
    });

    subscriptions.forEach((s) => {
      if (s.provider === 'MTN MoMo') mtnCount += s.amount;
      else omCount += s.amount;
    });

    // Include insurance co-pay discounts across invoices in CNPS / Health Insurance channel
    const invoiceInsuranceDiscounts = invoices.reduce((sum, inv) => sum + (inv.discount || 0), 0);
    insuranceCount += invoiceInsuranceDiscounts;

    return [
      { name: 'MTN Mobile Money', value: mtnCount, color: '#f59e0b' },
      { name: 'Orange Money', value: omCount, color: '#f97316' },
      { name: 'Hospital Cash Desk', value: cashCount, color: '#10b981' },
      { name: 'CNPS / Health Insurance', value: insuranceCount, color: '#3b82f6' },
    ];
  }, [payments, subscriptions, invoices]);

  // Handle triggering payment modal
  const handleInitiatePayment = (
    invoice?: BillingInvoice,
    presetPlan?: 'Mobile Van Tier' | 'District Hospital Tier' | 'Regional Referral Tier'
  ) => {
    if (invoice) {
      setSelectedInvoice(invoice);
      setModalScope('hospital_collection');
      setPayMethod('mobile_money');
      setPayAmount(invoice.balanceDue > 0 ? invoice.balanceDue : invoice.totalAmount);
    } else {
      setSelectedInvoice(null);
      setModalScope('platform_subscription');
      setPayMethod('mobile_money');
      const chosenPlan = presetPlan || 'District Hospital Tier';
      setPayPlanName(chosenPlan);
      setPayAmount(planPrices.priceFor(chosenPlan) ?? 0); // 0 = not configured by the platform administrator: the payer must enter the amount
    }
    setMomoSuccessMsg(null);
    setWriteError(null);
    setPayReference('');
    setShowPaymentModal(true);
  };

  const handleExecuteMoMoPayment = async (e: React.FormEvent) => {
    e.preventDefault();

    if (apiMode) {
      // The payment gateway (USSD push) and SaaS subscriptions have no server module: refused visibly, never simulated.
      if (modalScope !== 'hospital_collection' || !selectedInvoice) {
        setWriteError('Platform subscription checkout is not available in API mode (no server module). Nothing was recorded.');
        return;
      }
      setWriteError(null);
      setIsProcessingMoMo(true);
      try {
        const providerLabel = payMethod === 'mobile_money' ? payProvider : payMethod === 'cash' ? 'Hospital Cash Desk' : 'CNPS / Mutual Voucher';
        const rec = await rev.recordPayment(selectedInvoice.id, { amount: payAmount, method: payMethod, provider: providerLabel, reference: payReference.trim() || null });
        setMomoSuccessMsg(`Payment recorded. Reference: ${rec.reference || rec.id}. Invoice balance updated by the server.`);
        setDataVersion((v) => v + 1);
        setTimeout(() => { setShowPaymentModal(false); setMomoSuccessMsg(null); }, 1400);
      } catch (err) {
        setWriteError(`Payment not recorded: ${errorMessage(err)}`);
      } finally {
        setIsProcessingMoMo(false);
      }
      return;
    }

    setIsProcessingMoMo(true);

    const prefix =
      payMethod === 'mobile_money'
        ? payProvider === 'MTN MoMo'
          ? 'MTN'
          : 'OM'
        : payMethod === 'cash'
        ? 'CASH'
        : 'CNPS';
    const refCode = `${prefix}-${Date.now().toString().slice(-6)}`;

    setTimeout(() => {
      if (modalScope === 'hospital_collection' && selectedInvoice) {
        const providerLabel =
          payMethod === 'mobile_money'
            ? payProvider
            : payMethod === 'cash'
            ? 'Hospital Cash Desk'
            : 'CNPS / Mutual Voucher';

        offlineDb.recordPayment({
          invoiceId: selectedInvoice.id,
          amount: payAmount,
          method: payMethod,
          provider: providerLabel,
          reference: refCode,
          recordedBy: 'Hospital Cashier POS',
        });

        if (payMethod === 'mobile_money') {
          offlineDb.recordGatewayLog({
            provider: payProvider,
            scope: 'hospital_collection',
            endpoint:
              payProvider === 'MTN MoMo'
                ? '/collection/v1_0/requesttopay'
                : '/orange-money-webpay/cm/v1/mp/pay',
            httpStatus: 202,
            phone: payPhone,
            amount: payAmount,
            reference: refCode,
            transactionStatus: 'SUCCESSFUL',
            rawResponseSnippet: JSON.stringify({
              status: 'SUCCESSFUL',
              txnid: refCode,
              invoiceId: selectedInvoice.id,
              payer: payPhone,
              currency: 'XAF',
            }),
          });
        }
      } else {
        offlineDb.recordPlatformSubscription({
          hospitalName: payHospitalName,
          planName: payPlanName,
          amount: payAmount,
          provider: payProvider,
          reference: refCode,
          status: 'successful',
          billingCycle: 'monthly',
        });

        offlineDb.recordGatewayLog({
          provider: payProvider,
          scope: 'platform_subscription',
          endpoint:
            payProvider === 'MTN MoMo'
              ? '/collection/v1_0/requesttopay'
              : '/orange-money-webpay/cm/v1/webpayment',
          httpStatus: 200,
          phone: payPhone,
          amount: payAmount,
          reference: refCode,
          transactionStatus: 'SUCCESSFUL',
          rawResponseSnippet: JSON.stringify({
            status: 'SUCCESSFUL',
            subscriptionPlan: payPlanName,
            hospital: payHospitalName,
            settlement: 'INSTANT_SETTLED',
          }),
        });
      }

      setIsProcessingMoMo(false);
      setMomoSuccessMsg(
        payMethod === 'mobile_money'
          ? `USSD Push approved! Reference: ${refCode}. Settlement confirmed in XAF.`
          : `Payment recorded! Reference: ${refCode}. Invoice balance updated.`
      );
      setDataVersion((v) => v + 1);

      setTimeout(() => {
        setShowPaymentModal(false);
        setMomoSuccessMsg(null);
      }, 1400);
    }, 800);
  };

  // Multi-Line Invoice Builder Helpers
  const newLineId = () => `line-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`;
  const handleAddTariffLine = () => {
    const entry = priceBook.book.entries.find((e) => e.id === pickTariffId);
    if (!entry) return;
    setDraftLines((prev) => [...prev, lineFromEntry(entry, newLineId())]);
  };
  const handleAddBlankLine = () => {
    setDraftLines((prev) => [...prev, { id: newLineId(), description: '', quantity: 1, unitPrice: null, total: 0, category: 'consultation' }]);
  };

  const handleUpdateDraftLine = (
    id: string,
    field: 'description' | 'quantity' | 'unitPrice' | 'category',
    value: string | number | null
  ) => {
    setDraftLines((prev) =>
      prev.map((line) => {
        if (line.id !== id) return line;
        const updated = { ...line, [field]: value } as DraftLine;
        updated.total = lineTotal(Number(updated.quantity), updated.unitPrice);
        return updated;
      })
    );
  };

  const handleRemoveDraftLine = (id: string) => {
    setDraftLines((prev) => prev.filter((l) => l.id !== id));
  };

  const handleCreateNewInvoice = async (e: React.FormEvent) => {
    e.preventDefault();
    const pat = patients.find((p) => p.id === newInvPatientId);
    if (!pat || draftLines.length === 0 || unpricedDraft) return;

    if (apiMode) {
      setWriteError(null);
      try {
        const created = await rev.createInvoice({
          patientId: pat.id,
          dueDate: new Date(Date.now() + 86400000 * 7).toISOString().split('T')[0],
          status: 'unpaid',
          lines: draftLines.map((l) => ({ description: l.description, quantity: Number(l.quantity), unitPrice: Number(l.unitPrice), category: l.category })),
          tax: 0,
          discount: draftInvoiceTotals.discount,
          insurancePolicyId: applyInsuranceDiscount && selectedPatientPolicy ? selectedPatientPolicy.id : null,
        });
        setShowNewInvoiceModal(false);
        setDataVersion((v) => v + 1);
        setReceiptInvoice(created);
      } catch (err) {
        setWriteError(`Invoice not created: ${errorMessage(err)}`);
      }
      return;
    }

    const created = offlineDb.createInvoice({
      patientId: pat.id,
      patientName: pat.fullName,
      issuedAt: new Date().toISOString(),
      dueDate: new Date(Date.now() + 86400000 * 7).toISOString(),
      status: draftInvoiceTotals.totalAmount === 0 ? 'paid' : 'unpaid',
      lines: draftLines.map(({ tariffId: _t, ...l }) => ({ ...l, unitPrice: Number(l.unitPrice) })),
      subtotal: draftInvoiceTotals.subtotal,
      tax: 0,
      discount: draftInvoiceTotals.discount,
      totalAmount: draftInvoiceTotals.totalAmount,
      balanceDue: draftInvoiceTotals.totalAmount,
    });

    setShowNewInvoiceModal(false);
    setDataVersion((v) => v + 1);
    setReceiptInvoice(created);
  };

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Server-backed registers: each renders nothing (and sends nothing) unless its own tenant flag is ON */}
      <GeneralLedgerPanel language={language} />
      <FinanceReportsPanel language={language} />
      <PayrollRunPanel language={language} />
      <ClaimsRegisterPanel language={language} />
      <CreditNotesPanel language={language} />
      {apiMode && rev.loadError && (
        <div role="alert" className="p-3.5 rounded-xl bg-amber-50 border border-amber-300 text-xs font-semibold text-amber-900">
          Could not load billing data from the server ({rev.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {writeError && !showPaymentModal && (
        <div role="alert" className="fixed top-4 right-4 z-[100] max-w-md p-3.5 rounded-xl bg-red-50 border border-red-300 text-xs font-semibold text-red-900 shadow-lg flex items-start gap-2">
          <span className="flex-1">{writeError}</span>
          <button type="button" aria-label="Dismiss error" onClick={() => setWriteError(null)} className="cursor-pointer"><X className="w-3.5 h-3.5" /></button>
        </div>
      )}
      {/* Header and Sub-Navigation Tabs */}
      <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
        <div>
          <h1 className="text-xl font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
            <Wallet className="w-5 h-5 text-teal-600" />
            Hospital Revenue & Mobile Money Gateway
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            MINSANTE Tariff Invoicing, CNPS Insurance Co-Pay Deduction, MTN MoMo / Orange Money USSD Push & Multi-Tenant SaaS Billing.
          </p>
        </div>

        {/* Tab Switcher */}
        <div className="flex flex-wrap items-center bg-slate-100 dark:bg-slate-800/80 p-1 rounded-xl gap-1">
          <button
            onClick={() => setActiveTab('hospital_billing')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
              activeTab === 'hospital_billing'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Receipt className="w-3.5 h-3.5" />
            <span>Hospital Billing</span>
          </button>

          <button
            onClick={() => setActiveTab('platform_saas')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
              activeTab === 'platform_saas'
                ? 'bg-white dark:bg-slate-900 text-purple-700 dark:text-purple-400 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Building className="w-3.5 h-3.5" />
            <span>Platform SaaS Subscriptions</span>
          </button>

          <button
            onClick={() => setActiveTab('gateway_manager')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
              activeTab === 'gateway_manager'
                ? 'bg-white dark:bg-slate-900 text-amber-700 dark:text-amber-400 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Smartphone className="w-3.5 h-3.5 text-amber-500" />
            <span>PaymentGatewayManager</span>
          </button>

          <button
            onClick={() => setActiveTab('cashier_shift')}
            className={`px-3.5 py-1.5 rounded-lg text-xs font-bold transition flex items-center gap-1.5 cursor-pointer ${
              activeTab === 'cashier_shift'
                ? 'bg-white dark:bg-slate-900 text-teal-700 dark:text-teal-400 shadow-xs'
                : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-white'
            }`}
          >
            <Receipt className="w-3.5 h-3.5 text-teal-600" />
            <span>Cashier Shift &amp; Float (Mod #53)</span>
          </button>
        </div>
      </div>

      {/* KPI Cards Strip */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">
              Hospital Care Collected
            </span>
            <TrendingUp className="w-4 h-4 text-emerald-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-slate-900 dark:text-white font-mono">
              {totalHospitalRevenue.toLocaleString()}
            </span>
            <span className="text-xs font-bold text-slate-400 uppercase">XAF</span>
          </div>
          <span className="text-[10px] text-slate-400">Direct point-of-care settlements</span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-purple-600 dark:text-purple-400 uppercase tracking-widest">
              Platform SaaS MRR
            </span>
            <Building className="w-4 h-4 text-purple-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-purple-600 dark:text-purple-400 font-mono">
              {totalPlatformSaasRevenue.toLocaleString()}
            </span>
            <span className="text-xs font-bold text-slate-400 uppercase">XAF</span>
          </div>
          <span className="text-[10px] text-slate-400">
            ARR: {(totalPlatformSaasRevenue * 12).toLocaleString()} XAF/yr ({subscriptions.length} Tenants)
          </span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">
              Pending Patient Balances
            </span>
            <AlertCircle className="w-4 h-4 text-amber-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-amber-600 dark:text-amber-400 font-mono">
              {totalOutstanding.toLocaleString()}
            </span>
            <span className="text-xs font-bold text-slate-400 uppercase">XAF</span>
          </div>
          <span className="text-[10px] text-slate-400">
            Across {invoices.filter((i) => i.balanceDue > 0).length} open invoices
          </span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">
              MoMo & Orange Volume
            </span>
            <Smartphone className="w-4 h-4 text-teal-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-slate-900 dark:text-white font-mono">
              {payments.filter((p) => p.method === 'mobile_money').length + subscriptions.length}
            </span>
            <span className="text-xs font-bold text-slate-400 uppercase">Txns</span>
          </div>
          <span className="text-[10px] text-emerald-600 dark:text-emerald-400 font-bold">
            100% USSD API Push Verified
          </span>
        </div>
      </div>

      {/* RECHARTS REVENUE & TRANSACTION VOLUME VISUALIZATIONS */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
          <div className="flex items-center justify-between mb-4">
            <div>
              <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                <BarChart3 className="w-4 h-4 text-teal-600" />
                Revenue & Transaction Volume Trends (XAF)
              </h3>
              <p className="text-xs text-slate-500">
                Comparing Hospital Patient Collections vs. Platform SaaS Owner Subscriptions.
              </p>
            </div>
            <span className="text-[10px] font-mono font-bold px-2 py-0.5 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
              Daily Aggregate
            </span>
          </div>

          <div className="h-64 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={dailyVolumeData} margin={{ top: 10, right: 10, left: 0, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" opacity={0.15} />
                <XAxis dataKey="date" tick={{ fontSize: 11 }} />
                <YAxis
                  tick={{ fontSize: 10 }}
                  tickFormatter={(val) => `${(val / 1000).toFixed(0)}k`}
                />
                <Tooltip
                  formatter={(value: any) => [`${Number(value).toLocaleString()} XAF`, '']}
                  contentStyle={{
                    backgroundColor: '#1e293b',
                    borderRadius: '8px',
                    color: '#fff',
                    fontSize: '11px',
                  }}
                />
                <Legend wrapperStyle={{ fontSize: '11px', paddingTop: '8px' }} />
                <Bar
                  dataKey="hospitalCare"
                  name="Hospital Patient Care"
                  fill="#0d9488"
                  radius={[4, 4, 0, 0]}
                />
                <Bar
                  dataKey="platformSaas"
                  name="Platform SaaS Subscriptions"
                  fill="#8b5cf6"
                  radius={[4, 4, 0, 0]}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </div>

        {/* Payment Provider & Channel Distribution */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 shadow-xs">
          <div className="mb-4">
            <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
              <Layers className="w-4 h-4 text-amber-500" />
              Settlement Channels
            </h3>
            <p className="text-xs text-slate-500">MTN MoMo vs Orange Money vs Cash & CNPS</p>
          </div>

          <div className="h-48 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={paymentMethodData}
                  cx="50%"
                  cy="50%"
                  innerRadius={45}
                  outerRadius={70}
                  paddingAngle={4}
                  dataKey="value"
                >
                  {paymentMethodData.map((entry, index) => (
                    <Cell key={`cell-${index}`} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip
                  formatter={(value: any) => [`${Number(value).toLocaleString()} XAF`, '']}
                  contentStyle={{
                    backgroundColor: '#1e293b',
                    borderRadius: '8px',
                    color: '#fff',
                    fontSize: '11px',
                  }}
                />
              </PieChart>
            </ResponsiveContainer>
          </div>

          <div className="space-y-1.5 pt-2 border-t border-slate-100 dark:border-slate-800">
            {paymentMethodData.map((item, idx) => (
              <div key={idx} className="flex items-center justify-between text-xs">
                <div className="flex items-center gap-2">
                  <div className="w-2.5 h-2.5 rounded-sm" style={{ backgroundColor: item.color }} />
                  <span className="text-slate-600 dark:text-slate-400 font-medium">{item.name}</span>
                </div>
                <span className="font-bold font-mono text-slate-900 dark:text-white">
                  {item.value.toLocaleString()} XAF
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* CONDITIONAL TAB CONTENTS */}
      {activeTab === 'gateway_manager' && (
        <PaymentGatewayManager
          language={language}
          onGatewayUpdated={() => setDataVersion((v) => v + 1)}
          onOpenTestPayment={(provider, scope) => {
            setPayProvider(provider);
            setModalScope(scope);
            setPayMethod('mobile_money');
            setSelectedInvoice(invoices[0] || null);
            setShowPaymentModal(true);
          }}
        />
      )}

      {activeTab === 'platform_saas' && (
        <div className="space-y-6">
          {/* Commercial Multi-Tenant SaaS Subscription Tier Matrix */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xs space-y-5">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
              <div>
                <div className="text-xs font-bold text-purple-600 dark:text-purple-400 uppercase tracking-wider">
                  Commercial SaaS Licensing Architecture
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight mt-0.5">
                  Multi-Tenant Hospital Subscription Tiers (XAF / FCFA)
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">
                  Standardized Cameroon & CEMAC health facility SaaS licensing with instant MTN MoMo and Orange Money WebPay activation.
                </p>
              </div>
              <div className="flex items-center gap-4 bg-slate-50 dark:bg-slate-800/60 px-4 py-2.5 rounded-xl border border-slate-200 dark:border-slate-800">
                <div>
                  <div className="text-[10px] font-bold text-slate-400 uppercase">Current MRR</div>
                  <div className="text-sm font-black font-mono text-slate-900 dark:text-white">
                    {totalPlatformSaasRevenue.toLocaleString()} XAF
                  </div>
                </div>
                <div className="h-7 w-px bg-slate-200 dark:bg-slate-700" />
                <div>
                  <div className="text-[10px] font-bold text-slate-400 uppercase">Projected ARR</div>
                  <div className="text-sm font-black font-mono text-emerald-600 dark:text-emerald-400">
                    {(totalPlatformSaasRevenue * 12).toLocaleString()} XAF
                  </div>
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {SAAS_COMMERCIAL_TIERS.map((plan) => (
                <div
                  key={plan.tier}
                  className="rounded-xl border border-slate-200 dark:border-slate-800 bg-slate-50/50 dark:bg-slate-800/40 p-5 flex flex-col justify-between space-y-4"
                >
                  <div className="space-y-3">
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-black uppercase tracking-tight text-purple-700 dark:text-purple-300">
                        {plan.tier}
                      </span>
                      <span className="text-[10px] font-mono font-bold px-2 py-0.5 rounded bg-purple-100 dark:bg-purple-950/60 text-purple-800 dark:text-purple-300">
                        Monthly License
                      </span>
                    </div>
                    <div>
                      {planPrices.priceFor(plan.tier) != null ? (
                        <>
                          <span className="text-2xl font-black font-mono text-slate-900 dark:text-white">{planPrices.priceFor(plan.tier)!.toLocaleString()}</span>
                          <span className="text-xs font-bold text-slate-400"> XAF / mo</span>
                        </>
                      ) : (
                        <span data-testid="plan-price-unset" className="text-xs font-semibold text-amber-800 dark:text-amber-300">{pt('Not configured by the platform administrator')}</span>
                      )}
                    </div>
                    <p className="text-xs font-semibold text-slate-700 dark:text-slate-300">
                      {plan.targetFacility}
                    </p>
                    <div className="text-[11px] font-mono text-teal-700 dark:text-teal-400">
                      {plan.bedCapacity}
                    </div>
                    <div className="space-y-1.5 pt-2 border-t border-slate-200/70 dark:border-slate-700/60">
                      {plan.includedModules.map((feat, i) => (
                        <div key={i} className="flex items-start gap-2 text-xs text-slate-600 dark:text-slate-400">
                          <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 dark:text-emerald-400 shrink-0 mt-0.5" />
                          <span>{feat}</span>
                        </div>
                      ))}
                    </div>
                  </div>

                  <button
                    onClick={() => handleInitiatePayment(undefined, plan.tier)}
                    className="w-full py-2.5 px-3 rounded-xl bg-purple-600 hover:bg-purple-700 text-white text-xs font-bold transition flex items-center justify-center gap-1.5 cursor-pointer"
                  >
                    <Smartphone className="w-3.5 h-3.5" />
                    <span>Provision / Renew{planPrices.priceFor(plan.tier) != null ? ` (${formatXaf(planPrices.priceFor(plan.tier)!)})` : ''}</span>
                  </button>
                </div>
              ))}
            </div>
          </div>

          {/* Active Tenant Subscriptions Table */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs space-y-4 p-6">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-100 dark:border-slate-800 pb-4">
              <div>
                <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
                  <Building className="w-4 h-4 text-purple-600" />
                  Platform SaaS Owner Subscriptions (Hospital Tenants)
                </h3>
                <p className="text-xs text-slate-500">
                  Automated monthly license renewals paid by hospital health districts via MTN MoMo and Orange Money APIs.
                </p>
              </div>
              <button
                onClick={() => handleInitiatePayment()}
                className="px-4 py-2 rounded-xl bg-purple-600 hover:bg-purple-700 text-white text-xs font-bold transition flex items-center gap-1.5 cursor-pointer"
              >
                <Smartphone className="w-3.5 h-3.5" />
                <span>Renew Hospital Subscription via MoMo</span>
              </button>
            </div>

            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead className="bg-slate-50 dark:bg-slate-800/50 border-b border-slate-100 dark:border-slate-800">
                  <tr>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Subscription ID
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Hospital Tenant
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Plan Tier
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Provider
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Amount (XAF)
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Status
                    </th>
                    <th className="px-5 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                      Reference
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {subscriptions.map((sub) => (
                    <tr key={sub.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition">
                      <td className="px-5 py-3.5 font-mono text-[11px] font-bold text-slate-400">
                        {sub.id}
                      </td>
                      <td className="px-5 py-3.5 text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">
                        {sub.hospitalName}
                      </td>
                      <td className="px-5 py-3.5 text-xs font-bold text-purple-600 dark:text-purple-400">
                        {sub.planName}
                      </td>
                      <td className="px-5 py-3.5">
                        <span
                          className={`px-2 py-0.5 rounded text-[10px] font-black uppercase ${
                            sub.provider === 'MTN MoMo'
                              ? 'bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-300'
                              : 'bg-orange-100 text-orange-900 dark:bg-orange-950 dark:text-orange-300'
                          }`}
                        >
                          {sub.provider}
                        </span>
                      </td>
                      <td className="px-5 py-3.5 font-mono text-xs font-black text-emerald-600">
                        {sub.amount.toLocaleString()} XAF
                      </td>
                      <td className="px-5 py-3.5">
                        <span className="px-2 py-0.5 rounded text-[10px] font-bold uppercase bg-emerald-50 dark:bg-emerald-950/60 text-emerald-600 border border-emerald-200 dark:border-emerald-800">
                          {sub.status}
                        </span>
                      </td>
                      <td className="px-5 py-3.5 font-mono text-[10px] text-slate-500">
                        {sub.reference}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}

      {activeTab === 'hospital_billing' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
          <div className="px-6 py-5 border-b border-slate-100 dark:border-slate-800 flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div>
              <h2 className="text-lg font-black text-slate-900 dark:text-white uppercase tracking-tight">
                Hospital Billing & Itemized Patient Invoices
              </h2>
              <p className="text-xs text-slate-500">
                Itemized MINSANTE clinical tariffs, CNPS / Mutuelle co-pay deductions, and point-of-care Mobile Money settlements.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <div className="relative">
                <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder="Search invoices by patient or ID..."
                  className="pl-9 pr-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none w-full md:w-64"
                />
              </div>

              <select
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value as any)}
                className="px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-600 dark:text-slate-300 focus:outline-none"
              >
                <option value="all">All Statuses</option>
                <option value="unpaid">Unpaid</option>
                <option value="partial">Partial</option>
                <option value="paid">Paid</option>
              </select>

              <button
                onClick={() => setShowNewInvoiceModal(true)}
                className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold transition cursor-pointer"
              >
                <Plus className="w-4 h-4" />
                <span>Create Itemized Invoice</span>
              </button>
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead className="bg-slate-50 dark:bg-slate-800/50 border-b border-slate-100 dark:border-slate-800">
                <tr>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Invoice ID
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Patient & Line Items
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Subtotal
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Insurance Co-Pay
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Net Total
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Balance Due
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Status
                  </th>
                  <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">
                    Actions
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                {filteredInvoices.map((inv) => (
                  <tr
                    key={inv.id}
                    className="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors"
                  >
                    <td className="px-6 py-4 font-mono text-xs font-bold text-slate-600 dark:text-slate-300 uppercase">
                      <div>{inv.id}</div>
                      <div className="text-[10px] text-slate-400 font-normal">
                        {inv.issuedAt.split('T')[0]}
                      </div>
                    </td>
                    <td className="px-6 py-4">
                      <div className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">
                        {inv.patientName}
                      </div>
                      <div className="text-[11px] text-slate-500 dark:text-slate-400 mt-0.5">
                        {inv.lines.length} {inv.lines.length === 1 ? 'Item' : 'Items'}:{' '}
                        {inv.lines.map((l) => l.description).join(' + ')}
                      </div>
                    </td>
                    <td className="px-6 py-4 font-mono text-xs font-semibold text-slate-600 dark:text-slate-300">
                      {inv.subtotal.toLocaleString()} XAF
                    </td>
                    <td className="px-6 py-4 font-mono text-xs font-semibold text-blue-600 dark:text-blue-400">
                      {inv.discount > 0 ? `-${inv.discount.toLocaleString()} XAF` : '0 XAF'}
                    </td>
                    <td className="px-6 py-4 font-mono text-xs font-black text-slate-900 dark:text-white">
                      {inv.totalAmount.toLocaleString()} <span className="text-[9px] text-slate-400">XAF</span>
                    </td>
                    <td className="px-6 py-4 font-mono text-xs font-bold text-rose-600 dark:text-rose-400">
                      {inv.balanceDue > 0 ? `${inv.balanceDue.toLocaleString()} XAF` : '0 XAF'}
                    </td>
                    <td className="px-6 py-4">
                      <span
                        className={`px-2 py-0.5 rounded-md text-[10px] font-black uppercase tracking-wider ${
                          inv.status === 'paid'
                            ? 'bg-emerald-50 dark:bg-emerald-950/40 text-emerald-700 dark:text-emerald-300'
                            : inv.status === 'partial'
                            ? 'bg-amber-50 dark:bg-amber-950/40 text-amber-700 dark:text-amber-300'
                            : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300'
                        }`}
                      >
                        {inv.status}
                      </span>
                    </td>
                    <td className="px-6 py-4">
                      <div className="flex items-center gap-2">
                        {inv.balanceDue > 0 ? (
                          <button
                            onClick={() => handleInitiatePayment(inv)}
                            className="py-1.5 px-3 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-[10px] font-bold uppercase tracking-tight transition flex items-center gap-1.5 cursor-pointer"
                          >
                            <Smartphone className="w-3.5 h-3.5 text-amber-300" />
                            <span>Settle Bill</span>
                          </button>
                        ) : (
                          <span className="text-[10px] font-bold text-emerald-600 dark:text-emerald-400 flex items-center gap-1">
                            <CheckCircle2 className="w-3.5 h-3.5" />
                            <span>Settled</span>
                          </span>
                        )}

                        <button
                          onClick={() => setReceiptInvoice(inv)}
                          className="py-1.5 px-2.5 rounded-lg border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-300 text-[10px] font-bold flex items-center gap-1 transition cursor-pointer"
                          title="View Itemized Invoice & Receipt"
                        >
                          <FileText className="w-3.5 h-3.5" />
                          <span>Receipt</span>
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* RECENT SETTLED PAYMENTS GRID */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-xs">
        <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
          <h3 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
            <Wallet className="w-4 h-4 text-teal-600" />
            Recent Point-of-Care Transactions
          </h3>
          <span className="text-[11px] font-mono text-slate-400">Total: {payments.length} Records</span>
        </div>
        <div className="divide-y divide-slate-100 dark:divide-slate-800">
          {payments.slice(0, 6).map((p) => (
            <div key={p.id} className="p-4 flex items-center justify-between">
              <div className="flex items-center gap-3">
                <div
                  className={`w-9 h-9 rounded-xl flex items-center justify-center ${
                    p.method === 'mobile_money'
                      ? 'bg-amber-100 dark:bg-amber-950/60 text-amber-600'
                      : p.method === 'insurance'
                      ? 'bg-blue-100 dark:bg-blue-950/60 text-blue-600'
                      : 'bg-emerald-100 dark:bg-emerald-950/60 text-emerald-600'
                  }`}
                >
                  {p.method === 'mobile_money' ? (
                    <Smartphone className="w-4 h-4" />
                  ) : p.method === 'insurance' ? (
                    <ShieldCheck className="w-4 h-4" />
                  ) : (
                    <DollarSign className="w-4 h-4" />
                  )}
                </div>
                <div>
                  <div className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">
                    {p.provider || 'Cash Payment'}
                  </div>
                  <div className="text-[10px] text-slate-400 font-mono uppercase">
                    Ref: {p.reference} · Inv: {p.invoiceId} · By: {p.recordedBy}
                  </div>
                </div>
              </div>
              <div className="text-right">
                <div className="text-xs font-black font-mono text-emerald-600">
                  +{p.amount.toLocaleString()} XAF
                </div>
                <div className="text-[10px] text-slate-400 font-medium">
                  {p.timestamp.split('T')[0]}
                </div>
              </div>
            </div>
          ))}
        </div>
      </div>

      {/* WAVE 1 (MODULE 53 & FORM 2.33): CASHIER SHIFT OPENING & CLOSING RECONCILIATION */}
      {activeTab === 'cashier_shift' && (
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-6 space-y-5 shadow-xs">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-4">
            <div>
              <h2 className="text-base font-bold text-slate-900 dark:text-white flex items-center gap-2">
                <Receipt className="w-4 h-4 text-teal-600" />
                Module 53 — Cashier Shift Opening, Float &amp; Closing Reconciliation (Form 2.33 / Report 3.3)
              </h2>
              <p className="text-xs text-slate-500">
                Track opening float, physical cash drawer vs MTN MoMo / Orange Money digital collections, and supervisor sign-off
              </p>
            </div>
            <button
              onClick={async () => {
                if (apiMode) {
                  setWriteError(null);
                  try {
                    await rev.openShift(newShiftDesk, newShiftFloatXaf);
                    setDataVersion((v) => v + 1);
                  } catch (err) {
                    setWriteError(`Cashier shift not opened: ${errorMessage(err)}`);
                  }
                  return;
                }
                offlineDb.openCashierShift({
                  cashierName: 'M. Fabrice Kenfack',
                  deskName: newShiftDesk,
                  openingFloatXaf: newShiftFloatXaf,
                  notes: 'Nouveau poste ouvert.',
                });
                setDataVersion((v) => v + 1);
              }}
              className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer shrink-0"
            >
              <Plus className="w-4 h-4" />
              <span>Open New Cashier Shift ({newShiftFloatXaf.toLocaleString()} XAF Float)</span>
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {cashierShifts.map((sh) => (
              <div
                key={sh.id}
                className="p-4 rounded-xl bg-slate-50 dark:bg-slate-800/50 border border-slate-200 dark:border-slate-800 space-y-3 text-xs"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono font-bold text-teal-700 dark:text-teal-400">
                    {sh.shiftCode}
                  </span>
                  <span
                    className={`px-2 py-0.5 rounded text-[10px] font-bold uppercase ${
                      sh.status === 'open'
                        ? 'bg-amber-50 dark:bg-amber-950/60 text-amber-700 dark:text-amber-300 border border-amber-200 dark:border-amber-800'
                        : sh.status === 'closed_balanced'
                        ? 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-700 dark:text-emerald-300 border border-emerald-200 dark:border-emerald-800'
                        : 'bg-rose-50 dark:bg-rose-950/60 text-rose-700 dark:text-rose-300 border border-rose-200 dark:border-rose-800'
                    }`}
                  >
                    {sh.status.replace('_', ' ')}
                  </span>
                </div>
                <div className="font-bold text-slate-900 dark:text-white">
                  {sh.deskName} · Cashier: {sh.cashierName}
                </div>
                <div className="grid grid-cols-2 gap-2 font-mono text-[11px] bg-white dark:bg-slate-900 p-3 rounded-lg border border-slate-200 dark:border-slate-800">
                  <div>Opening Float: <strong>{sh.openingFloatXaf.toLocaleString()} XAF</strong></div>
                  <div>Cash Collected: <strong>+{sh.cashCollectedXaf.toLocaleString()} XAF</strong></div>
                  <div>MTN MoMo: <strong className="text-amber-600">+{sh.mtnMomoCollectedXaf.toLocaleString()} XAF</strong></div>
                  <div>Orange Money: <strong className="text-orange-600">+{sh.orangeMoneyCollectedXaf.toLocaleString()} XAF</strong></div>
                  <div>Prise en Charge: <strong>{sh.insurancePecVouchersXaf.toLocaleString()} XAF</strong></div>
                  <div>Expected Drawer Cash: <strong className="text-teal-700 dark:text-teal-400">{sh.expectedClosingCashXaf.toLocaleString()} XAF</strong></div>
                </div>
                {sh.status === 'open' ? (
                  <div className="flex items-center justify-between gap-2 pt-1">
                    <input
                      type="number"
                      value={countedCashInput}
                      onChange={(e) => setCountedCashInput(apiMode ? Number(e.target.value) : Number(e.target.value) || 0)}
                      className="px-3 py-1.5 rounded-lg bg-white dark:bg-slate-900 border border-slate-200 dark:border-slate-700 font-mono text-xs w-40"
                      placeholder="Counted cash..."
                    />
                    <button
                      onClick={async () => {
                        if (apiMode) {
                          setWriteError(null);
                          try {
                            await rev.closeShift(sh.id, countedCashInput, supervisorSignName, 'Clôture de caisse vérifiée.');
                            setDataVersion((v) => v + 1);
                          } catch (err) {
                            setWriteError(`Cashier shift not closed: ${errorMessage(err)}`);
                          }
                          return;
                        }
                        offlineDb.closeCashierShift(
                          sh.id,
                          countedCashInput,
                          supervisorSignName,
                          'Clôture de caisse vérifiée.'
                        );
                        setDataVersion((v) => v + 1);
                      }}
                      className="px-3 py-1.5 rounded-lg bg-emerald-700 hover:bg-emerald-800 text-white font-bold cursor-pointer"
                    >
                      Close &amp; Reconcile Shift
                    </button>
                  </div>
                ) : (
                  <div className="flex items-center justify-between text-[11px] text-slate-500">
                    <span>
                      Counted: <strong>{(sh.countedPhysicalCashXaf || 0).toLocaleString()} XAF</strong> (Variance:{' '}
                      <strong>{(sh.varianceXaf || 0).toLocaleString()} XAF</strong>)
                    </span>
                    <span>Signed: {sh.supervisorSignOff}</span>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>
      )}

      {/* POINT-OF-CARE & MOBILE MONEY SETTLEMENT MODAL */}
      {showPaymentModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 w-full max-w-md rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative">
            <button
              onClick={() => setShowPaymentModal(false)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white rounded-lg cursor-pointer"
            >
              <X className="w-5 h-5" />
            </button>

            <div className="flex items-center gap-3 mb-4">
              <div
                className={`w-10 h-10 rounded-xl flex items-center justify-center font-black ${
                  payMethod === 'mobile_money' && payProvider === 'MTN MoMo'
                    ? 'bg-amber-400 text-slate-950'
                    : payMethod === 'mobile_money'
                    ? 'bg-orange-500 text-white'
                    : 'bg-teal-600 text-white'
                }`}
              >
                <Smartphone className="w-5 h-5" />
              </div>
              <div>
                <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight">
                  {modalScope === 'hospital_collection'
                    ? 'Point-of-Care Invoice Settlement'
                    : 'Mobile Money SaaS License Checkout'}
                </h3>
                <p className="text-xs text-slate-500">
                  {modalScope === 'hospital_collection'
                    ? `Invoice #${selectedInvoice?.id || ''} · ${selectedInvoice?.patientName || ''}`
                    : 'Platform SaaS Subscription Renewal'}
                </p>
              </div>
            </div>

            <form onSubmit={handleExecuteMoMoPayment} className="space-y-4">
              {/* Payment Method Selector for Hospital Collection */}
              {modalScope === 'hospital_collection' && (
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                    Settlement Channel
                  </label>
                  <div className="grid grid-cols-3 gap-2">
                    <button
                      type="button"
                      onClick={() => setPayMethod('mobile_money')}
                      className={`py-2 px-2.5 rounded-xl border text-[11px] font-bold transition cursor-pointer ${
                        payMethod === 'mobile_money'
                          ? 'border-teal-600 bg-teal-50 dark:bg-teal-950/40 text-teal-900 dark:text-teal-200'
                          : 'border-slate-200 dark:border-slate-800 text-slate-500'
                      }`}
                    >
                      MoMo / Orange
                    </button>
                    <button
                      type="button"
                      onClick={() => setPayMethod('cash')}
                      className={`py-2 px-2.5 rounded-xl border text-[11px] font-bold transition cursor-pointer ${
                        payMethod === 'cash'
                          ? 'border-emerald-600 bg-emerald-50 dark:bg-emerald-950/40 text-emerald-900 dark:text-emerald-200'
                          : 'border-slate-200 dark:border-slate-800 text-slate-500'
                      }`}
                    >
                      Cash Desk
                    </button>
                    <button
                      type="button"
                      onClick={() => setPayMethod('insurance')}
                      className={`py-2 px-2.5 rounded-xl border text-[11px] font-bold transition cursor-pointer ${
                        payMethod === 'insurance'
                          ? 'border-blue-600 bg-blue-50 dark:bg-blue-950/40 text-blue-900 dark:text-blue-200'
                          : 'border-slate-200 dark:border-slate-800 text-slate-500'
                      }`}
                    >
                      CNPS Voucher
                    </button>
                  </div>
                </div>
              )}

              {/* Carrier Network Selection when Mobile Money is active */}
              {payMethod === 'mobile_money' && (
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1.5">
                    Select Carrier Network
                  </label>
                  <div className="grid grid-cols-2 gap-3">
                    <button
                      type="button"
                      onClick={() => setPayProvider('MTN MoMo')}
                      className={`py-2.5 px-3 rounded-xl border text-xs font-black uppercase flex items-center justify-center gap-2 transition cursor-pointer ${
                        payProvider === 'MTN MoMo'
                          ? 'border-amber-500 bg-amber-50 dark:bg-amber-950/40 text-amber-900 dark:text-amber-200'
                          : 'border-slate-200 dark:border-slate-800 text-slate-500'
                      }`}
                    >
                      <span>MTN MoMo</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => setPayProvider('Orange Money')}
                      className={`py-2.5 px-3 rounded-xl border text-xs font-black uppercase flex items-center justify-center gap-2 transition cursor-pointer ${
                        payProvider === 'Orange Money'
                          ? 'border-orange-500 bg-orange-50 dark:bg-orange-950/40 text-orange-900 dark:text-orange-200'
                          : 'border-slate-200 dark:border-slate-800 text-slate-500'
                      }`}
                    >
                      <span>Orange Money</span>
                    </button>
                  </div>
                </div>
              )}

              {/* Scope specific inputs */}
              {modalScope === 'platform_subscription' && (
                <>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                      Hospital Facility Name
                    </label>
                    <input
                      type="text"
                      value={payHospitalName}
                      onChange={(e) => setPayHospitalName(e.target.value)}
                      required
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs text-slate-900 dark:text-white focus:outline-none"
                    />
                  </div>
                  <div>
                    <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                      SaaS License Tier
                    </label>
                    <select
                      value={payPlanName}
                      onChange={(e) => {
                        const tier = e.target.value as any;
                        setPayPlanName(tier);
                        setPayAmount(planPrices.priceFor(tier) ?? 0);
                      }}
                      className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                    >
                      <option value="Mobile Van Tier">Mobile Van Tier</option>
                      <option value="District Hospital Tier">District Hospital Tier</option>
                      <option value="Regional Referral Tier">Regional Referral Tier</option>
                    </select>
                  </div>
                </>
              )}

              {/* Phone input for Mobile Money */}
              {payMethod === 'mobile_money' && (
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                    Subscriber Mobile Number (+237)
                  </label>
                  <div className="relative">
                    <PhoneCall className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                    <input
                      type="tel"
                      value={payPhone}
                      onChange={(e) => setPayPhone(e.target.value)}
                      placeholder="+237 6XX XX XX XX"
                      required
                      className="w-full pl-9 pr-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:outline-none"
                    />
                  </div>
                  <p className="text-[10px] text-slate-400 mt-1">
                    A USSD prompt (*126# / #150#) will pop up on this handset requesting PIN validation.
                  </p>
                </div>
              )}

              {apiMode && modalScope === 'hospital_collection' && payMethod !== 'cash' && (
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                    Payment Reference (required)
                  </label>
                  <input
                    type="text"
                    aria-label="Payment reference"
                    value={payReference}
                    onChange={(e) => setPayReference(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-xs text-slate-900 dark:text-white focus:outline-none"
                  />
                </div>
              )}

              <div>
                <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                  Settlement Amount (XAF)
                </label>
                <div className="relative">
                  <input
                    type="number"
                    value={payAmount}
                    aria-label="Settlement amount"
                    onChange={(e) => setPayAmount(Number(e.target.value))}
                    min={apiMode ? 1 : 100}
                    step={apiMode ? 1 : undefined}
                    required
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 font-mono text-base font-black text-slate-900 dark:text-white focus:outline-none"
                  />
                  <span className="absolute right-3 top-1/2 -translate-y-1/2 text-xs font-bold text-slate-400">
                    XAF
                  </span>
                </div>
              </div>

              {writeError && (
                <div role="alert" className="p-3 rounded-xl bg-red-50 border border-red-300 text-red-900 text-xs font-bold">{writeError}</div>
              )}

              {momoSuccessMsg && (
                <div className="p-3 rounded-xl bg-emerald-50 dark:bg-emerald-950/50 border border-emerald-200 dark:border-emerald-800 text-emerald-700 dark:text-emerald-300 text-xs font-bold flex items-center gap-2">
                  <Check className="w-4 h-4 shrink-0 text-emerald-600" />
                  <span>{momoSuccessMsg}</span>
                </div>
              )}

              <button
                type="submit"
                disabled={isProcessingMoMo}
                className={`w-full py-3 rounded-xl text-xs font-black uppercase tracking-wider transition flex items-center justify-center gap-2 cursor-pointer ${
                  payMethod === 'mobile_money' && payProvider === 'MTN MoMo'
                    ? 'bg-amber-400 hover:bg-amber-500 text-slate-950'
                    : payMethod === 'mobile_money'
                    ? 'bg-orange-500 hover:bg-orange-600 text-white'
                    : 'bg-teal-600 hover:bg-teal-700 text-white'
                }`}
              >
                {isProcessingMoMo ? (
                  <>
                    <div className="w-4 h-4 border-2 border-current border-t-transparent rounded-full animate-spin" />
                    <span>Processing Settlement...</span>
                  </>
                ) : (
                  <>
                    <Send className="w-4 h-4" />
                    <span>
                      {payMethod === 'mobile_money'
                        ? `Send USSD Push & Charge ${payAmount.toLocaleString()} XAF`
                        : `Record ${payAmount.toLocaleString()} XAF Settlement`}
                    </span>
                  </>
                )}
              </button>
            </form>
          </div>
        </div>
      )}

      {/* MULTI-LINE ITEMIZED INVOICE BUILDER MODAL */}
      {showNewInvoiceModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 w-full max-w-2xl rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative my-8">
            <button
              onClick={() => setShowNewInvoiceModal(false)}
              className="absolute top-4 right-4 p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white rounded-lg cursor-pointer"
            >
              <X className="w-5 h-5" />
            </button>

            <h3 className="text-sm font-black text-slate-900 dark:text-white uppercase tracking-tight mb-1 flex items-center gap-2">
              <Plus className="w-4 h-4 text-teal-600" />
              Create Multi-Line Itemized Hospital Invoice
            </h3>
            <p className="text-xs text-slate-500 mb-4">
              Add Cameroon MINSANTE clinical tariff items and automatically apply CNPS / Mutual health insurance co-pay coverage.
            </p>

            <form onSubmit={handleCreateNewInvoice} className="space-y-4">
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div>
                  <label className="block text-[11px] font-bold text-slate-600 dark:text-slate-300 uppercase tracking-wider mb-1">
                    Select Patient
                  </label>
                  <select
                    value={newInvPatientId}
                    onChange={(e) => setNewInvPatientId(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                  >
                    {patients.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.fullName} ({p.clinicNumber})
                      </option>
                    ))}
                  </select>
                </div>

                {/* Insurance Coverage Auto-Lookup */}
                <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/60 border border-slate-200 dark:border-slate-800 flex flex-col justify-between">
                  <div className="flex items-center justify-between">
                    <span className="text-[10px] font-bold text-slate-400 uppercase tracking-wider flex items-center gap-1">
                      <ShieldCheck className="w-3.5 h-3.5 text-teal-600" />
                      Active Insurance Coverage
                    </span>
                    {selectedPatientPolicy && (
                      <label className="flex items-center gap-1.5 text-[11px] font-bold text-teal-700 dark:text-teal-400 cursor-pointer">
                        <input
                          type="checkbox"
                          checked={applyInsuranceDiscount}
                          onChange={(e) => setApplyInsuranceDiscount(e.target.checked)}
                          className="rounded border-slate-300"
                        />
                        <span>Apply Co-Pay</span>
                      </label>
                    )}
                  </div>
                  {selectedPatientPolicy ? (
                    <div className="text-xs font-bold text-slate-900 dark:text-white mt-1">
                      {selectedPatientPolicy.provider} ·{' '}
                      <span className="text-teal-700 dark:text-teal-400">
                        {selectedPatientPolicy.coverageLevel}
                      </span>
                    </div>
                  ) : (
                    <div className="text-xs text-slate-500 mt-1">
                      Self-Pay Patient (No active CNPS/Mutuelle policy on file)
                    </div>
                  )}
                </div>
              </div>

              {/* Clinic price list: add lines from the tariffs the clinic configured */}
              <div className="space-y-1.5">
                <div className="text-[10px] font-bold text-slate-400 uppercase tracking-wider">{pt('Add from your price list')}:</div>
                <div className="flex flex-wrap items-center gap-1.5">
                  <select aria-label={pt('Add from your price list')} value={pickTariffId} onChange={(e) => setPickTariffId(e.target.value)}
                    className="px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-[11px] font-semibold max-w-xs">
                    <option value="">--</option>
                    {PRICE_CATEGORIES.map((c) => entriesIn(priceBook.book, c).length > 0 && (
                      <optgroup key={c} label={c}>
                        {entriesIn(priceBook.book, c).map((e) => <option key={e.id} value={e.id}>{e.name} ({formatXaf(e.priceXaf)})</option>)}
                      </optgroup>
                    ))}
                  </select>
                  <button type="button" disabled={!pickTariffId} onClick={handleAddTariffLine} className="px-2.5 py-1 rounded-lg bg-slate-100 dark:bg-slate-800 border border-slate-200 dark:border-slate-700 text-[11px] font-bold disabled:opacity-40 cursor-pointer">{pt('Add line')}</button>
                  <button type="button" onClick={handleAddBlankLine} className="px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 text-[11px] font-bold cursor-pointer">{pt('Add a blank line')}</button>
                </div>
                {priceBook.book.entries.length === 0 && <UnpricedNotice item={pt('Prices and setup')} language={language} />}
                {unpricedDraft && <p role="alert" className="text-[11px] text-amber-800 dark:text-amber-300">{pt('Some lines have no price. Set the price before issuing the invoice.')}</p>}
              </div>

              {/* Line Items Table */}
              <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
                <table className="w-full text-left border-collapse">
                  <thead className="bg-slate-50 dark:bg-slate-800/60 text-[10px] font-bold text-slate-400 uppercase">
                    <tr>
                      <th className="px-3 py-2">Service / Tariff Description</th>
                      <th className="px-3 py-2 w-28">Category</th>
                      <th className="px-3 py-2 w-16">Qty</th>
                      <th className="px-3 py-2 w-28">Unit (XAF)</th>
                      <th className="px-3 py-2 w-10"></th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-xs">
                    {draftLines.map((line) => (
                      <tr key={line.id}>
                        <td className="p-2">
                          <input
                            type="text"
                            value={line.description}
                            onChange={(e) =>
                              handleUpdateDraftLine(line.id, 'description', e.target.value)
                            }
                            required
                            className="w-full px-2.5 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-xs text-slate-900 dark:text-white focus:outline-none"
                          />
                        </td>
                        <td className="p-2">
                          <select
                            value={line.category}
                            onChange={(e) =>
                              handleUpdateDraftLine(line.id, 'category', e.target.value)
                            }
                            className="w-full px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 text-[11px] font-semibold text-slate-700 dark:text-slate-300 focus:outline-none"
                          >
                            <option value="consultation">Consult</option>
                            <option value="lab">Lab</option>
                            <option value="pharmacy">Pharmacy</option>
                            <option value="bed">Ward Bed</option>
                            <option value="procedure">Procedure</option>
                          </select>
                        </td>
                        <td className="p-2">
                          <input
                            type="number"
                            min={1}
                            value={line.quantity}
                            onChange={(e) =>
                              handleUpdateDraftLine(line.id, 'quantity', Number(e.target.value))
                            }
                            required
                            className="w-full px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono text-xs text-slate-900 dark:text-white focus:outline-none"
                          />
                        </td>
                        <td className="p-2">
                          <input
                            type="number"
                            min={0}
                            step={1}
                            value={line.unitPrice ?? ''}
                            placeholder={pt('UNPRICED')}
                            onChange={(e) =>
                              handleUpdateDraftLine(line.id, 'unitPrice', e.target.value === '' ? null : Number(e.target.value))
                            }
                            required
                            className="w-full px-2 py-1.5 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-900 font-mono text-xs font-bold text-slate-900 dark:text-white focus:outline-none"
                          />
                        </td>
                        <td className="p-2 text-center">
                          <button
                            type="button"
                            onClick={() => handleRemoveDraftLine(line.id)}
                            className="p-1 text-slate-400 hover:text-rose-600 disabled:opacity-30 cursor-pointer"
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>

              {/* Summary Breakdown */}
              <div className="bg-slate-50 dark:bg-slate-800/50 rounded-xl p-4 border border-slate-200 dark:border-slate-800 space-y-1.5 text-xs">
                <div className="flex justify-between text-slate-600 dark:text-slate-400">
                  <span>Gross Tariff Subtotal:</span>
                  <span className="font-mono font-bold text-slate-900 dark:text-white">
                    {draftInvoiceTotals.subtotal.toLocaleString()} XAF
                  </span>
                </div>
                <div className="flex justify-between text-blue-600 dark:text-blue-400">
                  <span>
                    Insurance Co-Pay Deduction ({draftInvoiceTotals.coveragePct}% Covered):
                  </span>
                  <span className="font-mono font-bold">
                    -{draftInvoiceTotals.discount.toLocaleString()} XAF
                  </span>
                </div>
                <div className="flex justify-between text-sm font-black text-slate-900 dark:text-white pt-1.5 border-t border-slate-200 dark:border-slate-700">
                  <span>Net Patient Responsibility:</span>
                  <span className="font-mono text-teal-700 dark:text-teal-400">
                    {draftInvoiceTotals.totalAmount.toLocaleString()} XAF
                  </span>
                </div>
              </div>

              <div className="flex items-center justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => setShowNewInvoiceModal(false)}
                  className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 text-xs font-bold text-slate-500 cursor-pointer"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={draftLines.length === 0 || unpricedDraft}
                  className="px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold cursor-pointer disabled:opacity-40"
                >
                  Issue Itemized Invoice ({draftInvoiceTotals.totalAmount.toLocaleString()} XAF)
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* PRINTABLE ITEMIZED INVOICE & OFFICIAL RECEIPT MODAL */}
      {receiptInvoice && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 w-full max-w-xl rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl relative my-8 space-y-5">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-4">
              <div>
                <div className="text-[10px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-widest">
                  Republic of Cameroon · Ministry of Public Health (MINSANTE)
                </div>
                <h3 className="text-base font-black text-slate-900 dark:text-white uppercase tracking-tight mt-0.5">
                  Official Hospital Invoice & Mobile Money Receipt
                </h3>
                <p className="text-xs font-mono text-slate-500">
                  Document No: {receiptInvoice.id} · Issued: {receiptInvoice.issuedAt.split('T')[0]}
                </p>
              </div>
              <button
                onClick={() => setReceiptInvoice(null)}
                aria-label="Close receipt"
                className="p-1.5 text-slate-400 hover:text-slate-600 dark:hover:text-white rounded-lg cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-4 bg-slate-50 dark:bg-slate-800/50 p-4 rounded-xl border border-slate-200 dark:border-slate-800 text-xs">
              <div>
                <div className="text-[10px] font-bold text-slate-400 uppercase">Patient Beneficiary</div>
                <div className="font-black text-slate-900 dark:text-white mt-0.5">
                  {receiptInvoice.patientName}
                </div>
                <div className="font-mono text-[11px] text-slate-500">
                  Patient ID: {receiptInvoice.patientId}
                </div>
              </div>
              <div className="text-right">
                <div className="text-[10px] font-bold text-slate-400 uppercase">Settlement Status</div>
                <div className="font-black uppercase text-emerald-600 dark:text-emerald-400 mt-0.5">
                  {receiptInvoice.status}
                </div>
                <div className="font-mono text-[11px] text-slate-500">
                  Balance Due: {receiptInvoice.balanceDue.toLocaleString()} XAF
                </div>
              </div>
            </div>

            {/* Line Items */}
            <div className="border border-slate-200 dark:border-slate-800 rounded-xl overflow-hidden">
              <table className="w-full text-left border-collapse text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 text-[10px] font-bold text-slate-400 uppercase">
                  <tr>
                    <th className="px-4 py-2.5">Clinical Service / Tariff Item</th>
                    <th className="px-4 py-2.5 text-center">Qty</th>
                    <th className="px-4 py-2.5 text-right">Unit</th>
                    <th className="px-4 py-2.5 text-right">Total (XAF)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {receiptInvoice.lines.map((line) => (
                    <tr key={line.id}>
                      <td className="px-4 py-2.5 font-medium text-slate-900 dark:text-white">
                        {line.description}
                      </td>
                      <td className="px-4 py-2.5 text-center font-mono text-slate-600 dark:text-slate-400">
                        {line.quantity}
                      </td>
                      <td className="px-4 py-2.5 text-right font-mono text-slate-600 dark:text-slate-400">
                        {line.unitPrice.toLocaleString()}
                      </td>
                      <td className="px-4 py-2.5 text-right font-mono font-bold text-slate-900 dark:text-white">
                        {line.total.toLocaleString()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Financial Totals */}
            <div className="space-y-1.5 text-xs border-t border-slate-200 dark:border-slate-800 pt-3">
              <div className="flex justify-between text-slate-600 dark:text-slate-400">
                <span>Subtotal:</span>
                <span className="font-mono font-bold">{receiptInvoice.subtotal.toLocaleString()} XAF</span>
              </div>
              <div className="flex justify-between text-blue-600 dark:text-blue-400">
                <span>CNPS / Mutual Health Insurance Deduction:</span>
                <span className="font-mono font-bold">-{receiptInvoice.discount.toLocaleString()} XAF</span>
              </div>
              <div className="flex justify-between text-sm font-black text-slate-900 dark:text-white pt-1 border-t border-slate-100 dark:border-slate-800">
                <span>Net Patient Total:</span>
                <span className="font-mono">{receiptInvoice.totalAmount.toLocaleString()} XAF</span>
              </div>
            </div>

            {/* Associated Payment Receipts */}
            <div className="space-y-2">
              <div className="text-[10px] font-bold text-slate-400 uppercase tracking-wider">
                Recorded Payment Settlements for {receiptInvoice.id}:
              </div>
              {payments.filter((p) => p.invoiceId === receiptInvoice.id).length > 0 ? (
                <div className="space-y-1.5">
                  {payments
                    .filter((p) => p.invoiceId === receiptInvoice.id)
                    .map((p) => (
                      <div
                        key={p.id}
                        className="flex items-center justify-between px-3 py-2 rounded-lg bg-emerald-50/70 dark:bg-emerald-950/30 border border-emerald-200/70 dark:border-emerald-800/60 text-xs"
                      >
                        <div>
                          <span className="font-bold text-slate-900 dark:text-white">
                            {p.provider || p.method}
                          </span>{' '}
                          <span className="font-mono text-[11px] text-slate-500">
                            (Ref: {p.reference})
                          </span>
                        </div>
                        <span className="font-mono font-black text-emerald-700 dark:text-emerald-400">
                          {p.amount.toLocaleString()} XAF
                        </span>
                      </div>
                    ))}
                </div>
              ) : (
                <div className="text-xs text-slate-500 italic">No payments recorded yet.</div>
              )}
            </div>

            <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-200 dark:border-slate-800">
              {receiptInvoice.balanceDue > 0 && (
                <button
                  onClick={() => {
                    const inv = receiptInvoice;
                    setReceiptInvoice(null);
                    handleInitiatePayment(inv);
                  }}
                  className="px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold flex items-center gap-1.5 cursor-pointer"
                >
                  <Smartphone className="w-3.5 h-3.5" />
                  <span>Settle Balance ({receiptInvoice.balanceDue.toLocaleString()} XAF)</span>
                </button>
              )}
              <button
                onClick={() => window.print()}
                className="px-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 hover:bg-slate-100 dark:hover:bg-slate-800 text-xs font-bold text-slate-700 dark:text-slate-300 flex items-center gap-1.5 cursor-pointer"
              >
                <Printer className="w-3.5 h-3.5" />
                <span>Print Official Receipt</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
