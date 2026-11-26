import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Linking, Pressable, View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { Button, Card, ProblemView, Screen, Skeleton, T } from '../../src/ui/components';
import { colors, space } from '../../src/ui/theme';
import { currentAppVersion, useAudience, usePolicy, useShellApi } from '../../src/shell/hooks';
import { useST, type ShellKey } from '../../src/shell/strings';

const POINTS: Record<'staff' | 'patient', ShellKey[]> = { staff: ['c_staff1', 'c_staff2', 'c_staff3'], patient: ['c_pat1', 'c_pat2', 'c_pat3'] };

/** Blocking privacy notice + terms. The server records the accepted version; a new version re-prompts everyone (root gate). */
export default function Consent() {
  const { t } = useST();
  const { signOut } = useApp();
  const audience = useAudience() ?? 'staff';
  const { policy, query } = usePolicy(true);
  const s = useShellApi();
  const qc = useQueryClient();
  const [agree, setAgree] = useState(false);
  const accept = useMutation({
    mutationFn: () => s.accept(policy!.currentVersion, currentAppVersion()),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['shell', 'policy'] }).finally(() => router.replace('/')); },
  });
  // policy endpoint off for this clinic / unreachable: never an endless skeleton (the root gate does not block on it either)
  if (!policy) return <Screen>{query.error ? <ProblemView error={query.error} onRetry={() => query.refetch()} /> : <Skeleton rows={4} />}</Screen>;
  return (
    <Screen footer actionBar={<View style={{ gap: space.s }}>
      <Button title={t('accept')} haptic disabled={!agree} busy={accept.isPending} onPress={() => accept.mutate()} />
      <Button kind="tertiary" title={t('declineSignOut')} onPress={() => { signOut(); }} />
    </View>}>
      <View style={{ marginTop: space.l, gap: space.s }}>
        <T variant="secondary" muted>{policy.acceptedVersion ? t('consentUpdated', { v: policy.currentVersion }) : t('consentIntro')}</T>
        <T variant="small" muted>{t('consentVersion', { v: policy.currentVersion })}</T>
      </View>
      <Card>
        {POINTS[audience].map((k) => (
          <View key={k} style={{ flexDirection: 'row', gap: space.m, paddingVertical: space.s }}>
            <Ionicons name="checkmark-circle-outline" size={20} color={colors.tealText} accessibilityElementsHidden importantForAccessibility="no" />
            <T style={{ flex: 1 }}>{t(k)}</T>
          </View>
        ))}
        {policy.policyUrl ? <Button kind="tertiary" icon="open-outline" title={t('readFull')} onPress={() => { Linking.openURL(policy.policyUrl!).catch(() => undefined); }} /> : null}
      </Card>
      <Pressable accessibilityRole="checkbox" accessibilityState={{ checked: agree }} accessibilityLabel={t('consentAgree')} onPress={() => setAgree(!agree)}
        style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, minHeight: 44, marginTop: space.m }}>
        <Ionicons name={agree ? 'checkbox' : 'square-outline'} size={24} color={colors.navy} />
        <T style={{ flex: 1 }}>{t('consentAgree')}</T>
      </Pressable>
      {accept.isError || query.isError ? <T style={{ color: colors.danger, marginTop: space.s }} accessibilityRole="alert">{t('consentFailed')}</T> : null}
    </Screen>
  );
}
