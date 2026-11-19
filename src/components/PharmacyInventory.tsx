/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Pharmacy & Supply Inventory
 * Opes Health Systems
 */

import React, { useId, useState } from 'react';
import { Plus, Printer, X } from 'lucide-react';
import { Language, InventoryItem } from '../types/index.ts';
import { RestockManifestModal } from './RestockManifestModal.tsx';
import { PharmacyLabelModal } from './PharmacyLabelModal.tsx';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { SmartInventoryDashboard } from './SmartInventoryDashboard.tsx';
import { usePharmacyStockSource, STOCK_DEDUCTION_REFUSED, type StockViewItem } from '../api/pharmacyStockSource';
import { toProblemInfo } from '../api/apiCommon';
import { PharmacyStockApiPanel } from './PharmacyStockApiPanel.tsx';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';

const fieldCls = `${controlCls} h-10`;

/** Solid white dialog: one title, close button, content; actions go bottom right inside the content. */
const Dialog: React.FC<{ title: string; closeLabel: string; onClose: () => void; children: React.ReactNode }> = ({ title, closeLabel, onClose, children }) => {
  const id = useId();
  return (
    <div className="fixed inset-0 z-50 overflow-y-auto bg-slate-900/50" role="dialog" aria-modal="true" aria-labelledby={id}>
      <div className="flex min-h-full items-center justify-center p-4">
        <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-5 sm:p-6">
          <div className="mb-4 flex items-start justify-between gap-3">
            <h2 id={id} className="min-w-0 break-words text-base font-semibold text-slate-900">{title}</h2>
            <button type="button" onClick={onClose} aria-label={closeLabel} className="-mr-2 -mt-2 inline-flex h-10 w-10 shrink-0 cursor-pointer items-center justify-center rounded-lg text-slate-500 hover:bg-slate-100">
              <X className="h-5 w-5" aria-hidden="true" />
            </button>
          </div>
          {children}
        </div>
      </div>
    </div>
  );
};

const CATEGORY_LABELS: Array<{ key: InventoryItem['category']; en: string; fr: string }> = [
  { key: 'antimalarial', en: 'Antimalarials', fr: 'Antipaludiques' },
  { key: 'antibiotic', en: 'Antibiotics', fr: 'Antibiotiques' },
  { key: 'analgesic', en: 'Analgesics', fr: 'Antalgiques' },
  { key: 'antidiabetic', en: 'Antidiabetics', fr: 'Antidiabétiques' },
  { key: 'antihypertensive', en: 'Antihypertensives', fr: 'Antihypertenseurs' },
  { key: 'respiratory', en: 'Respiratory', fr: 'Respiratoire' },
  { key: 'supplies', en: 'Medical supplies', fr: 'Consommables médicaux' },
];
const FORM_LABELS: Array<{ key: InventoryItem['form']; en: string; fr: string }> = [
  { key: 'tablet', en: 'Tablet', fr: 'Comprimé' },
  { key: 'syrup', en: 'Syrup', fr: 'Sirop' },
  { key: 'injection', en: 'Injection', fr: 'Injectable' },
  { key: 'cream', en: 'Cream or ointment', fr: 'Crème ou pommade' },
  { key: 'solution', en: 'Solution or inhaler', fr: 'Solution ou inhalateur' },
  { key: 'kit', en: 'Rapid test kit', fr: 'Kit de test rapide' },
];

interface PharmacyInventoryProps {
  language: Language;
  onDataMutated: () => void;
}

