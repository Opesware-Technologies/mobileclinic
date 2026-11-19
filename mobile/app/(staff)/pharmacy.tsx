import { useI18n } from '../../src/i18n';
import { Screen } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { Worklist } from '../../src/ui/Worklist';

export default function Pharmacy() {
  const { t } = useI18n();
  return <RequireScreen id="pharmacyQueue"><Screen><Worklist queue="pharmacy" title={t('pharmacy')} /></Screen></RequireScreen>;
}
