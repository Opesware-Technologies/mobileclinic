# SESSION STATE (updated 2026-11-13, Pass 2)

- **Bot/identity check:** `gh api user --jq .login` -> `exerateanalytical` (owner account, not the bot). Treating HARD LIMITS as absolute.
- **Current pass:** Pass 2 (functional inventory) - documents delivered in the Pass 2 PR; **Pass 3 not started**.
- **Done this session:** Task 0 -> PRs #26/#27, closed by the owner as subsumed by #29; Pass 2 -> docs/inventory/{SCREENS,ENTITIES,BUSINESS_RULES,ROLES,WORKFLOWS,COVERAGE_MATRIX,PASS_3_PLAN,ENGINE_METHODS}.md + scripts/inventory/*.py.
- **Headline findings:** sync marks records "synced" without any network call (BR-019); 34 of 62 collections have no Java skeleton and none are production-complete; no allergy/interaction/max-dose/FEFO enforcement; payment, bed, accession and clinic-number logic have defects (see BUSINESS_RULES known issues); only 1 of 7 RBAC permission codes is ever checked; patient portal has no identity check; login accepts any 4+ char password (demo).
- **Main now contains the merged stack (#29, 25 PRs).** The module skeletons from #13-#25 are on main as untyped JSON scaffolds; Pass 3 supersedes them. **Before deploying firestore.rules the `saas_admin` claim must be set** (D9).
- **Next steps:** Pass 3A (patient_access -> outpatient_clinical -> orders_medication) per PASS_3_PLAN.md, one module per PR; first re-read clinicalDeidentifierService.ts rules when reaching research_ctms (D16).
- **Needs human decision:** regenerate package-lock.json; confirm checklist file location (D15); approve SYNC_PROTOCOL.md (still AWAITING APPROVAL).

---
