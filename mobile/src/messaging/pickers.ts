/**
 * Sources for Health Chat files: camera, photo library (expo-image-picker, already in the APK) and PDF documents.
 *
 * PDF picking needs the ExpoDocumentPicker native module (package expo-document-picker), which is NOT in the current APK. It is looked up at run time
 * with requireOptionalNativeModule: on today's APK the "Document" option is shown as unavailable ("needs an app update"); once a build includes
 * expo-document-picker the same JS works without another code change.
 */
import { requireOptionalNativeModule } from 'expo';
import * as ImagePicker from 'expo-image-picker';
import { IMAGE_QUALITY } from './attachments';

export interface Picked { uri: string; name: string | null; mimeType: string | null; size: number | null }
export type PickResult = { kind: 'picked'; file: Picked } | { kind: 'cancelled' } | { kind: 'denied' } | { kind: 'unavailable' };

type DocPickerModule = { getDocumentAsync(o: { type: string[]; copyToCacheDirectory: boolean; multiple: boolean }): Promise<{ canceled: boolean; assets?: { uri: string; name: string; size?: number; mimeType?: string }[] | null }> };

export const documentPickerAvailable = () => !!requireOptionalNativeModule<DocPickerModule>('ExpoDocumentPicker');

const imageOpts: ImagePicker.ImagePickerOptions = { mediaTypes: ['images'], quality: IMAGE_QUALITY, exif: false, allowsEditing: false, allowsMultipleSelection: false };

function fromAsset(a: ImagePicker.ImagePickerAsset): Picked {
  return { uri: a.uri, name: a.fileName ?? null, mimeType: a.mimeType ?? 'image/jpeg', size: a.fileSize ?? null };
}

export async function pickFromCamera(): Promise<PickResult> {
  const perm = await ImagePicker.requestCameraPermissionsAsync();
  if (!perm.granted) return { kind: 'denied' };
  const r = await ImagePicker.launchCameraAsync(imageOpts);
  return r.canceled || !r.assets?.[0] ? { kind: 'cancelled' } : { kind: 'picked', file: fromAsset(r.assets[0]) };
}

export async function pickFromLibrary(): Promise<PickResult> {
  const perm = await ImagePicker.requestMediaLibraryPermissionsAsync();
  if (!perm.granted) return { kind: 'denied' };
  const r = await ImagePicker.launchImageLibraryAsync(imageOpts);
  return r.canceled || !r.assets?.[0] ? { kind: 'cancelled' } : { kind: 'picked', file: fromAsset(r.assets[0]) };
}

export async function pickDocument(): Promise<PickResult> {
  const m = requireOptionalNativeModule<DocPickerModule>('ExpoDocumentPicker');
  if (!m) return { kind: 'unavailable' };
  const r = await m.getDocumentAsync({ type: ['application/pdf'], copyToCacheDirectory: true, multiple: false });
  const a = r.canceled ? null : r.assets?.[0];
  return a ? { kind: 'picked', file: { uri: a.uri, name: a.name, mimeType: a.mimeType ?? 'application/pdf', size: a.size ?? null } } : { kind: 'cancelled' };
}
