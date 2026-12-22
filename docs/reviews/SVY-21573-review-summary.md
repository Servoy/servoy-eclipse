# Review Briefing — SVY-21573: Extend form navigation graph with bug-triage lookup: resolve a described UI location to a form + its interactive elements

**Risk: MODERATE**
The rating comes from the change to `findForm`'s form source. It now reads the editing flattened solution, so it silently drops forms of import-hook modules and returns equal-score forms in hash order instead of active-solution-first. The commit says `findForm` output is unchanged.

## In one paragraph
The AI agents could find a form by name ("how do I get to form X"), but they could not go from a bug reporter's wording ("the orders screen") to the real form and the buttons and handlers on it. Servoy-Copilot adds two read-only MCP tools on the `servoy-test` server. `locateForm` ranks forms with `findForm`'s scoring and returns either one form or the tied candidates. For a single match it also returns the path from the main form and the form's interactive elements. `getFormInteractiveElements` lists the elements and their resolved handlers from the design-time model. A follow-up fixed two causes of a reported blocker. In servoy-eclipse, the Cypress plugin only knew `.spec.cy.js`, so repos with `.spec.cy.ts` form tests showed `hasTest=false`. In skill4servoy, the Orchestrator had no route for the words "form spec". Two things can go wrong. First, the refactor of `findForm` changes which forms it returns and in what order. Second, the servoy-eclipse part shipped in the 2026.3.3 patch, so headless and IDE "run all form tests" now also run `.spec.cy.ts` files that were ignored before.

## Scope reviewed
| Repository | Commit | Subject | Files | +/- |
|---|---|---|---|---|
| servoy-eclipse | `7549a33931` | form tests honor `.spec.cy.ts` as well as `.spec.cy.js` | 7 | +396/-49 |
| Servoy-Copilot | `770bbc79` | `locateForm` / `getFormInteractiveElements`, `findForm` scoring refactor | 19 | +3957/-135 |
| Servoy-Copilot | `378b46bc` | rename keeps spec/setup file extension | 8 | +233/-9 |
| Servoy-Copilot | `0ab85472` | docs | 2 | +6/-6 |
| skill4servoy | `41d866e` | tool grants and prompt guidance for the new tools | 10 | +44/-16 |
| skill4servoy | `3fdc0ca` | `#formtest` route covers "form spec" | 2 | +3/-2 |

Branch: servoy-eclipse `master`, and `7549a33931` is already on `origin/release` and `origin/lts_2026`. Servoy-Copilot and skill4servoy are on `master` only.
Fix Version: `2026.12, 2026.3.3 LTS` — **Release-target check: MATCH (servoy-eclipse) / INDETERMINATE (Servoy-Copilot, skill4servoy)**
- servoy-eclipse: tag `2026.3.3` and `origin/release` both contain `7549a33931`, so both Fix Versions are satisfied.
- Servoy-Copilot and skill4servoy: their commits are only on `master`, and Jira names no version for them. Please confirm whether the Copilot tools are meant to reach 2026.3.3 LTS users. The skill4servoy text says the tools need a "2026.12" build.

## Must look yourself
1. **Is losing import-hook forms in `findForm`/`locateForm` acceptable?** — Servoy-Copilot `bundles/com.servoy.eclipse.developer.mcp/src/com/servoy/eclipse/developer/mcp/services/ServoySolutionService.java:219-225`
   The old code walked `getModulesOfActiveProject()`, which includes import hooks. The new code walks the flattened solution, which does not include them. Whether import-hook modules in real customer solutions hold forms a user would report a bug on is a product question. Decide whether this is acceptable or should be restored.
2. **Patch-line behaviour change for form tests** — `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/CypressTestDiscoveryService.java:43,81`, consumed by `headless/HeadlessFormTestExecutor.java:94,99`
   On 2026.3.3, `.spec.cy.ts` files in `cy-form/` are now discovered and run by headless CI, "Run all form tests" and the menu enablement. The ticket intends this. The question is whether a 2026.3.x patch should change which tests a customer's CI runs, and whether this needs a release note. The TypeScript scaffolding for generated specs (`d27f42b3c7`, SVY-21802) is only on `origin/master`.
