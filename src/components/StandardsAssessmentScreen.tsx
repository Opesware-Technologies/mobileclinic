/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * ONE generic screen for every "standards pack" module (module list generated from the OpenAPI spec, see standardsApi.ts). The module picker
 * lists only modules whose api.<module> flag is ON AND whose server role list lets this account read them (STANDARDS_ROLES); with none the
 * screen shows an explanatory empty state and sends no standards request. Record / review / rule settings follow the per-module server roles. Per module: the published rules
 * (rule, standard, edition, citation), an assessment form built from the chosen rule's input names, the server's score / band / flags / rule
 * edition, review with If-Match (a note is required when the assessment has flags), and (admin only) clinic rule parameters with If-Match.
 * The screen never computes a score; refusals (403/409/412/422) are shown readably; creates reuse their Idempotency-Key while the same input is
 * retried. WCAG 2.2 AA: every control has a visible label, status is text (not colour only), results are announced via role=status/alert.
 */
import React, { useCallback, useEffect, useId, useMemo, useState } from 'react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi, useApiRead, useIdempotentWrite } from '../api/moduleSource';
import { toProblemInfo } from '../api/apiCommon';
import { registerProblemText } from '../api/registerProblem';
import {
  type Assessment, type InputValue, type RuleConfig, type StandardsModuleDef, type StandardsRule,
  canConfigureStandardsModule, canReadStandardsModule, canReviewStandardsModule, canWriteStandardsModule, createStandardsApi, ruleOf,
} from '../api/standardsApi';
import { EmptyState, PageHeader } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { useEnabledStandardsModules } from '../api/useStandardsModules';
import { getActiveFacility } from '../api/activeFacility';
import { registerModuleName, type RegLanguage } from '../i18n/registerScreens';
import { standardsT } from '../i18n/standardsScreens';
import { effectiveRoles } from '../auth/effectiveRoles';

type Tab = 'standards' | 'assessments' | 'settings';
type Kind = 'number' | 'boolean' | 'string';
const KIND_LABEL: Record<Kind, string> = { number: 'Number', boolean: 'Yes / no', string: 'Text' };
const field = 'border border-slate-300 rounded-lg px-2 py-1.5 min-h-[36px] bg-white text-sm';
const btn = 'px-3 py-1.5 min-h-[36px] rounded-lg bg-[#1d4f91] text-white hover:bg-[#173f75] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-900 disabled:opacity-60';

const LOCAL_FR: Record<string, string> = {
  'No standards module is available for your role.': 'Aucun module de normes n’est disponible pour votre rôle.',
  'Standards modules appear here when the clinic switches them on and your role may use them. Ask an administrator if you expect one.':
    'Les modules de normes apparaissent ici lorsque la clinique les active et que votre rôle peut les utiliser. Demandez à un administrateur si vous en attendez un.',
  'Record and review assessments against published clinical and operational standards.': 'Enregistrer et revoir des évaluations selon les normes cliniques et opérationnelles publiées.',
  'You can record assessments here; a clinician reviews them.': 'Vous pouvez enregistrer des évaluations ici ; un clinicien les revoit.',
  'Loading…': 'Chargement…',
};
const local = (language: RegLanguage, s: string) => (language === 'fr' ? LOCAL_FR[s] ?? s : s);

export const StandardsAssessmentScreen: React.FC<{ role: AppRole; roles?: readonly AppRole[]; language?: RegLanguage }> = ({ role, roles, language = 'en' }) => {
  const rs = effectiveRoles(role, roles);
  const t = useMemo(() => standardsT(language), [language]);
  const enabled = useEnabledStandardsModules();
  // Only the modules this account may read on the server (no "role cannot open" dead end, no 403 on every request).
  const modules = useMemo(() => enabled.filter((m) => canReadStandardsModule(m.module, rs)), [enabled, rs]);
  const [moduleKey, setModuleKey] = useState<string>('');
  const def = modules.find((m) => m.module === moduleKey) ?? modules[0];
  const pickerId = useId();
  return (
    <Page data-testid="standards-screen" lang={language}>
      <PageHeader title={t('Standards assessments')} subtitle={local(language, 'Record and review assessments against published clinical and operational standards.')}
        actions={def ? (
          <div className="flex items-center gap-2 text-sm">
            <label htmlFor={`${pickerId}-m`} className="font-medium text-slate-700">{t('Module')}</label>
            <select id={`${pickerId}-m`} value={def.module} onChange={(e) => setModuleKey(e.target.value)} className={field}>
              {modules.map((m) => <option key={m.module} value={m.module}>{registerModuleName(m.module, language)}</option>)}
            </select>
          </div>
        ) : undefined} />
      {def ? (
        <ModulePanel key={def.module} def={def} roles={rs} language={language} />
      ) : (
        <EmptyState
          title={local(language, 'No standards module is available for your role.')}
          body={local(language, 'Standards modules appear here when the clinic switches them on and your role may use them. Ask an administrator if you expect one.')}
        />
      )}
    </Page>
  );
};

