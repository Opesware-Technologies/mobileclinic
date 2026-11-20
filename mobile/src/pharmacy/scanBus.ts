/** One-shot hand-off from the product barcode scanner back to the dispense page. */
let waiting: ((code: string) => void) | null = null;
export function awaitProductScan(cb: (code: string) => void) { waiting = cb; }
export function deliverProductScan(code: string): boolean {
  const cb = waiting;
  waiting = null;
  if (!cb) return false;
  cb(code);
  return true;
}
