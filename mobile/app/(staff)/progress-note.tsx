import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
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

const MAX = 4000;
const SECTIONS = [['subjective', 'noteS'], ['objective', 'noteO'], ['assessment', 'noteA'], ['plan', 'noteP']] as const;

/**
 * C-15: the doctor's minimal structured progress note on mobile: pick a template, write S / O / A / P (at least one), save it as a draft on the server,
 * then sign it (a signed note is final). Prescribing, orders and referrals stay on the web in this phase.
 */
export default function ProgressNoteScreen() {
  const params = useLocalSearchParams<{ patientId: string; name?: string; mrn?: string }>();
  const { lang } = useI18n();
  const ft = useFt();
  const { api } = useApp();
  const fe = flowEndpoints(api);
  const qc = useQueryClient();
  const draft = useDraft(`progressNote.${params.patientId}`, { template: 'soap' as NoteTemplate, subjective: '', objective: '', assessment: '', plan: '' });
  const f = draft.value;
  const key = useRef(newIdempotencyKey());
  const [saved, setSaved] = useState<ProgressNote | null>(null);
  const [confirm, setConfirm] = useState(false);
  const clean = (v: string) => (v.trim() ? v.trim() : null);
  const save = useMutation({
    mutationFn: () => fe.writeProgressNote({ patientId: params.patientId, template: f.template, subjective: clean(f.subjective), objective: clean(f.objective), assessment: clean(f.assessment), plan: clean(f.plan) }, key.current),
    onSuccess: async (n) => { setSaved(n); await draft.clear(); qc.invalidateQueries({ queryKey: ['progressNotes', params.patientId] }); },
  });
  const sign = useMutation({
    mutationFn: () => fe.signProgressNote(saved!.id, saved!.version),
    onSuccess: (n) => { setSaved(n); setConfirm(false); qc.invalidateQueries({ queryKey: ['progressNotes', params.patientId] }); router.back(); },
    onError: () => setConfirm(false),
  });
  const any = SECTIONS.some(([k]) => f[k].trim());
  const tooLong = SECTIONS.some(([k]) => f[k].length > MAX);
  const action = saved
    ? <Button title={ft('sign')} icon="create-outline" onPress={() => setConfirm(true)} disabled={saved.status === 'signed'} busy={sign.isPending} />
    : <Button title={ft('saveDraft')} onPress={() => save.mutate()} disabled={!any || tooLong} busy={save.isPending} haptic />;
  return (
    <RequireScreen id="progressNoteWrite">
      <Stack.Screen options={{ title: ft('newNote') }} />
      <Screen actionBar={action}>
        <Section title={ft('patient')} right={saved ? <Badge text={saved.status === 'signed' ? ft('signed') : ft('draft')} tone={saved.status === 'signed' ? 'success' : 'warning'} /> : undefined}>
          <Row last leading={<Avatar name={params.name} />} title={patientLabel(params.name, params.mrn)} />
        </Section>
        {draft.restored && !saved ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="small" muted style={{ flex: 1, minWidth: 180 }}>{ft('draftRestored')}</T>
            <Button kind="secondary" compact title={ft('discardDraft')} onPress={() => draft.discard()} />
          </View>
        ) : null}
        <Segmented label={ft('template')} value={f.template} onChange={(v) => !saved && draft.update((s) => ({ ...s, template: v }))}
          options={NOTE_TEMPLATES.map((x) => ({ value: x, label: flowLabel(lang, 'tpl_', x) }))} />
        <T variant="small" muted>{ft(`tplHint_${f.template}` as FlowKey)} {ft('oneSection')}</T>
        <FormSection title={flowLabel(lang, 'tpl_', f.template)} footer={ft('notesScope')}>
          {SECTIONS.map(([k, label]) => (
            <Field key={k} label={ft(label)} value={f[k]} onChangeText={(v) => draft.update((s) => ({ ...s, [k]: v }))} editable={!saved}
              multiline numberOfLines={4} style={{ minHeight: 96, textAlignVertical: 'top' }} maxLength={MAX + 1} error={lengthError(f[k], MAX, lang)} forceError={f[k].length > MAX} />
          ))}
        </FormSection>
        {save.error ? <ProblemView error={save.error} /> : null}
        {sign.error ? <ProblemView error={sign.error} /> : null}
        <ConfirmSheet visible={confirm} title={ft('sign')} message={ft('signConfirm')} confirmLabel={ft('sign')} busy={sign.isPending} onConfirm={() => sign.mutate()} onCancel={() => setConfirm(false)} />
      </Screen>
    </RequireScreen>
  );
}
