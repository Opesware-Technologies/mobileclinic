/** The home shift chip's clock refreshes every minute (startTicker drives useNow). */
import { startTicker } from '../src/lib/useNow';


describe('startTicker', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());
  it('ticks immediately, then every minute, and stops', () => {
    let t = 1_000;
    const seen: number[] = [];
    const stop = startTicker((n) => seen.push(n), 60_000, () => t);
    expect(seen).toEqual([1_000]);
    t = 61_000; jest.advanceTimersByTime(60_000);
    t = 121_000; jest.advanceTimersByTime(60_000);
    expect(seen).toEqual([1_000, 61_000, 121_000]);
    stop(); jest.advanceTimersByTime(180_000);
    expect(seen).toHaveLength(3);
  });
});