3. **Routing of "spec" wording** — skill4servoy `skills/servoy-orchestrator/context/routes.md` (`#formtest` trigger, 3fdc0ca)
   "Spec" also means the Phase 1-3 `spec.md` and component `.spec` files. A request such as "write a spec for changing the orders form" might now route to `#formtest` instead of `#build`. Only a replay against the Orchestrator can settle this, and the author's 8-prompt replay did not cover `#build` wording.

## Top risks
1. **[Medium]** `findForm` drops import-hook forms and changes the order of tied results — Servoy-Copilot `services/ServoySolutionService.java:219-225` (`collectCandidates`)
   - Before `770bbc79`, `findForm` collected the active solution's forms first and then each project in `getModulesOfActiveProject()`. I verified that this method calls `addImportHookModules` (`AbstractServoyModel.java:259,279`). The new code iterates `getEditingFlattenedSolution().getForms(false)`, which comes from `PersistIndex.getIterableFor(Form.class)` (`FlattenedSolution.java:2095-2097`). That is the `values()` of a `ConcurrentHashMap` keyed by lower-cased name (`PersistIndex.java:114,367-379`), so the iteration order follows the name hashes. The sort at `:137` is stable, so equal-score forms come back in hash order and are no longer listed active-solution-first. The same applies to `rankForms` and `locateForm`. In `locateForm` a tie produces `ambiguous` anyway, so the order there only affects which candidates are listed and in what order.
   - Scenario: a bug report says "orders" and an active-solution form and a module form score the same. The Researcher, or a weaker model, takes the first hit and may pick the module form. Forms that exist only in an import-hook module are no longer found at all.
   - The author's spec (Copilot `docs/SVY-21573-bug-triage-form-lookup.spec.md:483`) records the switch to the flattened solution and says the cross-module order is not pinned. It does not mention import hooks. The Javadoc on `rankForms` (`:196`, "equal pairs keep the solution/module order") is no longer accurate.
   - To confirm or dismiss: compare `findForm` on `770bbc79^` and on HEAD in a solution with an import-hook module that has a form, and with two equal-title forms in the active solution and in a module.
   - Proposed proof: `Claim:` `findForm` no longer lists forms from an import-hook module of the active solution, and equal-score forms are not ordered active-solution-first. / `Location:` Copilot `bundles/com.servoy.eclipse.developer.mcp/src/com/servoy/eclipse/developer/mcp/services/ServoySolutionService.java` (`collectCandidates`) / `Runner:` integration / `Cost:` minutes / `Category:` other
   - Proof status: Not attempted

2. **[Medium]** Headless/CI form-test runs on 2026.3.3 and `release` pick up `.spec.cy.ts` files they used to skip — `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/CypressTestDiscoveryService.java:81`
   - I verified on `origin/lts_2026` that `HeadlessFormTestExecutor` uses `discoverAllTestForms()` when no `-forms` list is given and uses `hasFormTest` for `-generateMissing`. `RunAllCypressFormTestsHandler:138` and `CypressTestAdapterFactory:145` call the same methods. A team with hand-written `.spec.cy.ts` files in `cy-form/` will see the test count change after the patch, and the CI job fails if those specs do not run under this runner.
   - This is the intended fix. The risk is only that it lands in a patch release.
   - To confirm: put one `.spec.cy.js` and one `.spec.cy.ts` in `cy-form/` and run the headless form-test CLI without `-forms` on 2026.3.2 and on 2026.3.3.
   - Proposed proof: `Claim:` On a `cy-form/` folder with one `.spec.cy.js` and one `.spec.cy.ts`, `HeadlessFormTestExecutor` with no `-forms` runs two forms where it used to run one. / `Location:` `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/CypressTestDiscoveryService.java:81` / `Runner:` plain / `Cost:` seconds / `Category:` other
   - Proof status: Not attempted

