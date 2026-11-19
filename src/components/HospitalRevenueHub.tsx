/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Revenue and billing: invoices, payments, cashier shifts, mobile money setup and platform subscriptions.
 */

import React, { useId, useState, useMemo } from 'react';
import { Plus, Printer, X, Check, Trash2 } from 'lucide-react';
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
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page';
import { GeneralLedgerPanel } from './GeneralLedgerPanel.tsx';
import { FinanceReportsPanel } from './finance/FinanceReportsPanel';
import { PayrollRunPanel } from './finance/PayrollRunPanel';
import { ClaimsRegisterPanel, CreditNotesPanel } from './ClaimsCreditNotesPanels.tsx';
import { useApiFlag } from '../api/apiFlags';
import { ResponsiveContainer, BarChart, Bar, XAxis, YAxis, Tooltip, Legend, PieChart, Pie, Cell, CartesianGrid } from 'recharts';

/** Chart palette: teal and slate only. */
const CHANNEL_COLORS = ['#0f766e', '#14b8a6', '#475569', '#94a3b8'];
const CHART_TICK = { fontSize: 12, fill: '#475569' };
const CHART_TOOLTIP = { backgroundColor: '#ffffff', border: '1px solid #e2e8f0', borderRadius: '8px', color: '#0f172a', fontSize: '12px' };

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
    targetFacility: 'Outreach vans and health centres',
    bedCapacity: 'Up to 15 beds, 5 clinicians',
    includedModules: [
      'Works offline and syncs between devices',
      'Triage and consultation',
      'Rapid tests and pharmacy',
      'MTN MoMo and Orange Money payments',
    ],
  },
  {
    tier: 'District Hospital Tier',
    targetFacility: 'District hospitals',
    bedCapacity: 'Up to 80 beds, 25 clinicians',
    includedModules: [
      'Everything in Mobile Van Tier',
      'Wards and bed management',
      'Laboratory and radiology',
      'Antenatal, HIV and TB registers',
    ],
  },
  {
    tier: 'Regional Referral Tier',
    targetFacility: 'Regional and referral hospitals',
    bedCapacity: 'Unlimited beds and staff',
    includedModules: [
      'Everything in District Hospital Tier',
      'National reporting and data exchange',
      'Insurance co-pay billing',
      'Multi-site backup and recovery',
    ],
  },
];

const ctl = `${controlCls} min-h-10`;
const NOTE = 'p-3 rounded-xl border text-sm';
const DIALOG_WIDTH = { sm: 'max-w-md', md: 'max-w-xl', lg: 'max-w-3xl' };

