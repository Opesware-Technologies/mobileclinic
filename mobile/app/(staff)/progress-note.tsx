import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { canOpen } from '../../src/auth/roles';
import { useI18n } from '../../src/i18n';
import { Avatar, Badge, Button, Field, FormSection, ProblemView, Row, Screen, Section, Segmented, T } from '../../src/ui/components';
import { ConfirmSheet } from '../../src/ui/ConfirmSheet';
import { RequireScreen } from '../../src/ui/nav';
import { space } from '../../src/ui/theme';
import { flowEndpoints, NOTE_TEMPLATES, type NoteTemplate, type ProgressNote } from '../../src/flows/api';
import { patientLabel } from '../../src/flows/display';
import { flowLabel, useFt, type FlowKey } from '../../src/flows/strings';
import { useDraft } from '../../src/flows/useDraft';
import { lengthError } from '../../src/flows/validation';
import { ContinueOnPcSheet, EditingBanner, useEditingLease, useHandoff, useServerAutosave } from '../../src/handoff/ui';
import { useHo } from '../../src/handoff/strings';

const MAX = 4000;
const SECTIONS = [['subjective', 'noteS'], ['objective', 'noteO'], ['assessment', 'noteA'], ['plan', 'noteP']] as const;
type NoteForm = { template: NoteTemplate; subjective: string; objective: string; assessment: string; plan: string };
const EMPTY: NoteForm = { template: 'soap', subjective: '', objective: '', assessment: '', plan: '' };
type Saved = Pick<ProgressNote, 'id' | 'status' | 'version' | 'patientId' | 'patientName' | 'clinicNumber'>;

/**
 * C-15: the doctor's minimal structured progress note on mobile: pick a template, write S / O / A / P (at least one), save it as a draft on the server,
 * then sign it (a signed note is final). Prescribing, orders and referrals stay on the web in this phase.
 * Continue on another device: once the draft is on the server, edits autosave there (If-Match = note version; 412 = changed elsewhere); offline they stay in
 * the encrypted local draft and are pushed on reconnect. "Continue on PC" saves first, then sends the note to a linked PC; noteId opens a draft sent here.
 */
