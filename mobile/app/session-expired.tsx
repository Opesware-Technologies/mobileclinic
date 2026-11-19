import { router } from 'expo-router';
import { useSyncExternalStore } from 'react';
import { session, useQueueState } from '../src/AppProvider';
import { useI18n } from '../src/i18n';
import { Button } from '../src/ui/components';
import { useST } from '../src/shell/strings';
import { StatusPage } from '../src/shell/ui';

/** Shown when a session ends without an explicit sign-out (refresh rejected, unlock token gone, auto sign-out after inactivity). */
export default function SessionExpired() {
  const { t } = useST();
  const { t: at } = useI18n();
  const reason = useSyncExternalStore(session.subscribe, session.getEndReason, session.getEndReason);
  const pending = useQueueState().length;
  return (
    <StatusPage icon="time-outline" title={t('sessionExpiredTitle')} body={reason === 'inactive' ? t('inactiveBody') : t('sessionExpiredBody')}
      note={pending > 0 ? t('draftsKept', { n: pending }) : null}>
      <Button title={at('signInAgain')} haptic onPress={() => { session.clearEndReason(); router.replace('/login'); }} />
    </StatusPage>
  );
}
