import { Stack } from 'expo-router';
import { AchievementsScreen } from '../../src/achievements/AchievementsScreen';
import { useAch } from '../../src/achievements/strings';
import { RequireScreen } from '../../src/ui/nav';

/** "My achievements": counts of the signed-in staff member's own recorded work (self only), milestones and a shareable card. */
export default function Achievements() {
  const { a } = useAch();
  return (
    <RequireScreen id="achievements">
      <Stack.Screen options={{ title: a('title') }} />
      <AchievementsScreen />
    </RequireScreen>
  );
}
