# Review Briefing — SVY-21573: Extend form navigation graph with bug-triage lookup (resolve a described UI location to a form + its interactive elements)

**Risk: MODERATE**
The servoy-eclipse part is additive, but Servoy-Copilot 378b46bc and `PersistMoveService` compile only against a cypress plugin that has the new public `FormSpecGenerator` constants, so build resolution across repos is unverified.

## In one paragraph
The case asked for tools that turn a bug report's wording ("the orders screen") into a form name, the path to it, and its buttons and handlers. That feature lives almost entirely in Servoy-Copilot (`locateForm`, `getFormInteractiveElements`) and in skill4servoy routing. A follow-up comment showed the E2E-Tester could not create a form test for `footerfrm` because `hasTest` stayed false in a repo that keeps form tests as `.spec.cy.ts`. The only servoy-eclipse commit fixes that: form-spec discovery, generation, running and rename now accept `.spec.cy.ts` as well as `.spec.cy.js`. What could go wrong: the Copilot bundle now depends on new public constants in the cypress plugin, and that dependency is not enforced anywhere I could see.

## Scope reviewed
| Repository | Commit | Subject | Files | +/- |
|---|---|---|---|---|
| servoy-eclipse | `7549a33931` | form tests honor .spec.cy.ts as well as .spec.cy.js | 7 | +396/-49 |
| Servoy-Copilot | `770bbc79` | locateForm / getFormInteractiveElements feature | 19 | +3957/-135 |
| Servoy-Copilot | `378b46bc` | keep .ts spec extensions on form rename | 8 | +233/-9 |
| Servoy-Copilot | `0ab85472` | docs | 2 | +6/-6 |
| skill4servoy | `41d866e` | agent permissions and locate-a-screen recipe | 10 | +44/-16 |
| skill4servoy | `3fdc0ca` | route "generate a form spec" to #formtest / E2E-Tester | 2 | +3/-2 |

Branch: `master`. `7549a33931` is already on origin/release (2026.12.0) and origin/lts_2026 (tag 2026.3.3). No further merge-forward needed for servoy-eclipse.
Fix Version: `2026.12, 2026.3.3 LTS` — **Release-target check: MATCH (servoy-eclipse), INDETERMINATE (Servoy-Copilot, skill4servoy)**

servoy-eclipse: tag 2026.3.3 and origin/release both contain the commit. Servoy-Copilot and skill4servoy have only a master branch and nothing names a version for them. Please confirm which Copilot and skill releases ship with the 2026.12 and 2026.3.3 LTS Developer builds.

## Must look yourself
1. **Copilot build against the LTS target** — `Servoy-Copilot/bundles/com.servoy.eclipse.developer.mcp/src/.../services/PersistRenameService.java:67-79`, `PersistMoveService.java:873-875`
   An agent cannot see which servoy-eclipse p2 site the Copilot `.target` and Jenkins resolve. Question: does that site contain `7549a33931`, and does the MANIFEST's cypress version range exclude older builds? Both files use `FormSpecGenerator.SPEC_CY_EXTENSIONS` / `SPEC_SETUP_EXTENSIONS`.
2. **Real `.ts` repo behaviour** — `FormSpecGenerator.java:92-95, 302, 335`
   Needs a running Developer and Cypress. Question: with a repo whose form tests are `.spec.cy.ts`, does `hasTest` turn true for `footerfrm`, does `generateFormSpec` reuse the `.ts` spec, and does the run open the right file? Jira comment 2 says an end-to-end replay was done, but its text trails off and no result is recorded.
3. **Behaviour of `locateForm` against the spec** — `ServoyTestingServer.java` (tools `locateForm`, `getFormInteractiveElements`), `docs/SVY-21573-bug-triage-form-lookup.spec.md` in Servoy-Copilot
   Ranking and "ambiguous, never guess" are product judgement. Question: do real bug descriptions from your solutions resolve to the right form, and do ties return candidates only?

## Top risks
1. **[Medium]** Cross-repo API dependency is unenforced — `PersistRenameService.java:67-79` (Copilot)
   - A Copilot build resolved against a servoy-eclipse older than 2026-11-13 fails to compile. The 2026.3.3 tag has the constants, so the exposure is any earlier LTS drop. I confirmed by grep that `PersistMoveService` also uses the constants, which the regression report did not list.
   - Confirm by checking the Copilot target definition and MANIFEST version range.
   - Unprovable: build-resolution matter, not unit-testable.
   - Proof status: Not attempted
2. **[Low]** `.js` and `.ts` spec for the same form — `FormSpecGenerator.java:187-195` (`firstExisting`)
   - Discovery lists the form once and tooling picks the `.js`. Cypress `specPattern` `**/*.cy.{js,ts}` can still run both in a directory run, so the shown result and the executed file can differ.
   - Confirm by placing both files in `cy-form/` and running run-all.
   - Unprovable: depends on repo layout and Cypress behaviour.
   - Proof status: Not attempted
3. **[Low]** Extension chosen by majority count, no override — `FormSpecGenerator.detectSpecExtension`
   - A repo with more `.ts` than `.js` form specs gets generated `.ts` files with JS-style content. This fails only if the repo's `tsconfig` is strict. A tie gives `.js`.
   - Confirm by generating a spec in such a repo and running it.
   - Unprovable: needs a specific repo and Cypress setup.
   - Proof status: Not attempted
4. **[Low]** Changed tool and error text — `FormSpecRunner.java:399`, `generateFormSpec` return text
   - Messages now name the real file or both extensions. I did not check skill4servoy markdown for prompts that match the literal `.spec.cy.js`.
   - Confirm with `grep -r "spec.cy.js" skill4servoy`.
   - Unprovable: text matching in agent prompts is not unit-testable.
   - Proof status: Not attempted

