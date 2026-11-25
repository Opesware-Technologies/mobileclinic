/**
 * Health Chat file UI: attach menu (camera, photo library, PDF, in-app record) with the organisation's limits, pending files with progress / cancel / retry,
 * inline thumbnails and document cards in the thread, a full-screen image viewer with pinch-zoom, and opening a PDF.
 *
 * Privacy: images are fetched with the bearer token in headers (never in the URL) and the server answers no-store; the screen-capture lock of the app stays
 * on. A PDF is opened by writing it to the app's PRIVATE cache (never public storage) and handing it to the system viewer with expo-sharing, and only where
 * the organisation's share policy allows (canShare): there is no in-app PDF view in this APK (no WebView / PDF native module), so with sharing off
 * (the default for patient data) the document card explains that instead of opening it. The temporary file is deleted after the share sheet closes.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';
import { useState } from 'react';
import { ActivityIndicator, Alert, Image, Modal, PanResponder, Pressable, View, type GestureResponderEvent } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { API_BASE_URL } from '../config';
import { Button, T } from '../ui/components';
import { colors, MIN_TOUCH, radius, space } from '../ui/theme';
import { messagingPaths, type AttachmentPolicy, type AttachmentView } from './api';
import { formatBytes, type PendingFile } from './attachments';
import { useMt } from './strings';

export type AttachSource = 'camera' | 'library' | 'document' | 'record';

/** The limits line shown under the attach menu ("JPEG, PNG or PDF · up to 10 MB each · 5 per message"). */
export function limitsText(policy: AttachmentPolicy, lang: 'en' | 'fr', mt: ReturnType<typeof useMt>['mt']): string {
  const vars = { size: formatBytes(policy.maxBytes, lang), n: policy.maxPerMessage };
  if (policy.imagesEnabled && !policy.documentsEnabled) return mt('attachLimitsImagesOnly', vars);
  if (!policy.imagesEnabled && policy.documentsEnabled) return mt('attachLimitsDocsOnly', vars);
  return mt('attachLimits', vars);
}

/** The "+" attach menu: four sources, each >= 44 pt, plus the limits. */
export function AttachMenu({ policy, documentAvailable, onPick, onClose }: { policy: AttachmentPolicy; documentAvailable: boolean; onPick: (s: AttachSource) => void; onClose: () => void }) {
  const { lang, mt } = useMt();
  const insets = useSafeAreaInsets();
  const opts: { s: AttachSource; icon: keyof typeof Ionicons.glyphMap; label: string; disabled: boolean; hint?: string }[] = [
    { s: 'camera', icon: 'camera-outline', label: mt('attachCamera'), disabled: !policy.imagesEnabled },
    { s: 'library', icon: 'images-outline', label: mt('attachLibrary'), disabled: !policy.imagesEnabled },
    { s: 'document', icon: 'document-outline', label: mt('attachDocument'), disabled: !policy.documentsEnabled || !documentAvailable, hint: !documentAvailable ? mt('needsAppUpdate') : undefined },
    { s: 'record', icon: 'medkit-outline', label: mt('attachRecord'), disabled: false },
  ];
  return (
    <Modal visible transparent animationType="fade" onRequestClose={onClose}>
      <Pressable style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.35)' }} onPress={onClose} accessibilityRole="button" accessibilityLabel={mt('close')} />
      <View testID="attach-menu" accessibilityViewIsModal style={{ backgroundColor: colors.white, borderTopLeftRadius: radius.l, borderTopRightRadius: radius.l, padding: space.l, paddingBottom: Math.max(insets.bottom, space.l), gap: space.xs }}>
        <T variant="heading" accessibilityRole="header">{mt('attachMenu')}</T>
        {opts.map((o) => (
          <Pressable key={o.s} testID={`attach-${o.s}`} disabled={o.disabled} onPress={() => onPick(o.s)} accessibilityRole="button" accessibilityLabel={o.hint ? `${o.label}. ${o.hint}` : o.label}
            accessibilityState={{ disabled: o.disabled }} style={{ flexDirection: 'row', alignItems: 'center', gap: space.m, minHeight: MIN_TOUCH, paddingVertical: space.s, opacity: o.disabled ? 0.45 : 1 }}>
            <Ionicons name={o.icon} size={24} color={colors.navy} />
            <View style={{ flex: 1 }}>
              <T>{o.label}</T>
              {o.hint ? <T variant="small" muted>{o.hint}</T> : null}
            </View>
          </Pressable>
        ))}
        <T variant="small" muted testID="attach-limits">{limitsText(policy, lang, mt)}</T>
      </View>
    </Modal>
  );
}

