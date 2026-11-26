import { useEffect, useState } from 'react';
import { AppState } from 'react-native';

/** Calls onTick every periodMs (and once immediately); returns a stop function. Pure enough to test with fake timers. */
export function startTicker(onTick: (now: number) => void, periodMs = 60_000, clock: () => number = Date.now): () => void {
  onTick(clock());
  const id = setInterval(() => onTick(clock()), periodMs);
  return () => clearInterval(id);
}

/**
 * Current time, refreshed every minute while mounted and at once when the app comes back to the foreground
 * (timers do not fire while the app is suspended). No navigator needed, so it also works in tests and outside a stack.
 */
export function useNow(periodMs = 60_000): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const stop = startTicker(setNow, periodMs);
    const sub = AppState.addEventListener('change', (s) => { if (s === 'active') setNow(Date.now()); });
    return () => { stop(); sub.remove(); };
  }, [periodMs]);
  return now;
}
