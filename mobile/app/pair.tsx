import { useMutation, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useEffect, useRef, useState } from 'react';
import { Pressable, View } from 'react-native';
import { BedsideScanner } from '../src/emar/BedsideScanner';
import { useHandoff, phoneLabel } from '../src/handoff/ui';
import type { Claim } from '../src/handoff/api';
import { normalizeCode, parsePairLink } from '../src/handoff/logic';
import { useHo } from '../src/handoff/strings';
import { Button, Card, Field, KeyValue, ProblemView, Screen, T } from '../src/ui/components';
import { RequireScreen } from '../src/ui/nav';
import { useSnackbar } from '../src/ui/Snackbar';
import { colors, MIN_TOUCH, radius, space } from '../src/ui/theme';

/**
 * Pair this phone with the user's PC (deep link medicabria://pair?p=<id>&c=<code>, the QR on the PC, or the typed code). Pairing never signs anyone in:
 * the server only accepts the claim from the SAME signed-in user. The phone then confirms the PC's details and taps the number the PC shows; a wrong
 * number cancels the pairing.
 */
export default function PairScreen() {
  const params = useLocalSearchParams<{ p?: string; c?: string }>();
  const { h, locale } = useHo();
  const ho = useHandoff();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const [mode, setMode] = useState<'choose' | 'scan' | 'type'>('choose');
  const [typed, setTyped] = useState('');
  const [claim, setClaim] = useState<Claim | null>(null);
  const [scanError, setScanError] = useState(false);
  const claimM = useMutation({ mutationFn: (code: string) => ho.claim(code, phoneLabel()), onSuccess: (c) => setClaim(c) });
  const approve = useMutation({
    mutationFn: (n: number) => ho.approve(claim!.pairingId, n),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['handoffLinks'] }); snack.show({ text: h('linked') }); router.back(); },
    onError: () => setClaim(null),
  });
  const deny = useMutation({ mutationFn: () => ho.deny(claim!.pairingId), onSettled: () => { snack.show({ text: h('denied') }); router.back(); } });

  // deep link: claim at once (the user still confirms the PC and the number)
  const started = useRef(false);
  useEffect(() => {
    if (started.current) return;
    const link = parsePairLink(params.c ? `medicabria://pair?p=${params.p ?? ''}&c=${params.c}` : null);
    if (link) { started.current = true; claimM.mutate(link.code); }
  }, [params.c, params.p]); // eslint-disable-line react-hooks/exhaustive-deps

  const code = normalizeCode(typed);
  const fmt = (iso: string | null) => (iso ? new Date(iso).toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit' }) : '');

  return (
    <RequireScreen id="handoff">
      <Stack.Screen options={{ title: h('pairTitle') }} />
      <Screen>
        {!claim ? (
          <>
            <T>{h('pairIntro')}</T>
            <T variant="small" muted>{h('pairNeverSignsIn')}</T>
            {mode === 'choose' ? (
              <View style={{ gap: space.s }}>
                <Button icon="qr-code-outline" title={h('scanQr')} onPress={() => { setScanError(false); setMode('scan'); }} />
                <Button kind="secondary" icon="keypad-outline" title={h('typeCode')} onPress={() => setMode('type')} />
              </View>
            ) : null}
            {mode === 'scan' ? (
              <BedsideScanner kind="pair" hint={h('scanHint')} onCancel={() => setMode('choose')} onScanned={(data) => {
                const link = parsePairLink(data);
                if (!link) { setScanError(true); setMode('choose'); return; }
                setMode('choose');
                claimM.mutate(link.code);
              }} />
            ) : null}
            {scanError ? <T style={{ color: colors.danger }} accessibilityRole="alert">{h('notAPairCode')}</T> : null}
            {mode === 'type' ? (
              <View style={{ gap: space.s }}>
                <Field label={h('codeLabel')} value={typed} onChangeText={setTyped} autoCapitalize="characters" autoCorrect={false} autoComplete="off" maxLength={12}
                  error={typed.length >= 8 && !code ? h('codeInvalid') : undefined} accessibilityHint={h('codeInvalid')} />
                <Button title={h('next')} disabled={!code} busy={claimM.isPending} onPress={() => code && claimM.mutate(code)} />
              </View>
            ) : null}
            {claimM.error ? <ProblemView error={claimM.error} /> : null}
            {approve.error ? <><T accessibilityRole="alert">{h('pairFailed')}</T><ProblemView error={approve.error} /></> : null}
          </>
        ) : (
          <>
            <Card title={h('confirmTitle')}>
              <KeyValue k={h('pcBrowser')} v={claim.pc.label} />
              {claim.pc.ip ? <KeyValue k={h('pcAddress')} v={claim.pc.ip} num /> : null}
              <KeyValue k={h('requestedAt')} v={fmt(claim.pc.requestedAt)} last />
            </Card>
            <T variant="label" accessibilityRole="header">{h('pickNumber')}</T>
            <View style={{ flexDirection: 'row', gap: space.m, flexWrap: 'wrap' }}>
              {claim.choices.map((n) => (
                <Pressable key={n} accessibilityRole="button" accessibilityLabel={h('choiceA11y', { n })} disabled={approve.isPending} onPress={() => approve.mutate(n)}
                  style={({ pressed }) => ({ minWidth: 88, minHeight: Math.max(MIN_TOUCH, 72), borderRadius: radius.l, borderWidth: 2, borderColor: colors.navy,
                    backgroundColor: pressed ? colors.hairline : colors.white, alignItems: 'center', justifyContent: 'center', paddingHorizontal: space.l })}>
                  <T variant="title" num>{String(n)}</T>
                </Pressable>
              ))}
            </View>
            <Button kind="danger" title={h('notMe')} busy={deny.isPending} onPress={() => deny.mutate()} />
          </>
        )}
      </Screen>
    </RequireScreen>
  );
}
