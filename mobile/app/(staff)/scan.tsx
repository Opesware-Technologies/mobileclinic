import { useMutation } from '@tanstack/react-query';
import { CameraView, useCameraPermissions } from 'expo-camera';
import * as Haptics from 'expo-haptics';
import { router, useLocalSearchParams } from 'expo-router';
import { useRef, useState } from 'react';
import { Platform, View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { useI18n } from '../../src/i18n';
import { Button, Field, ProblemView, Screen, T } from '../../src/ui/components';
import { RequireScreen } from '../../src/ui/nav';
import { deliverScan } from '../../src/ui/scanBus';
import { colors, radius, space } from '../../src/ui/theme';

/**
 * QR wristband scan (expo-camera) -> GET /patient-access/wristbands/{code} -> the patient's chart. Manual code entry is the fallback
 * (no camera, permission refused, damaged band). The code is opaque: it identifies a wristband, never a patient directly.
 * With ?return=1 the scanned patient id is handed back (scanBus) to the eMAR wristband check instead.
 */
export default function Scan() {
  const { t } = useI18n();
  const { ep } = useApp();
  const { return: ret } = useLocalSearchParams<{ return?: string }>();
  const [perm, requestPerm] = useCameraPermissions();
  const [code, setCode] = useState('');
  const busy = useRef(false);
  const m = useMutation({
    mutationFn: (c: string) => ep.scanWristband(c.trim()),
    onSuccess: (r) => {
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
      if (ret === '1' && deliverScan(r.banner.patientId)) router.back();
      else router.replace(`/(staff)/patient/${r.banner.patientId}`);
    },
    onSettled: () => { busy.current = false; },
  });
  const onScan = (data: string) => {
    if (busy.current || m.isPending) return;
    busy.current = true;
    m.mutate(data);
  };
  const camera = Platform.OS !== 'web';
  return (
    <RequireScreen id="wristbandScan">
      <Screen actionBar={<Button title={t('find')} onPress={() => m.mutate(code)} disabled={!code.trim()} busy={m.isPending} />}>
        {camera && perm?.granted ? (
          <View style={{ aspectRatio: 1, borderRadius: radius.l, overflow: 'hidden', backgroundColor: colors.navy }}>
            <CameraView style={{ flex: 1 }} facing="back" barcodeScannerSettings={{ barcodeTypes: ['qr'] }} onBarcodeScanned={(r) => onScan(r.data)}
              accessibilityLabel={t('scanHint')} />
          </View>
        ) : camera ? (
          <View style={{ gap: space.m }}>
            <T variant="secondary" muted>{t('cameraNeeded')}</T>
            <Button kind="secondary" icon="camera-outline" title={t('allowCamera')} onPress={() => requestPerm()} />
          </View>
        ) : null}
        <T variant="secondary" muted>{t('scanHint')}</T>
        <Field label={t('enterCode')} value={code} onChangeText={setCode} autoCapitalize="characters" autoCorrect={false} onSubmitEditing={() => code.trim() && m.mutate(code)} />
        {m.error ? <ProblemView error={m.error} /> : null}
      </Screen>
    </RequireScreen>
  );
}
