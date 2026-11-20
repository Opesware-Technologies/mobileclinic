import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useState } from 'react';
import { Avatar, Button, Empty, ProblemView, QueryView, Row, Screen, Section, T } from '../../src/ui/components';
import { ConfirmSheet } from '../../src/ui/ConfirmSheet';
import { RequireScreen } from '../../src/ui/nav';
import { useHandoff, useLinks } from '../../src/handoff/ui';
import { useHo } from '../../src/handoff/strings';

/** Me > Linked devices: the PCs this user paired for "Continue on PC", sign one out, or sign out of all of them (also done on sign-out). */
export default function LinkedDevicesScreen() {
  const { h, locale } = useHo();
  const ho = useHandoff();
  const qc = useQueryClient();
  const q = useLinks();
  const [confirmAll, setConfirmAll] = useState(false);
  const done = () => qc.invalidateQueries({ queryKey: ['handoffLinks'] });
  const revoke = useMutation({ mutationFn: (id: string) => ho.revoke(id), onSuccess: done });
  const revokeAll = useMutation({ mutationFn: () => ho.revokeAll(), onSuccess: () => { setConfirmAll(false); done(); }, onError: () => setConfirmAll(false) });
  const when = (iso: string) => new Date(iso).toLocaleString(locale, { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
  return (
    <RequireScreen id="handoff">
      <Stack.Screen options={{ title: h('linkedDevices') }} />
      <Screen onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
        <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty icon="desktop-outline" text={h('noLinkedDevices')} /> : (
          <Section title={h('linkedDevices')}>
            {d.items.map((l, i) => (
              <Row key={l.linkId} last={i === d.items.length - 1} leading={<Avatar icon="desktop-outline" />} title={l.pcLabel}
                subtitle={`${h('thisBrowser', { time: when(l.createdAt) })} · ${h('until', { time: when(l.expiresAt) })}`}
                right={<Button kind="secondary" compact title={h('signOutDevice')} busy={revoke.isPending && revoke.variables === l.linkId} onPress={() => revoke.mutate(l.linkId)} />} />
            ))}
          </Section>
        )}</QueryView>
        <T variant="small" muted>{h('pairNeverSignsIn')}</T>
        <Button icon="qr-code-outline" title={h('pairNewPc')} onPress={() => router.push('/pair')} />
        {(q.data?.items.length ?? 0) > 0 ? <Button kind="danger" title={h('signOutAll')} onPress={() => setConfirmAll(true)} /> : null}
        {revoke.error ? <ProblemView error={revoke.error} /> : null}
        {revokeAll.error ? <ProblemView error={revokeAll.error} /> : null}
        <ConfirmSheet visible={confirmAll} title={h('signOutAll')} message={h('signOutAllConfirm')} confirmLabel={h('signOutAll')} destructive busy={revokeAll.isPending}
          onConfirm={() => revokeAll.mutate()} onCancel={() => setConfirmAll(false)} />
      </Screen>
    </RequireScreen>
  );
}