## Reading order
1. `com.servoy.eclipse.cypress/.../services/FormSpecGenerator.java:187-370` — extension constants, `firstExisting`, path getters, `detectSpecExtension`.
2. `.../services/CypressTestDiscoveryService.java` — `hasFormTest`, `discoverAllTestForms` (the direct `hasTest=false` fix).
3. `.../services/FormSpecRunner.java:374-401` and `.../views/CypressTestResultsView.java` — run and open-file paths.
4. Servoy-Copilot `PersistRenameService.java`, `PersistMoveService.java:873` — consumers of the constants.
5. Servoy-Copilot `ServoyTestingServer.java` (`locateForm`, `getFormInteractiveElements`), then `FormLocatorService`, `FormInteractiveElementsService`.
6. skill4servoy permission and routing changes.

Skim only: Servoy-Copilot `0ab85472` (docs), and the large PDE test `FormInteractiveElementsIntegrationTest` (1063 lines) unless a locator result looks wrong.

## Manual test plan
**Verifying the fix**
1. In a solution whose `cy-form/` holds only `<sol>.<form>.spec.cy.ts` plus a setup file, call `getFormTests` / check `hasTest` for that form: expect true.
2. Call `generateFormSpec` for the same form: expect "Spec files already exist" naming the `.ts` file, and no `.js` created.
3. Run the form test and use "open test file" in the results view: expect the `.ts` file.
4. Rename the form with `renameFile`: expect the spec and setup keep their own extension.
5. Call `locateForm` with a phrase matching exactly one form, then a phrase matching two forms: expect `resolved` with elements, then `ambiguous` with candidates only.

**Regression checks**
1. JS-only repo: `generateFormSpec` on a new form still produces `.spec.cy.js` and `.spec.js`.
2. Empty or missing `cy-form/`: new spec is `.js`.
3. Both `.js` and `.ts` for one form: check run-all output and which file runs.
4. Module form (owner solution differs from active): spec is found via the owner-prefixed name.
5. E2E (`e2e/*.cy.js|ts`) discovery still lists the same tests.
6. Build Servoy-Copilot against the LTS 2026.3.x target.

**Automated checks worth running:** `eclipse-ide runJUnitTests` (`junitVersion "6"`) on project `com.servoy.eclipse.cypress.tests`: `CypressTestDiscoveryServiceTest` and `FormSpecRunnerTest` (now in `com.servoy.eclipse.cypress.services`). PDE: `FormSpecGeneratorModelIntegrationTest` via `PDEIntegrationTestsBase.launch`. Copilot: `PersistRenameServiceTest`, `ServoyTestingServerTest`, `RenamePersistIntegrationTest`.

**Surfaces to cover:** Developer with cypress plugin on 2026.12 and on 2026.3.3 LTS; Windows is enough for path logic. The NG client, designer and exporters are untouched and need no coverage.

## Security
No security relevance. The new MCP tools are read-only and bound `maxElements`. The security report asked whether `formName` can carry path separators. I traced it: `generateSpec` first calls `flattenedSolution.getForm(formName)` and returns "Form not found" before any path is built, so generation cannot be steered by a crafted name. `FormSpecRunner.runFormCypressTests` (line 392-395) passes the raw `formName` to `findExistingSpecFile`, which only probes for an existing file ending in `.spec.cy.js` or `.spec.cy.ts`. A name such as `../x` could in theory select a matching file outside `cy-form/` and run it, but it must already exist with that suffix and the tool is an existing one, so I rate this Low and pre-existing.

## Documentation drift
servoy-eclipse `AGENTS.md` says no `plainjunit` packages exist. Commit `7549a33931` added tests under `plainjunit`, and `ec95fff93a` (SVY-21819) later realigned them: `FormSpecRunnerTest` now sits in `com.servoy.eclipse.cypress.tests/.../cypress/services/`, which matches the document on master. The release checkout (`servoy/release`) still has `plainjunit` packages, so release and LTS branches have the old layout.

## Questions for the author
1. Which Servoy-Copilot and skill4servoy releases are meant to ship with Fix Versions 2026.12 and 2026.3.3 LTS?
2. Does the Copilot bundle restrict the required cypress bundle version, given it now uses `FormSpecGenerator.SPEC_CY_EXTENSIONS`?
3. What was the result of the end-to-end replay mentioned in Jira comment 2 (the text is cut off)?
4. Should an explicit setting override the `.ts`/`.js` majority rule for new specs?

## What I verified
- Read all three reports and the phase file.
- `FormSpecGenerator.generateSpec` rejects unknown form names before building any path (lines 80-95).
- Every `findExistingSpecFile` / `getSpecFilePath` caller in servoy-eclipse is `FormSpecRunner` (lines 392, 395) and internal. In Copilot the callers are `PersistRenameService`, `PersistMoveService` and `ServoyTestingServer`.
- `FormSpecRunnerTest` lives in `.../cypress/services/` on master.
- `generateFormSpec` tool description now documents the `.ts` option, matching the code.

## What I could not verify
- No running Developer, Cypress or Jenkins, so none of the manual plan was executed.
- I did not read `FormInteractiveElementsService` or `FormLocatorService` line by line, so the locator logic relies on the regression and narrative reports plus the author's tests. The regression report also skipped it.
- The skill4servoy markdown was not checked for literal `.spec.cy.js` matches.
- Reference search was grep-based, not JDT-semantic. Spotbugs was not run.

## Dropped findings
- Security "worth a second opinion" (path traversal in `getSpecFilePath` / `findExistingSpecFile`): not a new or exploitable issue as traced above; generation is guarded by the form lookup, the run path only probes for existing files with a fixed suffix. Kept as a Low note in the Security section only.
