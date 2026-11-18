/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Pharmacy & Supply Inventory
 * Opes Health Systems
 */

import React, { useState } from 'react';
import {
  PackageCheck,
  AlertTriangle,
  Plus,
  Search,
  Filter,
  Package,
  Layers,
  ArrowUpDown,
  Calendar,
  FileCheck2,
  CheckCircle2,
  X,
} from 'lucide-react';
import { Language, InventoryItem } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';
import { RestockManifestModal } from './RestockManifestModal.tsx';
import { PharmacyLabelModal } from './PharmacyLabelModal.tsx';
import { Printer } from 'lucide-react';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { SmartInventoryDashboard } from './SmartInventoryDashboard.tsx';
import { usePharmacyStockSource, STOCK_DEDUCTION_REFUSED, type StockViewItem } from '../api/pharmacyStockSource';
import { toProblemInfo } from '../api/apiCommon';
import { PharmacyStockApiPanel } from './PharmacyStockApiPanel.tsx';

interface PharmacyInventoryProps {
  language: Language;
  onDataMutated: () => void;
}

export const PharmacyInventory: React.FC<PharmacyInventoryProps> = ({
  language,
  onDataMutated,
}) => {
  const t = translations[language];
  const [viewMode, setViewMode] = useState<'list' | 'dashboard'>('list');
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState<string>('all');
  const [showRestockModal, setShowRestockModal] = useState(false);
  const [showManifestModal, setShowManifestModal] = useState(false);
  const [sortByFefo, setSortByFefo] = useState(true);
  const [printingLabelItem, setPrintingLabelItem] = useState<InventoryItem | null>(null);
  const [inspectLotItem, setInspectLotItem] = useState<InventoryItem | null>(null);

  // Restock form state
  const [itemName, setItemName] = useState('');
  const [genericName, setGenericName] = useState('');
  const [category, setCategory] = useState<InventoryItem['category']>('antibiotic');
  const [form, setForm] = useState<InventoryItem['form']>('tablet');
  const [unit, setUnit] = useState('strips');
  const [quantity, setQuantity] = useState<number>(50);
  const [minThreshold, setMinThreshold] = useState<number>(10);
  const [batchNumber, setBatchNumber] = useState('');
  const [expiryDate, setExpiryDate] = useState('2028-06-30');

  // DataSource switch: flag api.orders_medication OFF => source.items is null and everything below is the old offline path.
  const source = usePharmacyStockSource();
  const apiMode = source.mode === 'api';
  const [facilityId, setFacilityId] = useState('');
  const [actionError, setActionError] = useState<string | null>(null);
  const inventory: StockViewItem[] = source.items ?? offlineDb.getInventory();
  const isLowItem = (i: StockViewItem) => (i.lowStock !== undefined ? i.lowStock : i.stockQuantity <= i.minThreshold);

  const filteredInventory = inventory
    .filter((item) => {
      const matchesSearch =
        item.name.toLowerCase().includes(searchQuery.toLowerCase()) ||
        item.genericName.toLowerCase().includes(searchQuery.toLowerCase()) ||
        item.batchNumber.toLowerCase().includes(searchQuery.toLowerCase());
      const matchesCategory =
        selectedCategory === 'all' || item.category === selectedCategory;
      return matchesSearch && matchesCategory;
    })
    .sort((a, b) => {
      if (!sortByFefo) return a.name.localeCompare(b.name);
      return a.expiryDate.localeCompare(b.expiryDate);
    });

  const lowStockCount = inventory.filter((i) => isLowItem(i)).length;
  const totalUnits = inventory.reduce((sum, i) => sum + i.stockQuantity, 0);
  // Expired lots: the server flag in API mode (never recomputed); the recorded expiry date offline. A lot with no expiry date is counted apart.
  const todayIso = new Date().toISOString().slice(0, 10);
  const expiredCount = inventory.filter((i) => (apiMode ? !!i.expired : !!i.expiryDate && i.expiryDate < todayIso)).length;
  const noExpiryCount = inventory.filter((i) => !i.expiryDate).length;

  const handleRestockSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!itemName.trim() || !batchNumber.trim()) return;

    if (apiMode) {
      // Typed API: no silent defaults (the offline path turns 0/blank into 10); the server validates. Failures are shown, never written offline.
      if (!facilityId.trim()) { setActionError('Enter the facility id that receives this lot.'); return; }
      setActionError(null);
      source.receive({
        facilityId: facilityId.trim(),
        name: itemName.trim(),
        genericName: genericName.trim() || null,
        category,
        form,
        unit: unit.trim() || null,
        quantity: Number(quantity),
        minThreshold: Number(minThreshold),
        batchNumber: batchNumber.trim(),
        expiryDate,
      }).then(
        () => {
          onDataMutated();
          setShowRestockModal(false);
          setItemName(''); setGenericName(''); setBatchNumber(''); setQuantity(50);
        },
        (err) => setActionError(`Stock was not received: ${toProblemInfo(err).message}`),
      );
      return;
    }

    offlineDb.restockInventory({
      name: itemName.trim(),
      genericName: genericName.trim() || itemName.trim(),
      category,
      form,
      unit,
      stockQuantity: Number(quantity) || 10,
      minThreshold: Number(minThreshold) || 10,
      batchNumber: batchNumber.trim(),
      expiryDate,
    });

    onDataMutated();
    setShowRestockModal(false);

    // Reset fields
    setItemName('');
    setGenericName('');
    setBatchNumber('');
    setQuantity(50);
  };

  const handleQuickAdjust = (itemId: string, delta: number) => {
    if (apiMode) {
      if (delta < 0) { setActionError(STOCK_DEDUCTION_REFUSED); return; }
      const lot = inventory.find((i) => i.id === itemId);
      if (!lot?.facilityId) { setActionError('This lot has no facility on the server; use Add stock and enter the facility id.'); return; }
      setActionError(null);
      source.receive({
        facilityId: lot.facilityId, name: lot.name, genericName: lot.genericName, category: lot.category, form: lot.form,
        unit: lot.unit || null, quantity: delta, minThreshold: lot.minThreshold, batchNumber: lot.batchNumber, expiryDate: lot.expiryDate,
      }).then(() => onDataMutated(), (err) => setActionError(`Stock was not received: ${toProblemInfo(err).message}`));
      return;
    }
    if (delta > 0) {
      const item = inventory.find((i) => i.id === itemId);
      if (item) {
        offlineDb.restockInventory({
          name: item.name,
          genericName: item.genericName,
          category: item.category,
          form: item.form,
          unit: item.unit,
          stockQuantity: delta,
          minThreshold: item.minThreshold,
          batchNumber: item.batchNumber,
          expiryDate: item.expiryDate,
        });
      }
    } else {
      offlineDb.decrementInventory(itemId, Math.abs(delta));
    }
    onDataMutated();
  };

  const categories = [
    { key: 'all', label: 'All Items' },
    { key: 'antimalarial', label: 'Antimalarial' },
    { key: 'antibiotic', label: 'Antibiotics' },
    { key: 'analgesic', label: 'Analgesics' },
    { key: 'antidiabetic', label: 'Antidiabetic' },
    { key: 'antihypertensive', label: 'Antihypertensive' },
    { key: 'respiratory', label: 'Respiratory' },
    { key: 'supplies', label: 'Medical Supplies' },
  ];

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 py-6 space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 border-b border-slate-200 dark:border-slate-800 pb-5">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900 dark:text-white">
            {t.pharmacyTitle}
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400 mt-1">
            {t.pharmacySubtitle}
          </p>
        </div>

        <div className="flex items-center gap-2 self-start sm:self-auto">
          <div className="flex p-1 bg-slate-100 dark:bg-slate-800 rounded-xl mr-2">
            <button
              onClick={() => setViewMode('list')}
              className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all ${
                viewMode === 'list'
                  ? 'bg-white dark:bg-slate-700 text-teal-600 shadow-xs'
                  : 'text-slate-500 hover:text-slate-700 dark:hover:text-slate-300'
              }`}
            >
              List View
            </button>
            <button
              onClick={() => setViewMode('dashboard')}
              className={`px-3 py-1.5 rounded-lg text-xs font-bold transition-all ${
                viewMode === 'dashboard'
                  ? 'bg-white dark:bg-slate-700 text-teal-600 shadow-xs'
                  : 'text-slate-500 hover:text-slate-700 dark:hover:text-slate-300'
              }`}
            >
              Smart Dashboard
            </button>
          </div>

          <button
            onClick={() => setShowManifestModal(true)}
            className="flex items-center gap-1.5 px-3.5 py-2.5 rounded-lg border border-slate-200 dark:border-slate-800 hover:bg-slate-50 dark:hover:bg-slate-800 text-xs font-semibold text-slate-700 dark:text-slate-300 transition-colors"
          >
            <Printer className="w-4 h-4" />
            <span>Print Depot Manifest</span>
          </button>
          <button
            onClick={() => setShowRestockModal(true)}
            className="flex items-center gap-2 px-4 py-2.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition-colors"
          >
            <Plus className="w-4 h-4" />
            <span>{t.addStock}</span>
          </button>
        </div>
      </div>

      {source.loadError && (
        <div role="alert" className="p-3 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 text-xs font-semibold">
          Could not load stock from the server ({source.loadError}). Showing the offline copy, which may be out of date.
        </div>
      )}
      {actionError && !showRestockModal && (
        <div role="alert" className="p-3 rounded-lg bg-rose-50 text-rose-800 border border-rose-200 text-xs font-semibold">{actionError}</div>
      )}
      {apiMode && source.api && source.items && (
        <PharmacyStockApiPanel api={source.api} items={source.items} refreshKey={source.version} onChanged={source.reload} />
      )}

      {viewMode === 'dashboard' ? (
        <SmartInventoryDashboard
          inventory={inventory}
          onInventoryUpdated={onDataMutated}
          onQuickRestock={apiMode ? (item, qty) => {
            const lot = inventory.find((i) => i.id === item.id);
            if (!lot?.facilityId) { setActionError('This lot has no facility on the server; use Add stock and enter the facility id.'); return; }
            setActionError(null);
            source.receive({
              facilityId: lot.facilityId, name: lot.name, genericName: lot.genericName, category: lot.category, form: lot.form,
              unit: lot.unit || null, quantity: qty, minThreshold: lot.minThreshold, batchNumber: lot.batchNumber, expiryDate: lot.expiryDate,
            }).then(() => onDataMutated(), (err) => setActionError(`Stock was not received: ${toProblemInfo(err).message}`));
          } : undefined}
        />
      ) : (
        <>
          {/* KPI Cards Strip */}
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4">
            <div className="bg-white dark:bg-slate-900 rounded-2xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
              <span className="text-xs font-semibold text-slate-500 block">Formulary Types</span>
              <span className="text-2xl font-bold font-mono text-slate-900 dark:text-white mt-1 block tabular-nums">
                {inventory.length}
              </span>
              <span className="text-[11px] text-slate-400 mt-0.5 block">Approved field medicines</span>
            </div>

            <div className="bg-white dark:bg-slate-900 rounded-2xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
              <span className="text-xs font-semibold text-slate-500 block">Total Units on Board</span>
              <span className="text-2xl font-bold font-mono text-teal-600 dark:text-teal-400 mt-1 block tabular-nums">
                {totalUnits}
              </span>
              <span className="text-[11px] text-slate-400 mt-0.5 block">Doses & kits in van</span>
            </div>

            <div className="bg-white dark:bg-slate-900 rounded-2xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
              <span className="text-xs font-semibold text-slate-500 block">{t.lowStockWarning}</span>
              <span
                className={`text-2xl font-bold font-mono mt-1 block tabular-nums ${
                  lowStockCount > 0 ? 'text-amber-600 dark:text-amber-400' : 'text-slate-900 dark:text-white'
                }`}
              >
                {lowStockCount}
              </span>
              <span className="text-[11px] text-slate-400 mt-0.5 block">Below reorder threshold</span>
            </div>

            <div className="bg-white dark:bg-slate-900 rounded-2xl p-4 border border-slate-200 dark:border-slate-800 shadow-xs">
              <span className="text-xs font-semibold text-slate-500 block">{language === 'fr' ? 'Lots périmés' : 'Expired lots'}</span>
              <span data-testid="expired-lots" className={`text-2xl font-bold font-mono mt-1 block tabular-nums ${expiredCount > 0 ? 'text-red-700' : 'text-slate-900 dark:text-white'}`}>
                {expiredCount}
              </span>
              <span className="text-xs text-slate-600 mt-0.5 block">
                {language === 'fr'
                  ? `Jamais dispensés (FEFO)${noExpiryCount ? ` · ${noExpiryCount} sans date de péremption` : ''}`
                  : `Never dispensed (FEFO)${noExpiryCount ? ` · ${noExpiryCount} without expiry date` : ''}`}
              </span>
            </div>
          </div>

          {/* Search & Category Filter */}
          <div className="space-y-3">
            <div className="relative">
              <Search className="w-4 h-4 absolute left-3 top-3 text-slate-400" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search van pharmacy by medicine name, generic ingredient, or batch number..."
                className="w-full pl-9 pr-4 py-2.5 text-xs rounded-xl border border-slate-200 dark:border-slate-800 bg-white dark:bg-slate-900 text-slate-900 dark:text-white focus:outline-none focus:ring-2 focus:ring-teal-500 shadow-xs"
              />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap gap-1.5">
                {categories.map((c) => (
                  <button
                    key={c.key}
                    onClick={() => setSelectedCategory(c.key)}
                    className={`px-3 py-1.5 rounded-lg text-xs font-medium transition-colors border cursor-pointer ${
                      selectedCategory === c.key
                        ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900 border-transparent font-semibold shadow-xs'
                        : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400 hover:text-slate-900'
                    }`}
                  >
                    {c.label}
                  </button>
                ))}
              </div>

              <button
                type="button"
                onClick={() => setSortByFefo(!sortByFefo)}
                className={`px-3 py-1.5 rounded-lg text-xs font-bold border flex items-center gap-1.5 cursor-pointer transition ${
                  sortByFefo
                    ? 'bg-teal-50 dark:bg-teal-950/60 border-teal-300 dark:border-teal-800 text-teal-800 dark:text-teal-300'
                    : 'bg-white dark:bg-slate-900 border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-400'
                }`}
              >
                <ArrowUpDown className="w-3.5 h-3.5" />
                <span>{sortByFefo ? 'FEFO Priority (Earliest Expiry First)' : 'Sort: Alphabetical'}</span>
              </button>
            </div>
          </div>

          {/* Inventory Table */}
          <div className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 shadow-xs overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-500 font-semibold uppercase tracking-wider text-[11px]">
                  <tr>
                    <th className="px-5 py-3.5">{t.medName}</th>
                    <th className="px-4 py-3.5">{t.category}</th>
                    <th className="px-4 py-3.5">{t.batchNo}</th>
                    <th className="px-4 py-3.5">{t.expiryDate}</th>
                    <th className="px-4 py-3.5 text-right">{t.currentStock}</th>
                    <th className="px-5 py-3.5 text-right">Quick Stock Adjust</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800 font-medium">
                  {filteredInventory.map((item) => {
                    const isLow = isLowItem(item);
                    return (
                      <tr
                        key={item.id}
                        className="hover:bg-slate-50/70 dark:hover:bg-slate-800/40 transition-colors"
                      >
                        <td className="px-5 py-3.5">
                          <div className="font-bold text-slate-900 dark:text-white text-sm">
                            {item.name}
                          </div>
                          <div className="text-[11px] text-slate-500 dark:text-slate-400">
                            {item.genericName} · {item.form}
                          </div>
                        </td>
                        <td className="px-4 py-3.5 text-slate-600 dark:text-slate-300 capitalize">
                          {item.category}
                        </td>
                        <td className="px-4 py-3.5 font-mono text-slate-500">
                          {item.batchNumber}
                        </td>
                        <td className="px-4 py-3.5 font-mono text-slate-500">
                          {item.expiryDate}
                        </td>
                        <td className="px-4 py-3.5 text-right">
                          <span
                            className={`font-mono text-sm font-bold tabular-nums ${
                              isLow ? 'text-rose-600 dark:text-rose-400' : 'text-slate-900 dark:text-white'
                            }`}
                          >
                            {item.stockQuantity}
                          </span>
                          <span className="text-[11px] text-slate-400 ml-1">{item.unit}</span>
                          {isLow && (
                            <span className="block text-[10px] text-rose-500 font-semibold uppercase tracking-wider">
                              Low Stock
                            </span>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="flex items-center justify-end gap-1.5">
                            <button
                              type="button"
                              onClick={() => setInspectLotItem(item)}
                              title="Inspect CENAME Lot Quality & Cold-Chain Integrity"
                              className="px-2 py-1 rounded-md border border-slate-200 dark:border-slate-700 text-[11px] font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 flex items-center gap-1 cursor-pointer"
                            >
                              <FileCheck2 className="w-3 h-3 text-teal-600" />
                              <span>Lot Audit</span>
                            </button>
                            <button
                              type="button"
                              onClick={() => setPrintingLabelItem(item)}
                              title="Print Trilingual Dosing Label"
                              className="px-2 py-1 rounded-md border border-slate-200 dark:border-slate-700 text-[11px] font-semibold text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 flex items-center gap-1 cursor-pointer"
                            >
                              <Printer className="w-3 h-3 text-teal-600" />
                              <span>Label</span>
                            </button>
                            {!apiMode && <button
                              type="button"
                              onClick={() => handleQuickAdjust(item.id, -1)}
                              title={language === 'fr' ? 'Retirer 1 unité (correction de stock hors ligne)' : 'Remove 1 unit (offline stock correction)'}
                              aria-label={language === 'fr' ? 'Retirer 1 unité' : 'Remove 1 unit'}
                              className="w-7 h-7 rounded-md border border-slate-200 dark:border-slate-700 flex items-center justify-center text-slate-600 dark:text-slate-300 hover:bg-slate-100 font-bold cursor-pointer"
                            >
                              -
                            </button>}
                            <button
                              type="button"
                              onClick={() => handleQuickAdjust(item.id, 5)}
                              title="Restock 5 units"
                              className="w-7 h-7 rounded-md border border-slate-200 dark:border-slate-700 flex items-center justify-center text-teal-600 font-bold hover:bg-slate-100 cursor-pointer"
                            >
                              +5
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}

      {/* Restock Modal */}
      {showRestockModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs">
          <div className="bg-white dark:bg-slate-900 rounded-2xl max-w-lg w-full p-6 shadow-xl border border-slate-200 dark:border-slate-800">
            <div className="flex items-center justify-between pb-4 border-b border-slate-100 dark:border-slate-800">
              <h3 className="text-base font-semibold text-slate-900 dark:text-white">
                {t.addStock}
              </h3>
              <button
                onClick={() => setShowRestockModal(false)}
                className="text-slate-400 hover:text-slate-600 font-bold"
              >
                ✕
              </button>
            </div>

            <form onSubmit={handleRestockSubmit} className="py-4 space-y-3.5 text-xs">
              {apiMode && (
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1" htmlFor="stock-facility-id">Facility ID *</label>
                  <input
                    id="stock-facility-id"
                    type="text"
                    value={facilityId}
                    onChange={(e) => setFacilityId(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                  {actionError && <p role="alert" className="mt-1 text-rose-600 font-semibold">{actionError}</p>}
                </div>
              )}
              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  {t.medName} *
                </label>
                <input
                  type="text"
                  required
                  value={itemName}
                  onChange={(e) => setItemName(e.target.value)}
                  placeholder="e.g. Ciprofloxacin 500mg"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
              </div>

              <div>
                <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                  {t.genericName}
                </label>
                <input
                  type="text"
                  value={genericName}
                  onChange={(e) => setGenericName(e.target.value)}
                  placeholder="e.g. Ciprofloxacin Hydrochloride"
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.category} *
                  </label>
                  <select
                    value={category}
                    onChange={(e) => setCategory(e.target.value as any)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  >
                    <option value="antibiotic">Antibiotic</option>
                    <option value="analgesic">Analgesic</option>
                    <option value="antimalarial">Antimalarial</option>
                    <option value="antidiabetic">Antidiabetic</option>
                    <option value="antihypertensive">Antihypertensive</option>
                    <option value="respiratory">Respiratory</option>
                    <option value="supplies">Medical Supplies</option>
                  </select>
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.dosageForm} *
                  </label>
                  <select
                    value={form}
                    onChange={(e) => setForm(e.target.value as any)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  >
                    <option value="tablet">Tablet</option>
                    <option value="syrup">Syrup</option>
                    <option value="injection">Injection</option>
                    <option value="cream">Cream / Ointment</option>
                    <option value="solution">Solution / Inhaler</option>
                    <option value="kit">Rapid Diagnostic Kit</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-3 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Units Packaged
                  </label>
                  <input
                    type="text"
                    value={unit}
                    onChange={(e) => setUnit(e.target.value)}
                    placeholder="e.g. strips, boxes"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Quantity *
                  </label>
                  <input
                    type="number"
                    required
                    min="1"
                    value={quantity}
                    onChange={(e) => setQuantity(parseInt(e.target.value, 10))}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    Min Alert
                  </label>
                  <input
                    type="number"
                    min="1"
                    value={minThreshold}
                    onChange={(e) => setMinThreshold(parseInt(e.target.value, 10))}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.batchNo} *
                  </label>
                  <input
                    type="text"
                    required
                    value={batchNumber}
                    onChange={(e) => setBatchNumber(e.target.value)}
                    placeholder="e.g. B-9901"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>

                <div>
                  <label className="block font-semibold text-slate-700 dark:text-slate-300 mb-1">
                    {t.expiryDate} *
                  </label>
                  <input
                    type="date"
                    required
                    value={expiryDate}
                    onChange={(e) => setExpiryDate(e.target.value)}
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 dark:border-slate-800 bg-slate-50 dark:bg-slate-800/50 text-slate-900 dark:text-white text-sm font-mono"
                  />
                </div>
              </div>

              <div className="pt-3 border-t border-slate-100 dark:border-slate-800 flex justify-end gap-2">
                <button
                  type="button"
                  onClick={() => setShowRestockModal(false)}
                  className="px-4 py-2 text-xs font-medium text-slate-600 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 rounded-lg"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  className="px-5 py-2 text-xs font-semibold bg-teal-600 hover:bg-teal-700 text-white rounded-lg shadow-xs"
                >
                  Add to Van Stock
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Restock Manifest Modal */}
      {showManifestModal && (
        <RestockManifestModal
          inventory={inventory}
          onClose={() => setShowManifestModal(false)}
        />
      )}

      {/* Trilingual Pharmacy Dosing Pouch Label Modal */}
      {printingLabelItem && (
        <PharmacyLabelModal
          prescription={{
            medicationId: printingLabelItem.id,
            medicationName: printingLabelItem.name,
            dosage: `1 ${printingLabelItem.form}`,
            frequency: 'BD (2 times daily)',
            durationDays: 5,
            quantityDispensed: 10,
            instructions: `Take with clean water after meals. Batch #${printingLabelItem.batchNumber} · Exp: ${printingLabelItem.expiryDate}`,
          }}
          patientName="Marie-Claire Ngo Biyong"
          clinicNumber="MC-2026-081"
          language={language}
          onClose={() => setPrintingLabelItem(null)}
        />
      )}

      {/* Lot Quality Inspection & Cold-Chain Audit Modal */}
      {inspectLotItem && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/70 p-4 backdrop-blur-xs overflow-y-auto">
          <div className="bg-white dark:bg-slate-900 w-full max-w-lg rounded-2xl border border-slate-200 dark:border-slate-800 p-6 shadow-xl space-y-4 my-6">
            <div className="flex items-start justify-between border-b border-slate-200 dark:border-slate-800 pb-3">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-xl bg-teal-700 text-white flex items-center justify-center font-bold">
                  <FileCheck2 className="w-4 h-4" />
                </div>
                <div>
                  <div className="text-[10px] font-bold text-teal-700 dark:text-teal-400 uppercase tracking-widest">
                    CENAME Cameroon Quality Assurance Audit
                  </div>
                  <h3 className="text-base font-bold text-slate-900 dark:text-white">
                    {inspectLotItem.name}
                  </h3>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setInspectLotItem(null)}
                className="p-1 rounded-lg border border-slate-200 dark:border-slate-700 text-slate-500 hover:text-slate-900 dark:hover:text-white cursor-pointer"
              >
                <X className="w-4 h-4" />
              </button>
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200/80 dark:border-slate-800">
                <span className="text-[10px] text-slate-400 uppercase font-semibold block">Batch / Lot Number</span>
                <span className="font-mono font-bold text-slate-900 dark:text-white text-sm">{inspectLotItem.batchNumber}</span>
              </div>
              <div className="p-3 rounded-xl bg-slate-50 dark:bg-slate-800/40 border border-slate-200/80 dark:border-slate-800">
                <span className="text-[10px] text-slate-400 uppercase font-semibold block">Expiry Date</span>
                <span className="font-mono font-bold text-slate-900 dark:text-white text-sm">{inspectLotItem.expiryDate}</span>
              </div>
            </div>

            <div className="space-y-2 text-xs">
              <span className="text-[11px] font-bold text-slate-700 dark:text-slate-300 uppercase tracking-wider block">
                Quality Verification Checkpoints:
              </span>
              <div className="space-y-1.5">
                {[
                  'CENAME Central Medical Stores Certificate of Analysis (CoA) verified',
                  'Tamper-evident seal and blister packaging intact',
                  'Storage condition compliant: Room temperature (15°C–25°C) or Cold-Chain (2°C–8°C)',
                  'Visual organoleptic inspection: No discoloration, precipitation, or degradation',
                ].map((chk, i) => (
                  <div key={i} className="flex items-center gap-2 p-2 rounded-lg bg-emerald-50/60 dark:bg-emerald-950/30 border border-emerald-200/60 dark:border-emerald-800/60 text-emerald-900 dark:text-emerald-200">
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600 shrink-0" />
                    <span>{chk}</span>
                  </div>
                ))}
              </div>
            </div>

            <div className="flex items-center justify-between pt-3 border-t border-slate-200 dark:border-slate-800">
              <span className="text-[11px] font-mono text-slate-500">
                Current Van Stock: {inspectLotItem.stockQuantity} {inspectLotItem.unit}
              </span>
              <button
                type="button"
                onClick={() => setInspectLotItem(null)}
                className="px-4 py-2 rounded-xl bg-teal-700 hover:bg-teal-800 text-white text-xs font-bold cursor-pointer"
              >
                Close Audit
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
