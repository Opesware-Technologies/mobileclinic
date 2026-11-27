import { CameraView, useCameraPermissions } from 'expo-camera';
import * as Haptics from 'expo-haptics';
import { useRef } from 'react';
import { Platform, View } from 'react-native';
import { useI18n } from '../i18n';
import { Button, T } from '../ui/components';
import { colors, radius, space } from '../ui/theme';

/** Barcode symbologies on medication packs and unit doses (GS1 DataMatrix, GS1-128, EAN/UPC) plus the QR wristband. */
export const MED_BARCODES = ['datamatrix', 'code128', 'ean13', 'ean8', 'upc_a', 'upc_e', 'qr'] as const;
export const BAND_BARCODES = ['qr'] as const;

/**
 * Inline bedside scanner (expo-camera) used by the eMAR give flow for the wristband (C-02) and the medication pack (C-01). It hands back the raw scanned
 * text only; the server resolves what it means. One delivery per mount.
 */
export function BedsideScanner({ kind, onScanned, onCancel, hint: hintText }: { kind: 'band' | 'med' | 'pair'; onScanned: (data: string) => void; onCancel: () => void; hint?: string }) {
  const { t } = useI18n();
  const [perm, requestPerm] = useCameraPermissions();
  const done = useRef(false);
  const camera = Platform.OS !== 'web';
  const hint = hintText ?? (kind === 'med' ? t('emarScanHintMed') : t('emarScanHintBand'));   // 'pair': a PC pairing QR (QR only)
  return (
    <View style={{ gap: space.s }}>
      {camera && perm?.granted ? (
        <View style={{ aspectRatio: 1.4, borderRadius: radius.l, overflow: 'hidden', backgroundColor: colors.navy }}>
          <CameraView style={{ flex: 1 }} facing="back" accessibilityLabel={hint}
            barcodeScannerSettings={{ barcodeTypes: [...(kind === 'med' ? MED_BARCODES : BAND_BARCODES)] }}
            onBarcodeScanned={(r) => {
              if (done.current || !r.data) return;
              done.current = true;
              Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
              onScanned(r.data);
            }} />
        </View>
      ) : camera ? (
        <View style={{ gap: space.s }}>
          <T variant="secondary" muted>{t('cameraNeeded')}</T>
          <Button kind="secondary" icon="camera-outline" title={t('allowCamera')} onPress={() => requestPerm()} />
        </View>
      ) : null}
      <T variant="secondary" muted>{hint}</T>
      <Button kind="secondary" compact title={t('emarCancelScan')} onPress={onCancel} style={{ alignSelf: 'flex-start' }} />
    </View>
  );
}
