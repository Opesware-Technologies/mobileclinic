/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Radiology & imaging worklist: the ONE place where imaging studies are ordered (walk-in) and reported.
 * The laboratory (specimens, results, release) lives in LabManagementDashboard; this screen has no lab or specimen actions.
 * DataSource switch: flag api.diagnostics OFF => offline engine exactly as before; ON => typed diagnostics client, writes never fall back offline.
 * Developed by Opes Health Systems
 */

import React, { useId, useState } from 'react';
import { Plus, X } from 'lucide-react';
import type { Language, RadiologyStudy } from '../types/index.ts';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { useDiagnosticsSource } from '../api/diagnosticsSource';
import { toProblemInfo } from '../api/apiCommon';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui/index.tsx';
import { Page, Panel, Segmented, StatGrid, StatTile, Toolbar } from './ui/page.tsx';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list.tsx';

interface LabImagingWorkflowProps {
  language: Language;
  onDataMutated?: () => void;
}

type StudyRow = RadiologyStudy & { patientName?: string };
type StatusFilter = 'all' | 'pending' | 'reported';

const fieldCls = `${controlCls} h-10`;

const MODALITY: Record<RadiologyStudy['type'], { en: string; fr: string }> = {
  xray: { en: 'X-ray', fr: 'Radiographie' },
  ultrasound: { en: 'Ultrasound', fr: 'Échographie' },
  ct: { en: 'CT scan', fr: 'Scanner' },
  mri: { en: 'MRI', fr: 'IRM' },
};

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

