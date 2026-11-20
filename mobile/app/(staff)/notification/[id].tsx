import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useEffect, useRef } from 'react';
import { useApp } from '../../../src/AppProvider';
import { useI18n } from '../../../src/i18n';
import { Badge, Button, Empty, KeyValue, ProblemView, QueryView, Screen, Section, T } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { messageTitle, routeFor } from '../../../src/ui/notifications';
import { flowLabel, useFt } from '../../../src/flows/strings';
import { formatDateTime } from '../../../src/flows/display';

/** D-15: a notification opens its own page (what, when, read state) and marks itself read; the record it points to opens from here. */
export default function NotificationDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { t, lang } = useI18n();
  const ft = useFt();
  const { ep } = useApp();
  const qc = useQueryClient();
  const feed = useQuery({ queryKey: ['myNotifications'], queryFn: () => ep.myNotifications(), retry: false });
  const n = feed.data?.items.find((x) => x.id === id);
  const read = useMutation({
    mutationFn: () => ep.markNotificationRead(n!.id, n!.version),
    onSettled: () => qc.invalidateQueries({ queryKey: ['myNotifications'] }),
  });
  const snack = useSnackbar();
  const asked = useRef<string | null>(null);
  // opening marks read (D-15); reversible: committed when the snackbar closes, cancelled by Undo (W9 D-18)
  useEffect(() => {
    if (n && !n.readAt && asked.current !== n.id && !read.isPending && !read.isSuccess && !read.isError) { asked.current = n.id; snack.withUndo(t('markedRead'), () => read.mutate()); }
  }, [n?.id, n?.readAt]); // eslint-disable-line react-hooks/exhaustive-deps
  const target = n ? routeFor(n) : null;
  return (
    <RequireScreen id="myNotifications">
      <Stack.Screen options={{ title: ft('notificationDetail') }} />
      <Screen onRefresh={() => feed.refetch()} refreshing={feed.isRefetching}
        actionBar={n && target ? <Button title={ft('openRecord')} onPress={() => router.push(target as never)} /> : undefined}>
        <QueryView q={feed}>{() => !n ? <Empty text={ft('notFound')} icon="notifications-off-outline" /> : (
          <>
            <Section title={messageTitle(n.messageKey, t)} right={n.readAt ? undefined : <Badge text={t('unread')} tone="info" />}>
              <KeyValue k={ft('category')} v={flowLabel(lang, 'cat_', n.category)} />
              <KeyValue k={ft('received')} v={formatDateTime(n.createdAt, lang)} />
              <KeyValue k={ft('readAt')} v={n.readAt ? formatDateTime(n.readAt, lang) : ft('unreadState')} last />
            </Section>
            {!target ? <T variant="small" muted>{ft('noMobileScreen')}</T> : null}
            {read.error ? <ProblemView error={read.error} /> : null}
          </>
        )}</QueryView>
      </Screen>
    </RequireScreen>
  );
}