3. **[Low]** A new spec can be written as `.spec.cy.ts` with JavaScript content — `FormSpecGenerator.java:93,303,336` (`resolveSpecExtension`)
   - When `.ts` specs outnumber `.js` specs in `cy-form/`, the generator writes a `.ts` file, but the emitter output is unchanged plain JS. Cypress's transpile-only preprocessor normally accepts it. A project that type-checks `cypress/**/*.ts` (`tsc --noEmit`, `noImplicitAny`) may reject it.
   - Unprovable: depends on the customer project's TypeScript configuration, not on code in these repos.
   - Proof status: Unprovable

4. **[Low]** "Form spec" routing could capture `#build` requests that mention "spec" — skill4servoy `routes.md` (3fdc0ca). See Must look item 3.
   - Unprovable: LLM routing behaviour; only a replay can show it.
   - Proof status: Unprovable

## Reading order
1. Copilot `servers/ServoyTestingServer.java:1221` (`locateForm`) and `:1195` (`getFormInteractiveElements`): entry points, input validation, the `includeElements` default.
2. Copilot `services/FormLocatorService.java:97` (`resolve`) and `:120` (`locate`): the resolved/ambiguous decision, the path, `unknownForm` mapped to `unreachable`.
3. Copilot `services/ServoySolutionService.java:199-245`: `rankForms`, `collectCandidates` and `legacyScore`. This is where Top risk 1 lives.
4. Copilot `services/FormInteractiveElementsService.java:203` (`Collector.run`), `:264` (`addWebComponent`), `:312` (`addLegacy`), `:380` (`resolveHandler`): element and handler extraction.
5. servoy-eclipse `com.servoy.eclipse.cypress/.../services/FormSpecGenerator.java:77` (`generateSpec`) and `:187-245` (`firstExisting`, `detectSpecExtension`), then `CypressTestDiscoveryService.java:37-139`.
6. Copilot `services/PersistRenameService.java` (`withSameExtension`, 378b46bc).
7. skill4servoy `Orchestrator.md`, `routes.md`, `Researcher.md`, `E2E-Tester.md`.

Skim only: `FormInteractiveElementsFormatter`, `HandlerBinding`, `InteractiveElement` (value types and JSON), `FormNavigationGraphService` (`edgeToJson` moved verbatim), `FormSpecRunner` / `CypressTestResultsView` (same extension list applied to artifact matching), import reorders in `ComponentSpecService`, tool-description text edits, Copilot docs (0ab85472).

## Manual test plan
**Verifying the fix**
1. In Servoy Developer with Copilot, activate a solution with modules. Call `servoy-test_locateForm` with an exact form title. Expect `resolved`, a `pathTo` from the main form, and elements whose `data-cy` is `<form>.<element>` and whose handlers resolve to `forms.X.method` or `scopes.Y.method`.
2. Call `locateForm` with a query that matches two forms equally, for example a shared word. Expect `ambiguous` with up to 5 candidates and no path and no elements.
3. Call `getFormInteractiveElements` on a form that inherits from a base form, has a layout container, a legacy portal and a web component with `onAction`/`onDataChange`. Check that inherited elements appear and that handler names match the form editor.
4. In a workspace whose `cy-form/` holds only `.spec.cy.ts` form tests, check `hasTest=true` in `listFormTests`, run `testForm` for one of those forms, and run `generateFormSpec` on a form that already has a `.ts` spec. No `.js` duplicate may appear.
5. Rename a form through MCP when its spec is `.spec.cy.ts`. The spec and setup files must keep their extensions.
6. Ask the Orchestrator "create a form spec for footerfrm". It must dispatch to the E2E-Tester.

