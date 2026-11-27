import { router } from 'expo-router';
import { useApp } from '../../../src/AppProvider';
import { canSee, workQueuesFor, type ScreenId } from '../../../src/auth/roles';
import { useWorkspace } from '../../../src/workspace/hooks';
import { useI18n } from '../../../src/i18n';
import { Avatar, Row, Screen, Section } from '../../../src/ui/components';
import { SyncBanner } from '../../../src/ui/SyncBanner';
import { WORKLIST_ROLES } from '../../../src/api/worklist';
import { wlText } from '../../../src/worklist/strings';

export default function Tasks() {
  const { t, lang } = useI18n();
  const { user } = useApp();
  const roles = user?.roles ?? [];
  const { ws } = useWorkspace();
  const canOpen = (r: typeof roles, x: ScreenId) => canSee(r, x, ws);
  const queues = workQueuesFor(roles, ws).filter((q) => q !== 'pharmacy');
  return (
    <Screen title={t('tasks')}>
      <SyncBanner />
      {roles.some((r) => WORKLIST_ROLES.includes(r)) ? (
        <Section><Row last leading={<Avatar icon="checkbox-outline" tone="teal" />} title={wlText(lang, 'entry')} subtitle={wlText(lang, 'entryHint')} onPress={() => router.push('/(staff)/worklist/mine')} /></Section>
      ) : null}
      <Section title={t('dashboard')}>
        {canOpen(roles, 'queue') ? <Row leading={<Avatar icon="people-outline" tone="teal" />} title={t('queueTitle')} subtitle={t('triage')} onPress={() => router.push('/(staff)/queue')} /> : null}
        {canOpen(roles, 'emar') ? <Row leading={<Avatar icon="medkit-outline" tone="teal" />} title={t('emar')} subtitle={t('emarDue')} onPress={() => router.push('/(staff)/emar')} /> : null}
        {canOpen(roles, 'labWorklist') ? <Row leading={<Avatar icon="flask-outline" tone="teal" />} title={t('lab')} onPress={() => router.push('/(staff)/lab')} /> : null}
        {canOpen(roles, 'pharmacyQueue') ? <Row leading={<Avatar icon="bandage-outline" tone="teal" />} title={t('pharmacy')} onPress={() => router.push('/(staff)/pharmacy')} last={queues.length === 0} /> : null}
      </Section>
      {queues.length ? (
        <Section title={t('worklist')}>
          {queues.map((q, i) => <Row key={q} last={i === queues.length - 1} leading={<Avatar icon="list-outline" />} title={`${t('worklist')} · ${q}`} onPress={() => router.push(`/(staff)/worklist/${q}`)} />)}
        </Section>
      ) : null}
    </Screen>
  );
}
