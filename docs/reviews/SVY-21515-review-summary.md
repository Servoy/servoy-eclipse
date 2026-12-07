# Review Summary — SVY-21515: MCP: Cypress should be using node/npm settings of servoy.ini and install automatically

**Risk: MODERATE.** On master and release, `FormSpecRunner.resolveNodeTools()` still carries the lts_2026 logic (`pnpmMode=false`), so Cypress ignores `servoy.jsRuntime=pnpm`. The author confirmed this and tracks it in SVY-21928 (Open).

Scope reviewed:
- servoy-eclipse `bc9bb589f8` (on master, release, lts_2026) and `e9aa36a366` (master, release): the same change landed twice, 9 files, +1677/-211.
- Servoy-Copilot `de153fe8` (master only): `FormPreviewService` now calls `configureCypressEnvironment`.

## Author follow-up (Jira comment, 2026-12-07)
- The 684 plain JUnit tests in `com.servoy.eclipse.cypress.plainjunit` pass on lts_2026. No manual testing yet.
- The pnpm gap is confirmed: correct on lts_2026, but the merge-up never wired it. Tracked in **SVY-21928** (Open, "Relates" link).
- When node extraction is disabled (mainly test runs), every `resolveNodeTools()` call waits the full 120 s. The author considers this not an issue in normal use. Accepted as is.
- The author notes that the change is also on lts_2026 and needs the matching LTS Fix Version.

Fix Version `2026.12` — release-target check: **MISMATCH (partial)**
- servoy-eclipse, 2026.12: satisfied. `origin/release` is 2026.12.0 rc and contains both commits.
- servoy-eclipse, lts_2026: `bc9bb589f8` is on `origin/lts_2026`, but the issue has no LTS Fix Version. Add the matching LTS version (author agrees).
- Servoy-Copilot: INDETERMINATE. The repo has no release or lts branch, and `de153fe8` is on master only. It needs `FormSpecRunner.configureCypressEnvironment`, so the two repos must be built together.

## Manual test plan

**Verifying the fix** (the author has not done manual testing yet)
1. Set `-Dservoy.nodePath` and `-Dservoy.npmPath` to a system node. Delete the folder under `.metadata/.plugins/com.servoy.eclipse.cypress/`. Call `testForm`. Cypress should install with that node and run.
2. Repeat with the bundled runtime (no properties). Extraction should finish and the install should work.
3. Check the Cypress binary lands in `.metadata/.plugins/com.servoy.eclipse.cypress/cypress-cache`. Check `showFormInBrowser` from Copilot works with the paired Copilot build.

**Regression checks**
1. `-Dservoy.jsRuntime=pnpm`: expected gap on master and release until SVY-21928 is fixed. Verify it on the SVY-21928 fix.
2. Use an e2e-test-scripts project with Cypress in `package.json`, no `node_modules` and no network. Check the run result.
3. NG client build and WAR export still extract node exactly once after the `extractNode()` change.
4. Run two MCP runs at once during a first install. The second should wait, not corrupt anything.
5. Cover Windows and at least one of macOS or Linux (the `node cypress/bin/cypress` launch was not run by the review).

Automated: `com.servoy.eclipse.cypress.tests`, package `com.servoy.eclipse.cypress.plainjunit` (JUnit 6, seconds).

## Possible improvements / follow-ups
- SVY-21928: make `FormSpecRunner.resolveNodeTools()` honour `Activator.isPnpmMode()` / `getPnpmPath()` on master and release, and fix the stale "does not exist on lts_2026" comment at `FormSpecRunner.java:613`.
- Add the LTS Fix Version to SVY-21515.
- Open question: a failed `npm install` in the e2e project now aborts the run (it used to fall back to the internal Cypress). Confirm this is intended. The install now only triggers when `package.json` lists `cypress`.
- First run after upgrade installs Cypress 15 and a binary of about 250 MB inside the first MCP call, under a static lock. The old `developer.mcp/cypress` folder is orphaned.
- `extractNode()` is now one-shot, so a failed first extraction job is never retried.
- Low: redact `user:pass@` URL patterns from install output returned to the MCP client. Consider an exact Cypress version or a lockfile instead of `^15.13.1`.
- Run-phase timeout is still not enforced (the spec lists it as open).
- The Copilot `npx` fallback in `FormPreviewService` still derives `npx` from `nodePath.getParent()`.

## Proof status
No proof tests were attempted (all candidates are integration-level or unprovable).
