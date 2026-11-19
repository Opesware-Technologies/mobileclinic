import { CameraView, useCameraPermissions } from 'expo-camera';
import * as Haptics from 'expo-haptics';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { Platform, View } from 'react-native';
import { useI18n } from '../../../src/i18n';
import { deliverProductScan } from '../../../src/pharmacy/scanBus';
import { usePharmacyT } from '../../../src/pharmacy/strings';
import { Button, Field, Screen, T } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { colors, radius, space } from '../../../src/ui/theme';

/** Product barcode scan (EAN/UPC/GS1 DataMatrix/Code 128) handed back to the dispense page; typed entry is the fallback. */
export default function ProductScan() {
  const { t } = useI18n();
  const p = usePharmacyT();
  const [perm, requestPerm] = useCameraPermissions();
  const [code, setCode] = useState('');
  const done = useRef(false);
  const use = (c: string) => {
    if (done.current || !c.trim()) return;
    done.current = true;
    Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
    deliverProductScan(c.trim());
    router.back();
  };
  const camera = Platform.OS !== 'web';
  return (
    <RequireScreen id="pharmacyQueue">
      <Screen actionBar={<Button title={p('ph_use')} onPress={() => use(code)} disabled={!code.trim()} />}>
        {camera && perm?.granted ? (
          <View style={{ aspectRatio: 1, borderRadius: radius.l, overflow: 'hidden', backgroundColor: colors.navy }}>
            <CameraView style={{ flex: 1 }} facing="back" barcodeScannerSettings={{ barcodeTypes: ['ean13', 'ean8', 'upc_a', 'upc_e', 'code128', 'datamatrix', 'qr'] }}
              onBarcodeScanned={(r) => use(r.data)} accessibilityLabel={p('ph_scanHint')} />
          </View>
        ) : camera ? (
          <View style={{ gap: space.m }}>
            <T variant="secondary" muted>{t('cameraNeeded')}</T>
            <Button kind="secondary" icon="camera-outline" title={t('allowCamera')} onPress={() => requestPerm()} />
          </View>
        ) : null}
        <T variant="secondary" muted>{p('ph_scanHint')}</T>
        <Field label={p('ph_enterBarcode')} value={code} onChangeText={setCode} autoCapitalize="none" autoCorrect={false} onSubmitEditing={() => use(code)} />
      </Screen>
    </RequireScreen>
  );
}
