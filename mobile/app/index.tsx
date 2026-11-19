import { ActivityIndicator, View } from 'react-native';
import { colors } from '../src/ui/theme';

/** The root gate (app/_layout.tsx) redirects from here once the session state is known. */
export default function Index() {
  return <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.bg }}><ActivityIndicator color={colors.navy} /></View>;
}
