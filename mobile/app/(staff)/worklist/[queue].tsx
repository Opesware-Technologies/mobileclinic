import { useLocalSearchParams } from 'expo-router';
import type { WorkQueue } from '../../../src/auth/roles';
import { useI18n } from '../../../src/i18n';
import { Screen } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { Worklist } from '../../../src/ui/Worklist';

const QUEUES: WorkQueue[] = ['triage', 'doctor', 'pharmacy', 'lab', 'imaging', 'admission', 'cashier'];

export default function WorklistScreen() {
  const { t } = useI18n();
  const { queue } = useLocalSearchParams<{ queue: string }>();
  const q = QUEUES.find((x) => x === queue) ?? 'triage';
  return <RequireScreen id="worklist"><Screen><Worklist queue={q} title={`${t('worklist')} · ${q}`} /></Screen></RequireScreen>;
}
