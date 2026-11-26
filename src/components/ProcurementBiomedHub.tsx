/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Procurement and biomedical equipment (tab 'procurement-biomed').
 *  - Procurement (admin, pharmacist): purchase requests through approval, quotation, purchase order and goods received; suppliers;
 *    reorder suggestions computed from the pharmacy stock levels (server stock lots when api.orders_medication is ON, else the offline list).
 *  - Biomedical equipment (admin only): asset register with location, last / next preventive maintenance and calibration due dates;
 *    breakdown tickets (reported, triaged, repaired, back in service).
 * Records use the server registers inventory_procurement and biomedical_equipment when the tenant flag is ON and the role is one the
 * server admits (admin); otherwise they are kept on this device (src/lib/opsRecords.ts). Only an administrator approves or orders.
 * Developed by Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import { ClipboardList, PackageCheck, Truck, AlertTriangle, Wrench, CalendarClock, Gauge, Hammer } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { Page, Panel, StatGrid, Segmented, Dialog, DialogActions, Field } from './ui/page';
import { PageHeader, Button, Badge, Table, EmptyState, controlCls, type BadgeTone } from './ui/index';
import { usePharmacyStockSource } from '../api/pharmacyStockSource';
import { offlineDb } from '../db/offlineSqlEngine';
import type { RegisterRow } from '../api/registerApi';
import { useOpsRecords, reorderSuggestions, nextStatus, dueState, dataText, type DueState, type ReorderSuggestion } from '../lib/opsRecords';

type Lang = 'en' | 'fr';
type View = 'procurement' | 'equipment';

const STATUS_LABEL: Record<string, [string, string]> = {
  requested: ['Requested', 'Demandée'],
  approved: ['Approved', 'Approuvée'],
  quoted: ['Quoted', 'Devis reçu'],
  ordered: ['Ordered', 'Commandée'],
  goods_received: ['Goods received', 'Marchandises reçues'],
  reported: ['Reported', 'Signalée'],
  triaged: ['Triaged', 'Évaluée'],
  repaired: ['Repaired', 'Réparée'],
  back_in_service: ['Back in service', 'Remise en service'],
  recorded: ['Recorded', 'Enregistré'],
};
const ACTION_LABEL: Record<string, [string, string]> = {
  approved: ['Approve', 'Approuver'],
  quoted: ['Record quotation', 'Enregistrer le devis'],
  ordered: ['Place order', 'Passer la commande'],
  goods_received: ['Receive goods', 'Réceptionner'],
  triaged: ['Triage', 'Évaluer'],
  repaired: ['Mark repaired', 'Marquer réparée'],
  back_in_service: ['Return to service', 'Remettre en service'],
};
const STATUS_TONE: Record<string, BadgeTone> = {
  requested: 'warn', approved: 'info', quoted: 'info', ordered: 'info', goods_received: 'ok',
  reported: 'danger', triaged: 'warn', repaired: 'info', back_in_service: 'ok',
};
const DUE_TONE: Record<DueState, BadgeTone> = { overdue: 'danger', due_soon: 'warn', ok: 'ok', unknown: 'neutral' };

const day = (iso?: string | null) => (iso ? iso.slice(0, 10) : '—');
const today = () => new Date().toISOString().slice(0, 10);

/** Who may move a record to a status: approving, quoting and ordering are administrator decisions. */
function mayAdvance(roles: readonly AppRole[], to: string): boolean {
  if (roles.includes('admin')) return true;
  return roles.includes('pharmacist') && to === 'goods_received';
}

interface FieldDef { key: string; en: string; fr: string; type?: 'text' | 'number' | 'date'; required?: boolean; list?: string }
interface FormSpec { title: [string, string]; fields: FieldDef[]; initial?: Record<string, string>; submit: (v: Record<string, string>) => Promise<unknown> }