/** Solid white dialog: one title, a close button, the form's actions at the bottom right. */
const Dialog: React.FC<{ title: string; subtitle?: string; onClose: () => void; closeLabel: string; size?: 'sm' | 'md' | 'lg'; children: React.ReactNode }> = ({
  title, subtitle, onClose, closeLabel, size = 'sm', children,
}) => {
  const id = useId();
  return (
    <div className="fixed inset-0 z-50 flex items-start sm:items-center justify-center bg-slate-900/50 p-4 overflow-y-auto">
      <div role="dialog" aria-modal="true" aria-labelledby={id} className={`bg-white w-full ${DIALOG_WIDTH[size]} min-w-0 rounded-2xl border border-slate-200 p-5 sm:p-6`}>
        <div className="flex items-start justify-between gap-3 mb-4">
          <div className="min-w-0 pt-1.5">
            <h2 id={id} className="text-base font-semibold text-slate-900">{title}</h2>
            {subtitle && <p className="text-sm text-slate-600 break-words">{subtitle}</p>}
          </div>
          <button type="button" onClick={onClose} aria-label={closeLabel}
            className="no-print w-10 h-10 shrink-0 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 cursor-pointer">
            <X className="w-5 h-5" aria-hidden="true" />
          </button>
        </div>
        {children}
      </div>
    </div>
  );
};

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
    'hospital_billing' | 'payments' | 'platform_saas' | 'gateway_manager' | 'cashier_shift'
    | 'ledger' | 'finance_reports' | 'payroll' | 'claims' | 'credit_notes'
  >('hospital_billing');
  // Server-backed finance registers: their sub-views are offered only when their own tenant flag is ON (each panel renders nothing otherwise).
  const ledgerOn = useApiFlag('general_ledger');
  const reportsOn = useApiFlag('revenue_cycle');
  const payrollOn = useApiFlag('workforce');
  const claimsOn = useApiFlag('claims_register');
  const creditNotesOn = useApiFlag('credit_notes');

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
  const debouncedSearch = useDebouncedValue(searchQuery);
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
        inv.patientName.toLowerCase().includes(debouncedSearch.toLowerCase()) ||
        inv.id.toLowerCase().includes(debouncedSearch.toLowerCase());
      const matchesStatus = statusFilter === 'all' || inv.status === statusFilter;
      return matchesSearch && matchesStatus;
    });
  }, [invoices, debouncedSearch, statusFilter]);
  const invoicePg = usePagination(filteredInvoices, { pageSize: 20, resetKey: `${activeTab}|${debouncedSearch}|${statusFilter}` });

  // SaaS subscription ledger: search as you type + pagination (totals above keep using the full `subscriptions` list).
  const [subscriptionSearch, setSubscriptionSearch] = useState('');
  const debouncedSubscriptionSearch = useDebouncedValue(subscriptionSearch).trim().toLowerCase();
  const filteredSubscriptions = useMemo(() => {
    if (!debouncedSubscriptionSearch) return subscriptions;
    return subscriptions.filter((s) =>
      [s.id, s.hospitalName, s.planName, s.provider, s.status, s.reference].some((v) => (v ?? '').toString().toLowerCase().includes(debouncedSubscriptionSearch)));
  }, [subscriptions, debouncedSubscriptionSearch]);
  const subscriptionPg = usePagination(filteredSubscriptions, { pageSize: 20, resetKey: `${activeTab}|${debouncedSubscriptionSearch}` });

  // Cashier shifts: search as you type + pagination, existing order kept.
  const [shiftSearch, setShiftSearch] = useState('');
  const debouncedShiftSearch = useDebouncedValue(shiftSearch).trim().toLowerCase();
  const filteredShifts = useMemo(() => {
    if (!debouncedShiftSearch) return cashierShifts;
    return cashierShifts.filter((sh) =>
      [sh.shiftCode, sh.deskName, sh.cashierName, sh.status, sh.status.replace('_', ' ')].some((v) => (v ?? '').toString().toLowerCase().includes(debouncedShiftSearch)));
  }, [cashierShifts, debouncedShiftSearch]);
  const shiftPg = usePagination(filteredShifts, { pageSize: 10, resetKey: `${activeTab}|${debouncedShiftSearch}` });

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
      { name: 'MTN MoMo', value: mtnCount },
      { name: 'Orange Money', value: omCount },
      { name: language === 'fr' ? 'Espèces' : 'Cash', value: cashCount },
      { name: language === 'fr' ? 'Assurance' : 'Insurance', value: insuranceCount },
    ];
  }, [payments, subscriptions, invoices, language]);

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

  const fr = language === 'fr';
  const L = (en: string, frText: string) => (fr ? frText : en);
  const xaf = (n: number) => `${n.toLocaleString()} XAF`;

  // Payments: search as you type + pagination, existing order kept. Totals above use the full `payments` list.
  const [paymentSearch, setPaymentSearch] = useState('');
  const debouncedPaymentSearch = useDebouncedValue(paymentSearch).trim().toLowerCase();
  const filteredPayments = useMemo(() => {
    if (!debouncedPaymentSearch) return payments;
    return payments.filter((p) =>
      [p.provider, p.reference, p.invoiceId, p.recordedBy, p.method].some((v) => (v ?? '').toString().toLowerCase().includes(debouncedPaymentSearch)));
  }, [payments, debouncedPaymentSearch]);
  const paymentPg = usePagination(filteredPayments, { pageSize: 20, resetKey: `${activeTab}|${debouncedPaymentSearch}` });

  const openInvoiceCount = invoices.filter((i) => i.balanceDue > 0).length;
  const paidInvoiceCount = invoices.filter((i) => i.status === 'paid').length;
  const mobileMoneyCount = payments.filter((p) => p.method === 'mobile_money').length + subscriptions.length;
  const receiptPayments = receiptInvoice ? payments.filter((p) => p.invoiceId === receiptInvoice.id) : [];

  const invoiceStatus = (status: string) => {
    if (status === 'paid') return <Badge tone="ok">{L('Paid', 'Payée')}</Badge>;
    if (status === 'partial') return <Badge tone="info">{L('Partly paid', 'Partiellement payée')}</Badge>;
    if (status === 'unpaid') return <Badge tone="warn">{L('Unpaid', 'Impayée')}</Badge>;
    if (status === 'void') return <Badge>{L('Void', 'Annulée')}</Badge>;
    return <Badge>{status}</Badge>;
  };
  const shiftStatus = (status: string) => {
    if (status === 'open') return <Badge tone="warn">{L('Open', 'Ouvert')}</Badge>;
    if (status === 'closed_balanced') return <Badge tone="ok">{L('Balanced', 'Équilibré')}</Badge>;
    if (status === 'closed_variance') return <Badge tone="danger">{L('Variance', 'Écart')}</Badge>;
    return <Badge>{status.replace('_', ' ')}</Badge>;
  };
  const closeLabel = L('Close', 'Fermer');
  const openNewInvoice = () => setShowNewInvoiceModal(true);

  return (
    <Page>
      {apiMode && rev.loadError && (
        <div role="alert" className={`${NOTE} bg-amber-50 border-amber-200 text-amber-900`}>
          {L('Could not load billing data from the server', 'Impossible de charger la facturation depuis le serveur')} ({rev.loadError}). {L('Showing the saved copy, which may be out of date.', 'La copie enregistrée est affichée et peut ne pas être à jour.')}
        </div>
      )}
      {writeError && !showPaymentModal && (
        <div role="alert" className={`${NOTE} fixed top-4 right-4 z-[100] max-w-md bg-red-50 border-red-200 text-red-900 flex items-start gap-2`}>
          <span className="flex-1">{writeError}</span>
          <button type="button" aria-label={L('Dismiss error', 'Fermer le message')} onClick={() => setWriteError(null)} className="cursor-pointer"><X className="w-4 h-4" aria-hidden="true" /></button>
        </div>
      )}

      <PageHeader
        title={L('Revenue and billing', 'Recettes et facturation')}
        actions={<Button onClick={openNewInvoice}><Plus className="w-4 h-4" aria-hidden="true" />{L('New invoice', 'Nouvelle facture')}</Button>}
      />

      <StatGrid className="max-sm:grid-cols-1!">
        <StatTile label={L('Collected (XAF)', 'Encaissé (XAF)')} value={totalHospitalRevenue.toLocaleString()} tone="ok" />
        <StatTile label={L('Outstanding (XAF)', 'Reste à payer (XAF)')} value={totalOutstanding.toLocaleString()} tone={totalOutstanding > 0 ? 'warn' : 'neutral'} />
        <StatTile label={L('Open invoices', 'Factures ouvertes')} value={openInvoiceCount} />
        <StatTile label={L('Paid invoices', 'Factures payées')} value={paidInvoiceCount} />
        <StatTile label={L('Mobile money payments', 'Paiements mobile money')} value={mobileMoneyCount} />
        <StatTile label={L('Platform subscriptions per month (XAF)', 'Abonnements plateforme par mois (XAF)')} value={totalPlatformSaasRevenue.toLocaleString()}
          hint={`${L('Per year', 'Par an')}: ${xaf(totalPlatformSaasRevenue * 12)} · ${subscriptions.length} ${L('hospitals', 'hôpitaux')}`} />
      </StatGrid>

      <Segmented
        label={L('Billing views', 'Vues de facturation')}
        value={activeTab}
        onChange={setActiveTab}
        options={[
          { value: 'hospital_billing', label: L('Invoices', 'Factures') },
          { value: 'payments', label: L('Payments', 'Paiements') },
          { value: 'cashier_shift', label: L('Cashier shifts', 'Sessions de caisse') },
          { value: 'gateway_manager', label: L('Mobile money setup', 'Configuration mobile money') },
          { value: 'platform_saas', label: L('Platform subscriptions', 'Abonnements plateforme') },
          ...(ledgerOn ? [{ value: 'ledger' as const, label: L('General ledger', 'Grand livre') }] : []),
          ...(reportsOn ? [{ value: 'finance_reports' as const, label: L('Finance reports', 'Rapports financiers') }] : []),
          ...(payrollOn ? [{ value: 'payroll' as const, label: L('Payroll', 'Paie') }] : []),
          ...(claimsOn ? [{ value: 'claims' as const, label: L('Insurance claims', 'Demandes de remboursement') }] : []),
          ...(creditNotesOn ? [{ value: 'credit_notes' as const, label: L('Credit notes', 'Avoirs') }] : []),
        ]}
      />

      {activeTab === 'hospital_billing' && (
        <Panel>
          <Toolbar>
            <SearchInput value={searchQuery} onChange={setSearchQuery} label={L('Search invoices', 'Rechercher une facture')}
              placeholder={L('Search patient or invoice number', 'Rechercher un patient ou un numéro de facture')} />
            <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value as any)} aria-label={L('Status', 'Statut')}
              className="border border-slate-300 bg-white text-slate-800">
              <option value="all">{L('All statuses', 'Tous les statuts')}</option>
              <option value="unpaid">{L('Unpaid', 'Impayée')}</option>
              <option value="partial">{L('Partly paid', 'Partiellement payée')}</option>
              <option value="paid">{L('Paid', 'Payée')}</option>
            </select>
          </Toolbar>
          {filteredInvoices.length === 0 ? (
            <EmptyState
              title={invoices.length === 0 ? L('No invoices yet.', 'Aucune facture.') : L('No invoices match.', 'Aucune facture ne correspond.')}
              body={invoices.length === 0 ? L('Use “New invoice” to bill a patient.', 'Utilisez « Nouvelle facture » pour facturer un patient.') : undefined}
              action={invoices.length === 0 ? undefined
                : <Button size="sm" tone="plain" onClick={() => { setSearchQuery(''); setStatusFilter('all'); }}>{L('Clear filters', 'Effacer les filtres')}</Button>}
            />
          ) : (
            <Table label={L('Invoices', 'Factures')}>
              <thead>
                <tr>
                  <th scope="col">{L('Invoice', 'Facture')}</th>
                  <th scope="col">{L('Patient', 'Patient')}</th>
                  <th scope="col" className="text-right">{L('Subtotal', 'Sous-total')}</th>
                  <th scope="col" className="text-right">{L('Insurance', 'Assurance')}</th>
                  <th scope="col" className="text-right">{L('Total', 'Total')}</th>
                  <th scope="col" className="text-right">{L('Balance', 'Solde')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                  <th scope="col" className="text-right">{L('Actions', 'Actions')}</th>
                </tr>
              </thead>
              <tbody>
                {invoicePg.pageItems.map((inv) => (
                  <tr key={inv.id} className="h-12">
                    <td className="whitespace-nowrap">
                      <div className="font-medium text-slate-900">{inv.id}</div>
                      <div className="text-xs text-slate-500 tabular-nums">{inv.issuedAt.split('T')[0]}</div>
                    </td>
                    <td className="min-w-48">
                      <div className="font-medium text-slate-900">{inv.patientName}</div>
                      <div className="text-xs text-slate-500">{inv.lines.map((l) => l.description).join(', ')}</div>
                    </td>
                    <td className="text-right tabular-nums whitespace-nowrap text-slate-700">{xaf(inv.subtotal)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap text-slate-700">{inv.discount > 0 ? `-${xaf(inv.discount)}` : '0 XAF'}</td>
                    <td className="text-right tabular-nums whitespace-nowrap font-semibold text-slate-900">{xaf(inv.totalAmount)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap text-slate-900">{inv.balanceDue > 0 ? xaf(inv.balanceDue) : '0 XAF'}</td>
                    <td>{invoiceStatus(inv.status)}</td>
                    <td className="text-right whitespace-nowrap">
                      <div className="inline-flex items-center justify-end gap-2">
                        {inv.balanceDue > 0
                          ? <Button size="sm" onClick={() => handleInitiatePayment(inv)}>{L('Take payment', 'Encaisser')}</Button>
                          : <span className="text-sm text-emerald-700 inline-flex items-center gap-1"><Check className="w-4 h-4" aria-hidden="true" />{L('Settled', 'Réglée')}</span>}
                        <Button size="sm" tone="plain" onClick={() => setReceiptInvoice(inv)}>{L('Receipt', 'Reçu')}</Button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...invoicePg.bar} language={language} />
        </Panel>
      )}

      {activeTab === 'payments' && (
        <>
          <Panel>
            <Toolbar>
              <SearchInput value={paymentSearch} onChange={setPaymentSearch} label={L('Search payments', 'Rechercher un paiement')}
                placeholder={L('Search reference, invoice or channel', 'Rechercher une référence, une facture ou un canal')} />
            </Toolbar>
            {filteredPayments.length === 0 ? (
              <EmptyState
                title={payments.length === 0 ? L('No payments recorded yet.', 'Aucun paiement enregistré.') : L('No payments match.', 'Aucun paiement ne correspond.')}
                action={payments.length === 0 ? undefined : <Button size="sm" tone="plain" onClick={() => setPaymentSearch('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
              />
            ) : (
              <Table label={L('Payments', 'Paiements')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Date', 'Date')}</th>
                    <th scope="col">{L('Channel', 'Canal')}</th>
                    <th scope="col">{L('Reference', 'Référence')}</th>
                    <th scope="col">{L('Invoice', 'Facture')}</th>
                    <th scope="col">{L('Recorded by', 'Enregistré par')}</th>
                    <th scope="col" className="text-right">{L('Amount', 'Montant')}</th>
                  </tr>
                </thead>
                <tbody>
                  {paymentPg.pageItems.map((p) => (
                    <tr key={p.id} className="h-12">
                      <td className="whitespace-nowrap tabular-nums text-slate-700">{p.timestamp.split('T')[0]}</td>
                      <td className="font-medium text-slate-900">{p.provider || L('Cash', 'Espèces')}</td>
                      <td className="text-slate-700 tabular-nums">{p.reference}</td>
                      <td className="text-slate-700">{p.invoiceId}</td>
                      <td className="text-slate-700">{p.recordedBy}</td>
                      <td className="text-right tabular-nums whitespace-nowrap font-semibold text-slate-900">{xaf(p.amount)}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...paymentPg.bar} language={language} />
          </Panel>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
            <Panel className="lg:col-span-2" title={L('Revenue collected (XAF)', 'Recettes encaissées (XAF)')}>
              <p className="text-sm text-slate-600 mb-3">{L('Patient care payments compared with platform subscriptions.', 'Paiements des soins comparés aux abonnements plateforme.')}</p>
              <div className="h-64 w-full" data-testid="revenue-volume-chart">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={dailyVolumeData} margin={{ top: 10, right: 10, left: 0, bottom: 0 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="date" tick={CHART_TICK} />
                    <YAxis tick={CHART_TICK} tickFormatter={(val) => `${(val / 1000).toFixed(0)}k`} />
                    <Tooltip formatter={(value: any) => [xaf(Number(value)), '']} contentStyle={CHART_TOOLTIP} />
                    <Legend wrapperStyle={{ fontSize: '12px', paddingTop: '8px' }} />
                    <Bar dataKey="hospitalCare" name={L('Patient care', 'Soins des patients')} fill="#0f766e" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="platformSaas" name={L('Platform subscriptions', 'Abonnements plateforme')} fill="#94a3b8" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Panel>

            <Panel title={L('Collected by channel', 'Encaissements par canal')}>
              <div className="h-48 w-full" data-testid="payment-channel-chart">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie data={paymentMethodData} cx="50%" cy="50%" innerRadius={45} outerRadius={70} paddingAngle={3} dataKey="value" nameKey="name">
                      {paymentMethodData.map((entry, index) => (
                        <Cell key={entry.name} fill={CHANNEL_COLORS[index % CHANNEL_COLORS.length]} />
                      ))}
                    </Pie>
                    <Tooltip formatter={(value: any) => [xaf(Number(value)), '']} contentStyle={CHART_TOOLTIP} />
                  </PieChart>
                </ResponsiveContainer>
              </div>
              <ul className="divide-y divide-slate-200/70 border-t border-slate-200/70">
                {paymentMethodData.map((item, index) => (
                  <li key={item.name} className="py-2.5 flex items-center justify-between gap-3 text-sm">
                    <span className="inline-flex items-center gap-2 text-slate-700 min-w-0">
                      <span aria-hidden="true" className="w-2.5 h-2.5 rounded-sm shrink-0" style={{ backgroundColor: CHANNEL_COLORS[index % CHANNEL_COLORS.length] }} />
                      {item.name}
                    </span>
                    <span className="text-right tabular-nums font-semibold text-slate-900 whitespace-nowrap">{xaf(item.value)}</span>
                  </li>
                ))}
              </ul>
            </Panel>
          </div>
        </>
      )}

      {activeTab === 'cashier_shift' && (
        <Panel
          title={L('Cashier shifts', 'Sessions de caisse')}
          actions={
            <Button
              tone="plain"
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
            >
              <Plus className="w-4 h-4" aria-hidden="true" />{L('Open shift', 'Ouvrir une session')}
            </Button>
          }
        >
          <Toolbar>
            <SearchInput value={shiftSearch} onChange={setShiftSearch} label={L('Search cashier shifts', 'Rechercher une session de caisse')}
              placeholder={L('Search shift, desk, cashier or status', 'Rechercher une session, une caisse, un caissier ou un statut')} />
          </Toolbar>
          {filteredShifts.length === 0 ? (
            <EmptyState
              title={cashierShifts.length === 0 ? L('No cashier shift yet.', 'Aucune session de caisse.') : L('No shifts match.', 'Aucune session ne correspond.')}
              action={cashierShifts.length === 0 ? undefined : <Button size="sm" tone="plain" onClick={() => setShiftSearch('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
            />
          ) : (
            <Table label={L('Cashier shifts', 'Sessions de caisse')}>
              <thead>
                <tr>
                  <th scope="col">{L('Shift', 'Session')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                  <th scope="col" className="text-right">{L('Opening float', 'Fond de caisse')}</th>
                  <th scope="col" className="text-right">{L('Cash', 'Espèces')}</th>
                  <th scope="col" className="text-right">MTN MoMo</th>
                  <th scope="col" className="text-right">Orange Money</th>
                  <th scope="col" className="text-right">{L('Insurance', 'Assurance')}</th>
                  <th scope="col" className="text-right">{L('Expected cash', 'Espèces attendues')}</th>
                  <th scope="col" className="text-right">{L('Counted', 'Compté')}</th>
                  <th scope="col" className="text-right">{L('Variance', 'Écart')}</th>
                  <th scope="col">{L('Closing', 'Clôture')}</th>
                </tr>
              </thead>
              <tbody>
                {shiftPg.pageItems.map((sh) => (
                  <tr key={sh.id} className="h-14">
                    <td className="min-w-48">
                      <div className="font-medium text-slate-900">{sh.shiftCode}</div>
                      <div className="text-xs text-slate-500">{sh.deskName} · {sh.cashierName}</div>
                    </td>
                    <td>{shiftStatus(sh.status)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(sh.openingFloatXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(sh.cashCollectedXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(sh.mtnMomoCollectedXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(sh.orangeMoneyCollectedXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{xaf(sh.insurancePecVouchersXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap font-semibold text-slate-900">{xaf(sh.expectedClosingCashXaf)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{sh.status === 'open' ? '–' : xaf(sh.countedPhysicalCashXaf || 0)}</td>
                    <td className="text-right tabular-nums whitespace-nowrap">{sh.status === 'open' ? '–' : xaf(sh.varianceXaf || 0)}</td>
                    <td className="whitespace-nowrap">
                      {sh.status === 'open' ? (
                        <div className="flex items-center gap-2">
                          <input
                            type="number"
                            aria-label={L('Counted cash (XAF)', 'Espèces comptées (XAF)')}
                            value={countedCashInput}
                            onChange={(e) => setCountedCashInput(apiMode ? Number(e.target.value) : Number(e.target.value) || 0)}
                            className={`${ctl} w-32! text-right tabular-nums`}
                          />
                          <Button
                            size="sm"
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
                          >
                            {L('Close shift', 'Clôturer')}
                          </Button>
                        </div>
                      ) : (
                        <span className="text-xs text-slate-600">{L('Signed by', 'Signé par')} {sh.supervisorSignOff}</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          <Pagination {...shiftPg.bar} language={language} />
        </Panel>
      )}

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
        <>
          <Panel title={L('Subscription plans', 'Formules d’abonnement')}>
            <dl className="flex flex-wrap gap-x-8 gap-y-2 text-sm mb-4">
              <div>
                <dt className="text-xs text-slate-500">{L('Collected per month', 'Encaissé par mois')}</dt>
                <dd className="font-semibold text-slate-900 tabular-nums">{xaf(totalPlatformSaasRevenue)}</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-500">{L('Per year at this rate', 'Par an à ce rythme')}</dt>
                <dd className="font-semibold text-slate-900 tabular-nums">{xaf(totalPlatformSaasRevenue * 12)}</dd>
              </div>
            </dl>
            <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
              {SAAS_COMMERCIAL_TIERS.map((plan) => (
                <div key={plan.tier} className="rounded-xl border border-slate-200/70 p-4 flex flex-col gap-3 min-w-0">
                  <div className="text-sm font-semibold text-slate-900">{plan.tier}</div>
                  <div>
                    {planPrices.priceFor(plan.tier) != null ? (
                      <>
                        <span className="text-2xl font-semibold text-slate-900 tabular-nums">{planPrices.priceFor(plan.tier)!.toLocaleString()}</span>
                        <span className="text-xs text-slate-500"> {L('XAF per month', 'XAF par mois')}</span>
                      </>
                    ) : (
                      <span data-testid="plan-price-unset" className="text-xs font-medium text-amber-800">{pt('Not configured by the platform administrator')}</span>
                    )}
                  </div>
                  <p className="text-sm text-slate-700">{plan.targetFacility}</p>
                  <p className="text-xs text-slate-500">{plan.bedCapacity}</p>
                  <ul className="space-y-1 text-sm text-slate-600 list-disc pl-5 border-t border-slate-200/70 pt-3">
                    {plan.includedModules.map((feat, i) => <li key={i}>{feat}</li>)}
                  </ul>
                  <Button tone="plain" className="mt-auto" onClick={() => handleInitiatePayment(undefined, plan.tier)}>
                    {L('Renew', 'Renouveler')}{planPrices.priceFor(plan.tier) != null ? ` (${formatXaf(planPrices.priceFor(plan.tier)!)})` : ''}
                  </Button>
                </div>
              ))}
            </div>
          </Panel>

          <Panel
            title={L('Subscription payments', 'Paiements d’abonnement')}
            actions={<Button tone="plain" onClick={() => handleInitiatePayment()}>{L('Renew subscription', 'Renouveler l’abonnement')}</Button>}
          >
            <Toolbar>
              <SearchInput value={subscriptionSearch} onChange={setSubscriptionSearch} label={L('Search subscriptions', 'Rechercher un abonnement')}
                placeholder={L('Search hospital, plan, status or reference', 'Rechercher un hôpital, une formule, un statut ou une référence')} />
            </Toolbar>
            {filteredSubscriptions.length === 0 ? (
              <EmptyState
                title={subscriptions.length === 0 ? L('No subscription payments yet.', 'Aucun paiement d’abonnement.') : L('No subscriptions match.', 'Aucun abonnement ne correspond.')}
                action={subscriptions.length === 0 ? undefined : <Button size="sm" tone="plain" onClick={() => setSubscriptionSearch('')}>{L('Clear search', 'Effacer la recherche')}</Button>}
              />
            ) : (
              <Table label={L('Subscription payments', 'Paiements d’abonnement')}>
                <thead>
                  <tr>
                    <th scope="col">{L('Hospital', 'Hôpital')}</th>
                    <th scope="col">{L('Plan', 'Formule')}</th>
                    <th scope="col">{L('Channel', 'Canal')}</th>
                    <th scope="col">{L('Reference', 'Référence')}</th>
                    <th scope="col">{L('Status', 'Statut')}</th>
                    <th scope="col" className="text-right">{L('Amount', 'Montant')}</th>
                  </tr>
                </thead>
                <tbody>
                  {subscriptionPg.pageItems.map((sub) => (
                    <tr key={sub.id} className="h-12">
                      <td>
                        <div className="font-medium text-slate-900">{sub.hospitalName}</div>
                        <div className="text-xs text-slate-500">{sub.id}</div>
                      </td>
                      <td className="text-slate-700">{sub.planName}</td>
                      <td className="text-slate-700">{sub.provider}</td>
                      <td className="text-slate-700 tabular-nums">{sub.reference}</td>
                      <td><Badge tone={sub.status === 'successful' ? 'ok' : 'warn'}>{sub.status}</Badge></td>
                      <td className="text-right tabular-nums whitespace-nowrap font-semibold text-slate-900">{xaf(sub.amount)}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
            <Pagination {...subscriptionPg.bar} language={language} />
          </Panel>
        </>
      )}

      {/* Server-backed registers: each renders nothing (and sends nothing) unless its own tenant flag is ON */}
      {activeTab === 'ledger' && <GeneralLedgerPanel language={language} />}
      {activeTab === 'finance_reports' && <FinanceReportsPanel language={language} />}
      {activeTab === 'payroll' && <PayrollRunPanel language={language} />}
      {activeTab === 'claims' && <ClaimsRegisterPanel language={language} />}
      {activeTab === 'credit_notes' && <CreditNotesPanel language={language} />}

      {showPaymentModal && (
        <Dialog
          title={modalScope === 'hospital_collection' ? L('Take payment', 'Encaisser un paiement') : L('Renew subscription', 'Renouveler l’abonnement')}
          subtitle={modalScope === 'hospital_collection' ? `${selectedInvoice?.id || ''} · ${selectedInvoice?.patientName || ''}` : undefined}
          onClose={() => setShowPaymentModal(false)}
          closeLabel={closeLabel}
        >
          <form onSubmit={handleExecuteMoMoPayment} className="space-y-4">
            {modalScope === 'hospital_collection' && (
              <Segmented
                label={L('Payment method', 'Mode de paiement')}
                value={payMethod}
                onChange={setPayMethod}
                options={[
                  { value: 'mobile_money', label: L('Mobile money', 'Mobile money') },
                  { value: 'cash', label: L('Cash', 'Espèces') },
                  { value: 'insurance', label: L('Insurance voucher', 'Bon d’assurance') },
                ]}
              />
            )}

            {payMethod === 'mobile_money' && (
              <Segmented
                label={L('Mobile money operator', 'Opérateur mobile money')}
                value={payProvider}
                onChange={setPayProvider}
                options={[
                  { value: 'MTN MoMo', label: 'MTN MoMo' },
                  { value: 'Orange Money', label: 'Orange Money' },
                ]}
              />
            )}

            {modalScope === 'platform_subscription' && (
              <>
                <FormField label={L('Hospital name', 'Nom de l’hôpital')}>
                  {(f) => <input {...f} type="text" value={payHospitalName} onChange={(e) => setPayHospitalName(e.target.value)} required className={ctl} />}
                </FormField>
                <FormField label={L('Plan', 'Formule')}>
                  {(f) => (
                    <select
                      {...f}
                      value={payPlanName}
                      onChange={(e) => {
                        const tier = e.target.value as any;
                        setPayPlanName(tier);
                        setPayAmount(planPrices.priceFor(tier) ?? 0);
                      }}
                      className={ctl}
                    >
                      <option value="Mobile Van Tier">Mobile Van Tier</option>
                      <option value="District Hospital Tier">District Hospital Tier</option>
                      <option value="Regional Referral Tier">Regional Referral Tier</option>
                    </select>
                  )}
                </FormField>
              </>
            )}

            {payMethod === 'mobile_money' && (
              <FormField label={L('Payer’s phone number', 'Numéro de téléphone du payeur')} hint={L('The payer confirms the payment on this phone.', 'Le payeur confirme le paiement sur ce téléphone.')}>
                {(f) => <input {...f} type="tel" value={payPhone} onChange={(e) => setPayPhone(e.target.value)} placeholder="+237 6XX XX XX XX" required className={`${ctl} tabular-nums`} />}
              </FormField>
            )}

            {apiMode && modalScope === 'hospital_collection' && payMethod !== 'cash' && (
              <FormField label={L('Payment reference', 'Référence du paiement')}>
                {(f) => <input {...f} type="text" value={payReference} onChange={(e) => setPayReference(e.target.value)} className={ctl} />}
              </FormField>
            )}

            <FormField label={L('Amount (XAF)', 'Montant (XAF)')}>
              {(f) => (
                <input
                  {...f}
                  type="number"
                  value={payAmount}
                  onChange={(e) => setPayAmount(Number(e.target.value))}
                  min={apiMode ? 1 : 100}
                  step={apiMode ? 1 : undefined}
                  required
                  className={`${ctl} text-right text-base font-semibold tabular-nums`}
                />
              )}
            </FormField>

            {writeError && (
              <div role="alert" className={`${NOTE} bg-red-50 border-red-200 text-red-900`}>{writeError}</div>
            )}
            {momoSuccessMsg && (
              <div className={`${NOTE} bg-emerald-50 border-emerald-200 text-emerald-900 flex items-center gap-2`}>
                <Check className="w-4 h-4 shrink-0" aria-hidden="true" />
                <span>{momoSuccessMsg}</span>
              </div>
            )}

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setShowPaymentModal(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit" busy={isProcessingMoMo}>
                {payMethod === 'mobile_money'
                  ? `${L('Charge', 'Débiter')} ${xaf(payAmount)}`
                  : `${L('Record', 'Enregistrer')} ${xaf(payAmount)}`}
              </Button>
            </div>
          </form>
        </Dialog>
      )}

      {showNewInvoiceModal && (
        <Dialog title={L('New invoice', 'Nouvelle facture')} onClose={() => setShowNewInvoiceModal(false)} closeLabel={closeLabel} size="lg">
          <form onSubmit={handleCreateNewInvoice} className="space-y-4">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label={L('Patient', 'Patient')}>
                {(f) => (
                  <select {...f} value={newInvPatientId} onChange={(e) => setNewInvPatientId(e.target.value)} className={ctl}>
                    {patients.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.fullName} ({p.clinicNumber})
                      </option>
                    ))}
                  </select>
                )}
              </FormField>
              <div className="flex flex-col gap-1 min-w-0 text-sm">
                <span className="font-medium text-slate-800">{L('Insurance', 'Assurance')}</span>
                {selectedPatientPolicy ? (
                  <>
                    <span className="text-slate-900">{selectedPatientPolicy.provider} · {selectedPatientPolicy.coverageLevel}</span>
                    <label className="inline-flex items-center gap-2 text-slate-700 cursor-pointer">
                      <input type="checkbox" checked={applyInsuranceDiscount} onChange={(e) => setApplyInsuranceDiscount(e.target.checked)} className="rounded border-slate-300" />
                      <span>{L('Apply insurance cover', 'Appliquer la couverture')}</span>
                    </label>
                  </>
                ) : (
                  <span className="text-slate-600 min-h-10 inline-flex items-center">{L('No active policy: the patient pays in full.', 'Aucune police active : le patient paie la totalité.')}</span>
                )}
              </div>
            </div>

            {/* Clinic price list: add lines from the tariffs the clinic configured */}
            <div className="space-y-2">
              <div className="flex flex-wrap items-end gap-2">
                <div className="flex-1 min-w-56">
                  <FormField label={pt('Add from your price list')}>
                    {(f) => (
                      <select {...f} value={pickTariffId} onChange={(e) => setPickTariffId(e.target.value)} className={ctl}>
                        <option value="">--</option>
                        {PRICE_CATEGORIES.map((c) => entriesIn(priceBook.book, c).length > 0 && (
                          <optgroup key={c} label={c}>
                            {entriesIn(priceBook.book, c).map((e) => <option key={e.id} value={e.id}>{e.name} ({formatXaf(e.priceXaf)})</option>)}
                          </optgroup>
                        ))}
                      </select>
                    )}
                  </FormField>
                </div>
                <Button tone="plain" disabled={!pickTariffId} onClick={handleAddTariffLine}>{pt('Add line')}</Button>
                <Button tone="plain" onClick={handleAddBlankLine}>{pt('Add a blank line')}</Button>
              </div>
              {priceBook.book.entries.length === 0 && <UnpricedNotice item={pt('Prices and setup')} language={language} />}
              {unpricedDraft && <p role="alert" className="text-sm text-amber-800">{pt('Some lines have no price. Set the price before issuing the invoice.')}</p>}
            </div>

            <Table label={L('Invoice lines', 'Lignes de la facture')}>
              <thead>
                <tr>
                  <th scope="col">{L('Description', 'Description')}</th>
                  <th scope="col">{L('Category', 'Catégorie')}</th>
                  <th scope="col" className="text-right">{L('Qty', 'Qté')}</th>
                  <th scope="col" className="text-right">{L('Unit price (XAF)', 'Prix unitaire (XAF)')}</th>
                  <th scope="col"><span className="sr-only">{L('Remove', 'Retirer')}</span></th>
                </tr>
              </thead>
              <tbody>
                {draftLines.length === 0 && (
                  <tr><td colSpan={5} className="text-slate-500">{L('No lines yet.', 'Aucune ligne.')}</td></tr>
                )}
                {draftLines.map((line) => (
                  <tr key={line.id}>
                    <td>
                      <input
                        type="text"
                        aria-label={L('Description', 'Description')}
                        value={line.description}
                        onChange={(e) => handleUpdateDraftLine(line.id, 'description', e.target.value)}
                        required
                        className={`${ctl} min-w-40`}
                      />
                    </td>
                    <td>
                      <select
                        aria-label={L('Category', 'Catégorie')}
                        value={line.category}
                        onChange={(e) => handleUpdateDraftLine(line.id, 'category', e.target.value)}
                        className={`${ctl} min-w-32`}
                      >
                        <option value="consultation">{L('Consultation', 'Consultation')}</option>
                        <option value="lab">{L('Laboratory', 'Laboratoire')}</option>
                        <option value="pharmacy">{L('Pharmacy', 'Pharmacie')}</option>
                        <option value="bed">{L('Ward bed', 'Lit')}</option>
                        <option value="procedure">{L('Procedure', 'Acte')}</option>
                      </select>
                    </td>
                    <td>
                      <input
                        type="number"
                        aria-label={L('Quantity', 'Quantité')}
                        min={1}
                        value={line.quantity}
                        onChange={(e) => handleUpdateDraftLine(line.id, 'quantity', Number(e.target.value))}
                        required
                        className={`${ctl} w-20! text-right tabular-nums`}
                      />
                    </td>
                    <td>
                      <input
                        type="number"
                        aria-label={L('Unit price (XAF)', 'Prix unitaire (XAF)')}
                        min={0}
                        step={1}
                        value={line.unitPrice ?? ''}
                        placeholder={pt('UNPRICED')}
                        onChange={(e) => handleUpdateDraftLine(line.id, 'unitPrice', e.target.value === '' ? null : Number(e.target.value))}
                        required
                        className={`${ctl} w-32! text-right tabular-nums`}
                      />
                    </td>
                    <td className="text-right">
                      <button
                        type="button"
                        aria-label={L('Remove line', 'Retirer la ligne')}
                        onClick={() => handleRemoveDraftLine(line.id)}
                        className="w-10 h-10 inline-flex items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100 hover:text-red-700 cursor-pointer"
                      >
                        <Trash2 className="w-4 h-4" aria-hidden="true" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>

            <dl className="text-sm space-y-2">
              <div className="flex justify-between gap-3 text-slate-600">
                <dt>{L('Subtotal', 'Sous-total')}</dt>
                <dd className="tabular-nums text-slate-900">{xaf(draftInvoiceTotals.subtotal)}</dd>
              </div>
              <div className="flex justify-between gap-3 text-slate-600">
                <dt>{L('Insurance cover', 'Couverture assurance')} ({draftInvoiceTotals.coveragePct}%)</dt>
                <dd className="tabular-nums text-slate-900">-{xaf(draftInvoiceTotals.discount)}</dd>
              </div>
              <div className="flex justify-between gap-3 border-t border-slate-200 pt-2 text-base font-semibold text-slate-900">
                <dt>{L('Patient pays', 'À payer par le patient')}</dt>
                <dd className="tabular-nums">{xaf(draftInvoiceTotals.totalAmount)}</dd>
              </div>
            </dl>

            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setShowNewInvoiceModal(false)}>{L('Cancel', 'Annuler')}</Button>
              <Button type="submit" disabled={draftLines.length === 0 || unpricedDraft}>
                {L('Issue invoice', 'Émettre la facture')} ({xaf(draftInvoiceTotals.totalAmount)})
              </Button>
            </div>
          </form>
        </Dialog>
      )}

      {receiptInvoice && (
        <Dialog
          title={L('Invoice and receipt', 'Facture et reçu')}
          subtitle={`${receiptInvoice.id} · ${receiptInvoice.issuedAt.split('T')[0]}`}
          onClose={() => setReceiptInvoice(null)}
          closeLabel={L('Close receipt', 'Fermer le reçu')}
          size="md"
        >
          <div className="space-y-4">
            <div className="border-b border-slate-200 pb-3">
              <div className="text-xs font-medium text-slate-600">{L('Republic of Cameroon · Ministry of Public Health (MINSANTE)', 'République du Cameroun · Ministère de la Santé Publique (MINSANTE)')}</div>
              <div className="text-sm font-semibold text-slate-900 mt-0.5">{L('Official hospital invoice and receipt', 'Facture et reçu officiels de l’hôpital')}</div>
              <div className="text-xs text-slate-500 tabular-nums">{L('Document no.', 'Document n°')} {receiptInvoice.id} · {L('Issued', 'Émis le')} {receiptInvoice.issuedAt.split('T')[0]}</div>
            </div>
            <div className="flex flex-wrap items-start justify-between gap-3 text-sm">
              <div>
                <div className="text-xs text-slate-500">{L('Patient', 'Patient')}</div>
                <div className="font-semibold text-slate-900">{receiptInvoice.patientName}</div>
                <div className="text-xs text-slate-500">{receiptInvoice.patientId}</div>
              </div>
              <div className="text-right">
                <div>{invoiceStatus(receiptInvoice.status)}</div>
                <div className="text-xs text-slate-500 mt-1">{L('Balance', 'Solde')}: <span className="tabular-nums text-slate-900">{xaf(receiptInvoice.balanceDue)}</span></div>
              </div>
            </div>

            <Table label={L('Invoice lines', 'Lignes de la facture')}>
              <thead>
                <tr>
                  <th scope="col">{L('Description', 'Description')}</th>
                  <th scope="col" className="text-right">{L('Qty', 'Qté')}</th>
                  <th scope="col" className="text-right">{L('Unit price', 'Prix unitaire')}</th>
                  <th scope="col" className="text-right">{L('Total (XAF)', 'Total (XAF)')}</th>
                </tr>
              </thead>
              <tbody>
                {receiptInvoice.lines.map((line) => (
                  <tr key={line.id}>
                    <td className="text-slate-900">{line.description}</td>
                    <td className="text-right tabular-nums text-slate-700">{line.quantity}</td>
                    <td className="text-right tabular-nums text-slate-700">{line.unitPrice.toLocaleString()}</td>
                    <td className="text-right tabular-nums font-semibold text-slate-900">{line.total.toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </Table>

            <dl className="text-sm space-y-2">
              <div className="flex justify-between gap-3 text-slate-600">
                <dt>{L('Subtotal', 'Sous-total')}</dt>
                <dd className="tabular-nums text-slate-900">{xaf(receiptInvoice.subtotal)}</dd>
              </div>
              <div className="flex justify-between gap-3 text-slate-600">
                <dt>{L('Insurance cover', 'Couverture assurance')}</dt>
                <dd className="tabular-nums text-slate-900">-{xaf(receiptInvoice.discount)}</dd>
              </div>
              <div className="flex justify-between gap-3 border-t border-slate-200 pt-2 text-base font-semibold text-slate-900">
                <dt>{L('Total', 'Total')}</dt>
                <dd className="tabular-nums">{xaf(receiptInvoice.totalAmount)}</dd>
              </div>
            </dl>

            <div className="border-t border-slate-200 pt-3">
              <div className="text-sm font-medium text-slate-800 mb-1">{L('Payments', 'Paiements')}</div>
              {receiptPayments.length > 0 ? (
                <ul className="divide-y divide-slate-200/70 text-sm">
                  {receiptPayments.map((p) => (
                    <li key={p.id} className="py-2 flex items-center justify-between gap-3">
                      <span className="min-w-0">
                        <span className="text-slate-900">{p.provider || p.method}</span>{' '}
                        <span className="text-xs text-slate-500">{p.reference}</span>
                      </span>
                      <span className="tabular-nums font-semibold text-slate-900 whitespace-nowrap">{xaf(p.amount)}</span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="text-sm text-slate-500">{L('No payments recorded yet.', 'Aucun paiement enregistré.')}</p>
              )}
            </div>

            <div className="no-print flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => window.print()}><Printer className="w-4 h-4" aria-hidden="true" />{L('Print', 'Imprimer')}</Button>
              {receiptInvoice.balanceDue > 0 && (
                <Button
                  onClick={() => {
                    const inv = receiptInvoice;
                    setReceiptInvoice(null);
                    handleInitiatePayment(inv);
                  }}
                >
                  {L('Take payment', 'Encaisser')} ({xaf(receiptInvoice.balanceDue)})
                </Button>
              )}
            </div>
          </div>
        </Dialog>
      )}
    </Page>
  );
};
