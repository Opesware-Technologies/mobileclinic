/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MobileEMR Hospital Revenue & Billing Hub
 * Developed by Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Wallet,
  Receipt,
  CreditCard,
  Plus,
  Search,
  Filter,
  CheckCircle2,
  Clock,
  AlertCircle,
  Smartphone,
  Building2,
  Printer,
  Download,
  MoreVertical,
  DollarSign,
  TrendingUp,
} from 'lucide-react';
import { 
  Language, 
  BillingInvoice, 
  PaymentTransaction, 
  PaymentMethod,
  Patient 
} from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';

interface HospitalRevenueHubProps {
  language: Language;
}

export const HospitalRevenueHub: React.FC<HospitalRevenueHubProps> = ({ language }) => {
  const invoices = offlineDb.getInvoices();
  const payments = offlineDb.getPayments();
  const patients = offlineDb.getPatients();

  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | 'unpaid' | 'paid' | 'partial'>('all');
  const [showNewInvoiceModal, setShowNewPatientInvoiceModal] = useState(false);
  const [selectedInvoice, setSelectedInvoice] = useState<BillingInvoice | null>(null);
  
  // Stats
  const totalRevenue = useMemo(() => 
    payments.reduce((sum, p) => sum + p.amount, 0), [payments]);
  
  const totalOutstanding = useMemo(() => 
    invoices.reduce((sum, i) => sum + i.balanceDue, 0), [invoices]);

  const filteredInvoices = useMemo(() => {
    return invoices.filter(inv => {
      const matchesSearch = inv.patientName.toLowerCase().includes(searchQuery.toLowerCase()) || 
                          inv.id.toLowerCase().includes(searchQuery.toLowerCase());
      const matchesStatus = statusFilter === 'all' || inv.status === statusFilter;
      return matchesSearch && matchesStatus;
    });
  }, [invoices, searchQuery, statusFilter]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Revenue Dashboard */}
      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Total Collected</span>
            <TrendingUp className="w-4 h-4 text-emerald-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-slate-900 dark:text-white">{totalRevenue.toLocaleString()}</span>
            <span className="text-xs font-bold text-slate-400 uppercase">XAF</span>
          </div>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Total Outstanding</span>
            <AlertCircle className="w-4 h-4 text-amber-500" />
          </div>
          <div className="flex items-baseline gap-1">
            <span className="text-2xl font-black text-slate-900 dark:text-white">{totalOutstanding.toLocaleString()}</span>
            <span className="text-xs font-bold text-slate-400 uppercase">XAF</span>
          </div>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">Pending Invoices</span>
            <Receipt className="w-4 h-4 text-blue-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">
            {invoices.filter(i => i.status !== 'paid').length}
          </span>
        </div>

        <div className="bg-white dark:bg-slate-900 p-5 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-sm">
          <div className="flex items-center justify-between mb-2">
            <span className="text-[10px] font-bold text-slate-400 uppercase tracking-widest">MoMo Volume</span>
            <Smartphone className="w-4 h-4 text-teal-500" />
          </div>
          <span className="text-2xl font-black text-slate-900 dark:text-white">
            {payments.filter(p => p.method === 'mobile_money').length} <small className="text-[10px] font-normal text-slate-400 uppercase">Txns</small>
          </span>
        </div>
      </div>

      {/* Main Billing Table */}
      <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
        <div className="px-6 py-5 border-b border-slate-100 dark:border-slate-800 flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div>
            <h2 className="text-lg font-black text-slate-900 dark:text-white uppercase tracking-tight">Hospital Billing & Invoicing</h2>
            <p className="text-xs text-slate-500">Manage patient accounts, insurance claims, and mobile money collections.</p>
          </div>

          <div className="flex items-center gap-2">
            <div className="relative">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input 
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search invoices..."
                className="pl-9 pr-4 py-2 rounded-xl border border-slate-200 dark:border-slate-700 bg-slate-50 dark:bg-slate-800 text-xs focus:ring-1 focus:ring-teal-500 focus:outline-none w-full md:w-64"
              />
            </div>
            <button className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-teal-600 hover:bg-teal-700 text-white text-xs font-bold transition">
              <Plus className="w-4 h-4" />
              <span>Create Invoice</span>
            </button>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead className="bg-slate-50 dark:bg-slate-800/50 border-b border-slate-100 dark:border-slate-800">
              <tr>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Invoice ID</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Patient</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Date</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Total</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Balance</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Status</th>
                <th className="px-6 py-3 text-[10px] font-bold text-slate-400 uppercase tracking-widest">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
              {filteredInvoices.map((inv) => (
                <tr key={inv.id} className="hover:bg-slate-50 dark:hover:bg-slate-800/40 transition-colors">
                  <td className="px-6 py-4 font-mono text-[10px] font-bold text-slate-500 uppercase">{inv.id}</td>
                  <td className="px-6 py-4">
                    <div className="text-xs font-black text-slate-900 dark:text-white uppercase tracking-tight">{inv.patientName}</div>
                    <div className="text-[10px] text-slate-500 uppercase">District Patient</div>
                  </td>
                  <td className="px-6 py-4 text-xs font-medium text-slate-500">{inv.issuedAt.split('T')[0]}</td>
                  <td className="px-6 py-4 text-xs font-bold text-slate-900 dark:text-white">{inv.totalAmount.toLocaleString()} <span className="text-[9px] text-slate-400">XAF</span></td>
                  <td className="px-6 py-4 text-xs font-bold text-rose-600 dark:text-rose-400">
                    {inv.balanceDue > 0 ? `${inv.balanceDue.toLocaleString()} XAF` : '--'}
                  </td>
                  <td className="px-6 py-4">
                    <span className={`px-2 py-0.5 rounded-full text-[9px] font-black uppercase tracking-wider ${
                      inv.status === 'paid' ? 'bg-emerald-50 dark:bg-emerald-950/40 text-emerald-600' :
                      inv.status === 'partial' ? 'bg-amber-50 dark:bg-amber-950/40 text-amber-600' :
                      'bg-slate-50 dark:bg-slate-800 text-slate-500'
                    }`}>
                      {inv.status}
                    </span>
                  </td>
                  <td className="px-6 py-4">
                    <div className="flex items-center gap-1.5">
                      <button className="p-1.5 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-500 hover:bg-slate-100 dark:hover:bg-slate-800 transition">
                        <Receipt className="w-3.5 h-3.5" />
                      </button>
                      <button className="p-1.5 rounded-lg bg-slate-900 text-white dark:bg-white dark:text-slate-900 text-[10px] font-bold uppercase tracking-tight px-3 transition">
                        Receive Payment
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Recent Payments & Claims Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Payment History */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
          <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
            <h3 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
              <Wallet className="w-4 h-4 text-teal-600" />
              Recent Payment Transactions
            </h3>
          </div>
          <div className="divide-y divide-slate-100 dark:divide-slate-800">
            {payments.slice(0, 5).map(p => (
              <div key={p.id} className="p-4 flex items-center justify-between">
                <div className="flex items-center gap-3">
                  <div className={`w-8 h-8 rounded-xl flex items-center justify-center ${
                    p.method === 'mobile_money' ? 'bg-teal-50 dark:bg-teal-950 text-teal-600' : 'bg-slate-50 dark:bg-slate-800 text-slate-500'
                  }`}>
                    {p.method === 'mobile_money' ? <Smartphone className="w-4 h-4" /> : <DollarSign className="w-4 h-4" />}
                  </div>
                  <div>
                    <div className="text-xs font-bold text-slate-900 dark:text-white uppercase tracking-tight">{p.provider || 'Cash Payment'}</div>
                    <div className="text-[10px] text-slate-400 font-mono uppercase">{p.reference}</div>
                  </div>
                </div>
                <div className="text-right">
                  <div className="text-xs font-black text-emerald-600">+{p.amount.toLocaleString()} XAF</div>
                  <div className="text-[10px] text-slate-400 font-medium">{p.timestamp.split('T')[0]}</div>
                </div>
              </div>
            ))}
          </div>
        </div>

        {/* Insurance & Mutuelle Claims */}
        <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 overflow-hidden shadow-sm">
          <div className="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center justify-between">
            <h3 className="text-sm font-bold text-slate-900 dark:text-white uppercase tracking-tight flex items-center gap-2">
              <Building2 className="w-4 h-4 text-blue-600" />
              Active Insurance Policies & Mutuelles
            </h3>
          </div>
          <div className="p-8 text-center space-y-3">
            <div className="w-12 h-12 rounded-full bg-slate-50 dark:bg-slate-800 flex items-center justify-center mx-auto text-slate-400">
              <CreditCard className="w-6 h-6" />
            </div>
            <p className="text-xs font-bold text-slate-500 uppercase tracking-widest">Connect Insurance Gateway</p>
            <p className="text-[11px] text-slate-400 max-w-xs mx-auto">Seamlessly verify CNPS or Private Insurance eligibility and automate co-pay calculations.</p>
          </div>
        </div>
      </div>
    </div>
  );
};
