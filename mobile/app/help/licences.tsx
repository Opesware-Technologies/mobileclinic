import { Card, Row, Screen, Section, T } from '../../src/ui/components';
import { space } from '../../src/ui/theme';
import { LICENCES, MIT_TEXT } from '../../src/shell/licences';
import { useST } from '../../src/shell/strings';

/** About › Open-source licences: every library shipped in the app with its licence, and the licence text. */
export default function Licences() {
  const { t } = useST();
  return (
    <Screen footer>
      <T variant="secondary" muted style={{ marginTop: space.l }}>{t('licencesIntro')}</T>
      <Section>
        {LICENCES.map((l, i) => <Row key={l.name} last={i === LICENCES.length - 1} title={l.name} subtitle={l.licence} />)}
      </Section>
      <Card title={t('mitLicence')}>
        <T variant="small" muted>{MIT_TEXT}</T>
      </Card>
    </Screen>
  );
}
