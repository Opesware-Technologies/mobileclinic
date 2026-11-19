/** One-shot hand-off from the wristband scanner back to the screen that opened it (eMAR bedside check). */
let waiting: ((patientId: string) => void) | null = null;
export function awaitScan(cb: (patientId: string) => void) { waiting = cb; }
export function deliverScan(patientId: string): boolean {
  const cb = waiting;
  waiting = null;
  if (!cb) return false;
  cb(patientId);
  return true;
}