**Regression checks**
1. `findForm("<common word>")` on a solution with modules: compare the result order on a build from before `770bbc79` and on HEAD. Look specifically at whether active-solution forms still come first among equal scores.
2. If any test solution has an import-hook module with forms, check that `findForm` still lists them. Per Top risk 1, it will not.
3. `.js`-only repo: discovery, generation, run, "open test file" in the Cypress Test Results view, and rename must behave as before. A new spec must still be `.js`.
4. Headless form-test CLI without `-forms` on a mixed `.js`/`.ts` `cy-form/`: note the changed form count (Top risk 2).
5. `getFormNavigationGraph` / `getNavigationPath` JSON for a reachable, an unreachable and an edge-less form must be byte-identical to the previous build.
6. Orchestrator replay: "write a spec for changing the orders form" must route to `#build`.

**Automated checks worth running:**
- servoy-eclipse: `CypressTestDiscoveryServiceTest`, `FormSpecRunnerTest` via `eclipse-ide` `runJUnitTests` (`projectName=com.servoy.eclipse.cypress.tests`, `junitVersion: "6"`). `FormSpecGeneratorModelIntegrationTest` via `eclipse-pde` `runJUnitPluginTests` with `/com.servoy.eclipse.integration.support/PDEIntegrationTestsBase.launch`.
- Servoy-Copilot: plain `FormLocatorServiceTest`, `ServoySolutionServiceScoreTest`, `FormInteractiveElementsFormatterTest`, `FormNavigationGraphReachabilityTest`, `PersistRenameServiceTest`, `ServoyTestingServerTest`, `McpToolParamValidationTest`. PDE: `FormInteractiveElementsIntegrationTest`, `RenamePersistIntegrationTest` (with `PDEIntegrationTestsBaseCopy.launch`).
- `mvn clean verify -Dmaven.test.skip=true` in both repos.

**Surfaces to cover:** the Copilot `servoy-test` MCP server, Cypress form tests in the IDE and in headless CLI/CI, and the Orchestrator, Researcher and E2E-Tester agents. NG client runtime, the form designer, E2E (`.cy.js`/`.cy.ts`) tests and the navigation graph structure need no coverage because none of their code changed.

## Security
Low relevance. The two new tools only read the design-time model and the navigation graph. `maxElements` is clamped to 100 by default and 500 at most. The new skill4servoy grants only give read-only tools to the Researcher and E2E-Tester. One older weakness remains, and this change slightly widens it: when a spec already exists, `testForm`/`showAndTest` turn an agent-supplied `formName` into `cy-form/<sol>.<formName><ext>` without normalizing it or checking that it is a form. I confirmed that `FormSpecGenerator.firstExisting` (`:187-191`) only does `dir.resolve(baseName + extension)`. A value with `../` can make Cypress run another existing spec-named file inside the Cypress project. The command is built with `ProcessBuilder` (no shell), Cypress refuses specs outside its project, and the E2E-Tester can already run arbitrary E2E specs, so the practical gain for an attacker is nil. The change only adds the `.ts` candidates to this lookup. A path-separator check in `findExistingSpecFile` would close it if the reviewer wants defence in depth. Proposed proof (from the security report): `Claim:` `FormSpecGenerator.findExistingSpecFile("../x", sol)` returns a path outside `getFormSpecDir()` when `cypress/x.spec.cy.ts` exists. / `Location:` `com.servoy.eclipse.cypress/src/com/servoy/eclipse/cypress/services/FormSpecGenerator.java` (`firstExisting`, `findExistingSpecFile`) / `Runner:` plain / `Cost:` seconds / `Category:` security. Proof status: Not attempted. Spotbugs was not run.

