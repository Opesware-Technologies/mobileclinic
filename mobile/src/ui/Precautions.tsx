import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import type { Precaution, PrecautionType } from '../api/endpoints';
import { canOpen } from '../auth/roles';
import { useI18n, type StringKey } from '../i18n';
import { Badge, Button, Empty, Field, ProblemView, QueryView, Row, Section, Segmented } from './components';
import { ConfirmSheet } from './ConfirmSheet';
import { space } from './theme';
import { formatDate } from './format';

const TYPES: PrecautionType[] = ['contact', 'droplet', 'airborne', 'protective'];

/**
 * Transmission-based precautions: active ones (shown as banner chips), history, start (Idempotency-Key) and end (If-Match),
 * each behind a confirm sheet. Start/end: clinician and triage_nurse (server role set).
 */
export function Precautions({ patientId }: { patientId: string }) {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const canWrite = canOpen(user?.roles ?? [], 'precautionWrite');
  const q = useQuery({ queryKey: ['precautions', patientId], queryFn: () => ep.precautions(patientId), retry: false });
  const [type, setType] = useState<PrecautionType>('contact');
  const [note, setNote] = useState('');
  const [confirm, setConfirm] = useState<{ kind: 'start' } | { kind: 'end'; p: Precaution } | null>(null);
  const key = useRef(newIdempotencyKey());
  const refresh = () => { qc.invalidateQueries({ queryKey: ['precautions', patientId] }); qc.invalidateQueries({ queryKey: ['banner', patientId] }); };
  const start = useMutation({
    mutationFn: () => ep.startPrecaution(patientId, type, note.trim() || null, key.current),
    onSuccess: () => { key.current = newIdempotencyKey(); setNote(''); setConfirm(null); refresh(); },
  });
  const end = useMutation({
    mutationFn: (p: Precaution) => ep.endPrecaution(patientId, p.id, p.version),
    onSuccess: () => { setConfirm(null); refresh(); },
  });
  const label = (x: string) => t(`prec_${x}` as StringKey) ?? x;
  const when = (s: string) => formatDate(s, lang, 'dateTime');

  return (
    <Section title={t('precautions')}>
      <QueryView q={q}>{(d) => {
        const active = d.items.filter((p) => p.active);
        const past = d.items.filter((p) => !p.active);
        return (
          <>
            {d.items.length === 0 ? <Empty text={t('noPrecautions')} icon="shield-outline" /> : null}
            {active.map((p) => (
              <Row key={p.id} leading={undefined} title={label(p.type)} subtitle={`${t('started')} ${when(p.startedAt)}${p.note ? ` · ${p.note}` : ''}`}
                right={canWrite ? <Button kind="secondary" compact title={t('endPrecaution')} onPress={() => setConfirm({ kind: 'end', p })} /> : <Badge text={label(p.type)} tone="warning" />} />
            ))}
            {past.length ? (
              <>
                <Row title={t('precautionHistory')} />
                {past.map((p) => <Row key={p.id} title={label(p.type)} subtitle={`${when(p.startedAt)} → ${p.endedAt ? when(p.endedAt) : ''}`} right={<Badge text={t('ended')} />} />)}
              </>
            ) : null}
          </>
        );
      }}</QueryView>
      {canWrite ? (
        <View style={{ paddingVertical: space.m, gap: space.m }}>
          <Segmented label={t('startPrecaution')} value={type} onChange={setType} options={TYPES.map((x) => ({ value: x, label: t(`ps_${x}` as StringKey) }))} />
          <Field label={t('notes')} value={note} onChangeText={setNote} />
          {start.error ? <ProblemView error={start.error} /> : null}
          {end.error ? <ProblemView error={end.error} onRetry={refresh} /> : null}
          <Button kind="secondary" icon="shield-half-outline" title={t('startPrecaution')} onPress={() => setConfirm({ kind: 'start' })} />
        </View>
      ) : null}
      <ConfirmSheet
        visible={confirm !== null}
        title={confirm?.kind === 'end' ? `${t('endPrecaution')}: ${label(confirm.p.type)}` : `${t('startPrecaution')}: ${label(type)}`}
        message={confirm?.kind === 'end' ? t('confirmEndPrecaution') : t('confirmStartPrecaution')}
        confirmLabel={confirm?.kind === 'end' ? t('endPrecaution') : t('confirm')}
        destructive={confirm?.kind === 'end'}
        busy={start.isPending || end.isPending}
        onCancel={() => setConfirm(null)}
        onConfirm={() => (confirm?.kind === 'end' ? end.mutate(confirm.p) : start.mutate())}
      />
    </Section>
  );
}
