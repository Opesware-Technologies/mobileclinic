/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared form-quality hooks: draft-loss protection, double-submit guard, inline validation, save feedback, formatting.
 */
export { useUnsavedChanges, hasUnsavedChanges, confirmDiscardChanges, discardMessage, isDraftDirty, type UnsavedChanges } from './useUnsavedChanges';
export { useSubmitGuard, savingLabel, type SubmitGuard } from './useSubmitGuard';
export { useFieldErrors, requiredMsg, type FieldErrors } from './formValidation';
export { useSaveFeedback } from './useSaveFeedback';
export { formatDate, formatDateTime, formatNumber, localeFor, toDateTimeLocalValue, todayIso } from './formatters';
export { VITAL_PLAUSIBILITY, vitalProblem, vitalInputAttrs, type VitalKey, type VitalLimit } from './vitalsLimits';