export const LabImagingWorkflow: React.FC<LabImagingWorkflowProps> = ({ language, onDataMutated }) => {
  const fr = language === 'fr';
  const tr = (en: string, french: string) => (fr ? french : en);
  const source = useDiagnosticsSource();
  const apiMode = source.mode === 'api';
  const [actionError, setActionError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const runApiWrite = async (label: string, fn: () => Promise<unknown>): Promise<boolean> => {
    setBusy(true);
    try { await fn(); setActionError(null); onDataMutated?.(); return true; }
    catch (err) { setActionError(`${label}: ${toProblemInfo(err).message}`); return false; }
    finally { setBusy(false); }
  };
  const patients = apiMode ? [] : offlineDb.getPatients();
  const radiologyStudies: StudyRow[] = source.radiologyStudies ?? offlineDb.getRadiologyStudies();
  const pendingCount = radiologyStudies.filter((s) => s.status !== 'completed').length;
  const reportedCount = radiologyStudies.length - pendingCount;

  // Radiology modal states
  const [isRadiologyOrderOpen, setIsRadiologyOrderOpen] = useState(false);
  const [radPatientId, setRadPatientId] = useState(patients[0]?.id || 'p-101');
  const [radType, setRadType] = useState<'xray' | 'ultrasound' | 'ct' | 'mri'>('xray');
  const [radBodyPart, setRadBodyPart] = useState('Thorax Face (PA)');
  const [radFindings, setRadFindings] = useState('');
  const [radInterpretation, setRadInterpretation] = useState('');
  const [editingRadStudy, setEditingRadStudy] = useState<RadiologyStudy | null>(null);

  // List state (view only): search, status filter, pagination
  const [searchQuery, setSearchQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const debouncedSearch = useDebouncedValue(searchQuery);
  const patientOf = (study: StudyRow) => patients.find((p) => p.id === study.patientId);
  const modalityLabel = (type: RadiologyStudy['type']) => (MODALITY[type] ? MODALITY[type][fr ? 'fr' : 'en'] : String(type));
  const q = debouncedSearch.trim().toLowerCase();
  const filteredStudies = radiologyStudies.filter((study) => {
    const reported = study.status === 'completed';
    if (statusFilter === 'pending' && reported) return false;
    if (statusFilter === 'reported' && !reported) return false;
    if (!q) return true;
    const pat = patientOf(study);
    return [study.id, study.bodyPart, study.type, pat?.fullName, pat?.clinicNumber, study.patientName]
      .some((v) => (v ?? '').toLowerCase().includes(q));
  });
  const pg = usePagination(filteredStudies, { pageSize: 20, resetKey: `${debouncedSearch}|${statusFilter}` });

  const handleCreateRadiologyOrder = (e: React.FormEvent) => {
    e.preventDefault();
    if (!radPatientId || !radBodyPart.trim()) return;
    if (apiMode) {
      if (radFindings.trim() || radInterpretation.trim()) {
        setActionError(tr(
          'The clinical indication cannot be sent with the order: place the order, then use "Record report".',
          'L’indication clinique ne peut pas être envoyée avec la demande : passez la demande, puis utilisez « Saisir le compte rendu ».',
        ));
        return;
      }
      void runApiWrite('Radiology order was not placed', () => source.orderRadiology({ patientId: radPatientId.trim(), studyType: radType, bodyPart: radBodyPart.trim() }))
        .then((ok) => { if (ok) setIsRadiologyOrderOpen(false); });
      return;
    }
    offlineDb.orderRadiology({
      patientId: radPatientId,
      type: radType,
      bodyPart: radBodyPart.trim(),
      findings: radFindings.trim() || 'Acquisition réalisée au service d’imagerie.',
      interpretation: radInterpretation.trim() || undefined,
    });
    setIsRadiologyOrderOpen(false);
    setRadFindings('');
    setRadInterpretation('');
    onDataMutated?.();
  };

  const handleSaveRadiologyReport = (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingRadStudy) return;
    if (apiMode) {
      void runApiWrite('Radiology report was not saved', () => source.completeRadiology(editingRadStudy.id, radFindings.trim(), radInterpretation.trim()))
        .then((ok) => { if (ok) setEditingRadStudy(null); });
      return;
    }
    offlineDb.updateRadiologyStudy(
      editingRadStudy.id,
      radFindings.trim(),
      radInterpretation.trim()
    );
    setEditingRadStudy(null);
    onDataMutated?.();
  };

  const dialogOpen = isRadiologyOrderOpen || !!editingRadStudy;
  const errorBox = actionError && (
    <div role="alert" className="flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
      <span className="min-w-0 break-words">{actionError}</span>
      <button type="button" onClick={() => setActionError(null)} aria-label={tr('Dismiss error', 'Fermer le message')} className="-my-1 -mr-1 inline-flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-md hover:bg-red-100">
        <X className="h-4 w-4" aria-hidden="true" />
      </button>
    </div>
  );
  const cancelLabel = tr('Cancel', 'Annuler');
  const closeLabel = tr('Close', 'Fermer');
  const workingLabel = tr('Working…', 'En cours…');

  return (
    <Page data-testid="radiology-worklist">
      {source.loadError && (
        <div role="alert" className="rounded-lg border border-amber-200 bg-amber-50 px-3 py-2 text-sm text-amber-800">
          {tr(
            `Could not load radiology data from the server (${source.loadError}). Showing the offline copy, which may be out of date.`,
            `Impossible de charger les données de radiologie depuis le serveur (${source.loadError}). La copie hors ligne affichée peut ne pas être à jour.`,
          )}
        </div>
      )}
      {!dialogOpen && errorBox}

      <PageHeader
        title={tr('Radiology worklist', 'Liste de travail radiologie')}
        actions={
          <Button
            onClick={() => {
              if (apiMode) setRadPatientId('');
              else if (patients.length > 0) setRadPatientId(patients[0].id);
              setIsRadiologyOrderOpen(true);
            }}
          >
            <Plus className="h-4 w-4" aria-hidden="true" />
            {tr('Order imaging study', 'Demander un examen')}
          </Button>
        }
      />

      <div data-testid="radiology-counts">
        <StatGrid>
          <StatTile label={tr('Awaiting report', 'En attente de compte rendu')} value={pendingCount} tone={pendingCount > 0 ? 'warn' : 'neutral'} />
          <StatTile label={tr('Reported', 'Comptes rendus faits')} value={reportedCount} />
          <StatTile label={tr('All studies', 'Tous les examens')} value={radiologyStudies.length} />
        </StatGrid>
      </div>

      <Segmented<StatusFilter>
        label={tr('Report status', 'État du compte rendu')}
        value={statusFilter}
        onChange={setStatusFilter}
        options={[
          { value: 'all', label: tr('All', 'Tous') },
          { value: 'pending', label: tr('Awaiting report', 'En attente') },
          { value: 'reported', label: tr('Reported', 'Rendus') },
        ]}
      />

      <Panel>
        <Toolbar>
          <SearchInput
            value={searchQuery}
            onChange={setSearchQuery}
            label={tr('Search studies', 'Rechercher un examen')}
            placeholder={tr('Search by patient, body region or study number', 'Rechercher par patient, région ou numéro d’examen')}
          />
        </Toolbar>

        {filteredStudies.length === 0 ? (
          <EmptyState
            title={tr('No imaging studies match.', 'Aucun examen ne correspond.')}
            action={(searchQuery || statusFilter !== 'all') ? (
              <Button tone="plain" onClick={() => { setSearchQuery(''); setStatusFilter('all'); }}>{tr('Clear filters', 'Effacer les filtres')}</Button>
            ) : undefined}
          />
        ) : (
          <Table label={tr('Imaging studies', 'Examens d’imagerie')}>
            <thead>
              <tr>
                <th scope="col">{tr('Study', 'Examen')}</th>
                <th scope="col">{tr('Patient', 'Patient')}</th>
                <th scope="col">{tr('Ordered', 'Demandé le')}</th>
                <th scope="col">{tr('Status', 'État')}</th>
                <th scope="col">{tr('Findings / impression', 'Constatations / conclusion')}</th>
                <th scope="col" className="text-right">{tr('Action', 'Action')}</th>
              </tr>
            </thead>
            <tbody>
              {pg.pageItems.map((study) => {
                const pat = patientOf(study);
                const reported = study.status === 'completed';
                return (
                  <tr key={study.id} className="align-top">
                    <td className="min-w-44">
                      <div className="flex items-start gap-3">
                        {study.imageUrl && (
                          <img src={study.imageUrl} alt={study.bodyPart} className="h-10 w-10 shrink-0 rounded-md border border-slate-200 bg-slate-900 object-cover" />
                        )}
                        <div className="min-w-0">
                          <div className="font-medium text-slate-900">{study.bodyPart}</div>
                          <div className="text-xs text-slate-500">{modalityLabel(study.type)} · {study.id}</div>
                        </div>
                      </div>
                    </td>
                    <td className="min-w-40">
                      <div className="text-slate-900">{pat?.fullName || study.patientName || tr('Unknown patient', 'Patient inconnu')}</div>
                      {pat?.clinicNumber && <div className="text-xs text-slate-500">{pat.clinicNumber}</div>}
                    </td>
                    <td className="whitespace-nowrap tabular-nums text-slate-600">{new Date(study.orderedAt).toLocaleDateString()}</td>
                    <td>
                      <Badge tone={reported ? 'ok' : 'warn'}>{reported ? tr('Reported', 'Rendu') : tr('Awaiting report', 'En attente')}</Badge>
                    </td>
                    <td className="max-w-xs text-slate-600">
                      {study.findings && (
                        <div className="line-clamp-2 text-xs" title={study.findings}>
                          <span className="font-medium text-slate-700">{tr('Findings', 'Constatations')}:</span> {study.findings}
                        </div>
                      )}
                      <div className="line-clamp-2" title={study.interpretation || undefined}>
                        {study.interpretation || <span className="text-slate-400">{tr('Awaiting radiologist review', 'En attente de lecture par le radiologue')}</span>}
                      </div>
                    </td>
                    <td className="text-right">
                      <Button
                        size="sm"
                        tone={study.interpretation ? 'plain' : 'primary'}
                        className="whitespace-nowrap"
                        onClick={() => {
                          setEditingRadStudy(study);
                          setRadFindings(study.findings || '');
                          setRadInterpretation(study.interpretation || '');
                        }}
                      >
                        {study.interpretation ? tr('Update report', 'Modifier le compte rendu') : tr('Record report', 'Saisir le compte rendu')}
                      </Button>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </Table>
        )}
        <Pagination {...pg.bar} language={language} />
      </Panel>

      {/* Order new imaging study */}
      {isRadiologyOrderOpen && (
        <Dialog title={tr('Order imaging study', 'Demander un examen d’imagerie')} closeLabel={closeLabel} onClose={() => setIsRadiologyOrderOpen(false)}>
          <form onSubmit={handleCreateRadiologyOrder} className="space-y-4">
            <FormField label={apiMode ? tr('Patient ID', 'Identifiant du patient') : tr('Patient', 'Patient')} required>
              {(p) => apiMode ? (
                <input {...p} aria-label="Radiology patient ID" value={radPatientId} onChange={(e) => setRadPatientId(e.target.value)} className={fieldCls} />
              ) : (
                <select {...p} value={radPatientId} onChange={(e) => setRadPatientId(e.target.value)} className={fieldCls}>
                  {patients.map((pt) => (
                    <option key={pt.id} value={pt.id}>{pt.fullName} ({pt.clinicNumber})</option>
                  ))}
                </select>
              )}
            </FormField>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <FormField label={tr('Modality', 'Modalité')}>
                {(p) => (
                  <select {...p} value={radType} onChange={(e) => setRadType(e.target.value as any)} className={fieldCls}>
                    {(Object.keys(MODALITY) as Array<RadiologyStudy['type']>).map((k) => (
                      <option key={k} value={k}>{modalityLabel(k)}</option>
                    ))}
                  </select>
                )}
              </FormField>
              <FormField label={tr('Body region', 'Région anatomique')} required>
                {(p) => <input {...p} type="text" value={radBodyPart} onChange={(e) => setRadBodyPart(e.target.value)} className={fieldCls} required />}
              </FormField>
            </div>
            <FormField label={tr('Clinical indication', 'Indication clinique')}>
              {(p) => <textarea {...p} rows={2} value={radFindings} onChange={(e) => setRadFindings(e.target.value)} className={controlCls} />}
            </FormField>
            {errorBox}
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setIsRadiologyOrderOpen(false)}>{cancelLabel}</Button>
              <Button type="submit" disabled={busy}>{busy ? workingLabel : tr('Place order', 'Passer la demande')}</Button>
            </div>
          </form>
        </Dialog>
      )}

      {/* Record or update the radiology report */}
      {editingRadStudy && (
        <Dialog
          title={`${tr('Radiology report', 'Compte rendu de radiologie')} · ${modalityLabel(editingRadStudy.type)}, ${editingRadStudy.bodyPart}`}
          closeLabel={closeLabel}
          onClose={() => setEditingRadStudy(null)}
        >
          <form onSubmit={handleSaveRadiologyReport} className="space-y-4">
            {editingRadStudy.imageUrl && (
              <img src={editingRadStudy.imageUrl} alt={editingRadStudy.bodyPart} className="max-h-64 w-full rounded-lg border border-slate-200 bg-slate-900 object-contain" />
            )}
            <FormField label={tr('Findings', 'Constatations')} required>
              {(p) => <textarea {...p} rows={3} value={radFindings} onChange={(e) => setRadFindings(e.target.value)} className={controlCls} required />}
            </FormField>
            <FormField label={tr('Impression', 'Conclusion')} required>
              {(p) => <textarea {...p} rows={2} value={radInterpretation} onChange={(e) => setRadInterpretation(e.target.value)} className={controlCls} required />}
            </FormField>
            {errorBox}
            <div className="flex flex-wrap justify-end gap-2 pt-2">
              <Button tone="plain" onClick={() => setEditingRadStudy(null)}>{cancelLabel}</Button>
              <Button type="submit" disabled={busy}>{busy ? workingLabel : tr('Save report', 'Enregistrer le compte rendu')}</Button>
            </div>
          </form>
        </Dialog>
      )}
    </Page>
  );
};
