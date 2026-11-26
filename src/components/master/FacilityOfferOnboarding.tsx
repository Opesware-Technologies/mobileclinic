/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * "What do you offer?": the facility onboarding step that runs once the facility exists and its administrator is signed in.
 * Two ways in: pick drugs / lab tests / imaging / services from the platform master catalogue as you type, or import an existing
 * Excel/CSV list that is reconciled against the master catalogue and reviewed row by row. Free text only via "Propose" (pending review).
 * Flag api.revenue_cycle OFF: an explanation only.
 */
import React, { useMemo, useState } from 'react';
import { ClipboardList } from 'lucide-react';
import type { AppRole } from '../../types/index.ts';
import { Button, EmptyState, PageHeader, Table } from '../ui';
import { Page, Panel, Segmented } from '../ui/page';
import { Pagination, usePagination } from '../ui/list';
import { useModuleApi } from '../../api/moduleSource';
import { collectAll } from '../../api/apiCommon';
import { usePolling } from '../../api/usePolling';
import { createWorkflowApi } from '../../api/workflowApi';
import { createMasterCatalogueApi, kindForMasterType, MASTER_ITEM_TYPES, type LinkedCatalogueItem, type MasterItemType } from '../../api/masterCatalogueApi';
import { anyRole, effectiveRoles } from '../../auth/effectiveRoles';
import { mcT, TYPE_LABEL_PLURAL } from '../../i18n/masterCatalogue';
import { CatalogueAddBar } from './CatalogueAddBar';
import { ImportFromFile } from './ImportReviewTable';
import { MasterStatusBadge } from './MasterItemPicker';

type Mode = 'pick' | 'import';

export const FacilityOfferOnboarding: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: string; onFinish?: () => void }> = ({ role, roles, language = 'en', onFinish }) => {
  const t = mcT(language);
  const workflow = useModuleApi('revenue_cycle', createWorkflowApi);
  const master = useModuleApi('revenue_cycle', createMasterCatalogueApi);
  const mayManage = anyRole(effectiveRoles(role, roles), (r) => r === 'admin');
  const [mode, setMode] = useState<Mode>('pick');
  const [type, setType] = useState<MasterItemType>('drug');
  const [note, setNote] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useMemo(() => () => (workflow ? collectAll((cursor) => workflow.listCatalogue({ kind: kindForMasterType(type), cursor, limit: 200 })) : Promise.resolve([])), [workflow, type]);
  const poll = usePolling(load, { baseMs: 120_000 });
  const items = (poll.data ?? []) as LinkedCatalogueItem[];
  const taken = useMemo(() => new Set(items.map((i) => i.masterItemId).filter((x): x is string => !!x)), [items]);
  const pager = usePagination(items, { pageSize: 10, resetKey: type });

  return (
    <Page narrow lang={language} data-testid="facility-offer">
      <PageHeader title={t('What do you offer?')} subtitle={t('Pick what your facility provides from the shared catalogue, or import your existing list.')}
        actions={onFinish && <Button onClick={onFinish}>{t('Done')}</Button>} />
      {(!workflow || !master) ? (
        <Panel><p role="status" className="text-sm text-slate-700">{t('The server catalogue is not enabled for this facility yet.')}</p></Panel>
      ) : !mayManage ? (
        <Panel><p role="note" className="text-sm text-slate-700">{t('Only an administrator can change the catalogue.')}</p></Panel>
      ) : (
        <>
          <Segmented<Mode> label={t('What do you offer?')} value={mode} onChange={setMode}
            options={[{ value: 'pick', label: t('Pick from the catalogue') }, { value: 'import', label: t('Import from Excel') }]} />
          {mode === 'pick' ? (
            <Panel>
              <div className="flex flex-col gap-4">
                <Segmented<MasterItemType> label={t('Type')} value={type} onChange={(v) => { setType(v); setNote(null); setError(null); }}
                  options={MASTER_ITEM_TYPES.map((v) => ({ value: v, label: t(TYPE_LABEL_PLURAL[v]) }))} />
                <CatalogueAddBar master={master} workflow={workflow} type={type} takenIds={taken} language={language}
                  onChanged={(m) => { setError(null); setNote(m); poll.refresh(); }} onError={(m) => { setNote(null); setError(m); }} />
                {note && <p role="status" className="text-sm text-emerald-800">{note}</p>}
                {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
                <h2 className="text-base font-semibold text-slate-900">{t('Your list')} <span className="text-slate-500 font-normal tabular-nums">({items.length})</span></h2>
                {items.length === 0 ? <EmptyState icon={<ClipboardList className="w-6 h-6" />} title={t('Nothing added yet.')} /> : (
                  <>
                    <Table label={t('Your list')}>
                      <thead><tr><th scope="col">{t('Name')}</th><th scope="col">{t('Catalogue match')}</th><th scope="col">{t('Status')}</th></tr></thead>
                      <tbody>
                        {pager.pageItems.map((it) => (
                          <tr key={it.id} data-testid="offer-row">
                            <td className="text-slate-900">{it.name}<span className="block text-xs text-slate-500">{it.code}</span></td>
                            <td className="text-slate-600">{it.masterName ?? '-'}</td>
                            <td><MasterStatusBadge status={it.masterStatus} language={language} /></td>
                          </tr>
                        ))}
                      </tbody>
                    </Table>
                    <Pagination {...pager.bar} language={language} />
                  </>
                )}
              </div>
            </Panel>
          ) : (
            <Panel>
              <ImportFromFile api={master} language={language} onDone={() => poll.refresh()} />
            </Panel>
          )}
        </>
      )}
    </Page>
  );
};