/** A file in the composer: preview, name, size, progress, and cancel / retry / remove. */
export function PendingFileRow({ f, onCancel, onRetry, onRemove }: { f: PendingFile; onCancel: () => void; onRetry: () => void; onRemove: () => void }) {
  const { lang, mt } = useMt();
  const pct = Math.round(f.progress * 100);
  const state = f.status === 'uploading' ? mt('uploading', { p: pct }) : f.status === 'waiting' ? mt('uploadWaiting') : f.status === 'failed' ? mt('uploadFailed') : mt('uploaded');
  return (
    <View testID={`pending-${f.localId}`} accessible={false} style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, padding: space.s, borderRadius: radius.m, borderWidth: 1,
      borderColor: f.status === 'failed' ? colors.danger : colors.border, backgroundColor: colors.white }}>
      {f.kind === 'image'
        ? <Image source={{ uri: f.uri }} style={{ width: 44, height: 44, borderRadius: radius.s }} accessibilityIgnoresInvertColors accessible={false} />
        : <View style={{ width: 44, height: 44, alignItems: 'center', justifyContent: 'center' }}><Ionicons name="document-text-outline" size={26} color={colors.navy} /></View>}
      <View style={{ flex: 1, minWidth: 0 }} accessible accessibilityLabel={`${f.name}, ${state}${f.error && f.status === 'failed' ? `. ${f.error}` : ''}`}
        accessibilityValue={f.status === 'uploading' ? { min: 0, max: 100, now: pct } : undefined}>
        <T variant="small" numberOfLines={1}>{f.name}</T>
        <T variant="small" muted>{[f.size != null ? formatBytes(f.size, lang) : null, state].filter(Boolean).join(' · ')}</T>
        {f.status === 'uploading' ? (
          <View style={{ height: 4, backgroundColor: colors.hairline, borderRadius: 2, marginTop: 2 }}><View style={{ width: `${pct}%`, height: 4, backgroundColor: colors.navy, borderRadius: 2 }} /></View>
        ) : null}
        {f.status === 'failed' && f.error ? <T variant="small" style={{ color: colors.danger }} numberOfLines={2}>{f.error}</T> : null}
      </View>
      {f.status === 'uploading' ? <Button compact kind="tertiary" title={mt('cancel')} onPress={onCancel} /> : null}
      {f.status === 'failed' ? <Button compact kind="tertiary" title={mt('retry')} onPress={onRetry} /> : null}
      {f.status !== 'uploading' ? (
        <Pressable onPress={onRemove} accessibilityRole="button" accessibilityLabel={mt('removeFile', { name: f.name })} hitSlop={6}
          style={{ width: MIN_TOUCH, height: MIN_TOUCH, alignItems: 'center', justifyContent: 'center' }}>
          <Ionicons name="close-circle-outline" size={22} color={colors.textMuted} />
        </Pressable>
      ) : null}
    </View>
  );
}

const authed = (path: string, token: string | null) => ({ uri: `${API_BASE_URL}${path}`, headers: token ? { Authorization: `Bearer ${token}` } : undefined });

