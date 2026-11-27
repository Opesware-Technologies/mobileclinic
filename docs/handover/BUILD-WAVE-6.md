# Build wave 6: shared brief (every agent reads this)

Repo: /home/user/mobileclinic (remote Opesware-Technologies/mobileclinic). The owner approved building the plan below. Branch from the base named in your task, in your own worktree:
`git -C /home/user/mobileclinic fetch origin && git -C /home/user/mobileclinic worktree add /home/user/wt-<you> -B <branch> <base>`

For node_modules, symlink `/home/user/mobileclinic/node_modules` (repo root) and `/home/user/wt-int/mobile/node_modules` (mobile). Don't install into either. If you need a new dependency, pin the exact version and report it.

## Hard rules (also in scratchpad/mobile-audit/WAVE-BRIEF.md, read it)
- Never edit the web app (repo-root src/** outside src/main, src/test, src/api/generated via gen.sh, and the src/__tests__/openapiContract.test.ts exemption list). The web belongs to the desktop session. Write web needs into your report.
- Java code structure:
  - hexagonal module, JdbcTemplate
  - forced RLS (opes_app NOBYPASSRLS)
  - role check before reading the body
  - Idempotency-Key on creates/actions, If-Match on updates
  - audit, RFC 9457 errors, outbox events
  - no invented clinical numbers: anything you write from memory is configurable and marked "verification required"
- Flyway: use ONLY your assigned block, with global unique versions. Run scripts/check-flyway-duplicates.sh.
- Every new permitAll route is pinned in scripts/preflight-check.sh with a justification (avoid adding any).
- Feature flags: reuse existing module flags (`api.mobile_practitioner`, `api.secure_comms`, `api.workforce`, `api.outpatient_clinical`). New behaviour defaults OFF or safe.
- Maven, one at a time: `flock /tmp/mvn-agents.lock mvn -B -q -Dtest='<yours>,ApiKeyDomainTest,AuthorizationMatrixE2eTest,*ContractTest,ModuleBoundariesTest,RlsCoverageTest,LegacyIsolationTest,ReplayFacilityGuardTest,TenantListIndexTest' -Dauthz.regen=true -Dsurefire.failIfNoSpecifiedTests=false test`.
  - Run long gates with run_in_background and a timeout ≥ 3600000. Other agents share the lock.
  - Never pkill mvn, java or node.
- After API changes:
  - update src/test/resources/authz/expected-roles.json
  - commit the regenerated docs/AUTHORIZATION_MATRIX.md
  - map new paths in ApiProducts.java (ApiKeyDomainTest), or tag them `platform` if they are self-service
  - run `bash /tmp/claude-0/-home-user-mobileclinic/e0174ef2-1506-5e0e-91a7-2a4a213be862/scratchpad/gen.sh` from your worktree root
  - make cursor-less GET lists either cursor-paginated or exempted with a reason in openapiContract.test.ts
  - run vitest src/__tests__/openapiContract.test.ts
- Mobile:
  - EN+FR for every string, synthetic data only, accessible (labels, 44pt targets, font scale up to 2.0)
  - demo mode (src/demo/demo.ts) must cover new screens
  - prefer JS-only so changes can ship over the air; a native change must be called out
  - gates: `npx tsc --noEmit`, `npx jest`, `npx eslint .`, `npm run test:patient`
- Commits end with:
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01LcifjLQ5gfzHbpSKfBuhTq
- Push with `git -c push.negotiate=true push -u origin <branch>`. Never force-push. Do NOT open PRs or comment on GitHub; the coordinator does that. Never deploy. Never publish OTA updates.
- Report:
  - what you built (endpoints: method, path, roles)
  - migrations
  - tests, with results
  - shared files touched
  - what's left for desktop/web
  - final sha

## Flyway blocks
- Worklist: V60630-39
- Audit: V60640-49
- Alerts/NEWS2/emergency codes: V60650-59
- Handoff/pairing: V60660-69
- Role/dashboard: V60670-79

## Decisions (coordinator defaults; owner may revise)
- A result acknowledged in a Health Chat by an entitled clinician also counts as the result acknowledgement. Tenant setting `chat_ack_counts_as_result_ack`, default true.
- Admins keep their current access in this wave. Removing their clinical access is a later, separate change that needs the owner's sign-off. Flag it, don't change it.
- Splitting out ward_nurse is NOT in this wave (Keycloak and realm change). Ward and triage nurses keep `triage_nurse`; the app home adapts to the assignment if data allows.
- Patient "who viewed my record": build the endpoint behind tenant setting `patient_access_log_visible`, default false.
- Emergency codes: tenant catalogue, no built-in meanings. Seed only clearly labelled examples, marked "verification required — set per facility", and disabled by default.

## Plan reference
The full plan text is in the coordinator's conversation. Key facts:
- Android channels stat/urgent/messages are not created in the app. Being fixed on feat/mobile-ux-polish; don't duplicate.
- Chat audit uses UPDATE_SYSTEM_CONFIG everywhere (ClinicalMessagingService.java). Needs proper actions.
- Three separate stores (chat ack, clinician_inbox_task, result loop) need unifying into a per-person worklist with a source-based dedupe key.
- MAX_FONT_SCALE is 1.4 in mobile/src/ui/theme.ts.
- The staff home is a tile grid from PractitionerService (DASHBOARD_ROLES excludes radiographer and cashier). The NEWS2 tile is "not available" without an alert window.
