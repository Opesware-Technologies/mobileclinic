
## Behaviour quirks frozen by characterization tests (src/db/__tests__/offlineEngineCharacterization.test.ts)
Need clinical/finance decision before the Java services replicate or fix them (Java must NOT silently change them):
- Billing: overpayment accepted, balance clamped to 0 (no refund/credit record).
- Billing: negative payment amounts accepted (increase balanceDue).
- Billing: payment for unknown invoice recorded without referential check.
- Inpatient: admitting to an already-occupied bed is not rejected.

## Sync conflict rules (placeholder)
Per-entity conflict policy for /api/v1/sync is currently reject-on-mismatch; review queue entities configurable via SyncService.DEFAULT_REVIEW_ENTITIES. Clinical owners to confirm which entities are never auto-merged (allergies, results, medication, billing amounts suggested).