/** Files of a message: image thumbnails (tap = viewer) and document cards (name, type, size). */
export function MessageAttachments({ files, token, onOpenImage, onOpenDocument }: {
  files: AttachmentView[]; token: string | null; onOpenImage: (a: AttachmentView) => void; onOpenDocument: (a: AttachmentView) => void;
}) {
  const { lang, mt } = useMt();
  if (!files.length) return null;
  return (
    <View style={{ gap: space.xs, marginTop: space.xs }}>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
        {files.filter((a) => a.kind === 'image').map((a) => <Thumb key={a.id} a={a} token={token} label={mt('openImage', { name: a.fileName })} onPress={() => onOpenImage(a)} />)}
      </View>
      {files.filter((a) => a.kind === 'document').map((a) => (
        <Pressable key={a.id} testID={`doc-${a.id}`} onPress={() => onOpenDocument(a)} accessibilityRole="button"
          accessibilityLabel={mt('openDocument', { name: a.fileName, type: 'PDF', size: formatBytes(a.byteSize, lang) })}
          style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, minHeight: MIN_TOUCH, padding: space.s, borderRadius: radius.m, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.white }}>
          <Ionicons name="document-text-outline" size={24} color={colors.navy} />
          <View style={{ flex: 1, minWidth: 0 }}>
            <T variant="secondary" numberOfLines={2}>{a.fileName}</T>
            <T variant="small" muted>PDF · {formatBytes(a.byteSize, lang)}</T>
          </View>
          <Ionicons name={a.canShare ? 'open-outline' : 'lock-closed-outline'} size={18} color={colors.textMuted} />
        </Pressable>
      ))}
    </View>
  );
}

function Thumb({ a, token, label, onPress }: { a: AttachmentView; token: string | null; label: string; onPress: () => void }) {
  const [failed, setFailed] = useState(false);
  const ratio = a.width && a.height ? a.width / a.height : 1;
  const w = 160, h = Math.round(Math.min(220, Math.max(90, w / ratio)));
  return (
    <Pressable testID={`thumb-${a.id}`} onPress={onPress} accessibilityRole="imagebutton" accessibilityLabel={label}
      style={{ width: w, height: h, borderRadius: radius.m, overflow: 'hidden', backgroundColor: colors.fill, alignItems: 'center', justifyContent: 'center' }}>
      {failed ? <Ionicons name="image-outline" size={28} color={colors.textMuted} />
        : <Image source={authed(messagingPaths.attachmentThumb(a.id), token)} style={{ width: w, height: h }} resizeMode="cover" onError={() => setFailed(true)} accessible={false} />}
    </Pressable>
  );
}

// ---- pinch-zoom (pure helpers are unit tested) ----
export const clampScale = (s: number) => Math.min(5, Math.max(1, s));
export const distance = (t: readonly { pageX: number; pageY: number }[]) => {
  const [a, b] = t;
  return a && b ? Math.hypot(a.pageX - b.pageX, a.pageY - b.pageY) : 0;
};

type ZoomView = { scale: number; x: number; y: number };
/** Pinch / pan / double-tap state machine for the viewer; owns the authoritative view and pushes copies to React state. */
class ZoomGesture {
  private v: ZoomView = { scale: 1, x: 0, y: 0 };
  private startDist = 0; private startScale = 1; private startX = 0; private startY = 0; private lastTap = 0;
  readonly responder;
  constructor(private push: (v: ZoomView) => void) {
    this.responder = PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderGrant: (e: GestureResponderEvent) => {
        const now = e.nativeEvent.timestamp;
        if (e.nativeEvent.touches.length === 1 && now - this.lastTap < 280) this.set(this.v.scale > 1 ? { scale: 1, x: 0, y: 0 } : { scale: 2.5, x: 0, y: 0 });
        this.lastTap = now; this.startDist = distance(e.nativeEvent.touches); this.startScale = this.v.scale; this.startX = this.v.x; this.startY = this.v.y;
      },
      onPanResponderMove: (e, s) => {
        const t = e.nativeEvent.touches;
        if (t.length >= 2) {
          if (!this.startDist) { this.startDist = distance(t); this.startScale = this.v.scale; return; }
          const scale = clampScale(this.startScale * (distance(t) / this.startDist));
          this.set(scale === 1 ? { scale, x: 0, y: 0 } : { ...this.v, scale });
        } else if (this.v.scale > 1) {
          this.set({ ...this.v, x: this.startX + s.dx, y: this.startY + s.dy });
        }
      },
      onPanResponderRelease: () => { this.startDist = 0; },
    });
  }
  private set(v: ZoomView) { this.v = v; this.push(v); }
}

