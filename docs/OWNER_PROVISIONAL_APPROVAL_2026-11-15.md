# Owner provisional approval of all rules (evaluation period)

Date recorded: 2026-11-15. Source: the owner's written instruction in the working session ("I approve all rules. Evaluation period will determine if we change the rules or not, but make rules configurable").

## What this records
- The owner approves, for the **evaluation period**, every rule listed in `docs/OWNER_SIGNOFF_BASELINE_2026-11-15.json` (40 items) as the starting policy.
- After the evaluation period the owner decides, from observed results, whether to change any rule.
- **Every rule must be configurable** (data, versioned, audited, editable by an authorised admin), not fixed in code. Rules that are still fixed in code are a defect to be fixed (see `docs/DECISIONS_LOG.md` D1200).

## What this does not change
- It is the owner's approval only. It does not stand in for a licensed clinician, pharmacist, accountant, payroll specialist or lawyer where a law or a clinic's own policy requires one. The `required_signers` in the baseline stay listed so the owner can see who else may be needed before real patient data.
- No gate is switched on by this document. Every per-tenant gate still defaults OFF and an admin turns it ON for a named tenant, typing the sign-off reference and policy version (for example `OWNER-PROVISIONAL-2026-11-15 / v1`).
- Safety and legal rules that protect patients (never block emergency care, never delete clinical records, audit logging, tenant isolation) are not configurable away.
- Nothing is deployed and no real patient data is loaded by this approval.

## How it is used
1. When an admin enables a gate for the evaluation, the reference field carries this document's id: `OWNER-PROVISIONAL-2026-11-15`, policy version `v1`.
2. Each rule change during evaluation creates a new policy version (maker-checker where it exists) so the evaluation can be compared version by version.
3. At the end of the evaluation the owner records a decision (keep / change / retire) per rule in this folder.
