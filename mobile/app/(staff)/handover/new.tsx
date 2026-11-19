import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../../src/AppProvider';
import { newIdempotencyKey } from '../../../src/api/client';
import { useI18n } from '../../../src/i18n';
import { Avatar, Button, Empty, Field, FormSection, ProblemView, QueryView, Row, Screen, Section, T } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { space } from '../../../src/ui/theme';
import { flowEndpoints } from '../../../src/flows/api';
import { patientLabel } from '../../../src/flows/display';
import { useFt } from '../../../src/flows/strings';
import { useDraft } from '../../../src/flows/useDraft';
import { lengthError } from '../../../src/flows/validation';

const EMPTY = { patientId: '', patientName: '', clinicNumber: '', situation: '', background: '', assessment: '', recommendation: '' };
const MAX = 2000;

/** C-16: the outgoing nurse or doctor writes S / B / A / R for one patient. All four are required; the draft autosaves encrypted on the device. */
export default function NewHandover() {
  const params = useLocalSearchParams<{ patientId?: string; name?: string; mrn?: string }>();
  const { t, lang } = useI18n();
  const ft = useFt();
  const { api, ep } = useApp();
  const fe = flowEndpoints(api);
  const qc = useQueryClient();
  const draft = useDraft('handover', { ...EMPTY, patientId: params.patientId ?? '', patientName: params.name ?? '', clinicNumber: params.mrn ?? '' });
  const f = draft.value;
  const set = (k: keyof typeof EMPTY) => (v: string) => draft.update((s) => ({ ...s, [k]: v }));
  const key = useRef(newIdempotencyKey());
  const [search, setSearch] = useState('');
  const look = useQuery({ queryKey: ['lookup', search], queryFn: () => ep.lookupPatients(search), enabled: !f.patientId && search.trim().length >= 2 });
  const m = useMutation({
    mutationFn: () => fe.writeHandover({ patientId: f.patientId, situation: f.situation.trim(), background: f.background.trim(), assessment: f.assessment.trim(), recommendation: f.recommendation.trim() }, key.current),
    onSuccess: async (h) => { await draft.clear(); qc.invalidateQueries({ queryKey: ['handovers'] }); router.replace(`/(staff)/handover/${h.id}`); },
  });
  const sbar = ['situation', 'background', 'assessment', 'recommendation'] as const;
  const labels = { situation: ['sbarS', 'sbarSHint'], background: ['sbarB', 'sbarBHint'], assessment: ['sbarA', 'sbarAHint'], recommendation: ['sbarR', 'sbarRHint'] } as const;
  const ok = !!f.patientId && sbar.every((k) => f[k].trim() && f[k].length <= MAX);
  return (
    <RequireScreen id="handover">
      <Stack.Screen options={{ title: ft('newHandover') }} />
      <Screen actionBar={f.patientId ? <Button title={ft('writeHandover')} onPress={() => m.mutate()} disabled={!ok} busy={m.isPending} haptic /> : undefined}>
        <T variant="small" muted>{ft('requiredHint')}</T>
        {draft.restored ? (
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
            <T variant="small" muted style={{ flex: 1, minWidth: 180 }}>{ft('draftRestored')}</T>
            <Button kind="secondary" compact title={ft('discardDraft')} onPress={() => draft.discard()} />
          </View>
        ) : null}
        {!f.patientId ? (
          <>
            <Field label={ft('choosePatient')} value={search} onChangeText={setSearch} placeholder={ft('searchPatient')} autoComplete="off" />
            {search.trim().length >= 2 ? (
              <Section title={ft('choosePatient')}>
                <QueryView q={look}>{(d) => d.items.length === 0 ? <Empty text={t('noResults')} /> : <>{d.items.map((p, i) => (
                  <Row key={p.patientId} last={i === d.items.length - 1} leading={<Avatar name={p.fullName} />} title={patientLabel(p.fullName, p.mrn)} subtitle={`${p.ageYears} ${ft('yearsShort')} · ${p.sex}`}
                    onPress={() => draft.update((s) => ({ ...s, patientId: p.patientId, patientName: p.fullName, clinicNumber: p.mrn }))} />
                ))}</>}</QueryView>
              </Section>
            ) : null}
          </>
        ) : (
          <>
            <Section title={ft('patient')} right={params.patientId ? undefined : <Button kind="secondary" compact title={ft('change')} onPress={() => draft.update((s) => ({ ...s, patientId: '', patientName: '', clinicNumber: '' }))} />}>
              <Row last leading={<Avatar name={f.patientName} />} title={patientLabel(f.patientName, f.clinicNumber)} />
            </Section>
            <FormSection title="SBAR">
              {sbar.map((k) => (
                <Field key={k} required requiredText={ft('required').toLowerCase()} label={ft(labels[k][0])} hint={ft(labels[k][1])} value={f[k]} onChangeText={set(k)}
                  multiline numberOfLines={4} style={{ minHeight: 96, textAlignVertical: 'top' }} maxLength={MAX + 1} error={lengthError(f[k], MAX, lang)} forceError={f[k].length > MAX} />
              ))}
            </FormSection>
          </>
        )}
        {m.error ? <ProblemView error={m.error} /> : null}
      </Screen>
    </RequireScreen>
  );
}
