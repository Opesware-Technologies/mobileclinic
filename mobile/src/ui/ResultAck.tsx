import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { newIdempotencyKey } from '../api/client';
import type { LabOrder } from '../api/types';
import { canOpen } from '../auth/roles';
import { useI18n } from '../i18n';
import { Badge, Button, Field, ProblemView, T } from './components';
import { space } from './theme';
import { formatDate } from './format';

/**
 * Clinician acknowledgement of a completed result: POST lab-results/{id}/acknowledgements with If-Match = the order version the
 * clinician saw (412 if the result changed meanwhile) and an Idempotency-Key reused on retry.
 */
export function ResultAck({ order, canAck, onDone }: { order: LabOrder; canAck?: boolean; onDone?: () => void }) {
  const { t, lang } = useI18n();
  const { ep, user } = useApp();
  const qc = useQueryClient();
  const roles = user?.roles ?? [];
  const canRead = roles.includes('clinician') || roles.includes('admin');
  const acks = useQuery({ queryKey: ['acks', order.id], queryFn: () => ep.resultAcks(order.id), enabled: canRead && order.status === 'completed', retry: false });
  const [note, setNote] = useState('');
  const key = useRef(newIdempotencyKey());
  // TODO(integration): wire useSnackbar().withUndo once the server exposes acknowledgement reversal
  // (no DELETE/withdraw on lab-results/{id}/acknowledgements yet; an acknowledgement is a signed clinical act).
  const m = useMutation({
    mutationFn: () => ep.acknowledgeResult(order.id, order.version, key.current, note.trim() || undefined),
    onSuccess: () => { key.current = newIdempotencyKey(); qc.invalidateQueries({ queryKey: ['acks', order.id] }); qc.invalidateQueries({ queryKey: ['practitionerDashboard'] }); onDone?.(); },
  });
  if (order.status !== 'completed') return null;
  const mine = acks.data?.items.find((a) => a.acknowledgedBy === user?.subject && a.orderVersion === order.version);
  return (
    <View style={{ gap: space.s, marginTop: space.s }}>
      {acks.data?.items.map((a) => (
        <View key={a.id} style={{ flexDirection: 'row', gap: space.s, alignItems: 'center' }}>
          <Badge text={t('acknowledged')} tone="success" />
          <T variant="small" muted num>{formatDate(a.acknowledgedAt, lang, 'dateTime')}{a.note ? ` · ${a.note}` : ''}</T>
        </View>
      ))}
      {canOpen(roles, 'resultAck') && !mine && canAck !== false ? (
        <>
          <Field label={t('ackNote')} value={note} onChangeText={setNote} />
          {m.error ? <ProblemView error={m.error} onRetry={() => qc.invalidateQueries({ queryKey: ['lab'] })} /> : null}
          <Button kind="secondary" compact icon="checkmark-done-outline" title={t('acknowledge')} onPress={() => m.mutate()} busy={m.isPending} haptic style={{ alignSelf: 'flex-start' }} />
        </>
      ) : null}
    </View>
  );
}