/** Full-screen image viewer: pinch to zoom (1x-5x), drag to pan while zoomed, double-tap toggles 2.5x. Share only where the policy allows. */
export function ImageViewer({ a, token, onClose, onShare }: { a: AttachmentView; token: string | null; onClose: () => void; onShare?: () => void }) {
  const { mt } = useMt();
  const insets = useSafeAreaInsets();
  const [view, setView] = useState({ scale: 1, x: 0, y: 0 });
  const [loading, setLoading] = useState(true);
  const [zoom] = useState(() => new ZoomGesture(setView));
  return (
    <Modal visible animationType="fade" onRequestClose={onClose} supportedOrientations={['portrait', 'landscape']}>
      <View style={{ flex: 1, backgroundColor: '#000' }} testID="image-viewer">
        <View {...zoom.responder.panHandlers} style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }} accessible accessibilityLabel={`${a.fileName}. ${mt('viewerZoomHint')}`}>
          <Image source={authed(messagingPaths.attachmentContent(a.id), token)} resizeMode="contain" onLoadEnd={() => setLoading(false)} accessible={false}
            style={{ width: '100%', height: '100%', transform: [{ translateX: view.x }, { translateY: view.y }, { scale: view.scale }] }} />
          {loading ? <ActivityIndicator style={{ position: 'absolute' }} color="#fff" /> : null}
        </View>
        <View style={{ position: 'absolute', top: insets.top + space.s, left: space.s, right: space.s, flexDirection: 'row', justifyContent: 'space-between' }}>
          <Pressable onPress={onClose} accessibilityRole="button" accessibilityLabel={mt('viewerClose')} testID="viewer-close"
            style={{ width: MIN_TOUCH, height: MIN_TOUCH, borderRadius: radius.pill, backgroundColor: 'rgba(0,0,0,0.5)', alignItems: 'center', justifyContent: 'center' }}>
            <Ionicons name="close" size={26} color="#fff" />
          </Pressable>
          {a.canShare && onShare ? (
            <Pressable onPress={onShare} accessibilityRole="button" accessibilityLabel={mt('share')} testID="viewer-share"
              style={{ width: MIN_TOUCH, height: MIN_TOUCH, borderRadius: radius.pill, backgroundColor: 'rgba(0,0,0,0.5)', alignItems: 'center', justifyContent: 'center' }}>
              <Ionicons name="share-outline" size={24} color="#fff" />
            </Pressable>
          ) : null}
        </View>
      </View>
    </Modal>
  );
}

/**
 * Opens / shares a file outside the app, only when the policy allows (canShare): downloads it (download=true, audited server side) to the app's private
 * cache, hands it to the system share sheet / viewer, then deletes the temporary copy. Returns false when the policy does not allow it.
 */
export async function shareOutside(a: AttachmentView, token: string | null): Promise<boolean> {
  if (!a.canShare || !(await Sharing.isAvailableAsync())) return false;
  const target = new File(Paths.cache, `hc-${a.id.replace(/[^a-zA-Z0-9-]/g, '')}${a.kind === 'image' ? (a.contentType === 'image/png' ? '.png' : '.jpg') : '.pdf'}`);
  try {
    const f = await File.downloadFileAsync(`${API_BASE_URL}${messagingPaths.attachmentContent(a.id, true)}`, target, { headers: token ? { Authorization: `Bearer ${token}` } : {}, idempotent: true });
    await Sharing.shareAsync(f.uri, { mimeType: a.contentType, dialogTitle: a.fileName, UTI: a.kind === 'document' ? 'com.adobe.pdf' : undefined });
    return true;
  } finally {
    try { if (target.exists) target.delete(); } catch { /* best effort */ }
  }
}

/** Document tap: open in the system viewer where allowed; otherwise explain (no in-app PDF view in this APK). */
export async function openDocument(a: AttachmentView, token: string | null, mt: ReturnType<typeof useMt>['mt']) {
  try {
    if (!(await shareOutside(a, token))) Alert.alert(a.fileName, mt('pdfNoViewer'));
  } catch {
    Alert.alert(a.fileName, mt('fileUnavailable'));
  }
}
