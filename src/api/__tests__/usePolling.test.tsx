import { describe, it, expect, vi, afterEach } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { usePolling, nextPollDelay } from '../usePolling';
import { ApiProblem } from '../opesClient';

afterEach(() => vi.useRealTimers());

describe('usePolling', () => {
  it('backoff doubles on failure up to the cap and resets on success', () => {
    expect(nextPollDelay(1000, false, 1000, 8000)).toBe(2000);
    expect(nextPollDelay(8000, false, 1000, 8000)).toBe(8000);
    expect(nextPollDelay(8000, true, 1000, 8000)).toBe(1000);
  });

  it('refreshes on a timer, backs off after an error and stops on 403', async () => {
    vi.useFakeTimers();
    let n = 0;
    const load = vi.fn(async () => {
      n++;
      if (n === 2) throw new TypeError('network');
      if (n === 4) throw new ApiProblem(403, { status: 403 });
      return n;
    });
    const { result } = renderHook(() => usePolling(load, { baseMs: 1000, maxMs: 4000 }));
    await act(async () => { await vi.advanceTimersByTimeAsync(0); });
    expect(result.current.data).toBe(1);
    await act(async () => { await vi.advanceTimersByTimeAsync(1000); });
    expect(result.current.error?.kind).toBe('network');
    expect(result.current.nextDelayMs).toBe(2000);
    await act(async () => { await vi.advanceTimersByTimeAsync(2000); });
    expect(result.current.data).toBe(3);
    expect(result.current.error).toBeNull();
    await act(async () => { await vi.advanceTimersByTimeAsync(1000); });
    expect(result.current.error?.kind).toBe('forbidden');
    expect(result.current.nextDelayMs).toBeNull();
    const calls = load.mock.calls.length;
    await act(async () => { await vi.advanceTimersByTimeAsync(60_000); });
    expect(load.mock.calls.length).toBe(calls);
  });
});
