import './mocks';

// jsdom has no env(safe-area-inset-*): mock the insets the device would report
jest.mock('react-native-safe-area-context', () => {
  const actual = jest.requireActual('react-native-safe-area-context');
  return { ...actual, useSafeAreaInsets: () => ({ top: 47, bottom: 34, left: 0, right: 0 }) };
});
import { render, setApi } from './harness';
import { ComposeScreen } from '../screens/Messages';
import { bottomBarPadding } from '../../ui/keyboard';

/** Owner fix: the composer / bottom action bar must clear the home indicator, gesture bar and 3-button bar. */
describe('bottom action bar respects the safe area', () => {
  it('pads by the bottom inset plus a gap; only the gap while the keyboard is up', () => {
    expect(bottomBarPadding(34, false)).toBe(46); // iPhone home indicator
    expect(bottomBarPadding(48, false)).toBe(60); // Android 3-button navigation
    expect(bottomBarPadding(0, false)).toBe(12);
    expect(bottomBarPadding(34, true)).toBe(12);
  });
  it('the message composer send bar sits above the home indicator (inset 34)', async () => {
    setApi({});
    await render(<ComposeScreen />);
    const bar = document.querySelector('[data-testid="action-bar"]') as HTMLElement;
    expect(bar).not.toBeNull();
    expect(getComputedStyle(bar).paddingBottom).toBe('46px');
    expect(bar.textContent).toContain('Send');
  });
});