## Documentation drift
- servoy-eclipse `AGENTS.md` says there are no `plainjunit`/`integrationpde` test packages any more. On `master` that is true after SVY-21819. On `origin/release` and `origin/lts_2026`, `com.servoy.eclipse.cypress.tests` still has the old `integrationpde` layout (for example `integrationpde/FormSpecGeneratorModelIntegrationTest.java`), where `7549a33931` added its tests. A backport touching those tests must use the old layout.
- skill4servoy `routes.md:372` still says "A form test is a `.spec.cy.js`". The line came from 1f86711, outside this scope, but it contradicts the new `.ts` support.
- Copilot `ServoySolutionService.rankForms` Javadoc (`:196`) says equal pairs keep "the solution/module order". With hash iteration that no longer holds.

## Questions for the author
1. `findForm` now collects forms from the editing flattened solution instead of the active solution and `getModulesOfActiveProject()`. That leaves out forms of import-hook modules and makes the order of equal-score results follow form-name hashing. Was this intended, and should the active-solution-first order for ties be kept?
2. Should the Servoy-Copilot tools (`locateForm`, `getFormInteractiveElements`) and the skill4servoy routing reach 2026.3.3 LTS users, or are they 2026.12-only?
3. On 2026.3.3, headless and "Run all form tests" now also run existing `.spec.cy.ts` files in `cy-form/`. Should this go into the 2026.3.3 release notes?
4. A newly generated spec gets the `.ts` extension in a `.ts`-majority folder while its content stays plain JavaScript. Has this been tried in a project that type-checks its Cypress specs?

## What I verified
- The old `findForm` body (`git show 770bbc79^`) collects the active editing solution's forms, then each `getModulesOfActiveProject()` project except the active one. The new `collectCandidates` (`ServoySolutionService.java:219-237`) uses `getEditingFlattenedSolution().getForms(false)`.
- `getModulesOfActiveProject()` adds import-hook modules (`AbstractServoyModel.java:259,277-280`). `FlattenedSolution.getForms(false)` iterates the values of a `ConcurrentHashMap` (`FlattenedSolution.java:2095-2097`, `PersistIndex.java:114,367-379`). Both regression claims about `findForm` hold.
- The `findForm` markdown format is unchanged. Only the content and the order changed. `legacyScore` keeps the old collapsed score.
- The author's spec records the flattened-solution switch (`docs/SVY-21573-bug-triage-form-lookup.spec.md:483`) but does not mention import hooks.
- The Copilot MANIFEST now bounds `com.servoy.eclipse.cypress;bundle-version="[2026.3.3,2027.6.0)"` (added in `7c9aa277`, "version includes of servoy until 2027.06"). The `SPEC_*_EXTENSIONS` dependency of 378b46bc is therefore guarded on current builds.
- `origin/lts_2026` `HeadlessFormTestExecutor` calls `discoverAllTestForms()` and `hasFormTest`. `d27f42b3c7` is on `origin/master` only.
- `FormSpecGenerator.firstExisting` does an unnormalized `resolve` (security note).

## What I could not verify
- I had no running Servoy Developer, so I could not observe `locateForm`/`getFormInteractiveElements` output, the actual tie order or the import-hook loss at runtime.
- I ran no tests and no Spotbugs. Test results are the authors' and the specialists' claims.
- I did not check whether any real solution has forms in import-hook modules, so the practical impact of Top risk 1 is unknown.
- The regression specialist found references by grep, not JDT, across three repos.
- I did not check LLM routing behaviour (Top risk 4), and I did not read `generateSpecWithModel` in Copilot (raised by the security report).

## Dropped findings
- Regression Low 2 (`detectSpecExtension` lists `cy-form/` per call): performance only, bounded by folder size, no behavioural effect.
- Regression Low 4 (an extra Researcher dispatch for every bug described in screen wording): intended design of 41d866e, not a regression.
- Regression branch note (a `NoSuchFieldError` window for Copilot builds made between 2026-11-13 and 2026-11-30): the manifest bound now covers it, and only builds that were already distributed are affected. Kept as background only.
- Narrative "findForm output kept": contradicted by the verified Top risk 1. The format is kept, the content and order are not.
