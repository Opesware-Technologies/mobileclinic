
## Behaviour quirks frozen by characterization tests (src/db/__tests__/offlineEngineCharacterization.test.ts)
Need clinical/finance decision before the Java services replicate or fix them (Java must NOT silently change them):
- Billing: overpayment accepted, balance clamped to 0 (no refund/credit record).
- Billing: negative payment amounts accepted (increase balanceDue).
- Billing: payment for unknown invoice recorded without referential check.
- Inpatient: admitting to an already-occupied bed is not rejected.