export default function ProgressNoteScreen() {
  const params = useLocalSearchParams<{ patientId?: string; name?: string; mrn?: string; noteId?: string }>();
  const { lang } = useI18n();
  const ft = useFt();
  const { h } = useHo();
  const { api, user } = useApp();
  const fe = flowEndpoints(api);
  const ho = useHandoff();
  const qc = useQueryClient();
  const draft = useDraft<NoteForm>(params.noteId ? `progressNote.id.${params.noteId}` : `progressNote.${params.patientId}`, EMPTY);
  const f = draft.value;
  const key = useRef(newIdempotencyKey());
  const [savedHere, setSaved] = useState<Saved | null>(null);
  const [edited, setEdited] = useState(false);
  const [confirm, setConfirm] = useState(false);
  const [handoff, setHandoff] = useState(false);
  const canHandoff = !!user && canOpen(user.roles, 'handoff');

  // a draft sent from the PC (or reopened): load the server version
  const remote = useQuery({ queryKey: ['noteDraft', params.noteId], queryFn: () => ho.getDraft<NoteForm>('progress_note', params.noteId!), enabled: !!params.noteId });
  const r = remote.data;
  const saved: Saved | null = savedHere ?? (r ? { id: r.id, status: r.status === 'open' ? 'draft' : 'signed', version: r.version, patientId: r.patientId,
    patientName: params.name ?? '', clinicNumber: params.mrn ?? null } : null);
  useEffect(() => {
    if (r && !edited) draft.update(() => ({ ...EMPTY, ...strip(r.form) }));
  }, [r]); // eslint-disable-line react-hooks/exhaustive-deps

  const clean = (v: string) => (v.trim() ? v.trim() : null);
  const body = () => ({ template: f.template, subjective: clean(f.subjective), objective: clean(f.objective), assessment: clean(f.assessment), plan: clean(f.plan) });
  const save = useMutation({
    mutationFn: () => fe.writeProgressNote({ patientId: params.patientId!, ...body() }, key.current),
    onSuccess: (n) => { setSaved(n); setEdited(false); qc.invalidateQueries({ queryKey: ['progressNotes', params.patientId] }); },
  });
  const isDraft = !!saved && saved.status !== 'signed';
  const autosave = useServerAutosave('progress_note', isDraft ? saved!.id : null, saved?.version ?? null, body(), null, edited && isDraft);
  const lease = useEditingLease('progress_note', isDraft ? saved!.id : null);
  const lockedByOther = !!lease.holder;
  const sign = useMutation({
    mutationFn: async () => {
      const v = edited ? await autosave.flush() : autosave.version() ?? saved!.version;
      return fe.signProgressNote(saved!.id, v);
    },
    onSuccess: async (n) => { setSaved(n); setConfirm(false); await draft.clear(); qc.invalidateQueries({ queryKey: ['progressNotes', n.patientId] }); router.back(); },
    onError: () => setConfirm(false),
  });
  const reload = async () => {
    const d = await autosave.reload();
    if (d) { setEdited(false); draft.update(() => ({ ...EMPTY, ...strip(d.form) })); }
  };
  const update = (next: (s: NoteForm) => NoteForm) => { setEdited(true); draft.update(next); };
  /** Continue on PC: the note must be on the server, with the latest text, before it is sent. */
  const beforeSend = async (): Promise<{ id: string; version: number }> => {
    if (!saved) { const n = await save.mutateAsync(); return { id: n.id, version: n.version }; }
    return { id: saved.id, version: edited ? await autosave.flush() : autosave.version() ?? saved.version };
  };

  const any = SECTIONS.some(([k]) => f[k].trim());
  const tooLong = SECTIONS.some(([k]) => f[k].length > MAX);
  const editable = (!saved || isDraft) && !lockedByOther;
  const action = saved
    ? <Button title={ft('sign')} icon="create-outline" onPress={() => setConfirm(true)} disabled={!isDraft || lockedByOther || autosave.state === 'conflict'} busy={sign.isPending} />
    : <Button title={ft('saveDraft')} onPress={() => save.mutate()} disabled={!any || tooLong || !params.patientId} busy={save.isPending} haptic />;
  const name = params.name ?? saved?.patientName;
  const mrn = params.mrn ?? saved?.clinicNumber ?? undefined;
  return (
    <RequireScreen id="progressNoteWrite">
      <Stack.Screen options={{ title: ft('newNote') }} />
      <Screen actionBar={action}>
        <Section title={ft('patient')} right={saved ? <Badge text={saved.status === 'signed' ? ft('signed') : ft('draft')} tone={saved.status === 'signed' ? 'success' : 'warning'} /> : undefined}>
          <Row last leading={<Avatar name={name} />} title={patientLabel(name, mrn)} />
        </Section>
        {lease.holder ? <EditingBanner holder={lease.holder} onTakeOver={lease.takeOver} busy={lease.takingOver} /> : null}
        {autosave.state === 'conflict' ? (
          <View style={{ gap: space.s }}>
            <T accessibilityRole="alert">{h('conflict')}</T>
            <Button kind="secondary" compact title={h('reload')} onPress={() => { reload().catch(() => undefined); }} style={{ alignSelf: 'flex-start' }} />
          </View>
        ) : isDraft && (autosave.state === 'saved' || autosave.state === 'offline') ? (
          <T variant="small" muted accessibilityLiveRegion="polite">{h(autosave.state === 'saved' ? 'serverSaved' : 'savedOffline')}</T>
        ) : null}
        {draft.restored && !saved ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="small" muted style={{ flex: 1, minWidth: 180 }}>{ft('draftRestored')}</T>
            <Button kind="secondary" compact title={ft('discardDraft')} onPress={() => draft.discard()} />
          </View>
        ) : null}
        {remote.error ? <ProblemView error={remote.error} /> : null}
        <Segmented label={ft('template')} value={f.template} onChange={(v) => editable && update((s) => ({ ...s, template: v }))}
          options={NOTE_TEMPLATES.map((x) => ({ value: x, label: flowLabel(lang, 'tpl_', x) }))} />
        <T variant="small" muted>{ft(`tplHint_${f.template}` as FlowKey)} {ft('oneSection')}</T>
        <FormSection title={flowLabel(lang, 'tpl_', f.template)} footer={ft('notesScope')}>
          {SECTIONS.map(([k, label]) => (
            <Field key={k} label={ft(label)} value={f[k]} onChangeText={(v) => update((s) => ({ ...s, [k]: v }))} editable={editable}
              multiline numberOfLines={4} style={{ minHeight: 96, textAlignVertical: 'top' }} maxLength={MAX + 1} error={lengthError(f[k], MAX, lang)} forceError={f[k].length > MAX} />
          ))}
        </FormSection>
        {canHandoff && (!saved || isDraft) ? (
          <Button kind="secondary" icon="desktop-outline" title={h('continueOnPc')} disabled={(!saved && (!any || tooLong || !params.patientId)) || autosave.state === 'conflict'}
            onPress={() => setHandoff(true)} accessibilityHint={saved ? undefined : h('saveFirst')} />
        ) : null}
        {save.error ? <ProblemView error={save.error} /> : null}
        {sign.error ? <ProblemView error={sign.error} /> : null}
        <ConfirmSheet visible={confirm} title={ft('sign')} message={ft('signConfirm')} confirmLabel={ft('sign')} busy={sign.isPending} onConfirm={() => sign.mutate()} onCancel={() => setConfirm(false)} />
        <ContinueOnPcSheet visible={handoff} onClose={() => setHandoff(false)} type="progress_note" step={null} beforeSend={beforeSend} />
      </Screen>
    </RequireScreen>
  );
}

function strip(form: Partial<Record<keyof NoteForm, unknown>>): Partial<NoteForm> {
  const out: Partial<NoteForm> = {};
  if (typeof form.template === 'string' && (NOTE_TEMPLATES as readonly string[]).includes(form.template)) out.template = form.template as NoteTemplate;
  for (const k of ['subjective', 'objective', 'assessment', 'plan'] as const) out[k] = typeof form[k] === 'string' ? (form[k] as string) : '';
  return out;
}
