# Agent Coordination & Handover Protocol: Google AI Studio & Antigravity

**Project:** Medicabria (formerly OPES Health Platform / MobileEMR)  
**Repository:** `exerateanalytical/mobileclinic`  
**Purpose:** Ensure seamless, conflict-free collaboration between Google AI Studio and Antigravity agents working concurrently on the same codebase.

---

## 1. Domain & File Ownership Boundary

To eliminate merge conflicts, clear architectural boundaries are established:

| Scope | Google AI Studio Agent | Antigravity Agent |
| :--- | :--- | :--- |
| **Primary Focus** | Cloud Backend, Security, Firebase, Data Licensing & SaaS Platform Admin | Hospital Core Clinical Modules, Offline Relational Store, Cameroon/CEMAC Localization & Statutory Flows |
| **Owned Files** | • `server.ts`<br>• `firestore.rules`<br>• `firebase-blueprint.json`<br>• `firebase-applet-config.json`<br>• `src/lib/firebase*`<br>• `src/middleware/auth.ts`<br>• `src/components/SaasPlatformAdmin.tsx`<br>• `src/components/PharmacyDataEngineView.tsx`<br>• `src/db/pharmacyDataEngine.ts`<br>• `src/__tests__/serverApi.test.ts`<br>• `src/__tests__/firestore.rules.test.ts` | • Clinical UI & Workspaces (Wave 2: #6, #17, #19, #20, #21, #22, #24)<br>• `src/components/FacilityManagementHub.tsx`<br>• `src/components/HospitalRevenueHub.tsx`<br>• `src/components/InsuranceVerifier.tsx`<br>• `src/components/PlatformMultipliersHub.tsx`<br>• `src/components/ClinicalIntakeWizard.tsx`<br>• `src/db/wave1Engine.ts`, `src/db/wave1SeedData.ts`<br>• `src/db/wave2Engine.ts`, `src/db/wave2SeedData.ts`<br>• `OPES_Health_Platform_—_Master_Blueprint_of_Modules,_Forms_&_Reports.md` |
| **Shared Chokepoint Files** | • `src/db/offlineSqlEngine.ts`<br>• `src/types/index.ts`<br>• `package.json` | *See Chokepoint Rules below* |

---

## 2. Shared Chokepoint Rules (Zero Conflict Mandate)

When modifying shared files (`src/db/offlineSqlEngine.ts`, `src/types/index.ts`, `package.json`):

### Rule 1: Strictly Additive Only
- **Never delete or rename existing methods, properties, or types.**
- When refactoring logic into sub-engines (such as `src/db/wave1Engine.ts`), **always preserve facade methods on `OfflineSqlEngine` (`offlineDb`)**. Existing UI hubs (`FacilityManagementHub`, `HospitalRevenueHub`, `InsuranceVerifier`, `PlatformMultipliersHub`) call methods on `offlineDb` directly. Deleting them breaks the build immediately.

### Rule 2: Modular Domain Files
- Do not dump hundreds of new methods directly into `offlineSqlEngine.ts`.
- Place new domain logic into dedicated wave files:
  - Wave 1: `src/db/wave1Engine.ts` & `src/db/wave1SeedData.ts`
  - Wave 2: `src/db/wave2Engine.ts` & `src/db/wave2SeedData.ts`
  - Wave 3: `src/db/wave3Engine.ts` & `src/db/wave3SeedData.ts`
- In `offlineSqlEngine.ts`, only add lightweight delegation calls and maintain persistence (`this.saveState()`, `this.logActivity()`).

### Rule 3: Union Type Preservation
- When updating union types like `AuditAction` or `SyncEntity` in `src/types/index.ts`, always append to the union; never truncate or replace existing union members.

### Rule 4: Zero-Breaking Test & Build Verification Gate
Before any commit or push, every agent MUST execute and verify:
1. `npx tsc --noEmit` exits with **0 errors**.
2. Core vitest suites pass:
   ```bash
   npx vitest run src/db/__tests__/wave1Multipliers.test.ts src/db/__tests__/offlineClinicalEngine.test.ts src/services/__tests__/clinicalDeidentifierService.test.ts src/components/__tests__/PharmacyDataEngine.test.tsx
   ```
3. `npm run build` completes cleanly.

---

## 3. Handover & Sync Protocol

1. **Before Starting Any Turn:**
   - Execute `git pull origin main` to inspect recent commits from the partner agent.
   - Run `npx tsc --noEmit` to verify baseline health.
2. **If Partner Agent Refactored a File:**
   - Verify that all existing API contracts remain intact.
   - If a method was removed from `offlineSqlEngine.ts`, immediately re-attach it as a delegation facade to the new domain engine so UI components never break.
3. **Commit Messages:**
   - Use conventional commit tags:
     - `feat(wave-1): ...`
     - `feat(wave-2): ...`
     - `feat(cloud): ...`
     - `fix(types): ...`
     - `chore(coordination): ...`