export const ProcurementBiomedHub: React.FC<{ roles: readonly AppRole[]; language?: Lang }> = ({ roles, language = 'en' }) => {
  const fr = language === 'fr';
  const t = (en: string, frText: string) => (fr ? frText : en);
  const isAdmin = roles.includes('admin');
  const canProcure = isAdmin || roles.includes('pharmacist');
  const [view, setView] = useState<View>(canProcure ? 'procurement' : 'equipment');

  const procurement = useOpsRecords('inventory_procurement', isAdmin);
  const equipment = useOpsRecords('biomedical_equipment', isAdmin);
  const stock = usePharmacyStockSource();
  const stockItems = useMemo(() => stock.items ?? offlineDb.getInventory(), [stock.items]);
  const suggestions = useMemo(() => reorderSuggestions(stockItems), [stockItems]);

  const [form, setForm] = useState<FormSpec | null>(null);
  const [values, setValues] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const open = (spec: FormSpec) => { setForm(spec); setValues(spec.initial ?? {}); setFormError(null); };
  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form) return;
    const missing = form.fields.find((f) => f.required && !(values[f.key] ?? '').trim());
    if (missing) { setFormError(t(`${missing.en} is required.`, `${missing.fr} est obligatoire.`)); return; }
    const badNumber = form.fields.find((f) => f.type === 'number' && (values[f.key] ?? '') !== '' && !(Number(values[f.key]) > 0));
    if (badNumber) { setFormError(t(`${badNumber.en} must be a number above zero.`, `${badNumber.fr} doit être un nombre supérieur à zéro.`)); return; }
    setBusy(true);
    try { await form.submit(values); setForm(null); } catch (err) { setFormError(err instanceof Error ? err.message : String(err)); } finally { setBusy(false); }
  };

  const requisitions = procurement.rows.filter((r) => r.kind === 'requisition');
  const suppliers = procurement.rows.filter((r) => r.kind === 'supplier_record');
  const assets = equipment.rows.filter((r) => r.kind === 'equipment_registry_record');
  const tickets = equipment.rows.filter((r) => r.kind === 'breakdown_ticket');
  const supplierNames = suppliers.map((s) => s.title);

  const label = (s: string) => { const l = STATUS_LABEL[s]; return l ? t(l[0], l[1]) : s; };

  // --- Forms -------------------------------------------------------------------------------------------------------------
  const requestForm = (s?: ReorderSuggestion): FormSpec => ({
    title: ['New purchase request', 'Nouvelle demande d’achat'],
    initial: s ? { item: s.name, quantity: String(s.suggestedQuantity), unit: s.unit, reason: t('Below reorder level', 'Sous le seuil de réapprovisionnement') } : {},
    fields: [
      { key: 'item', en: 'Item', fr: 'Article', required: true },
      { key: 'quantity', en: 'Quantity', fr: 'Quantité', type: 'number', required: true },
      { key: 'unit', en: 'Unit', fr: 'Unité' },
      { key: 'supplier', en: 'Preferred supplier', fr: 'Fournisseur souhaité', list: 'ops-suppliers' },
      { key: 'reason', en: 'Reason', fr: 'Motif' },
    ],
    submit: (v) => procurement.create('requisition', v.item.trim(), {
      item: v.item.trim(), quantity: Number(v.quantity), unit: v.unit ?? '', supplier: v.supplier ?? '', reason: v.reason ?? '', requestedOn: today(),
    }),
  });
  const supplierForm = (): FormSpec => ({
    title: ['Add supplier', 'Ajouter un fournisseur'],
    fields: [
      { key: 'name', en: 'Supplier name', fr: 'Nom du fournisseur', required: true },
      { key: 'contact', en: 'Contact person', fr: 'Personne de contact' },
      { key: 'phone', en: 'Phone', fr: 'Téléphone' },
      { key: 'supplies', en: 'Supplies', fr: 'Fournitures' },
    ],
    submit: (v) => procurement.create('supplier_record', v.name.trim(), { name: v.name.trim(), contact: v.contact ?? '', phone: v.phone ?? '', supplies: v.supplies ?? '' }),
  });
  const advanceForm = (records: typeof procurement, row: RegisterRow, to: string): FormSpec => {
    const fields: FieldDef[] =
      to === 'quoted' ? [{ key: 'quoteAmountXaf', en: 'Quoted amount (XAF)', fr: 'Montant du devis (XAF)', type: 'number' }, { key: 'supplier', en: 'Supplier', fr: 'Fournisseur', list: 'ops-suppliers' }]
      : to === 'ordered' ? [{ key: 'poReference', en: 'Purchase order number', fr: 'Numéro de bon de commande', required: true }, { key: 'supplier', en: 'Supplier', fr: 'Fournisseur', required: true, list: 'ops-suppliers' }]
      : to === 'goods_received' ? [{ key: 'receivedQuantity', en: 'Quantity received', fr: 'Quantité reçue', type: 'number', required: true }, { key: 'receivedOn', en: 'Received on', fr: 'Reçu le', type: 'date', required: true }]
      : to === 'triaged' ? [{ key: 'assessment', en: 'Assessment', fr: 'Évaluation' }]
      : to === 'repaired' ? [{ key: 'repairNote', en: 'Repair done', fr: 'Réparation effectuée', required: true }]
      : [];
    const initial: Record<string, string> = { supplier: dataText(row, 'supplier'), receivedQuantity: dataText(row, 'quantity'), receivedOn: today() };
    const a = ACTION_LABEL[to] ?? [to, to];
    return {
      title: [`${a[0]}: ${row.title}`, `${a[1]} : ${row.title}`],
      fields,
      initial,
      submit: (v) => {
        const extra: Record<string, unknown> = {};
        for (const f of fields) if ((v[f.key] ?? '') !== '') extra[f.key] = f.type === 'number' ? Number(v[f.key]) : v[f.key];
        extra[`${to}On`] = today();
        return records.advance(row, to, extra);
      },
    };
  };
  const assetForm = (): FormSpec => ({
    title: ['Add equipment', 'Ajouter un équipement'],
    fields: [
      { key: 'name', en: 'Equipment', fr: 'Équipement', required: true },
      { key: 'assetTag', en: 'Asset tag', fr: 'Numéro d’inventaire', required: true },
      { key: 'location', en: 'Location', fr: 'Emplacement', required: true },
      { key: 'serialNumber', en: 'Serial number', fr: 'Numéro de série' },
      { key: 'lastPm', en: 'Last preventive maintenance', fr: 'Dernière maintenance préventive', type: 'date' },
      { key: 'nextPm', en: 'Next preventive maintenance', fr: 'Prochaine maintenance préventive', type: 'date' },
      { key: 'calibrationDue', en: 'Calibration due', fr: 'Étalonnage prévu', type: 'date' },
    ],
    submit: (v) => equipment.create('equipment_registry_record', v.name.trim(), {
      name: v.name.trim(), assetTag: v.assetTag.trim(), location: v.location.trim(), serialNumber: v.serialNumber ?? '',
      lastPm: v.lastPm ?? '', nextPm: v.nextPm ?? '', calibrationDue: v.calibrationDue ?? '',
    }),
  });
  const ticketForm = (asset?: RegisterRow): FormSpec => ({
    title: ['Report a breakdown', 'Signaler une panne'],
    initial: asset ? { equipment: `${asset.title} (${dataText(asset, 'assetTag')})`, location: dataText(asset, 'location') } : {},
    fields: [
      { key: 'equipment', en: 'Equipment', fr: 'Équipement', required: true, list: 'ops-assets' },
      { key: 'location', en: 'Location', fr: 'Emplacement' },
      { key: 'fault', en: 'Fault', fr: 'Panne constatée', required: true },
    ],
    submit: (v) => equipment.create('breakdown_ticket', v.equipment.trim(), { equipment: v.equipment.trim(), location: v.location ?? '', fault: v.fault.trim(), reportedOn: today() }),
  });

  const stepButton = (records: typeof procurement, row: RegisterRow) => {
    const to = nextStatus(row.kind, row.status);
    if (!to || !mayAdvance(roles, to)) return null;
    const a = ACTION_LABEL[to] ?? [to, to];
    const spec = advanceForm(records, row, to);
    if (!spec.fields.length) {
      return (
        <Button size="sm" tone="plain" onClick={async () => {
          setActionError(null);
          try { await records.advance(row, to, { [`${to}On`]: today() }); } catch (err) { setActionError(err instanceof Error ? err.message : String(err)); }
        }}>{t(a[0], a[1])}</Button>
      );
    }
    return <Button size="sm" tone="plain" onClick={() => open(spec)}>{t(a[0], a[1])}</Button>;
  };

  const modeNote = (mode: 'api' | 'local', loadError: string | null) => (
    <>
      {mode === 'local' && (
        <p role="status" className="text-sm text-slate-600 border border-slate-200 rounded-xl bg-white/60 px-3 py-2">
          {t('These records are kept on this device for this facility. The server register is used when the module is switched on for an administrator.',
            'Ces enregistrements sont conservés sur cet appareil pour cet établissement. Le registre du serveur est utilisé lorsque le module est activé pour un administrateur.')}
        </p>
      )}
      {loadError && <p role="alert" className="text-sm text-red-700">{t('The server register could not be read:', 'Le registre du serveur n’a pas pu être lu :')} {loadError}</p>}
    </>
  );

  // --- Views ---------------------------------------------------------------------------------------------------------------
  const procurementView = () => {
    const count = (s: string) => requisitions.filter((r) => r.status === s).length;
    return (
      <div className="space-y-6">
        {modeNote(procurement.mode, procurement.loadError)}
        <StatGrid ariaLabel={t('Procurement summary', 'Synthèse des achats')} items={[
          { id: 'await', label: t('Awaiting approval', 'En attente d’approbation'), value: count('requested'), icon: ClipboardList, tone: count('requested') ? 'warn' : 'neutral' },
          { id: 'toorder', label: t('Approved, not yet ordered', 'Approuvées, non commandées'), value: count('approved') + count('quoted'), icon: PackageCheck, tone: 'info' },
          { id: 'ordered', label: t('Awaiting delivery', 'Livraison attendue'), value: count('ordered'), icon: Truck, tone: 'info' },
          { id: 'low', label: t('Items at reorder level', 'Articles au seuil'), value: suggestions.length, icon: AlertTriangle, tone: suggestions.length ? 'danger' : 'ok' },
        ]} />

        <Panel title={t('Reorder suggestions', 'Suggestions de réapprovisionnement')}>
          <p className="text-sm text-slate-600 mb-3">
            {t('From the pharmacy stock: items at or below their minimum level. The suggested quantity brings stock back to twice the minimum.',
              'D’après le stock de la pharmacie : articles au niveau minimum ou en dessous. La quantité suggérée ramène le stock au double du minimum.')}
          </p>
          {suggestions.length === 0 ? (
            <EmptyState title={t('No item is at its reorder level', 'Aucun article n’est au seuil de réapprovisionnement')} />
          ) : (
            <Table label={t('Reorder suggestions', 'Suggestions de réapprovisionnement')}>
              <thead><tr><th scope="col">{t('Item', 'Article')}</th><th scope="col">{t('In stock', 'En stock')}</th><th scope="col">{t('Minimum', 'Minimum')}</th><th scope="col">{t('Suggested order', 'Commande suggérée')}</th><th scope="col"><span className="sr-only">{t('Action', 'Action')}</span></th></tr></thead>
              <tbody>
                {suggestions.map((s) => (
                  <tr key={s.id}>
                    <td>{s.name} {s.outOfStock && <Badge tone="danger">{t('Out of stock', 'Rupture')}</Badge>}</td>
                    <td className="tabular-nums">{s.stock} {s.unit}</td>
                    <td className="tabular-nums">{s.minimum}</td>
                    <td className="tabular-nums font-semibold">{s.suggestedQuantity} {s.unit}</td>
                    <td><Button size="sm" tone="plain" onClick={() => open(requestForm(s))}>{t('Raise request', 'Créer une demande')}</Button></td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </Panel>

        <Panel title={t('Purchase requests', 'Demandes d’achat')} actions={<Button size="sm" onClick={() => open(requestForm())}>{t('New request', 'Nouvelle demande')}</Button>}>
          {actionError && <p role="alert" className="text-sm text-red-700 mb-3">{actionError}</p>}
          {procurement.loading ? <p className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p> : requisitions.length === 0 ? (
            <EmptyState title={t('No purchase request yet', 'Aucune demande d’achat')} body={t('Raise one from a reorder suggestion or with New request.', 'Créez-en une depuis une suggestion ou avec Nouvelle demande.')} />
          ) : (
            <Table label={t('Purchase requests', 'Demandes d’achat')} data-testid="procurement-requests">
              <thead><tr><th scope="col">{t('Item', 'Article')}</th><th scope="col">{t('Quantity', 'Quantité')}</th><th scope="col">{t('Supplier', 'Fournisseur')}</th><th scope="col">{t('Order no.', 'N° de commande')}</th><th scope="col">{t('Requested', 'Demandée le')}</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col"><span className="sr-only">{t('Next step', 'Étape suivante')}</span></th></tr></thead>
              <tbody>
                {requisitions.map((r) => (
                  <tr key={r.id}>
                    <td>{r.title}</td>
                    <td className="tabular-nums">{dataText(r, 'quantity')} {dataText(r, 'unit')}</td>
                    <td>{dataText(r, 'supplier') || '—'}</td>
                    <td>{dataText(r, 'poReference') || '—'}</td>
                    <td>{dataText(r, 'requestedOn') || day(r.createdAt)}</td>
                    <td><Badge tone={STATUS_TONE[r.status] ?? 'neutral'}>{label(r.status)}</Badge></td>
                    <td>{stepButton(procurement, r)}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </Panel>

        <Panel title={t('Suppliers', 'Fournisseurs')} actions={isAdmin ? <Button size="sm" tone="plain" onClick={() => open(supplierForm())}>{t('Add supplier', 'Ajouter un fournisseur')}</Button> : undefined}>
          {suppliers.length === 0 ? <EmptyState title={t('No supplier recorded', 'Aucun fournisseur enregistré')} /> : (
            <Table label={t('Suppliers', 'Fournisseurs')}>
              <thead><tr><th scope="col">{t('Supplier', 'Fournisseur')}</th><th scope="col">{t('Contact', 'Contact')}</th><th scope="col">{t('Phone', 'Téléphone')}</th><th scope="col">{t('Supplies', 'Fournitures')}</th></tr></thead>
              <tbody>
                {suppliers.map((s) => (
                  <tr key={s.id}><td>{s.title}</td><td>{dataText(s, 'contact') || '—'}</td><td>{dataText(s, 'phone') || '—'}</td><td>{dataText(s, 'supplies') || '—'}</td></tr>
                ))}
              </tbody>
            </Table>
          )}
        </Panel>
      </div>
    );
  };

  const equipmentView = () => {
    const pmOverdue = assets.filter((a) => dueState(dataText(a, 'nextPm')) === 'overdue').length;
    const calSoon = assets.filter((a) => ['overdue', 'due_soon'].includes(dueState(dataText(a, 'calibrationDue')))).length;
    const openTickets = tickets.filter((x) => x.status !== 'back_in_service');
    const dueBadge = (d: string) => {
      const s = dueState(d);
      const txt = s === 'overdue' ? t('Overdue', 'En retard') : s === 'due_soon' ? t('Due soon', 'Bientôt') : s === 'ok' ? t('Planned', 'Planifié') : t('Not set', 'Non défini');
      return <span className="inline-flex items-center gap-2">{d || '—'} <Badge tone={DUE_TONE[s]}>{txt}</Badge></span>;
    };
    return (
      <div className="space-y-6">
        {modeNote(equipment.mode, equipment.loadError)}
        <StatGrid ariaLabel={t('Equipment summary', 'Synthèse des équipements')} items={[
          { id: 'assets', label: t('Registered equipment', 'Équipements enregistrés'), value: assets.length, icon: Wrench },
          { id: 'pm', label: t('Maintenance overdue', 'Maintenance en retard'), value: pmOverdue, icon: CalendarClock, tone: pmOverdue ? 'danger' : 'ok' },
          { id: 'cal', label: t('Calibration due within 30 days', 'Étalonnage sous 30 jours'), value: calSoon, icon: Gauge, tone: calSoon ? 'warn' : 'ok' },
          { id: 'tickets', label: t('Open breakdowns', 'Pannes ouvertes'), value: openTickets.length, icon: Hammer, tone: openTickets.length ? 'warn' : 'ok' },
        ]} />

        <Panel title={t('Equipment register', 'Registre des équipements')} actions={<Button size="sm" onClick={() => open(assetForm())}>{t('Add equipment', 'Ajouter un équipement')}</Button>}>
          {equipment.loading ? <p className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p> : assets.length === 0 ? (
            <EmptyState title={t('No equipment registered', 'Aucun équipement enregistré')} />
          ) : (
            <Table label={t('Equipment register', 'Registre des équipements')}>
              <thead><tr><th scope="col">{t('Asset tag', 'N° d’inventaire')}</th><th scope="col">{t('Equipment', 'Équipement')}</th><th scope="col">{t('Location', 'Emplacement')}</th><th scope="col">{t('Last maintenance', 'Dernière maintenance')}</th><th scope="col">{t('Next maintenance', 'Prochaine maintenance')}</th><th scope="col">{t('Calibration due', 'Étalonnage prévu')}</th><th scope="col"><span className="sr-only">{t('Action', 'Action')}</span></th></tr></thead>
              <tbody>
                {assets.map((a) => (
                  <tr key={a.id}>
                    <td className="font-mono">{dataText(a, 'assetTag')}</td>
                    <td>{a.title}</td>
                    <td>{dataText(a, 'location')}</td>
                    <td>{dataText(a, 'lastPm') || '—'}</td>
                    <td>{dueBadge(dataText(a, 'nextPm'))}</td>
                    <td>{dueBadge(dataText(a, 'calibrationDue'))}</td>
                    <td><Button size="sm" tone="plain" onClick={() => open(ticketForm(a))}>{t('Report breakdown', 'Signaler une panne')}</Button></td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </Panel>

        <Panel title={t('Breakdown tickets', 'Tickets de panne')} actions={<Button size="sm" tone="plain" onClick={() => open(ticketForm())}>{t('Report breakdown', 'Signaler une panne')}</Button>}>
          {actionError && <p role="alert" className="text-sm text-red-700 mb-3">{actionError}</p>}
          {tickets.length === 0 ? <EmptyState title={t('No breakdown reported', 'Aucune panne signalée')} /> : (
            <Table label={t('Breakdown tickets', 'Tickets de panne')}>
              <thead><tr><th scope="col">{t('Equipment', 'Équipement')}</th><th scope="col">{t('Fault', 'Panne')}</th><th scope="col">{t('Reported', 'Signalée le')}</th><th scope="col">{t('Status', 'Statut')}</th><th scope="col"><span className="sr-only">{t('Next step', 'Étape suivante')}</span></th></tr></thead>
              <tbody>
                {tickets.map((x) => (
                  <tr key={x.id}>
                    <td>{x.title}</td><td>{dataText(x, 'fault')}</td><td>{dataText(x, 'reportedOn') || day(x.createdAt)}</td>
                    <td><Badge tone={STATUS_TONE[x.status] ?? 'neutral'}>{label(x.status)}</Badge></td>
                    <td>{stepButton(equipment, x)}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </Panel>
      </div>
    );
  };

  const views: { value: View; label: string }[] = [
    ...(canProcure ? [{ value: 'procurement' as View, label: t('Procurement', 'Achats') }] : []),
    ...(isAdmin ? [{ value: 'equipment' as View, label: t('Biomedical equipment', 'Équipements biomédicaux') }] : []),
  ];

  return (
    <Page lang={language} data-testid="procurement-biomed">
      <PageHeader
        title={isAdmin ? t('Procurement and equipment', 'Achats et équipements') : t('Procurement', 'Achats')}
        subtitle={t('Purchase requests, suppliers, reorder levels and equipment maintenance.', 'Demandes d’achat, fournisseurs, seuils de réapprovisionnement et maintenance des équipements.')}
      />
      {views.length > 1 && <Segmented value={view} onChange={setView} options={views} label={t('Section', 'Section')} />}
      {view === 'procurement' && canProcure && procurementView()}
      {view === 'equipment' && isAdmin && equipmentView()}

      <datalist id="ops-suppliers">{supplierNames.map((n) => <option key={n} value={n} />)}</datalist>
      <datalist id="ops-assets">{assets.map((a) => <option key={a.id} value={`${a.title} (${dataText(a, 'assetTag')})`} />)}</datalist>

      {form && (
        <Dialog title={t(form.title[0], form.title[1])} onClose={() => setForm(null)} onSubmit={submit} size="md" closeLabel={t('Close', 'Fermer')}>
          <div className="grid gap-3">
            {form.fields.map((f) => (
              <Field key={f.key} label={t(f.en, f.fr)} required={f.required}>
                <input
                  aria-label={t(f.en, f.fr)}
                  className={controlCls}
                  type={f.type ?? 'text'}
                  inputMode={f.type === 'number' ? 'decimal' : undefined}
                  list={f.list}
                  value={values[f.key] ?? ''}
                  onChange={(e) => setValues((v) => ({ ...v, [f.key]: e.target.value }))}
                />
              </Field>
            ))}
            {formError && <p role="alert" className="text-sm text-red-700">{formError}</p>}
          </div>
          <DialogActions>
            <Button tone="plain" onClick={() => setForm(null)}>{t('Cancel', 'Annuler')}</Button>
            <Button type="submit" busy={busy}>{t('Save', 'Enregistrer')}</Button>
          </DialogActions>
        </Dialog>
      )}
    </Page>
  );
};

export default ProcurementBiomedHub;
