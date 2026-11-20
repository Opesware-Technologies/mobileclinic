import { useQuery } from '@tanstack/react-query';
import { router } from 'expo-router';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { canOpen } from '../auth/roles';
import { useI18n } from '../i18n';
import { Avatar, Badge, Button, Empty, QueryView, Row, Section, T } from '../ui/components';
import { space } from '../ui/theme';
import { flowEndpoints } from './api';
import { formatDateTime } from './display';
import { flowLabel, useFt } from './strings';

/** C-15 / C-16 on the chart Notes tab: progress notes (read: clinician|nurse), "New progress note" (clinician) and "Write handover" (clinician|nurse). */
export function NotesSection({ patientId, name, mrn }: { patientId: string; name?: string; mrn?: string }) {
  const { lang } = useI18n();
  const ft = useFt();
  const { api, user } = useApp();
  const roles = user?.roles ?? [];
  const fe = flowEndpoints(api);
  const read = canOpen(roles, 'progressNotes');
  const q = useQuery({ queryKey: ['progressNotes', patientId], queryFn: () => fe.progressNotes(patientId), enabled: read });
  const qs = `patientId=${encodeURIComponent(patientId)}&name=${encodeURIComponent(name ?? '')}&mrn=${encodeURIComponent(mrn ?? '')}`;
  if (!read && !canOpen(roles, 'handover')) return null;
  return (
    <>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
        {canOpen(roles, 'progressNoteWrite') ? <Button compact title={ft('newNote')} icon="create-outline" onPress={() => router.push(`/(staff)/progress-note?${qs}`)} /> : null}
        {canOpen(roles, 'handover') ? <Button compact kind="secondary" title={ft('writeHandover')} icon="swap-horizontal-outline" onPress={() => router.push(`/(staff)/handover/new?${qs}`)} /> : null}
      </View>
      {read ? (
        <Section title={ft('progressNotes')}>
          <QueryView q={q}>{(d) => d.items.length === 0 ? <Empty text={ft('noNotes')} icon="document-text-outline" /> : <>{d.items.map((n, i) => (
            <Row key={n.id} last={i === d.items.length - 1} leading={<Avatar icon="document-text-outline" />}
              title={`${flowLabel(lang, 'tpl_', n.template)} · ${formatDateTime(n.signedAt ?? n.createdAt, lang)}`}
              subtitle={[n.subjective, n.objective, n.assessment, n.plan].filter(Boolean).join(' · ').slice(0, 200)}
              right={<Badge text={n.status === 'signed' ? ft('signed') : ft('draft')} tone={n.status === 'signed' ? 'success' : 'warning'} />} />
          ))}</>}</QueryView>
          <T variant="small" muted>{ft('notesScope')}</T>
        </Section>
      ) : null}
    </>
  );
}
