/** Sharing pipeline: capture the card view at full resolution (react-native-view-shot) and hand the PNG to the OS share sheet (expo-sharing). */
import * as Sharing from 'expo-sharing';
import { captureRef } from 'react-native-view-shot';
import type { RefObject } from 'react';
import { CAPTURE } from './guilloche.config';
import type { CardFormat, CardHandle } from './ShareCard';

export async function captureCard(ref: RefObject<CardHandle | null>, format: CardFormat): Promise<string> {
  if (!ref.current) throw new Error('card not ready');
  const size = CAPTURE[format];
  return captureRef(ref, { format: 'png', quality: 1, result: 'tmpfile', width: size.width, height: size.height });
}

/** Returns 'shared' when the share sheet opened, 'unavailable' when the platform cannot share (the image uri is still returned). */
export async function shareCard(ref: RefObject<CardHandle | null>, format: CardFormat, dialogTitle: string): Promise<{ result: 'shared' | 'unavailable'; uri: string }> {
  const uri = await captureCard(ref, format);
  if (!(await Sharing.isAvailableAsync())) return { result: 'unavailable', uri };
  await Sharing.shareAsync(uri, { mimeType: 'image/png', UTI: 'public.png', dialogTitle });
  return { result: 'shared', uri };
}
