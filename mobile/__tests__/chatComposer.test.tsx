/**
 * Owner bug (APK build 5): the Health Chat message box sat under the Android navigation bar, the keyboard covered it, and at large text
 * the input shrank to nothing. Asserts: composer bottom padding = max(inset, 8) (keyboard hidden) / 8 (keyboard up), the frame pads by the
 * keyboard overlap, the message list is a flex sibling that ends above the composer, the send button is >= 44 pt, enabled and pressable,
 * and nothing absolutely positioned covers the composer. Synthetic demo data only.
 */
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, type ReactElement } from 'react';
import { Dimensions, Keyboard, StyleSheet } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { createRoot, type TestInstance } from 'test-renderer';
import { ChatFrame, composerBottomPadding, isChatRoute, keyboardOverlap } from '../src/messaging/chatLayout';
import { messagingDemoRoutes } from '../src/messaging/demo';
import { Composer, composerMaxHeight } from '../src/messaging/ui';
import { ConversationScreen } from '../src/messaging/screens';

jest.mock('expo-router', () => ({ router: { push: jest.fn(), replace: jest.fn(), back: jest.fn() }, usePathname: () => '/conversation/cv1' }));
const demo = async (path: string) => {
  if (path.includes('/banner')) return { fullName: 'Jean Exemple', ageYears: 61, sex: 'male', mrn: 'DEMO-1', allergies: [], allergiesRecorded: true }; const r = messagingDemoRoutes.find(([re]) => re.test(path)); return r ? r[1]() : {}; };
const mockApi = {
  get: jest.fn((p: string) => demo(p)), request: jest.fn((_m: string, p: string) => demo(p)), post: jest.fn(async () => ({})), create: jest.fn(async () => ({})),
  getWithEtag: jest.fn(async (p: string) => ({ status: 200, data: await demo(p), etag: null })),
};
jest.mock('../src/AppProvider', () => ({ useApp: () => ({ api: mockApi, user: { name: 'Demo', roles: ['triage_nurse'] }, online: true, queue: null, ep: {} }) }));

const flat = (n: TestInstance) => StyleSheet.flatten(n.props.style) ?? {};
/** host node (resolved style) */
const byId = (root: TestInstance, id: string) => (root.queryAll((n) => n.props.testID === id && typeof n.type === 'string')[0] ?? root.queryAll((n) => n.props.testID === id)[0])!;
/** the node carrying the handler (Pressable / TextInput component) */
const handler = (root: TestInstance, id: string, prop: string) => {
  const n = root.queryAll((x) => x.props.testID === id)[0]!;
  return n;
};

const mounted: { unmount: () => void }[] = [];
afterEach(async () => { for (const m of mounted.splice(0)) await act(async () => { m.unmount(); }); });

async function mount(el: ReactElement, bottom = 48) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const root = createRoot();
  await act(async () => {
    root.render(<SafeAreaProvider initialMetrics={{ frame: { x: 0, y: 0, width: 360, height: 780 }, insets: { top: 24, left: 0, right: 0, bottom } }}>
      <QueryClientProvider client={qc}>{el}</QueryClientProvider></SafeAreaProvider>);
  });
  await act(async () => { await new Promise((r) => setTimeout(r, 20)); });
  mounted.push({ unmount: () => { root.unmount(); qc.clear(); } });
  return root.container;
}
const composer = (onSend = jest.fn(async () => true)) => <ChatFrame><Composer onSend={onSend} picker={() => null} /></ChatFrame>;

describe('chat composer layout helpers', () => {
  it('bottom padding is max(inset, 8) with the keyboard hidden, 8 while it is up', () => {
    expect(composerBottomPadding(48, false)).toBe(48); // Android 3-button navigation bar
    expect(composerBottomPadding(24, false)).toBe(24); // gesture bar
    expect(composerBottomPadding(0, false)).toBe(8);
    expect(composerBottomPadding(48, true)).toBe(8);
  });
  it('keyboard overlap is the covered part of the frame, never negative', () => {
    expect(keyboardOverlap(780, 480)).toBe(300); // edge-to-edge: window not resized
    expect(keyboardOverlap(480, 480)).toBe(0); // window resized by the OS
    expect(keyboardOverlap(400, 480)).toBe(0);
  });
  it('input grows to 5 lines then scrolls, at any text size', () => {
    expect(composerMaxHeight(1)).toBe(22 * 5 + 16);
    expect(composerMaxHeight(2)).toBeGreaterThan(composerMaxHeight(1));
  });
  it('the update banner never floats over a chat composer', () => {
    expect(isChatRoute('/conversation/cv1')).toBe(true);
    expect(isChatRoute('/compose')).toBe(true);
    expect(isChatRoute('/message/m1')).toBe(true);
    expect(isChatRoute('/messages')).toBe(false);
    expect(isChatRoute('/')).toBe(false);
  });
});

