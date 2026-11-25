import { useMutation } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../AppProvider';
import { ApiProblem } from '../api/problem';
import type { HealthIdResolution } from '../api/endpoints';
import { useI18n, type StringKey } from '../i18n';
import { Button, Card, ProblemView, Screen, T, Toast } from '../ui/components';
import { bannerFrom, PatientBanner } from '../ui/PatientBanner';
import { space } from '../ui/theme';
import { nfcAvailability, readHealthIdTag, type NfcAvailability } from './nfc';

type Phase = 'idle' | 'scanning' | 'resolving' | 'done';

/** Maps a read failure / resolve problem to the message shown (never the token). */
export function messageFor(kind: string): StringKey {
  switch (kind) {
    case 'unsupported': return 'nfcUnsupported';
    case 'disabled': return 'nfcDisabled';
    case 'timeout': return 'nfcTimeout';
    case 'not_health_tag': return 'nfcNotHealthTag';
    case 'revoked': return 'nfcRevoked';
    case 'unknown': return 'nfcUnknown';
    default: return 'nfcUnknown';
  }
}

/**
 * "Tap patient card": NFC read -> POST /patient-access/health-id-tags/resolve -> patient banner + "Open patient". Falls back to the camera
 * wristband scan when the phone has no NFC or it is off. Revoked (409) and unknown (404) cards say so; a valid card of a patient not
 * registered here shows the OPES Health Network answer (never stored) or "network not configured".
 */
export function NfcTap() {
  const { t } = useI18n();
  const { ep } = useApp();
  const [avail, setAvail] = useState<NfcAvailability | null>(null);
  const [phase, setPhase] = useState<Phase>('idle');
  const [readIssue, setReadIssue] = useState<string | null>(null);
  useEffect(() => { let live = true; nfcAvailability().then((a) => { if (live) setAvail(a); }); return () => { live = false; }; }, []);

  const resolve = useMutation({
    mutationFn: (payload: string) => ep.resolveHealthIdTag(payload),
    onSuccess: () => { Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined); },
    onSettled: () => setPhase('done'),
  });

  const scan = async () => {
    setReadIssue(null);
    resolve.reset();
    setPhase('scanning');
    const r = await readHealthIdTag({ alertMessage: t('nfcHint') });
    if (r.kind !== 'ok') {
      if (r.kind === 'unsupported' || r.kind === 'disabled') setAvail(r.kind);
      setReadIssue(r.kind === 'cancelled' ? null : r.kind);
      setPhase('idle');
      return;
    }
    setPhase('resolving');
    resolve.mutate(r.payload);
  };

  const err = resolve.error;
  const status = err instanceof ApiProblem ? err.status : null;
  const fallback = <Button kind="secondary" icon="scan-outline" title={t('nfcUseCamera')} onPress={() => router.push('/(staff)/scan')} />;

  return (
    <Screen title={t('nfcTap')}>
      <View style={{ gap: space.m }} testID="nfc-tap">
        {avail === 'unsupported' || avail === 'disabled' ? (
          <View style={{ gap: space.m }} testID={`nfc-${avail}`}>
            <Toast tone="warning" text={t(messageFor(avail))} />
            {fallback}
          </View>
        ) : (
          <>
            <T variant="secondary" muted>{phase === 'scanning' ? t('nfcScanning') : phase === 'resolving' ? t('nfcResolving') : t('nfcHint')}</T>
            <Button icon="phone-portrait-outline" title={phase === 'done' ? t('nfcTryAgain') : t('nfcScan')} onPress={scan} busy={phase === 'scanning' || phase === 'resolving'} disabled={avail === null} />
          </>
        )}
        {readIssue ? <View testID={`nfc-issue-${readIssue}`}><Toast tone="warning" text={t(messageFor(readIssue))} />{readIssue === 'timeout' ? null : fallback}</View> : null}
        {status === 409 ? <View testID="nfc-revoked"><Toast tone="danger" text={t('nfcRevoked')} /></View>
          : status === 404 ? <View testID="nfc-unknown"><Toast tone="warning" text={t('nfcUnknown')} /></View>
          : err ? <ProblemView error={err} /> : null}
        {resolve.data ? <Resolved r={resolve.data} /> : null}
      </View>
    </Screen>
  );
}

function Resolved({ r }: { r: HealthIdResolution }) {
  const { t } = useI18n();
  if (r.outcome === 'local' && r.banner) {
    const id = r.banner.patientId;
    return (
      <View style={{ gap: space.m }} testID="nfc-local">
        <PatientBanner p={bannerFrom(r.banner)} />
        <Button icon="person-outline" title={t('openPatient')} onPress={() => router.replace(`/(staff)/patient/${id}`)} />
      </View>
    );
  }
  if (r.outcome === 'network' && r.network) {
    const n = r.network;
    return (
      <Card title={t('nfcNetworkPatient')}>
        <View testID="nfc-network" style={{ gap: space.s }}>
          <T variant="heading">{n.displayName ?? n.networkPatientId}</T>
          <T variant="secondary">{[n.ageYears != null ? `${n.ageYears}` : null, n.sex, n.homeFacilityName].filter(Boolean).join(' · ')}</T>
          {n.allergyFlags?.length ? <T variant="secondary">{n.allergyFlags.join(', ')}</T> : null}
          <T variant="secondary" muted>{t('nfcNetworkNotStored')}</T>
        </View>
      </Card>
    );
  }
  return <View testID="nfc-network-not-configured"><Toast tone="warning" text={t('nfcNetworkNotConfigured')} /></View>;
}
