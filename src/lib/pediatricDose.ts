/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * BR-009 pediatric dose calculator, extracted VERBATIM from OfflineSqlEngine.calculatePediatricDose so it can be tested and ported to Java with golden vectors.
 * CLINICAL-RISK: this is PURE ARITHMETIC. It has NO safety limits: no maximum dose, no minimum weight, no input validation (negative, zero, NaN and
 * Infinity all flow through). A concentration of 0 (or any falsy value) yields no millilitre figure. Not clinically validated.
 */
export function calculatePediatricDose(weightKg: number, mgPerKg: number, concentrationMgPerMl?: number): { mg: number, ml?: number } {
  const mg = weightKg * mgPerKg;
  const ml = concentrationMgPerMl ? mg / concentrationMgPerMl : undefined;
  return { mg, ml };
}