export const PharmacyInventory: React.FC<PharmacyInventoryProps> = ({
  language,
  onDataMutated,
}) => {
  const fr = language === 'fr';
  const tr = (en: string, french: string) => (fr ? french : en);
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

  const debouncedSearch = useDebouncedValue(searchQuery);
  const filteredInventory = inventory
    .filter((item) => {
      const q = debouncedSearch.trim().toLowerCase();
      const matchesSearch =
        item.name.toLowerCase().includes(q) ||
        item.genericName.toLowerCase().includes(q) ||
        item.batchNumber.toLowerCase().includes(q);
      const matchesCategory =
        selectedCategory === 'all' || item.category === selectedCategory;
      return matchesSearch && matchesCategory;
    })
    .sort((a, b) => {
      if (!sortByFefo) return a.name.localeCompare(b.name);
      return a.expiryDate.localeCompare(b.expiryDate);
    });
  const pg = usePagination(filteredInventory, {
    pageSize: 20,
    resetKey: `${debouncedSearch}|${selectedCategory}|${sortByFefo}`,
  });

  const lowStockCount = inventory.filter((i) => isLowItem(i)).length;
  const totalUnits = inventory.reduce((sum, i) => sum + i.stockQuantity, 0);
  // Expired lots: the server flag in API mode (never recomputed); the recorded expiry date offline. A lot with no expiry date is counted apart.
  const todayIso = new Date().toISOString().slice(0, 10);
  const expiredCount = inventory.filter((i) => (apiMode ? !!i.expired : !!i.expiryDate && i.expiryDate < todayIso)).length;
  const noExpiryCount = inventory.filter((i) => !i.expiryDate).length;
  const isExpiredItem = (i: StockViewItem) => (apiMode ? !!i.expired : !!i.expiryDate && i.expiryDate < todayIso);
  const outOfStockCount = inventory.filter((i) => i.stockQuantity <= 0).length;
  const stockStatus = (i: StockViewItem): { tone: BadgeTone; label: string } => {
    if (isExpiredItem(i)) return { tone: 'danger', label: tr('Expired', 'Périmé') };
    if (i.stockQuantity <= 0) return { tone: 'danger', label: tr('Out of stock', 'Rupture') };
    if (isLowItem(i)) return { tone: 'warn', label: tr('Low stock', 'Stock faible') };
    return { tone: 'ok', label: tr('In stock', 'En stock') };
  };
  const categoryLabel = (key: string) => {
    const c = CATEGORY_LABELS.find((x) => x.key === key);
    return c ? (fr ? c.fr : c.en) : key;
  };
  const formLabel = (key: string) => {
    const f = FORM_LABELS.find((x) => x.key === key);
    return f ? (fr ? f.fr : f.en) : key;
  };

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

  const closeLabel = tr('Close', 'Fermer');

  return (
    <Page>
      {source.loadError && (
        <div role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          {tr(
            `Could not load stock from the server (${source.loadError}). Showing the offline copy, which may be out of date.`,
            `Impossible de charger le stock depuis le serveur (${source.loadError}). La copie hors ligne affichée peut ne pas être à jour.`,
          )}
        </div>
      )}
      {actionError && !showRestockModal && (
        <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">{actionError}</div>
      )}

      <PageHeader
        title={tr('Pharmacy stock', 'Stock de la pharmacie')}
        actions={
          <>
            <Button tone="plain" onClick={() => setShowManifestModal(true)}>
              <Printer className="h-4 w-4" aria-hidden="true" />
              {tr('Print manifest', 'Imprimer le bordereau')}
            </Button>
            <Button onClick={() => setShowRestockModal(true)}>
              <Plus className="h-4 w-4" aria-hidden="true" />
              {tr('Add stock', 'Ajouter du stock')}
            </Button>
          </>
        }
      />

      <Segmented<'list' | 'dashboard'>
        label={tr('Stock view', 'Vue du stock')}
        value={viewMode}
        onChange={setViewMode}
        options={[
          { value: 'list', label: tr('Stock list', 'Liste du stock') },
          { value: 'dashboard', label: tr('Dashboard', 'Tableau de bord') },
        ]}
      />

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
          <StatGrid>
            <StatTile label={tr('Items', 'Articles')} value={inventory.length} />
            <StatTile label={tr('Units in stock', 'Unités en stock')} value={totalUnits} />
            <StatTile label={tr('Low stock', 'Stock faible')} value={lowStockCount} tone={lowStockCount > 0 ? 'warn' : 'neutral'} />
            <StatTile label={tr('Out of stock', 'En rupture')} value={outOfStockCount} tone={outOfStockCount > 0 ? 'danger' : 'neutral'} />
            <StatTile
              testId="expired-lots"
              label={tr('Expired lots', 'Lots périmés')}
              value={expiredCount}
              tone={expiredCount > 0 ? 'danger' : 'neutral'}
              hint={noExpiryCount ? tr(`${noExpiryCount} without expiry date`, `${noExpiryCount} sans date de péremption`) : undefined}
            />
          </StatGrid>

          <Panel>
            <Toolbar>
              <SearchInput
                value={searchQuery}
                onChange={setSearchQuery}
                label={tr('Search stock', 'Rechercher dans le stock')}
                placeholder={tr('Search by medicine, generic name or batch', 'Rechercher par médicament, DCI ou lot')}
              />
              <select
                value={selectedCategory}
                onChange={(e) => setSelectedCategory(e.target.value)}
                aria-label={tr('Category', 'Catégorie')}
                className="cursor-pointer border border-slate-300 bg-white text-slate-800"
              >
                <option value="all">{tr('All categories', 'Toutes les catégories')}</option>
                {CATEGORY_LABELS.map((c) => <option key={c.key} value={c.key}>{fr ? c.fr : c.en}</option>)}
              </select>
              <select
                value={sortByFefo ? 'expiry' : 'name'}
                onChange={(e) => setSortByFefo(e.target.value === 'expiry')}
                aria-label={tr('Sort order', 'Ordre de tri')}
                className="cursor-pointer border border-slate-300 bg-white text-slate-800"
              >
                <option value="expiry">{tr('Expiring first', 'Péremption la plus proche')}</option>
                <option value="name">{tr('Name A to Z', 'Nom de A à Z')}</option>
              </select>
            </Toolbar>

            {filteredInventory.length === 0 ? (
              <EmptyState
                title={tr('No stock items match.', 'Aucun article ne correspond.')}
                action={(searchQuery || selectedCategory !== 'all') ? (
                  <Button tone="plain" onClick={() => { setSearchQuery(''); setSelectedCategory('all'); }}>{tr('Clear filters', 'Effacer les filtres')}</Button>
                ) : undefined}
              />
            ) : (
              <Table label={tr('Stock items', 'Articles en stock')}>
                <thead>
                  <tr>
                    <th scope="col">{tr('Medicine', 'Médicament')}</th>
                    <th scope="col">{tr('Category', 'Catégorie')}</th>
                    <th scope="col">{tr('Batch', 'Lot')}</th>
                    <th scope="col">{tr('Expiry', 'Péremption')}</th>
                    <th scope="col" className="text-right">{tr('Quantity', 'Quantité')}</th>
                    <th scope="col">{tr('Status', 'État')}</th>
                    <th scope="col" className="text-right">{tr('Actions', 'Actions')}</th>
                  </tr>
                </thead>
                <tbody>
                  {pg.pageItems.map((item) => {
                    const status = stockStatus(item);
                    return (
                      <tr key={item.id}>
                        <td className="min-w-48">
                          <button
                            type="button"
                            onClick={() => setInspectLotItem(item)}
                            title={tr('Lot details', 'Détails du lot')}
                            className="cursor-pointer text-left font-medium text-slate-900 underline-offset-2 hover:underline"
                          >
                            {item.name}
                          </button>
                          <div className="text-xs text-slate-500">{item.genericName} · {formLabel(item.form)}</div>
                        </td>
                        <td className="whitespace-nowrap text-slate-600">{categoryLabel(item.category)}</td>
                        <td className="whitespace-nowrap text-slate-600">{item.batchNumber}</td>
                        <td className="whitespace-nowrap tabular-nums text-slate-600">{item.expiryDate || '—'}</td>
                        <td className="whitespace-nowrap text-right">
                          <span className="font-medium tabular-nums text-slate-900">{item.stockQuantity}</span>{' '}
                          <span className="text-xs text-slate-500">{item.unit}</span>
                        </td>
                        <td><Badge tone={status.tone}>{status.label}</Badge></td>
                        <td>
                          <div className="flex items-center justify-end gap-2">
                            <Button
                              size="sm"
                              tone="plain"
                              className="whitespace-nowrap"
                              onClick={() => setInspectLotItem(item)}
                              title={tr('Lot details and quality checks', 'Détails du lot et contrôles qualité')}
                            >
                              {tr('Lot audit', 'Audit du lot')}
                            </Button>
                            <Button
                              size="sm"
                              tone="plain"
                              className="whitespace-nowrap"
                              onClick={() => setPrintingLabelItem(item)}
                              title={tr('Print dosing label', 'Imprimer l’étiquette de posologie')}
                            >
                              <Printer className="h-4 w-4" aria-hidden="true" />
                              {tr('Label', 'Étiquette')}
                            </Button>
                            <Button
                              size="sm"
                              tone="plain"
                              className="min-w-10 tabular-nums"
                              onClick={() => handleQuickAdjust(item.id, 5)}
                              title={tr('Restock 5 units', 'Ajouter 5 unités')}
                              aria-label={tr('Restock 5 units', 'Ajouter 5 unités')}
                            >
                              +5
                            </Button>
                            {!apiMode && (
                              <Button
                                size="sm"
                                tone="plain"
                                className="min-w-10 tabular-nums"
                                onClick={() => handleQuickAdjust(item.id, -1)}
                                title={tr('Remove 1 unit', 'Retirer 1 unité')}
                                aria-label={tr('Remove 1 unit', 'Retirer 1 unité')}
                              >
                                −1
                              </Button>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </Table>
            )}
            <Pagination {...pg.bar} language={language} />
          </Panel>
        </>
      )}

      {apiMode && source.api && source.items && (
        <PharmacyStockApiPanel api={source.api} items={source.items} refreshKey={source.version} onChanged={source.reload} />
      )}

      {/* Add stock */}
      {showRestockModal && (
        <Dialog title={tr('Add stock', 'Ajouter du stock')} closeLabel={closeLabel} onClose={() => setShowRestockModal(false)}>
          <form onSubmit={handleRestockSubmit} className="space-y-4">
            {apiMode && (
              <FormField label={tr('Facility ID', 'Identifiant de l’établissement')} required>
                {(p) => <input {...p} type="text" value={facilityId} onChange={(e) => setFacilityId(e.target.value)} className={fieldCls} />}
              </FormField>
            )}
            <FormField label={tr('Medicine name', 'Nom du médicament')} required>
              {(p) => <input {...p} type="text" required value={itemName} onChange={(e) => setItemName(e.target.value)} placeholder="e.g. Ciprofloxacin 500mg" className={fieldCls} />}
            </FormField>
            <FormField label={tr('Generic name', 'DCI (nom générique)')}>
              {(p) => <input {...p} type="text" value={genericName} onChange={(e) => setGenericName(e.target.value)} className={fieldCls} />}
            </FormField>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <FormField label={tr('Category', 'Catégorie')} required>
                {(p) => (
                  <select {...p} value={category} onChange={(e) => setCategory(e.target.value as any)} className={fieldCls}>
                    {CATEGORY_LABELS.map((c) => <option key={c.key} value={c.key}>{fr ? c.fr : c.en}</option>)}
                  </select>
                )}
              </FormField>
              <FormField label={tr('Form', 'Forme')} required>
                {(p) => (
                  <select {...p} value={form} onChange={(e) => setForm(e.target.value as any)} className={fieldCls}>
                    {FORM_LABELS.map((f) => <option key={f.key} value={f.key}>{fr ? f.fr : f.en}</option>)}
                  </select>
                )}
              </FormField>
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
              <FormField label={tr('Unit', 'Unité')}>
                {(p) => <input {...p} type="text" value={unit} onChange={(e) => setUnit(e.target.value)} className={fieldCls} />}
              </FormField>
              <FormField label={tr('Quantity', 'Quantité')} required>
                {(p) => <input {...p} type="number" required min="1" value={quantity} onChange={(e) => setQuantity(parseInt(e.target.value, 10))} className={`${fieldCls} tabular-nums`} />}
              </FormField>
              <FormField label={tr('Low stock level', 'Seuil d’alerte')}>
                {(p) => <input {...p} type="number" min="1" value={minThreshold} onChange={(e) => setMinThreshold(parseInt(e.target.value, 10))} className={`${fieldCls} tabular-nums`} />}
              </FormField>
            </div>

            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <FormField label={tr('Batch number', 'Numéro de lot')} required>
                {(p) => <input {...p} type="text" required value={batchNumber} onChange={(e) => setBatchNumber(e.target.value)} className={fieldCls} />}
              </FormField>
              <FormField label={tr('Expiry date', 'Date de péremption')} required>
                {(p) => <input {...p} type="date" required value={expiryDate} onChange={(e) => setExpiryDate(e.target.value)} className={fieldCls} />}
              </FormField>
            </div>

            {apiMode && actionError && <p role="alert" className="text-sm text-red-700">{actionError}</p>}
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setShowRestockModal(false)}>{tr('Cancel', 'Annuler')}</Button>
              <Button type="submit">{tr('Add to stock', 'Ajouter au stock')}</Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Restock Manifest Modal */}
      {showManifestModal && (
        <RestockManifestModal
          inventory={inventory}
          onClose={() => setShowManifestModal(false)}
        />
      )}

      {/* Dosing label */}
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

      {/* Lot details and quality checks */}
      {inspectLotItem && (
        <Dialog title={inspectLotItem.name} closeLabel={closeLabel} onClose={() => setInspectLotItem(null)}>
          <div className="space-y-4 text-sm">
            <dl className="grid grid-cols-2 gap-x-4 gap-y-3">
              <div>
                <dt className="text-xs text-slate-500">{tr('Batch number', 'Numéro de lot')}</dt>
                <dd className="break-words font-medium text-slate-900">{inspectLotItem.batchNumber}</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-500">{tr('Expiry date', 'Date de péremption')}</dt>
                <dd className="font-medium tabular-nums text-slate-900">{inspectLotItem.expiryDate || '—'}</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-500">{tr('Quantity', 'Quantité')}</dt>
                <dd className="font-medium tabular-nums text-slate-900">{inspectLotItem.stockQuantity} {inspectLotItem.unit}</dd>
              </div>
              <div>
                <dt className="text-xs text-slate-500">{tr('Low stock level', 'Seuil d’alerte')}</dt>
                <dd className="font-medium tabular-nums text-slate-900">{inspectLotItem.minThreshold}</dd>
              </div>
            </dl>
            <div className="border-t border-slate-200/70 pt-4">
              <p className="font-medium text-slate-900">{tr('Quality checks', 'Contrôles qualité')}</p>
              <ul className="mt-2 list-disc space-y-1 pl-5 text-slate-600">
                <li>{tr('Supplier certificate of analysis verified', 'Certificat d’analyse du fournisseur vérifié')}</li>
                <li>{tr('Seal and packaging intact', 'Scellé et emballage intacts')}</li>
                <li>{tr('Stored at the required temperature (15–25 °C, or 2–8 °C cold chain)', 'Conservé à la température requise (15–25 °C, ou chaîne du froid 2–8 °C)')}</li>
                <li>{tr('No discolouration, precipitation or degradation', 'Aucune décoloration, précipitation ni dégradation')}</li>
              </ul>
            </div>
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => { setPrintingLabelItem(inspectLotItem); setInspectLotItem(null); }}>
                <Printer className="h-4 w-4" aria-hidden="true" />
                {tr('Print label', 'Imprimer l’étiquette')}
              </Button>
              <Button onClick={() => setInspectLotItem(null)}>{closeLabel}</Button>
            </div>
          </div>
        </Dialog>
      )}
    </Page>
  );
};