const ModulePanel: React.FC<{ def: StandardsModuleDef; roles: readonly AppRole[]; language: RegLanguage }> = ({ def, roles, language }) => {
  const t = useMemo(() => standardsT(language), [language]);
  const api = useModuleApi(def.module, (c) => createStandardsApi(c, def));
  const pack = useApiRead(api, async (a) => [await a.standards()]);
  const [tab, setTab] = useState<Tab>('standards');
  const [reloadKey, setReloadKey] = useState(0);
  const mayWrite = canWriteStandardsModule(def.module, roles);
  const mayReview = canReviewStandardsModule(def.module, roles);
  const mayConfig = canConfigureStandardsModule(def.module, roles) && def.ruleConfig;
  if (!api) return null;
  const data = pack.items?.[0];
  const rules = data?.items ?? [];
  const tabs: Tab[] = mayConfig ? ['standards', 'assessments', 'settings'] : ['standards', 'assessments'];
  const tabLabel: Record<Tab, string> = { standards: 'Standards', assessments: 'Assessments', settings: 'Rule settings' };
  return (
    <div className="space-y-4">
      {pack.loadError && <div role="alert" className="p-3 rounded-xl border border-red-300 bg-red-50 text-sm text-red-900">{t('Could not load: {x}', pack.loadError)}</div>}
      {data?.banner && <p role="note" className="p-3 rounded-xl border border-amber-200 bg-amber-50 text-sm text-amber-900">{data.banner}</p>}
      {!mayWrite && !mayReview && <p role="note" className="text-sm p-3 rounded-xl border border-slate-200 bg-slate-50 text-slate-700">{t('Read-only: your role can view assessments but cannot record or review them.')}</p>}
      {mayWrite && !mayReview && <p role="note" className="text-sm p-3 rounded-xl border border-slate-200 bg-slate-50 text-slate-700">{local(language, 'You can record assessments here; a clinician reviews them.')}</p>}
      <Segmented label={t('Standards assessments')} value={tab} onChange={setTab} options={tabs.map((k) => ({ value: k, label: t(tabLabel[k]) }))} />
      <Panel role="tabpanel" aria-label={t(tabLabel[tab])} className="text-sm">
        {pack.loading && tab === 'standards' ? <p role="status" className="text-slate-500">{local(language, 'Loading…')}</p> : null}
        {tab === 'standards' && <RulesTable rules={rules} t={t} />}
        {tab === 'assessments' && <Assessments def={def} api={api} rules={rules} mayWrite={mayWrite} mayReview={mayReview} t={t} reloadKey={reloadKey} onChanged={() => setReloadKey((n) => n + 1)} />}
        {tab === 'settings' && <Settings def={def} api={api} rules={rules} configs={data?.configs ?? []} t={t} onSaved={pack.reload} />}
      </Panel>
    </div>
  );
};

type T = ReturnType<typeof standardsT>;
type Api = NonNullable<ReturnType<typeof createStandardsApi>>;

const RulesTable: React.FC<{ rules: StandardsRule[]; t: T }> = ({ rules, t }) => (
  <div className="overflow-x-auto">
    <table className="w-full text-left text-xs">
      <caption className="sr-only">{t('Standards')}</caption>
      <thead><tr>{['Rule', 'Standard', 'Edition', 'Citation'].map((h) => <th key={h} scope="col" className="p-1">{t(h)}</th>)}</tr></thead>
      <tbody>
        {rules.map((r) => (
          <tr key={r.code} className="border-t align-top">
            <th scope="row" className="p-1 font-medium"><span>{r.title}</span> <span className="font-mono text-slate-600">({r.code})</span></th>
            <td className="p-1">{r.standard}</td><td className="p-1">{r.edition}</td><td className="p-1">{r.citation}</td>
          </tr>
        ))}
      </tbody>
    </table>
  </div>
);

