/* Imported first by every patient test so the module mocks are registered before the screens load. */
jest.mock('@expo/vector-icons/Ionicons', () => { const I = () => null; I.glyphMap = {}; return { __esModule: true, default: I }; });
jest.mock('expo-haptics', () => ({ impactAsync: jest.fn(async () => undefined), selectionAsync: jest.fn(async () => undefined), notificationAsync: jest.fn(async () => undefined), ImpactFeedbackStyle: { Light: 'light' } }));
jest.mock('../../AppProvider', () => ({ useApp: () => require('./harness').mockApp() }));
jest.mock('../api', () => ({ ...jest.requireActual('../api'), createPatientApi: () => require('./harness').fake.api }));
jest.mock('expo-router', () => ({ router: { push: jest.fn(), back: jest.fn() }, useLocalSearchParams: () => ({}) }));
jest.mock('expo-web-browser', () => ({ openBrowserAsync: jest.fn(async () => ({})) }));
export {};