describe('Composer', () => {
  it('pads by the 48 pt navigation-bar inset, and only 8 pt once the keyboard is up', async () => {
    const handlers: Record<string, (e: unknown) => void> = {};
    const spy = jest.spyOn(Keyboard, 'addListener').mockImplementation(((ev: string, cb: (e: unknown) => void) => { handlers[ev] = cb; return { remove: () => undefined }; }) as never);
    const root = await mount(composer());
    expect(flat(byId(root, 'composer')).paddingBottom).toBe(48);
    const show = handlers.keyboardWillShow ?? handlers.keyboardDidShow;
    const hide = handlers.keyboardWillHide ?? handlers.keyboardDidHide;
    await act(async () => { show!({ endCoordinates: { screenY: 480, height: 300, screenX: 0, width: 360 } }); });
    expect(flat(byId(root, 'composer')).paddingBottom).toBe(8);
    await act(async () => { hide!({}); });
    expect(flat(byId(root, 'composer')).paddingBottom).toBe(48);
    spy.mockRestore();
  });
  it('send button: >= 44 pt, disabled while empty, enabled and pressable once text is typed', async () => {
    const onSend = jest.fn(async () => true);
    const root = await mount(composer(onSend));
    const send = () => byId(root, 'composer-send');
    expect(flat(send()).width).toBeGreaterThanOrEqual(44);
    expect(flat(send()).height).toBeGreaterThanOrEqual(44);
    expect(handler(root, 'composer-send', 'onPress').props.accessibilityState.disabled).toBe(true);
    await act(async () => { handler(root, 'composer-input', 'onChangeText').props.onChangeText('Synthetic: please review'); });
    expect(handler(root, 'composer-send', 'onPress').props.accessibilityState.disabled).toBe(false);
    await act(async () => { const p = handler(root, 'composer-send', 'onPress').props; await (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
    expect(onSend).toHaveBeenCalledWith(expect.objectContaining({ text: 'Synthetic: please review', priority: 'routine' }));
  });
  it('the input takes the remaining width with a 44 pt minimum height and a 5-line cap', async () => {
    const root = await mount(composer());
    const s = flat(byId(root, 'composer-input'));
    expect(s.flex).toBe(1);
    expect(s.minHeight).toBeGreaterThanOrEqual(44);
    expect(s.maxHeight).toBe(composerMaxHeight(Dimensions.get('window').fontScale));
    expect(s.maxHeight).toBeLessThanOrEqual(composerMaxHeight(10)); // capped at MAX_FONT_SCALE
    expect(byId(root, 'composer-input').props.multiline).toBe(true);
  });
  it('priority / template / attach are behind the options toggle (not squeezing the input)', async () => {
    const root = await mount(composer());
    expect(root.queryAll((n) => n.props.testID === 'composer-options')).toHaveLength(0);
    await act(async () => { const p = handler(root, 'composer-options-toggle', 'onPress').props; (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
    expect(root.queryAll((n) => n.props.testID === 'composer-options').length).toBeGreaterThan(0);
  });
});

describe('ConversationScreen', () => {
  it('message list is a flex sibling above the composer; nothing absolutely positioned covers the composer', async () => {
    const root = await mount(<ConversationScreen id="cv1" />);
    const frame = byId(root, 'chat-frame');
    expect(flat(frame).flex).toBe(1);
    const list = byId(root, 'message-list');
    expect(flat(list).flex).toBe(1);
    expect(flat(list).position).not.toBe('absolute');
    expect(StyleSheet.flatten(list.props.contentContainerStyle).paddingBottom).toBeGreaterThan(0);
    // composer is the last child of the frame, after the list's container: the list ends where the composer starts
    const order = frame.queryAll((n) => n.props.testID === 'message-list' || n.props.testID === 'composer').map((n) => n.props.testID);
    expect(order.indexOf('message-list')).toBeLessThan(order.lastIndexOf('composer'));
    expect(flat(byId(root, 'composer')).paddingBottom).toBe(48);
    const overlays = root.queryAll((n) => typeof n.type === 'string' && flat(n).position === 'absolute' && n.props.pointerEvents !== 'none');
    for (const o of overlays) expect(o.queryAll((n) => n.props.testID === 'composer')).toHaveLength(0); // no absolute layer wraps the composer
    const composerNode = byId(root, 'composer');
    const absInsideComposer = composerNode.queryAll((n) => typeof n.type === 'string' && flat(n).position === 'absolute');
    expect(absInsideComposer).toHaveLength(0);
    expect(root.queryAll((n) => n.props.testID === 'orders-notice').length).toBeGreaterThan(0);
  });
});

describe('disclosure purpose states (patient chat)', () => {
  const withPurposes = (state: 'loading' | 'error' | 'ready', onRetry = jest.fn()) => (
    <ChatFrame><Composer onSend={jest.fn(async () => true)} picker={() => null} patientId="p-demo" purposes={state === 'ready' ? [{ code: 'consult', label: 'Consult', active: true, requiresText: false } as never] : []}
      purposesState={state} onRetryPurposes={onRetry} /></ChatFrame>
  );
  it('purpose list failed (network / 5xx): error state with retry, send stays disabled', async () => {
    const retry = jest.fn();
    const root = await mount(withPurposes('error', retry));
    expect(root.queryAll((n) => n.props.testID === 'purpose-error').length).toBeGreaterThan(0);
    await act(async () => { handler(root, 'composer-input', 'onChangeText').props.onChangeText('Synthetic: please review'); });
    expect(handler(root, 'composer-send', 'onPress').props.accessibilityState.disabled).toBe(true);
  });
  it('purpose list loading: loading state, send disabled', async () => {
    const root = await mount(withPurposes('loading'));
    expect(root.queryAll((n) => n.props.testID === 'purpose-loading').length).toBeGreaterThan(0);
    await act(async () => { handler(root, 'composer-input', 'onChangeText').props.onChangeText('Synthetic: please review'); });
    expect(handler(root, 'composer-send', 'onPress').props.accessibilityState.disabled).toBe(true);
  });
});

describe('disclosure purpose on file-only messages (patient chat, #356)', () => {
  const done = { localId: 'l1', uri: 'file:///cache/wound.jpg', name: 'wound.jpg', type: 'image/jpeg' as const, kind: 'image' as const, size: 1000, key: 'k1',
    status: 'done' as const, progress: 1, attachmentId: 'att-1' };
  const files = { policy: { maxBytes: 10 * 1024 * 1024, imagesEnabled: true, documentsEnabled: true, imageTypes: ['image/jpeg'], documentTypes: ['application/pdf'], maxPerMessage: 5,
    maxImageSide: 4096, sharePatientData: false, shareOther: false, version: 0 }, documentAvailable: true, pending: [done], online: true,
    add: jest.fn(), cancel: jest.fn(), retry: jest.fn(), remove: jest.fn() };
  const purposes = [{ code: 'consult', label: 'Consult', active: true, requiresText: false, position: 0 }, { code: 'other', label: 'Other', active: true, requiresText: true, position: 1 }];
  const fileOnly = (onSend: jest.Mock, patientId: string | null | undefined) => (
    <ChatFrame><Composer onSend={onSend} picker={() => null} files={files as never} patientId={patientId} purposes={purposes as never} purposesState="ready" /></ChatFrame>
  );
  const disabled = (root: TestInstance) => handler(root, 'composer-send', 'onPress').props.accessibilityState.disabled;
  /** Purpose buttons in display order (labels are localised by code, so pick by position: 0 = consult, 1 = other). */
  const press = async (root: TestInstance, code: 'consult' | 'other') => {
    const picker = root.queryAll((n) => n.props.testID === 'purpose-picker')[0]!;
    const buttons = picker.queryAll((n) => n.props.accessibilityRole === 'button' && typeof (n.props.onPress ?? n.props.onClick) === 'function');
    await act(async () => { const p = buttons[code === 'consult' ? 0 : 1]!.props; (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
  };

  it('a photo with no text needs a purpose before it can be sent, and carries it', async () => {
    const onSend = jest.fn(async () => true);
    const root = await mount(fileOnly(onSend, 'p-demo'));
    expect(root.queryAll((n) => n.props.testID === 'purpose-picker').length).toBeGreaterThan(0);
    expect(disabled(root)).toBe(true);   // file uploaded, no text, no purpose
    await press(root, 'consult');
    expect(disabled(root)).toBe(false);
    await act(async () => { const p = handler(root, 'composer-send', 'onPress').props; await (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
    expect(onSend).toHaveBeenCalledWith(expect.objectContaining({ text: '', purposeCode: 'consult', purposeText: null, files: [expect.objectContaining({ attachmentId: 'att-1' })] }));
  });

  it('a purpose that needs a reason waits for the reason on a file-only message too', async () => {
    const onSend = jest.fn(async () => true);
    const root = await mount(fileOnly(onSend, 'p-demo'));
    await press(root, 'other');
    expect(disabled(root)).toBe(true);
    const reason = root.queryAll((n) => typeof n.props.onChangeText === 'function' && n.props.testID !== 'composer-input')[0]!;
    await act(async () => { reason.props.onChangeText('Synthetic: wound review'); });
    expect(disabled(root)).toBe(false);
    await act(async () => { const p = handler(root, 'composer-send', 'onPress').props; await (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
    expect(onSend).toHaveBeenCalledWith(expect.objectContaining({ text: '', purposeCode: 'other', purposeText: 'Synthetic: wound review' }));
  });

  it('while the conversation is still loading (patient unknown) nothing can be sent', async () => {
    const root = await mount(fileOnly(jest.fn(async () => true), undefined));
    expect(disabled(root)).toBe(true);
  });

  it('a chat without a patient sends a file-only message without a purpose', async () => {
    const onSend = jest.fn(async () => true);
    const root = await mount(fileOnly(onSend, null));
    expect(root.queryAll((n) => n.props.testID === 'purpose-picker')).toHaveLength(0);
    expect(disabled(root)).toBe(false);
    await act(async () => { const p = handler(root, 'composer-send', 'onPress').props; await (p.onPress ?? p.onClick)({ nativeEvent: {} }); });
    expect(onSend).toHaveBeenCalledWith(expect.objectContaining({ text: '', purposeCode: null }));
  });
});
