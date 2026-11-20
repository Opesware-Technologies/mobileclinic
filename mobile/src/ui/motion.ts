/** Reduce Motion (D-10): sheets, toasts and transitions slide only when the OS allows it; otherwise they fade (or appear). */
import { useEffect, useState } from 'react';
import { AccessibilityInfo } from 'react-native';

export function useReduceMotion(): boolean {
  const [reduce, setReduce] = useState(false);
  useEffect(() => {
    let alive = true;
    AccessibilityInfo.isReduceMotionEnabled?.().then((v) => { if (alive) setReduce(!!v); }).catch(() => undefined);
    const sub = AccessibilityInfo.addEventListener?.('reduceMotionChanged', (v: boolean) => setReduce(!!v));
    return () => { alive = false; sub?.remove?.(); };
  }, []);
  return reduce;
}

/** Modal animation for a bottom sheet: slide normally, fade when reduce motion is on. */
export const sheetAnimation = (reduce: boolean): 'slide' | 'fade' => (reduce ? 'fade' : 'slide');