function parseValue(kind: Kind, raw: string): InputValue | undefined | typeof NaN {
  if (raw.trim() === '') return undefined;
  if (kind === 'number') return Number(raw);
  if (kind === 'boolean') return raw === 'true';
  return raw;
}

const Assessments: React.FC<{ def: StandardsModuleDef; api: Api; rules: StandardsRule[]; mayWrite: boolean; mayReview: boolean; t: T; reloadKey: number; onChanged: () => void }> = ({ def, api, rules, mayWrite, mayReview, t, reloadKey, onChanged }) => {
  const [facility, setFacility] = useState(() => getActiveFacility() ?? '');
  const [ruleCode, setRuleCode] = useState('');
  const [subject, setSubject] = useState('');
  const [values, setValues] = useState<Record<string, string>>({});
  const kinds = (['number', 'boolean', 'string'] as Kind[]).filter((k) => !def.inputKinds.length || def.inputKinds.includes(k)); // number first: the usual input
  const [kindOf, setKindOf] = useState<Record<string, Kind>>({});
  const [outcome, setOutcome] = useState<{ tone: 'ok' | 'warn'; text: string } | null>(null);
  const [filterRule, setFilterRule] = useState('');
  const [filterStatus, setFilterStatus] = useState('');
  const [rows, setRows] = useState<Assessment[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [listError, setListError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const write = useIdempotentWrite();
  const rule = rules.find((r) => r.code === ruleCode);
  const kindFor = (name: string): Kind => kindOf[name] ?? kinds[0];
  const fail = (e: unknown) => setOutcome({ tone: 'warn', text: registerProblemText(toProblemInfo(e), t) });

  const load = useCallback((cursor?: string) => {
    setLoading(true);
    api.list({ rule: filterRule, status: filterStatus }, { cursor }).then(
      (p) => { setRows((r) => (cursor ? [...r, ...p.items] : p.items)); setNext(p.nextCursor ?? null); setListError(null); setLoading(false); },
      (e) => { setListError(toProblemInfo(e).message); setLoading(false); },
    );
  }, [api, filterRule, filterStatus]);
  useEffect(() => { load(); }, [load, reloadKey]);

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!facility.trim() || !rule) { setOutcome({ tone: 'warn', text: t('Facility ID and rule are required.') }); return; }
    const inputs: Record<string, InputValue> = {};
    for (const name of rule.inputs) {
      const v = parseValue(kindFor(name), values[name] ?? '');
      if (v === undefined) continue;
      if (typeof v === 'number' && Number.isNaN(v)) { setOutcome({ tone: 'warn', text: t('Enter a valid number for {x}.', name) }); return; }
      inputs[name] = v;
    }
    const input = { facilityId: facility.trim(), rule: rule.code, subject: subject.trim() || undefined, inputs };
    setOutcome(null);
    write(input, (key) => api.create(input, key)).then(() => { setOutcome({ tone: 'ok', text: t('Assessment saved.') }); setValues({}); onChanged(); }, fail);
  };

  return (
    <div className="space-y-4">
      <div aria-live="polite">{outcome && <div role={outcome.tone === 'ok' ? 'status' : 'alert'} className={`p-2 rounded border ${outcome.tone === 'ok' ? 'bg-green-50 border-green-300 text-green-900' : 'bg-red-50 border-red-300 text-red-900'}`}>{outcome.text}</div>}</div>
      {mayWrite && (
        <form onSubmit={submit} aria-label={t('New assessment')} className="space-y-2 p-3 rounded border">
          <h3 className="font-bold">{t('New assessment')}</h3>
          <div className="flex flex-wrap gap-3">
            <label className="flex flex-col gap-1">{t('Facility ID')}<input value={facility} onChange={(e) => setFacility(e.target.value)} className={field} autoComplete="off" /></label>
            <label className="flex flex-col gap-1">{t('Rule')}
              <select value={ruleCode} onChange={(e) => { setRuleCode(e.target.value); setValues({}); }} className={field}>
                <option value="">{t('Choose a rule')}</option>
                {rules.map((r) => <option key={r.code} value={r.code}>{r.title} ({r.code})</option>)}
              </select>
            </label>
            {def.subjectField && (
              <label className="flex flex-col gap-1">{t(def.subjectField === 'patientId' ? 'Patient ID' : 'Subject reference')}
                <input value={subject} maxLength={def.subjectMaxLength ?? undefined} onChange={(e) => setSubject(e.target.value)} className={field} autoComplete="off" /></label>
            )}
          </div>
          {rule && (
            <fieldset className="space-y-2">
              <legend className="font-medium">{t('Inputs')} - {rule.title}</legend>
              <p className="text-xs text-slate-600">{t('Leave a value empty to omit it. The server refuses unknown or out-of-range values.')}</p>
              <div className="flex flex-wrap gap-3">
                {rule.inputs.map((name) => {
                  const k = kindFor(name);
                  return (
                    <div key={name} className="flex flex-col gap-1">
                      <label htmlFor={`in-${name}`} className="font-mono">{name}</label>
                      <div className="flex gap-1">
                        {k === 'boolean' ? (
                          <select id={`in-${name}`} value={values[name] ?? ''} onChange={(e) => setValues({ ...values, [name]: e.target.value })} className={field}>
                            <option value="" /><option value="true">{t('Yes')}</option><option value="false">{t('No')}</option>
                          </select>
                        ) : (
                          <input id={`in-${name}`} type={k === 'number' ? 'number' : 'text'} step="any" value={values[name] ?? ''} onChange={(e) => setValues({ ...values, [name]: e.target.value })} className={field} autoComplete="off" />
                        )}
                        {kinds.length > 1 && (
                          <select aria-label={`${t('Input type')}: ${name}`} value={k} onChange={(e) => { setKindOf({ ...kindOf, [name]: e.target.value as Kind }); setValues({ ...values, [name]: '' }); }} className={field}>
                            {kinds.map((x) => <option key={x} value={x}>{t(KIND_LABEL[x])}</option>)}
                          </select>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            </fieldset>
          )}
          <button type="submit" className={btn}>{t('Save assessment')}</button>
        </form>
      )}
      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1">{t('Filter by rule')}
          <select value={filterRule} onChange={(e) => setFilterRule(e.target.value)} className={field}>
            <option value="">{t('All rules')}</option>{rules.map((r) => <option key={r.code} value={r.code}>{r.code}</option>)}
          </select></label>
        <label className="flex flex-col gap-1">{t('Filter by status')}
          <select value={filterStatus} onChange={(e) => setFilterStatus(e.target.value)} className={field}>
            <option value="">{t('All statuses')}</option><option value="recorded">{t('Recorded')}</option><option value="reviewed">{t('Reviewed')}</option>
          </select></label>
        <button type="button" onClick={() => load()} className={btn}>{t('Refresh')}</button>
      </div>
      {listError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load: {x}', listError)}</div>}
      {loading && <p role="status">{t('Loading…')}</p>}
      {!loading && !listError && rows.length === 0 && <p>{t('Nothing recorded yet.')}</p>}
      <ul className="space-y-2">
        {rows.map((a) => <AssessmentCard key={`${a.id}-${a.version}`} def={def} api={api} a={a} mayReview={mayReview} t={t} onChanged={onChanged} />)}
      </ul>
      {next && <button type="button" onClick={() => load(next)} className={btn}>{t('Load more')}</button>}
    </div>
  );
};

const AssessmentCard: React.FC<{ def: StandardsModuleDef; api: Api; a: Assessment; mayReview: boolean; t: T; onChanged: () => void }> = ({ def, api, a, mayReview, t, onChanged }) => {
  const [note, setNote] = useState('');
  const [msg, setMsg] = useState<{ tone: 'ok' | 'warn'; text: string } | null>(null);
  const noteId = useId();
  const reviewed = a.status === 'reviewed';
  const flagged = a.flags.length > 0;
  const review = () => {
    if (flagged && !note.trim()) { setMsg({ tone: 'warn', text: t('A note is required because this assessment has flags.') }); return; }
    api.review(a.id, a.version, note.trim() || undefined).then(
      () => { setMsg({ tone: 'ok', text: t('Review saved.') }); onChanged(); },
      (e) => setMsg({ tone: 'warn', text: registerProblemText(toProblemInfo(e), t) }),
    );
  };
  return (
    <li className="p-3 rounded border space-y-1" data-testid="standards-assessment">
      <p className="font-bold">{ruleOf(def, a)}</p>
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 text-xs">
        <dt>{t('Score')}</dt><dd>{a.score ?? '-'}</dd>
        <dt>{t('Band')}</dt><dd>{a.band}</dd>
        <dt>{t('Flags')}</dt><dd>{flagged ? a.flags.join(', ') : t('None')}</dd>
        <dt>{t('Rule edition')}</dt><dd>{a.ruleEdition}</dd>
        <dt>{t('Status')}</dt><dd>{t(reviewed ? 'Reviewed' : 'Recorded')}{a.reviewedBy ? ` (${t('Reviewed by')} ${a.reviewedBy})` : ''}</dd>
        <dt>{t('Inputs')}</dt><dd className="font-mono">{Object.entries(a.inputs).map(([k, v]) => `${k}=${String(v)}`).join(', ')}</dd>
        {a.paramsUsed && Object.keys(a.paramsUsed).length > 0 && (<><dt>{t('Parameters in force')}</dt><dd className="font-mono">{Object.entries(a.paramsUsed).map(([k, v]) => `${k}=${v}`).join(', ')}</dd></>)}
      </dl>
      {mayReview && !reviewed && (
        <div className="flex flex-wrap items-end gap-2">
          <label htmlFor={noteId} className="flex flex-col gap-1">{t('Review note')}{flagged ? ' *' : ''}
            <textarea id={noteId} value={note} onChange={(e) => setNote(e.target.value)} maxLength={2000} required={flagged} aria-required={flagged} rows={2} className={field} /></label>
          <button type="button" onClick={review} className={btn}>{t('Mark as reviewed')}</button>
        </div>
      )}
      <div aria-live="polite">{msg && <p role={msg.tone === 'ok' ? 'status' : 'alert'} className={msg.tone === 'ok' ? 'text-green-800' : 'text-red-800'}>{msg.text}</p>}</div>
    </li>
  );
};

const Settings: React.FC<{ def: StandardsModuleDef; api: Api; rules: StandardsRule[]; configs: RuleConfig[]; t: T; onSaved: () => void }> = ({ api, rules, configs, t, onSaved }) => {
  const withParams = rules.filter((r) => (r.params?.length ?? 0) > 0);
  if (withParams.length === 0) return <p>{t('This rule has no clinic parameters.')}</p>;
  return (
    <div className="space-y-3">
      <p className="text-xs text-slate-600">{t('Clinic parameters for this rule. Values are text (numbers as text). Admin only.')}</p>
      {withParams.map((r) => <RuleSettings key={`${r.code}-${configs.find((c) => c.ruleCode === r.code)?.version ?? 0}`} api={api} rule={r} config={configs.find((c) => c.ruleCode === r.code)} t={t} onSaved={onSaved} />)}
    </div>
  );
};

const RuleSettings: React.FC<{ api: Api; rule: StandardsRule; config?: RuleConfig; t: T; onSaved: () => void }> = ({ api, rule, config, t, onSaved }) => {
  const [vals, setVals] = useState<Record<string, string>>(() => ({ ...(config?.params ?? {}) }));
  const [msg, setMsg] = useState<{ tone: 'ok' | 'warn'; text: string } | null>(null);
  const save = (e: React.FormEvent) => {
    e.preventDefault();
    const params = Object.fromEntries(Object.entries(vals).filter(([, v]) => v.trim() !== ''));
    api.setRuleConfig(rule.code, config?.version ?? 0, params).then(
      () => { setMsg({ tone: 'ok', text: t('Parameters saved.') }); onSaved(); },
      (err) => setMsg({ tone: 'warn', text: registerProblemText(toProblemInfo(err), t) }),
    );
  };
  return (
    <form onSubmit={save} aria-label={`${rule.title} (${rule.code})`} className="p-3 rounded border space-y-2">
      <h3 className="font-bold">{rule.title} <span className="font-mono text-slate-600">({rule.code})</span> <span className="text-xs font-normal">{t('Version')} {config?.version ?? 0}</span></h3>
      <div className="flex flex-wrap gap-3">
        {rule.params!.map((p) => (
          <label key={p} className="flex flex-col gap-1"><span className="font-mono">{p}</span>
            <input value={vals[p] ?? ''} placeholder={t('Not set')} onChange={(e) => setVals({ ...vals, [p]: e.target.value })} className={field} autoComplete="off" /></label>
        ))}
      </div>
      <button type="submit" className={btn}>{t('Save parameters')}</button>
      <div aria-live="polite">{msg && <p role={msg.tone === 'ok' ? 'status' : 'alert'} className={msg.tone === 'ok' ? 'text-green-800' : 'text-red-800'}>{msg.text}</p>}</div>
    </form>
  );
};
